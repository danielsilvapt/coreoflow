package pt.studioflow.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import pt.studioflow.model.Aluno;
import pt.studioflow.model.CompraCredito;
import pt.studioflow.model.EstadoPagamentoCredito;
import pt.studioflow.model.PagamentoOnline;
import pt.studioflow.model.Studio;
import pt.studioflow.model.Mensalidade;
import pt.studioflow.repository.CompraCreditoRepository;
import pt.studioflow.repository.MensalidadeRepository;
import pt.studioflow.repository.PagamentoOnlineRepository;

/**
 * Ligação Mollie → Vendus (configurável por estúdio, {@link Studio#isVendusReciboMollie()}).
 *
 * Assim que um pagamento online fica confirmado pelo Mollie (inscrição, renovação,
 * mensalidades no portal ou aulas avulso), emite-se no Vendus uma Fatura-Recibo já paga.
 * Antes, o cliente é procurado no Vendus (por NIF, ou pela referência do CoreoFlow) e criado
 * se não existir, com o email e o "enviar faturas" ligado — é o Vendus que envia o recibo.
 *
 * - Emissão imediata: depois do commit da confirmação ({@link PagamentoConfirmado}), em
 *   segundo plano, para nunca atrasar o webhook do Mollie nem o regresso do checkout.
 * - Rede de segurança: de 10 em 10 minutos repete os que falharam (Vendus em baixo, etc.),
 *   até {@link #MAX_TENTATIVAS}; o erro fica guardado no pagamento.
 * - Sem duplicados: cada documento leva a referência externa do pagamento e, antes de emitir,
 *   confirma-se no Vendus se já existe um documento com essa referência.
 * - Só pagamentos confirmados depois de a ligação ser ativada ({@link Studio#getVendusReciboDesde()}).
 */
@Service
public class ReciboVendusService {

    static final int MAX_TENTATIVAS = 6;

    /** Publicado quando um pagamento Mollie passa a PAGO. */
    public record PagamentoConfirmado(Origem origem, Long id) {}

    public enum Origem { PAGAMENTO_ONLINE, COMPRA_CREDITO }

    private final PagamentoOnlineRepository pagamentoOnlineRepository;
    private final CompraCreditoRepository compraCreditoRepository;
    private final MensalidadeRepository mensalidadeRepository;
    private final VendusApiService vendusApiService;
    private final TransactionTemplate tx;

    public ReciboVendusService(PagamentoOnlineRepository pagamentoOnlineRepository,
            CompraCreditoRepository compraCreditoRepository, MensalidadeRepository mensalidadeRepository,
            VendusApiService vendusApiService, PlatformTransactionManager transactionManager) {
        this.pagamentoOnlineRepository = pagamentoOnlineRepository;
        this.compraCreditoRepository = compraCreditoRepository;
        this.mensalidadeRepository = mensalidadeRepository;
        this.vendusApiService = vendusApiService;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void aoConfirmarPagamento(PagamentoConfirmado evento) {
        try {
            if (evento.origem() == Origem.PAGAMENTO_ONLINE) {
                emitirPagamentoOnline(evento.id());
            } else {
                emitirCompraCredito(evento.id());
            }
        } catch (Exception e) {
            System.err.println("Recibo Vendus (" + evento + "): " + e.getMessage());
        }
    }

    /** Repete os que ficaram por emitir (falha do Vendus, app reiniciada antes de emitir…). */
    @Scheduled(fixedDelay = 10 * 60 * 1000, initialDelay = 3 * 60 * 1000)
    public void emitirPendentes() {
        LocalDateTime desde = LocalDateTime.now().minusDays(30);
        for (Long id : pagamentoOnlineRepository
                .findByEstadoAndVendusDocumentoIsNullAndDataPagamentoAfter(EstadoPagamentoCredito.PAGO, desde)
                .stream().filter(p -> p.getVendusTentativas() < MAX_TENTATIVAS)
                .map(PagamentoOnline::getId).toList()) {
            try {
                emitirPagamentoOnline(id);
            } catch (Exception e) {
                System.err.println("Recibo Vendus (pagamento " + id + "): " + e.getMessage());
            }
        }
        for (Long id : compraCreditoRepository
                .findByEstadoPagamentoAndMolliePaymentIdIsNotNullAndVendusDocumentoIsNullAndDataCompraAfter(
                        EstadoPagamentoCredito.PAGO, desde)
                .stream().filter(c -> c.getVendusTentativas() < MAX_TENTATIVAS)
                .map(CompraCredito::getId).toList()) {
            try {
                emitirCompraCredito(id);
            } catch (Exception e) {
                System.err.println("Recibo Vendus (compra " + id + "): " + e.getMessage());
            }
        }
    }

    /** Emite (se aplicável) o recibo de um pagamento de inscrição/renovação/mensalidades. */
    public synchronized void emitirPagamentoOnline(Long id) {
        tx.executeWithoutResult(s -> pagamentoOnlineRepository.findById(id).ifPresent(p -> {
            if (p.getEstado() != EstadoPagamentoCredito.PAGO || p.getVendusDocumento() != null
                    || !elegivel(p.getStudio(), p.getDataPagamento())) {
                return;
            }
            Resultado r = emitir(p.getStudio(), p.getAluno(), p.getDescricao(), p.getValor(), "CF-PO-" + p.getId());
            p.setVendusTentativas(p.getVendusTentativas() + 1);
            p.setVendusDocumento(r.numero());
            p.setVendusErro(r.erro());
            pagamentoOnlineRepository.save(p);
        }));
    }

    /** Emite (se aplicável) o recibo de uma compra de aulas avulso/pack paga no Mollie. */
    public synchronized void emitirCompraCredito(Long id) {
        tx.executeWithoutResult(s -> compraCreditoRepository.findById(id).ifPresent(c -> {
            if (c.getEstadoPagamento() != EstadoPagamentoCredito.PAGO || c.getMolliePaymentId() == null
                    || c.getVendusDocumento() != null || !elegivel(c.getStudio(), c.getDataCompra())) {
                return;
            }
            String titulo = "Aulas: " + (c.getNomePack() != null ? c.getNomePack() : "pack de aulas")
                    + " - " + c.getAluno().getNomeCompleto();
            Resultado r = emitir(c.getStudio(), c.getAluno(), titulo, c.getPrecoPago(), "CF-CC-" + c.getId());
            c.setVendusTentativas(c.getVendusTentativas() + 1);
            c.setVendusDocumento(r.numero());
            c.setVendusErro(r.erro());
            compraCreditoRepository.save(c);
        }));
    }

    private static boolean elegivel(Studio studio, LocalDateTime dataPagamento) {
        if (studio == null || !studio.isVendusReciboMollieAtivo()) return false;
        LocalDateTime desde = studio.getVendusReciboDesde();
        return desde == null || dataPagamento == null || !dataPagamento.isBefore(desde);
    }

    private record Resultado(String numero, String erro) {}

    private Resultado emitir(Studio studio, Aluno aluno, String titulo, BigDecimal valor, String referencia) {
        if (valor == null || valor.signum() <= 0) {
            return new Resultado(null, "Sem valor a faturar.");
        }
        String apiKey = studio.getVendusApiKey().trim();
        boolean testes = studio.isVendusModoTestes();
        try {
            var existente = vendusApiService.documentoPorReferencia(apiKey, referencia, testes);
            if (existente.isPresent()) {
                return new Resultado(existente.get().numero(), null);
            }
            String clienteId = vendusApiService.obterOuCriarCliente(apiKey, dadosFaturacao(aluno));
            VendusApiService.Documento doc = vendusApiService.emitirFaturaRecibo(apiKey, clienteId,
                    titulo != null ? titulo : "Pagamento - " + aluno.getNomeCompleto(), valor,
                    studio.getVendusMetodoPagamentoId(), studio.getVendusRegisterId(),
                    studio.getVendusTaxa(), studio.getVendusIsencao(), referencia, testes);
            return new Resultado(doc.numero(), null);
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new Resultado(null, msg.length() > 1000 ? msg.substring(0, 1000) : msg);
        }
    }

    /** Documento a emitir para uma mensalidade marcada à mão (ex.: pagamento em numerário). */
    public enum TipoDocumento {
        FATURA("Fatura"), FATURA_RECIBO("Fatura-Recibo"), RECIBO("Recibo");

        private final String nome;
        TipoDocumento(String nome) { this.nome = nome; }
        public String nome() { return nome; }
    }

    public record ResultadoDocumento(String numero, String erro) {
        public boolean ok() { return numero != null; }
    }

    /**
     * Emite no Vendus o documento de uma mensalidade: Fatura (ao passar a Faturado), Fatura-Recibo
     * (paga sem fatura prévia) ou Recibo da {@code numeroFatura} já emitida. Usa a mesma
     * configuração (caixa, IVA, modo de testes) do recibo Mollie; o método de pagamento é o
     * escolhido pelo utilizador. Sem duplicados: se já existe um documento com a
     * {@code referencia}, devolve-o.
     */
    public ResultadoDocumento emitirMensalidade(Studio studio, Aluno aluno, TipoDocumento tipo, String titulo,
            BigDecimal valor, String referencia, String metodoPagamentoId, String numeroFatura) {
        if (studio == null || studio.getVendusApiKey() == null || studio.getVendusApiKey().isBlank()) {
            return new ResultadoDocumento(null, "Vendus não configurado neste estúdio.");
        }
        if (valor == null || valor.signum() <= 0) {
            return new ResultadoDocumento(null, "Sem valor a faturar.");
        }
        String apiKey = studio.getVendusApiKey().trim();
        boolean testes = studio.isVendusModoTestes();
        try {
            var existente = vendusApiService.documentoPorReferencia(apiKey, referencia, testes);
            if (existente.isPresent()) {
                return new ResultadoDocumento(existente.get().numero(), null);
            }
            String clienteId = vendusApiService.obterOuCriarCliente(apiKey, dadosFaturacao(aluno));
            VendusApiService.Documento doc = switch (tipo) {
                case FATURA -> vendusApiService.emitirFatura(apiKey, clienteId, titulo, valor,
                        studio.getVendusRegisterId(), studio.getVendusTaxa(), studio.getVendusIsencao(),
                        referencia, testes);
                case FATURA_RECIBO -> vendusApiService.emitirFaturaRecibo(apiKey, clienteId, titulo, valor,
                        metodoPagamentoId, studio.getVendusRegisterId(), studio.getVendusTaxa(),
                        studio.getVendusIsencao(), referencia, testes);
                case RECIBO -> vendusApiService.emitirRecibo(apiKey, clienteId, numeroFatura, valor,
                        metodoPagamentoId, studio.getVendusRegisterId(), referencia, testes);
            };
            return new ResultadoDocumento(doc.numero(), null);
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new ResultadoDocumento(null, msg.length() > 1000 ? msg.substring(0, 1000) : msg);
        }
    }

    /**
     * Quem fica na fatura: num aluno menor com encarregado de educação, o encarregado (é quem
     * paga e quem deduz no IRS); senão o próprio aluno. Morada é sempre a do aluno.
     */
    public static VendusApiService.DadosCliente dadosFaturacao(Aluno a) {
        // A data de nascimento manda; a flag "criança" (1 por omissão) só quando não há data.
        boolean menor = a.getDataNascimento() != null
                ? Period.between(a.getDataNascimento(), LocalDate.now()).getYears() < 18
                : a.isCrianca();
        boolean peloEncarregado = menor && naoVazio(a.getEncarregadoNome());
        if (peloEncarregado) {
            return new VendusApiService.DadosCliente(
                    naoVazio(a.getEncarregadoContribuinte()) ? a.getEncarregadoContribuinte() : a.getNumeroContribuinte(),
                    a.getEncarregadoNome().trim(),
                    naoVazio(a.getEncarregadoEmail()) ? a.getEncarregadoEmail().trim() : a.getEmail(),
                    a.getMorada(), a.getCodigoPostal(), a.getLocalidade(), "CF-EE" + a.getId());
        }
        return new VendusApiService.DadosCliente(a.getNumeroContribuinte(), a.getNomeCompleto(),
                a.getEmail() != null ? a.getEmail().trim() : null,
                a.getMorada(), a.getCodigoPostal(), a.getLocalidade(), "CF-A" + a.getId());
    }

    private static boolean naoVazio(String s) {
        return s != null && !s.isBlank();
    }

    // =====================================================================================
    // Consulta: documentos emitidos (ecrã Recibos, mensalidades) e respetivo PDF
    // =====================================================================================

    public enum OrigemDocumento {
        MENSALIDADE("Mensalidade"), PAGAMENTO_ONLINE("Pagamento online"), AULAS("Aulas avulso");

        private final String nome;
        OrigemDocumento(String nome) { this.nome = nome; }
        public String nome() { return nome; }
    }

    /** Um documento Vendus emitido pelo CoreoFlow (ou que falhou: {@code numero} nulo e {@code erro}). */
    public record DocumentoLinha(LocalDateTime data, String numero, String tipo, String cliente, String aluno,
            String descricao, BigDecimal valor, OrigemDocumento origem, String erro, String referencia,
            Long origemId) {
        public boolean falhou() { return numero == null; }
        /** Dinheiro recebido (FR/RG); a FT é só faturação. */
        public boolean recebimento() { return !falhou() && !"FT".equals(tipo); }
    }

    /** "FR 01P2026/6" → "FR". */
    static String tipoDoNumero(String numero) {
        if (numero == null) return null;
        int i = numero.indexOf(' ');
        return i > 0 ? numero.substring(0, i) : numero;
    }

    /** Todos os documentos Vendus (emitidos ou falhados) do estúdio, mais recentes primeiro. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<DocumentoLinha> documentos(Studio studio) {
        java.util.List<DocumentoLinha> linhas = new java.util.ArrayList<>();
        for (PagamentoOnline p : pagamentoOnlineRepository.comDocumentoVendus(studio)) {
            linhas.add(new DocumentoLinha(p.getDataPagamento(), p.getVendusDocumento(),
                    p.getVendusDocumento() != null ? tipoDoNumero(p.getVendusDocumento()) : "FR",
                    dadosFaturacao(p.getAluno()).nome(), p.getAluno().getNomeCompleto(), p.getDescricao(),
                    p.getValor(), OrigemDocumento.PAGAMENTO_ONLINE,
                    p.getVendusDocumento() == null ? p.getVendusErro() : null, "CF-PO-" + p.getId(), p.getId()));
        }
        for (CompraCredito c : compraCreditoRepository.comDocumentoVendus(studio)) {
            linhas.add(new DocumentoLinha(c.getDataCompra(), c.getVendusDocumento(),
                    c.getVendusDocumento() != null ? tipoDoNumero(c.getVendusDocumento()) : "FR",
                    dadosFaturacao(c.getAluno()).nome(), c.getAluno().getNomeCompleto(),
                    "Aulas: " + (c.getNomePack() != null ? c.getNomePack() : "pack de aulas"),
                    c.getPrecoPago(), OrigemDocumento.AULAS,
                    c.getVendusDocumento() == null ? c.getVendusErro() : null, "CF-CC-" + c.getId(), c.getId()));
        }
        // Mensalidades: o mesmo documento pode cobrir várias partes (pacote do mês); uma FR fica
        // registada como fatura e como recibo.
        java.util.Map<String, java.util.List<Mensalidade>> porNumero = new java.util.LinkedHashMap<>();
        for (Mensalidade m : mensalidadeRepository.comDocumentoVendus(studio)) {
            if (m.getVendusFatura() != null) porNumero.computeIfAbsent(m.getVendusFatura(), k -> new java.util.ArrayList<>()).add(m);
            if (m.getVendusRecibo() != null && !m.getVendusRecibo().equals(m.getVendusFatura())) {
                porNumero.computeIfAbsent(m.getVendusRecibo(), k -> new java.util.ArrayList<>()).add(m);
            }
        }
        porNumero.forEach((numero, ms) -> {
            String tipo = tipoDoNumero(numero);
            boolean fatura = "FT".equals(tipo);
            Mensalidade m0 = ms.get(0);
            LocalDateTime data = ms.stream()
                    .map(m -> fatura ? m.getVendusFaturaData() : m.getVendusReciboData())
                    .filter(java.util.Objects::nonNull).max(LocalDateTime::compareTo)
                    .orElse(m0.getDiaPagamento() != null ? m0.getDiaPagamento().atStartOfDay() : null);
            String descricao = "Mensalidade " + m0.getMes().getDisplayName(java.time.format.TextStyle.FULL,
                    new java.util.Locale("pt", "PT")) + " " + m0.getAno() + " ("
                    + ms.stream().map(m -> m.getTurma().getDescricao()).distinct()
                            .collect(java.util.stream.Collectors.joining(", ")) + ")";
            BigDecimal valor = BigDecimal.valueOf(ms.stream().mapToDouble(Mensalidade::getValor).sum())
                    .setScale(2, java.math.RoundingMode.HALF_UP);
            linhas.add(new DocumentoLinha(data, numero, tipo, dadosFaturacao(m0.getAluno()).nome(),
                    m0.getAluno().getNomeCompleto(), descricao, valor, OrigemDocumento.MENSALIDADE, null,
                    referenciaMensalidade(numero, ms), m0.getId()));
        });
        linhas.sort(java.util.Comparator.comparing(DocumentoLinha::data,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        return linhas;
    }

    /** Referência externa com que o documento de uma mensalidade foi emitido (ver MensalidadeView). */
    static String referenciaMensalidade(String numero, java.util.List<Mensalidade> doDocumento) {
        long base = doDocumento.stream().mapToLong(Mensalidade::getId).min().orElse(0);
        return ("FT".equals(tipoDoNumero(numero)) ? "CF-MF-" : "CF-MR-") + base;
    }

    /** Referência do documento {@code numero} de uma mensalidade do estúdio. */
    public String referenciaMensalidade(Studio studio, String numero) {
        return referenciaMensalidade(numero, mensalidadeRepository.doDocumentoVendus(studio, numero));
    }

    /**
     * Recibos Mollie de mensalidades pagas no portal: id da mensalidade → referência do recibo
     * (para as mensalidades mostrarem o recibo do pagamento online e não emitirem outro).
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.Map<Long, String> recibosOnlinePorMensalidade(Studio studio) {
        java.util.Map<Long, String> r = new java.util.HashMap<>();
        for (PagamentoOnline p : pagamentoOnlineRepository.comDocumentoVendus(studio)) {
            if (p.getVendusDocumento() != null && p.getTipo() == PagamentoOnline.Tipo.MENSALIDADES) {
                p.getListaMensalidadeIds().forEach(id -> r.put(id, "CF-PO-" + p.getId()));
            }
        }
        return r;
    }

    /** PDF do documento emitido com a {@code referencia} (pedido ao Vendus). */
    public byte[] pdf(Studio studio, String referencia) {
        String apiKey = studio.getVendusApiKey().trim();
        VendusApiService.Documento doc = vendusApiService
                .documentoPorReferencia(apiKey, referencia, studio.isVendusModoTestes())
                .orElseThrow(() -> new VendusApiService.VendusException(
                        "Documento " + referencia + " não encontrado no Vendus."));
        return vendusApiService.documentoPdf(apiKey, doc.id());
    }

    /** Volta a tentar um recibo Mollie que falhou. */
    public void repetir(OrigemDocumento origem, Long id) {
        if (origem == OrigemDocumento.PAGAMENTO_ONLINE) emitirPagamentoOnline(id);
        else if (origem == OrigemDocumento.AULAS) emitirCompraCredito(id);
    }
}
