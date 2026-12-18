package pt.studioflow.service;

import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.studioflow.model.Aluno;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.ReciboStudioRepository;
import pt.studioflow.repository.ComprovativoStudioRepository;
import pt.studioflow.model.ComprovativoStudio;
import pt.studioflow.model.ReciboStudio;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.annotation.Transactional;
import pt.studioflow.repository.StudioRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Cobrança da subscrição CoreoFlow aos estúdios: no dia 5 de cada mês gera a
 * fatura do mês (vencimento a dia 10) de cada estúdio ativo com plano e envia-lhe
 * um aviso de pagamento por email com o valor, o prazo e o IBAN.
 *
 * <p>É uma cobrança da plataforma ao estúdio, por isso não respeita o interruptor
 * "Enviar emails" do estúdio (esse controla os emails aos alunos).
 */
@Service
public class AvisoPagamentoEstudioService {

    public static final int DIA_VENCIMENTO = 10;
    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = Locale.forLanguageTag("pt-PT");

    private final StudioRepository studioRepo;
    private final FaturaStudioRepository faturaRepo;
    private final AlunoRepository alunoRepo;
    private final JavaMailSender mailSender;
    private final ReciboStudioRepository reciboRepo;
    private final ComprovativoStudioRepository comprovativoRepo;

    @Value("${app.mail.from:${spring.mail.username}}")
    private String mailFrom;

    @Value("${app.billing.iban:PT50 0010 0000 4942 6840 0014 1}")
    private String iban;

    @Value("${app.billing.titular:Jessica Ribeiro da Silva}")
    private String titular;

    /** Recebe em Bcc todos os avisos, para registo. Vazio = sem cópia. */
    @Value("${app.billing.bcc:dfc.daniel@gmail.com}")
    private String bcc;

    /** Para onde os estúdios enviam o comprovativo de pagamento. Vazio = o do Bcc. */
    @Value("${app.billing.email-comprovativo:}")
    private String emailComprovativo;

    private String emailComprovativo() {
        if (emailComprovativo != null && !emailComprovativo.isBlank()) return emailComprovativo.trim();
        return bcc != null ? bcc.trim() : "";
    }

    /** Recebe o lembrete mensal dos recibos a emitir aos estúdios. */
    @Value("${app.billing.admin-email:dfc.daniel@gmail.com}")
    private String adminEmail;

    public AvisoPagamentoEstudioService(StudioRepository studioRepo, FaturaStudioRepository faturaRepo,
                                        AlunoRepository alunoRepo, JavaMailSender mailSender,
                                        ReciboStudioRepository reciboRepo,
                                        ComprovativoStudioRepository comprovativoRepo) {
        this.reciboRepo = reciboRepo;
        this.comprovativoRepo = comprovativoRepo;
        this.studioRepo = studioRepo;
        this.faturaRepo = faturaRepo;
        this.alunoRepo = alunoRepo;
        this.mailSender = mailSender;
    }

    public record Resultado(int faturasCriadas, int avisosEnviados, int falhas) {
    }

    /** Dias de atraso a partir dos quais o admin do estúdio vê o aviso na app. */
    @Value("${app.billing.dias-aviso-atraso:15}")
    private int diasAvisoAtraso = 15;

    /** Dias de atraso a partir dos quais a conta é suspensa (só estúdios com bloqueio automático). */
    @Value("${app.billing.dias-suspensao:30}")
    private int diasSuspensao = 30;

    public enum NivelConta { NORMAL, AVISO, SUSPENSA }

    /** Situação de pagamentos de um estúdio, para avisos e suspensão na app. */
    public record SituacaoConta(NivelConta nivel, FaturaStudio fatura, long diasAtraso, LocalDate suspendeEm) {
        public static final SituacaoConta OK = new SituacaoConta(NivelConta.NORMAL, null, 0, null);
        public boolean suspensa() { return nivel == NivelConta.SUSPENSA; }
        public boolean aviso() { return nivel == NivelConta.AVISO; }
    }

    public int getDiasAvisoAtraso() { return diasAvisoAtraso; }
    public int getDiasSuspensao() { return diasSuspensao; }

    /**
     * A fatura em atraso mais antiga (por pagar, prazo ultrapassado, sem comprovativo
     * por confirmar) decide: mais de {@code diasAvisoAtraso} dias = aviso; mais de
     * {@code diasSuspensao} dias e bloqueio automático ligado = suspensa. "Desbloqueado
     * até" anula ambos.
     */
    public SituacaoConta situacaoConta(Studio studio, LocalDate hoje) {
        if (studio == null) return SituacaoConta.OK;
        if (studio.getBillingDesbloqueadoAte() != null && !hoje.isAfter(studio.getBillingDesbloqueadoAte())) {
            return SituacaoConta.OK;
        }
        Optional<FaturaStudio> pior = faturaRepo.findByStudioOrderByAnoDescMesDesc(studio).stream()
                .filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA && !f.aguardaConfirmacao())
                .filter(f -> f.getDataVencimento() != null && f.getDataVencimento().isBefore(hoje))
                .min(Comparator.comparing(FaturaStudio::getDataVencimento));
        if (pior.isEmpty()) return SituacaoConta.OK;
        FaturaStudio f = pior.get();
        long dias = java.time.temporal.ChronoUnit.DAYS.between(f.getDataVencimento(), hoje);
        LocalDate suspendeEm = studio.isBillingBloqueioAuto() ? f.getDataVencimento().plusDays(diasSuspensao + 1L) : null;
        if (studio.isBillingBloqueioAuto() && dias > diasSuspensao) {
            return new SituacaoConta(NivelConta.SUSPENSA, f, dias, suspendeEm);
        }
        if (dias > diasAvisoAtraso) return new SituacaoConta(NivelConta.AVISO, f, dias, suspendeEm);
        return SituacaoConta.OK;
    }

    public SituacaoConta situacaoConta(Studio studio) {
        if (studio == null) return SituacaoConta.OK;
        Studio atual = studioRepo.findById(studio.getId()).orElse(studio);
        return situacaoConta(atual, LocalDate.now(LISBOA));
    }

    /**
     * Dia 3 de cada mês, 9h de Lisboa: cria as faturas do mês (sem avisar os estúdios) e
     * envia ao superadmin a lista dos recibos por emitir, para os carregar até dia 5.
     */
    @Scheduled(cron = "0 0 9 3 * *", zone = "Europe/Lisbon")
    public void tarefaPreparacao() {
        int criadas = gerarFaturas(YearMonth.now(LISBOA));
        System.out.println("Billing dia 3: " + criadas + " faturas criadas.");
        try {
            int n = enviarLembreteRecibos();
            System.out.println("Lembrete de recibos de subscrição: " + n + " faturas por emitir recibo.");
        } catch (Exception e) {
            System.err.println("Lembrete de recibos de subscrição: falha ao enviar: " + e.getMessage());
        }
    }

    /** Dia 5 de cada mês, 9h de Lisboa: avisos de pagamento (com o recibo em anexo, se carregado). */
    @Scheduled(cron = "0 0 9 5 * *", zone = "Europe/Lisbon")
    public void tarefaMensal() {
        Resultado r = gerarEEnviar(YearMonth.now(LISBOA));
        System.out.println("Avisos de pagamento aos estúdios: " + r.faturasCriadas() + " faturas criadas, "
                + r.avisosEnviados() + " avisos enviados, " + r.falhas() + " falhas.");
    }

    /** Cria as faturas do período que faltem (estúdios ativos com plano), sem enviar nada. */
    public int gerarFaturas(YearMonth periodo) {
        int criadas = 0;
        for (Studio studio : studioRepo.findAll()) {
            if (!studio.isAtivo() || studio.getPlano() == null) continue;
            if (faturaRepo.findByStudioAndAnoAndMes(studio, periodo.getYear(), periodo.getMonthValue()).isPresent()) continue;
            if (!deveFaturar(studio, periodo)) continue;
            faturaRepo.save(novaFatura(studio, periodo));
            criadas++;
        }
        return criadas;
    }

    // ---------------------------------------------------------------- recibos (ficheiro)

    /** Guarda (ou substitui) o ficheiro do recibo da fatura e marca o recibo como emitido. */
    @Transactional
    public FaturaStudio guardarRecibo(FaturaStudio fatura, String nome, String tipo, byte[] dados) {
        ReciboStudio r = reciboRepo.findByFatura(fatura).orElseGet(ReciboStudio::new);
        r.setFatura(fatura);
        r.setNomeFicheiro(nome);
        r.setTipo(tipo);
        r.setDados(dados);
        r.setCarregadoEm(LocalDateTime.now(LISBOA));
        reciboRepo.save(r);
        fatura.setReciboNome(nome);
        if (fatura.getReciboEmitidoEm() == null) fatura.setReciboEmitidoEm(LocalDate.now(LISBOA));
        return faturaRepo.save(fatura);
    }

    @Transactional(readOnly = true)
    public Optional<ReciboStudio> obterRecibo(FaturaStudio fatura) {
        if (!fatura.temReciboFicheiro() || fatura.getId() == null) return Optional.empty();
        Optional<ReciboStudio> r = reciboRepo.findByFatura(fatura);
        r.ifPresent(x -> x.getDados()); // carregar dentro da transação
        return r;
    }

    /** Apaga o ficheiro do recibo; o recibo volta a "por emitir". */
    @Transactional
    public FaturaStudio removerRecibo(FaturaStudio fatura) {
        reciboRepo.findByFatura(fatura).ifPresent(reciboRepo::delete);
        fatura.setReciboNome(null);
        fatura.setReciboEmitidoEm(null);
        return faturaRepo.save(fatura);
    }

    // ---------------------------------------------------------------- pagamento (comprovativo)

    /**
     * Marca a fatura como paga na data indicada e, se vier ficheiro, guarda-o como
     * comprovativo (substitui o anterior).
     */
    @Transactional
    public FaturaStudio registarPagamento(FaturaStudio fatura, LocalDate data, Anexo comprovativo) {
        fatura.setEstado(FaturaStudio.Estado.PAGA);
        fatura.setDataPagamento(data != null ? data : LocalDate.now(LISBOA));
        if (comprovativo != null) return guardarComprovativo(fatura, comprovativo);
        return faturaRepo.save(fatura);
    }

    @Transactional
    public FaturaStudio guardarComprovativo(FaturaStudio fatura, Anexo a) {
        ComprovativoStudio c = comprovativoRepo.findByFatura(fatura).orElseGet(ComprovativoStudio::new);
        c.setFatura(fatura);
        c.setNomeFicheiro(a.nome());
        c.setTipo(a.tipo());
        c.setDados(a.dados());
        c.setCarregadoEm(LocalDateTime.now(LISBOA));
        comprovativoRepo.save(c);
        fatura.setComprovativoNome(a.nome());
        return faturaRepo.save(fatura);
    }

    @Transactional(readOnly = true)
    public Optional<ComprovativoStudio> obterComprovativo(FaturaStudio fatura) {
        if (!fatura.temComprovativo() || fatura.getId() == null) return Optional.empty();
        Optional<ComprovativoStudio> c = comprovativoRepo.findByFatura(fatura);
        c.ifPresent(x -> x.getDados());
        return c;
    }

    @Transactional
    public FaturaStudio removerComprovativo(FaturaStudio fatura) {
        comprovativoRepo.findByFatura(fatura).ifPresent(comprovativoRepo::delete);
        fatura.setComprovativoNome(null);
        return faturaRepo.save(fatura);
    }

    /**
     * O estúdio envia o comprovativo pela app: guarda-o, marca a fatura como "a aguardar
     * confirmação" e avisa o superadmin por email (com o comprovativo em anexo). A fatura
     * só passa a paga quando o superadmin confirmar.
     */
    @Transactional
    public FaturaStudio comprovativoDoEstudio(FaturaStudio fatura, Anexo a, String enviadoPor) {
        if (fatura.getEstado() == FaturaStudio.Estado.PAGA) {
            throw new IllegalStateException("Esta fatura já está paga.");
        }
        fatura.setComprovativoEstudioEm(LocalDateTime.now(LISBOA));
        FaturaStudio f = guardarComprovativo(fatura, a);
        try {
            notificarComprovativo(f, a, enviadoPor);
        } catch (Exception e) {
            System.err.println("Comprovativo do estúdio: falha ao avisar o superadmin: " + e.getMessage());
        }
        return f;
    }

    private void notificarComprovativo(FaturaStudio f, Anexo a, String enviadoPor) throws Exception {
        if (adminEmail == null || adminEmail.isBlank()) return;
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(adminEmail.trim());
        String est = f.getStudio().getNome();
        h.setSubject("CoreoFlow — " + est + " enviou o comprovativo de " + descricaoPeriodo(f));
        String txt = est + " enviou pela app o comprovativo de pagamento de " + descricaoPeriodo(f)
                + " (" + euros(f.getValor()) + ")" + (enviadoPor != null ? ", por " + enviadoPor : "") + ".\n\n"
                + "Confirme o pagamento em Billing (\"Marcar paga\").\n";
        String html = "<div style=\"font-family:Arial,Helvetica,sans-serif;color:#1f2937\">"
                + "<p><b>" + esc(est) + "</b> enviou pela app o comprovativo de pagamento de <b>"
                + esc(descricaoPeriodo(f)) + "</b> (" + euros(f.getValor()) + ")"
                + (enviadoPor != null ? ", por " + esc(enviadoPor) : "") + ".</p>"
                + "<p>Confirme o pagamento em <b>Billing</b> (\"Marcar paga\"). O comprovativo segue em anexo.</p></div>";
        h.setText(txt, html);
        h.addAttachment(a.nome(), new ByteArrayResource(a.dados()), a.tipo() != null ? a.tipo() : "application/octet-stream");
        mailSender.send(msg);
    }

    public String getIban() { return iban; }
    public String getTitular() { return titular; }
    public String getEmailComprovativo() { return emailComprovativo(); }

    /** Elimina a fatura, o seu recibo e o comprovativo. */
    @Transactional
    public void eliminarFatura(FaturaStudio fatura) {
        reciboRepo.findByFatura(fatura).ifPresent(reciboRepo::delete);
        comprovativoRepo.findByFatura(fatura).ifPresent(comprovativoRepo::delete);
        faturaRepo.deleteById(fatura.getId());
    }

    /**
     * Gera as faturas do mês que faltem e envia o aviso a cada estúdio cuja fatura
     * esteja por pagar e ainda não tenha sido avisada.
     */
    public Resultado gerarEEnviar(YearMonth periodo) {
        int criadas = 0, enviados = 0, falhas = 0;
        for (Studio studio : studioRepo.findAll()) {
            if (!studio.isAtivo() || studio.getPlano() == null) continue;
            Optional<FaturaStudio> existente = faturaRepo.findByStudioAndAnoAndMes(
                    studio, periodo.getYear(), periodo.getMonthValue());
            FaturaStudio fatura;
            if (existente.isPresent()) {
                fatura = existente.get();
            } else {
                if (!deveFaturar(studio, periodo)) continue;
                fatura = faturaRepo.save(novaFatura(studio, periodo));
                criadas++;
            }
            if (fatura.getEstado() == FaturaStudio.Estado.PAGA || fatura.getAvisoEnviadoEm() != null) continue;
            String email = studio.getEmailContacto();
            if (email == null || email.isBlank()) {
                System.err.println("Aviso de pagamento: estúdio " + studio.getNome() + " sem email de contacto.");
                falhas++;
                continue;
            }
            try {
                enviar(fatura, email.trim(), true);
                fatura.setAvisoEnviadoEm(LocalDateTime.now(LISBOA));
                faturaRepo.save(fatura);
                enviados++;
            } catch (Exception e) {
                System.err.println("Aviso de pagamento: falha ao enviar para " + studio.getNome() + ": " + e.getMessage());
                falhas++;
            }
        }
        return new Resultado(criadas, enviados, falhas);
    }

    /** Valor de um período (mês ou ano) do estúdio: o personalizado ou o preço do plano. */
    public static double valorPeriodo(Studio studio) {
        if (studio.getBillingValor() != null) return studio.getBillingValor();
        if (studio.getPlano() == null) return 0;
        return studio.isBillingAnual() ? studio.getPlano().getPrecoAnualEfetivo() : studio.getPlano().getPrecoMensal();
    }

    /** Mês em que a anuidade de um estúdio anual é cobrada (o mês de início; janeiro se não houver). */
    public static int mesRenovacao(Studio studio) {
        return studio.getBillingInicio() != null ? studio.getBillingInicio().getMonthValue() : 1;
    }

    /**
     * Se, pelas regras do estúdio, o mês deve ter uma fatura a começar nele: tem plano,
     * já começou a faturação e (nos anuais) é o mês de renovação. Não vê se já existe.
     */
    public boolean deveFaturar(Studio studio, YearMonth periodo) {
        if (studio.getPlano() == null) return false;
        if (studio.getBillingInicio() != null && periodo.isBefore(YearMonth.from(studio.getBillingInicio()))) return false;
        if (!studio.isBillingAnual()) return true;
        if (periodo.getMonthValue() != mesRenovacao(studio)) return false;
        // não duplicar se outra fatura (ex.: mensal antiga) já cobre este mês
        return faturaQueCobre(faturaRepo.findByStudioOrderByAnoDescMesDesc(studio), periodo) == null;
    }

    /** A fatura (mensal ou anual) que cobre o mês, ou nulo. */
    public static FaturaStudio faturaQueCobre(List<FaturaStudio> faturas, YearMonth ym) {
        for (FaturaStudio f : faturas) if (f.cobre(ym)) return f;
        return null;
    }

    /** Uma linha do histórico mês a mês de um estúdio. */
    public record LinhaMes(YearMonth mes, FaturaStudio fatura, boolean inicioDaFatura, boolean esperada) {
        /** Mês sem fatura que, pelas regras atuais, devia ter uma. */
        public boolean emFalta() { return fatura == null && esperada; }
    }

    /**
     * Histórico mês a mês de um estúdio, do mais recente para o mais antigo: desde o início
     * da faturação (ou da 1.ª fatura) até ao mês atual, ou até onde chegue uma anuidade. No
     * máximo 36 meses.
     */
    public List<LinhaMes> historico(Studio studio) {
        List<FaturaStudio> faturas = faturaRepo.findByStudioOrderByAnoDescMesDesc(studio);
        YearMonth atual = YearMonth.now(LISBOA);
        YearMonth fim = atual;
        for (FaturaStudio f : faturas) if (f.getFim().isAfter(fim)) fim = f.getFim();
        YearMonth inicio = studio.getBillingInicio() != null ? YearMonth.from(studio.getBillingInicio()) : atual;
        for (FaturaStudio f : faturas) if (f.getInicio().isBefore(inicio)) inicio = f.getInicio();
        if (inicio.isBefore(fim.minusMonths(35))) inicio = fim.minusMonths(35);
        List<LinhaMes> linhas = new ArrayList<>();
        for (YearMonth ym = fim; !ym.isBefore(inicio); ym = ym.minusMonths(1)) {
            FaturaStudio f = faturaQueCobre(faturas, ym);
            boolean esperada = false;
            if (f == null && studio.isAtivo() && studio.getPlano() != null && !ym.isAfter(atual)) {
                boolean depoisInicio = studio.getBillingInicio() == null
                        || !ym.isBefore(YearMonth.from(studio.getBillingInicio()));
                esperada = depoisInicio && (!studio.isBillingAnual() || ym.getMonthValue() == mesRenovacao(studio));
            }
            linhas.add(new LinhaMes(ym, f, f != null && f.getInicio().equals(ym), esperada));
        }
        return linhas;
    }

    /** Uma linha da vista do mês: um estúdio e a fatura que cobre o mês (ou nenhuma). */
    public record LinhaEstudioMes(Studio studio, FaturaStudio fatura, boolean emFalta) {
        /** A fatura começa neste mês (não é uma anuidade emitida antes). */
        public boolean faturaDoMes(YearMonth ym) { return fatura != null && fatura.getInicio().equals(ym); }
        /** O mês está pago por uma anuidade emitida num mês anterior. */
        public boolean cobertaPorAnuidade(YearMonth ym) { return fatura != null && !fatura.getInicio().equals(ym); }
    }

    /**
     * Situação de um mês, um estúdio por linha: os estúdios com fatura que cobre o mês
     * e os ativos com plano que, pelas regras, deviam ter fatura a começar nele (em falta).
     * Ordenado: em falta primeiro, depois por pagar, depois pagos; e por nome.
     */
    public List<LinhaEstudioMes> situacaoMes(YearMonth ym) {
        List<FaturaStudio> todas = faturaRepo.findAllByOrderByAnoDescMesDesc();
        java.util.Map<Long, FaturaStudio> porEstudio = new java.util.HashMap<>();
        for (FaturaStudio f : todas) {
            if (f.cobre(ym)) porEstudio.putIfAbsent(f.getStudio().getId(), f);
        }
        List<LinhaEstudioMes> linhas = new ArrayList<>();
        for (Studio st : studioRepo.findAll()) {
            FaturaStudio f = porEstudio.get(st.getId());
            if (f != null) {
                linhas.add(new LinhaEstudioMes(st, f, false));
            } else if (st.isAtivo() && st.getPlano() != null && !ym.isAfter(YearMonth.now(LISBOA))
                    && deveFaturarSem(st, ym, todas)) {
                linhas.add(new LinhaEstudioMes(st, null, true));
            }
        }
        linhas.sort(Comparator.comparingInt((LinhaEstudioMes l) -> l.emFalta() ? 0
                        : l.fatura().getEstado() != FaturaStudio.Estado.PAGA ? 1 : 2)
                .thenComparing(l -> l.studio().getNome(), String.CASE_INSENSITIVE_ORDER));
        return linhas;
    }

    /** Como {@link #deveFaturar}, mas com as faturas já carregadas (sem ir à BD por estúdio). */
    private boolean deveFaturarSem(Studio studio, YearMonth periodo, List<FaturaStudio> todas) {
        if (studio.getBillingInicio() != null && periodo.isBefore(YearMonth.from(studio.getBillingInicio()))) return false;
        if (!studio.isBillingAnual()) return true;
        if (periodo.getMonthValue() != mesRenovacao(studio)) return false;
        return todas.stream().noneMatch(f -> f.getStudio().getId().equals(studio.getId()) && f.cobre(periodo));
    }

    /** Envia os avisos das faturas que começam no mês, por pagar e ainda não avisadas. Não cria faturas. */
    public Resultado enviarAvisosPendentes(YearMonth ym) {
        int enviados = 0, falhas = 0;
        for (LinhaEstudioMes l : situacaoMes(ym)) {
            FaturaStudio f = l.fatura();
            if (f == null || !l.faturaDoMes(ym) || f.getEstado() == FaturaStudio.Estado.PAGA
                    || f.getAvisoEnviadoEm() != null) continue;
            try {
                enviarAviso(f);
                enviados++;
            } catch (Exception e) {
                System.err.println("Aviso de pagamento: falha para " + f.getStudio().getNome() + ": " + e.getMessage());
                falhas++;
            }
        }
        return new Resultado(0, enviados, falhas);
    }

    /** Cria as faturas em falta de um mês (as que a vista do mês mostra como "Sem fatura"). */
    public int criarFaturasEmFalta(YearMonth ym) {
        int n = 0;
        for (LinhaEstudioMes l : situacaoMes(ym)) {
            if (!l.emFalta()) continue;
            faturaRepo.save(novaFatura(l.studio(), ym));
            n++;
        }
        return n;
    }

    /**
     * Vencimento: dia 10 do mês; mas uma fatura do mês corrente criada perto ou depois
     * do dia 10 tem 5 dias de prazo, para não nascer já em atraso.
     */
    public static LocalDate vencimento(YearMonth periodo) {
        LocalDate dia10 = periodo.atDay(DIA_VENCIMENTO);
        LocalDate hoje = LocalDate.now(LISBOA);
        if (!periodo.isBefore(YearMonth.from(hoje)) && dia10.isBefore(hoje.plusDays(5))) return hoje.plusDays(5);
        return dia10;
    }

    /** Cria (sem gravar) a fatura do período de um estúdio (mês, ou ano nos anuais), com vencimento a dia 10. */
    public FaturaStudio novaFatura(Studio studio, YearMonth periodo) {
        FaturaStudio f = new FaturaStudio();
        f.setStudio(studio);
        f.setPlano(studio.getPlano());
        f.setAno(periodo.getYear());
        f.setMes(periodo.getMonthValue());
        f.setPeriodicidade(studio.isBillingAnual() ? "ANUAL" : "MENSAL");
        f.setValor(valorPeriodo(studio));
        f.setAlunosAtivos((int) alunoRepo.findAllByStudio(studio).stream()
                .filter(a -> a.getStatus() == Aluno.AlunoStatus.ATIVO).count());
        f.setDataEmissao(LocalDate.now(LISBOA));
        f.setDataVencimento(vencimento(periodo));
        return f;
    }

    /**
     * Envia (ou reenvia) o aviso de uma fatura gravada ao email de contacto do seu
     * estúdio e regista a data de envio. Lança exceção se o estúdio não tiver email
     * ou o envio falhar.
     */
    /** Dia 15 de cada mês, 9h de Lisboa: lembrete às faturas em atraso que ainda não o receberam. */
    @Scheduled(cron = "0 0 9 15 * *", zone = "Europe/Lisbon")
    public void tarefaLembretes() {
        Resultado r = enviarLembretesAtraso();
        System.out.println("Lembretes de pagamento em atraso: " + r.avisosEnviados() + " enviados, "
                + r.falhas() + " falhas.");
    }

    /**
     * Faturas que devem receber o lembrete: por pagar, prazo já passado, aviso enviado,
     * sem comprovativo do estúdio por confirmar e sem lembrete enviado.
     */
    public List<FaturaStudio> faturasParaLembrete(LocalDate hoje) {
        return faturaRepo.findAllByOrderByAnoDescMesDesc().stream()
                .filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA)
                .filter(f -> !f.aguardaConfirmacao())
                .filter(f -> f.getAvisoEnviadoEm() != null && f.getLembreteEnviadoEm() == null)
                .filter(f -> f.getDataVencimento() != null && f.getDataVencimento().isBefore(hoje))
                .toList();
    }

    public Resultado enviarLembretesAtraso() {
        int enviados = 0, falhas = 0;
        for (FaturaStudio f : faturasParaLembrete(LocalDate.now(LISBOA))) {
            try {
                enviarLembrete(f);
                enviados++;
            } catch (Exception e) {
                falhas++;
                System.err.println("Lembrete de pagamento " + f.getStudio().getNome() + ": " + e.getMessage());
            }
        }
        return new Resultado(0, enviados, falhas);
    }

    /** Envia o lembrete de pagamento em atraso de uma fatura e regista a data. */
    public FaturaStudio enviarLembrete(FaturaStudio fatura) throws Exception {
        String email = fatura.getStudio().getEmailContacto();
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("O estúdio " + fatura.getStudio().getNome() + " não tem email de contacto.");
        }
        enviar(fatura, email.trim(), true, null, true);
        fatura.setLembreteEnviadoEm(LocalDateTime.now(LISBOA));
        return faturaRepo.save(fatura);
    }

    public FaturaStudio enviarAviso(FaturaStudio fatura) throws Exception {
        String email = fatura.getStudio().getEmailContacto();
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("O estúdio " + fatura.getStudio().getNome() + " não tem email de contacto.");
        }
        enviar(fatura, email.trim(), true);
        fatura.setAvisoEnviadoEm(LocalDateTime.now(LISBOA));
        return faturaRepo.save(fatura);
    }

    /** Um ficheiro para anexar ao aviso. */
    public record Anexo(String nome, String tipo, byte[] dados) {
    }

    /**
     * Envia o aviso de uma fatura como exemplo: o assunto leva "[EXEMPLO]", não há
     * Bcc e a fatura não é alterada (nem precisa de estar gravada). Leva o recibo
     * carregado da fatura, ou o anexo de teste indicado (que não é gravado).
     */
    public void enviarExemplo(FaturaStudio fatura, String para) throws Exception {
        enviarExemplo(fatura, para, null);
    }

    public void enviarExemplo(FaturaStudio fatura, String para, Anexo anexoTeste) throws Exception {
        enviar(fatura, para, false, anexoTeste);
    }

    private void enviar(FaturaStudio f, String para, boolean real) throws Exception {
        enviar(f, para, real, null);
    }

    private void enviar(FaturaStudio f, String para, boolean real, Anexo anexoTeste) throws Exception {
        enviar(f, para, real, anexoTeste, false);
    }

    private void enviar(FaturaStudio f, String para, boolean real, Anexo anexoTeste, boolean lembrete) throws Exception {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(para);
        if (real && bcc != null && !bcc.isBlank() && !bcc.equalsIgnoreCase(para)) h.setBcc(bcc);
        String comprovativo = emailComprovativo();
        if (!comprovativo.isBlank()) h.setReplyTo(comprovativo);
        h.setSubject((real ? "" : "[EXEMPLO] ") + (lembrete
                ? "CoreoFlow — Lembrete: pagamento " + (f.isAnual() ? "da anuidade " : "de ") + descricaoPeriodo(f) + " em atraso"
                : "CoreoFlow — Aviso de pagamento " + (f.isAnual() ? "da anuidade " : "de ") + descricaoPeriodo(f)));
        Anexo anexo = anexoTeste;
        if (anexo == null) {
            anexo = obterRecibo(f).map(r -> new Anexo(r.getNomeFicheiro(), r.getTipo(), r.getDados())).orElse(null);
        }
        h.setText(textoSimples(f, anexo != null, lembrete), html(f, anexo != null, lembrete));
        if (anexo != null) {
            h.addAttachment(anexo.nome(), new ByteArrayResource(anexo.dados()),
                    anexo.tipo() != null ? anexo.tipo() : "application/octet-stream");
        }
        mailSender.send(msg);
    }

    /** "março de 2027" ou, numa anuidade, "março de 2027 a fevereiro de 2028". */
    public static String descricaoPeriodo(FaturaStudio f) {
        String ini = nomeMes(f.getMes()) + " de " + f.getAno();
        if (!f.isAnual()) return ini;
        YearMonth fim = f.getFim();
        return ini + " a " + nomeMes(fim.getMonthValue()) + " de " + fim.getYear();
    }

    private static String nomeMes(int mes) {
        return Month.of(mes).getDisplayName(TextStyle.FULL, PT).toLowerCase(PT);
    }

    private static String euros(double v) {
        return String.format(PT, "%.2f €", v);
    }

    private String prazo(FaturaStudio f) {
        LocalDate d = f.getDataVencimento() != null ? f.getDataVencimento()
                : LocalDate.of(f.getAno(), f.getMes(), DIA_VENCIMENTO);
        return d.getDayOfMonth() + " de " + nomeMes(d.getMonthValue()) + " de " + d.getYear();
    }

    private String referencia(FaturaStudio f) {
        return "CoreoFlow " + f.getStudio().getNome() + " " + (f.isAnual() ? "anual " : "")
                + String.format("%02d/%d", f.getMes(), f.getAno());
    }

    private String introducao(FaturaStudio f, boolean lembrete, boolean html) {
        String periodo = html ? "<b>" + descricaoPeriodo(f) + "</b>" : descricaoPeriodo(f);
        String oque = f.isAnual() ? "da anuidade" : "da mensalidade";
        if (lembrete) {
            return "Ainda não recebemos o pagamento " + oque + " da subscrição CoreoFlow referente a " + periodo
                    + ", cujo prazo terminou a " + prazo(f) + ". Pedimos que o regularize assim que possível.";
        }
        return (f.isAnual() ? "A anuidade" : "A mensalidade") + " da subscrição CoreoFlow referente a "
                + periodo + " já está disponível para pagamento.";
    }

    private String textoSimples(FaturaStudio f, boolean comRecibo, boolean lembrete) {
        return "Olá " + f.getStudio().getNome() + ",\n\n"
                + introducao(f, lembrete, false) + "\n\n"
                + "Plano: " + (f.getPlano() != null ? f.getPlano().getNome() : "—")
                + (f.isAnual() ? " (anual)" : "") + "\n"
                + "Valor: " + euros(f.getValor()) + "\n"
                + (lembrete ? "Prazo de pagamento: " + prazo(f) + " (ultrapassado)\n\n" : "Prazo de pagamento: até " + prazo(f) + "\n\n")
                + "Pagamento por transferência bancária\n"
                + "IBAN: " + iban + "\n"
                + "Titular: " + titular + "\n"
                + "Descrição: " + referencia(f) + "\n\n"
                + (comRecibo ? "Segue em anexo o recibo.\n\n" : "")
                + (emailComprovativo().isBlank() ? "" : "Depois de efetuar a transferência, envie por favor o comprovativo "
                        + "de pagamento para " + emailComprovativo() + " (basta responder a este email).\n\n")
                + (lembrete ? "Se já efetuou o pagamento, envie-nos por favor o comprovativo e ignore este lembrete.\n\n"
                        : "Se já efetuou o pagamento, por favor ignore este aviso.\n\n")
                + "Obrigado,\nEquipa CoreoFlow\n";
    }

    private String html(FaturaStudio f, boolean comRecibo, boolean lembrete) {
        String plano = (f.getPlano() != null ? esc(capitalizar(f.getPlano().getNome())) : "—")
                + (f.isAnual() ? " (anual)" : "");
        String linha = "padding:8px 0;border-top:1px solid #f0f0f0;";
        return "<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:560px;margin:0 auto;color:#1f2937\">"
                + "<div style=\"background:#2B3A6B;color:#fff;padding:20px 24px;border-radius:12px 12px 0 0\">"
                + "<div style=\"font-size:20px;font-weight:700\">CoreoFlow</div>"
                + "<div style=\"font-size:13px;opacity:.85\">" + (lembrete ? "Lembrete de pagamento" : "Aviso de pagamento") + "</div></div>"
                + "<div style=\"border:1px solid #e5e7eb;border-top:none;padding:24px;border-radius:0 0 12px 12px\">"
                + "<p>Olá <b>" + esc(f.getStudio().getNome()) + "</b>,</p>"
                + "<p>" + introducao(f, lembrete, true) + "</p>"
                + "<table style=\"width:100%;border-collapse:collapse;margin:16px 0;font-size:14px\">"
                + "<tr><td style=\"padding:8px 0;color:#6b7280\">Plano</td>"
                + "<td style=\"padding:8px 0;text-align:right\"><b>" + plano + "</b></td></tr>"
                + "<tr><td style=\"" + linha + "color:#6b7280\">Valor</td>"
                + "<td style=\"" + linha + "text-align:right;font-size:18px;color:#2B3A6B\"><b>"
                + euros(f.getValor()) + "</b></td></tr>"
                + "<tr><td style=\"" + linha + "color:#6b7280\">Prazo de pagamento</td>"
                + "<td style=\"" + linha + "text-align:right;color:#C62828\"><b>" + (lembrete ? prazo(f) + " (ultrapassado)" : "até " + prazo(f)) + "</b></td></tr>"
                + "</table>"
                + "<div style=\"background:#f5f7fb;border-radius:8px;padding:14px 16px;font-size:14px\">"
                + "<div style=\"font-weight:700;margin-bottom:6px\">Pagamento por transferência bancária</div>"
                + "<div>IBAN: <b>" + esc(iban) + "</b></div>"
                + "<div>Titular: " + esc(titular) + "</div>"
                + "<div style=\"margin-top:6px;color:#6b7280\">Na descrição da transferência indique: <b>"
                + esc(referencia(f)) + "</b></div></div>"
                + (comRecibo ? "<p style=\"margin-top:20px\">Segue em anexo o recibo.</p>" : "")
                + (emailComprovativo().isBlank() ? "" : "<p style=\"margin-top:20px\">Depois de efetuar a transferência, "
                        + "envie por favor o <b>comprovativo de pagamento</b> para <a href=\"mailto:" + esc(emailComprovativo())
                        + "\">" + esc(emailComprovativo()) + "</a> (basta responder a este email).</p>")
                + "<p style=\"margin-top:20px\">" + (lembrete
                        ? "Se já efetuou o pagamento, envie-nos por favor o comprovativo e ignore este lembrete."
                        : "Se já efetuou o pagamento, por favor ignore este aviso.") + "</p>"
                + "<p>Obrigado,<br>Equipa CoreoFlow</p></div></div>";
    }

    /** Faturas de estúdios que pedem recibo e cujo recibo ainda não foi emitido, mais antigas primeiro. */
    public List<FaturaStudio> recibosPorEmitir() {
        return faturaRepo.findAllByOrderByAnoDescMesDesc().stream()
                .filter(f -> f.getStudio().isBillingNecessitaRecibo() && f.getReciboEmitidoEm() == null)
                .sorted(Comparator.comparing(FaturaStudio::getInicio)
                        .thenComparing(f -> f.getStudio().getNome(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Envia ao superadmin a lista dos recibos de subscrição por emitir (estúdios com
     * "Necessita recibo"). Corre no dia 3, para os recibos serem carregados e seguirem
     * em anexo com os avisos do dia 5. Não envia nada se a lista
     * estiver vazia. Devolve o número de faturas listadas.
     */
    public int enviarLembreteRecibos() throws Exception {
        List<FaturaStudio> lista = recibosPorEmitir();
        if (lista.isEmpty() || adminEmail == null || adminEmail.isBlank()) return 0;
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(adminEmail.trim());
        YearMonth atual = YearMonth.now(LISBOA);
        h.setSubject("CoreoFlow — " + lista.size() + (lista.size() == 1 ? " recibo" : " recibos")
                + " de subscrição por emitir (" + nomeMes(atual.getMonthValue()) + " de " + atual.getYear() + ")");
        StringBuilder txt = new StringBuilder("Recibos de subscrição por emitir aos estúdios:\n\n");
        StringBuilder rows = new StringBuilder();
        String td = "padding:6px 8px;border-top:1px solid #eee;";
        double total = 0;
        for (FaturaStudio f : lista) {
            Studio st = f.getStudio();
            String estado = switch (f.getEstado()) { case PAGA -> "Paga"; case VENCIDA -> "Vencida"; default -> "Pendente"; };
            String nif = st.getBillingNif() != null && !st.getBillingNif().isBlank() ? st.getBillingNif() : "—";
            total += f.getValor();
            txt.append("- ").append(st.getNome()).append(" | NIF ").append(nif).append(" | ")
               .append(descricaoPeriodo(f)).append(" | ").append(euros(f.getValor())).append(" | ").append(estado).append("\n");
            rows.append("<tr><td style=\"").append(td).append("\"><b>").append(esc(st.getNome())).append("</b>")
                .append(st.getEmailContacto() != null ? "<br><span style=\"color:#6b7280;font-size:12px\">"
                        + esc(st.getEmailContacto()) + "</span>" : "").append("</td>")
                .append("<td style=\"").append(td).append("\">").append(esc(nif)).append("</td>")
                .append("<td style=\"").append(td).append("\">").append(esc(descricaoPeriodo(f))).append("</td>")
                .append("<td style=\"").append(td).append("text-align:right\">").append(euros(f.getValor())).append("</td>")
                .append("<td style=\"").append(td).append("\">").append(estado).append("</td></tr>");
        }
        txt.append("\nTotal: ").append(euros(total))
           .append("\n\nCarregue os recibos em Billing até dia 5: seguem em anexo com o aviso de pagamento.\n");
        String th = "padding:6px 8px;text-align:left;color:#6b7280;font-weight:600;";
        String html = "<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:680px;color:#1f2937\">"
                + "<h2 style=\"color:#2B3A6B;margin:0 0 8px\">Recibos de subscrição por emitir</h2>"
                + "<p>Estes estúdios pedem recibo e ainda não o receberam:</p>"
                + "<table style=\"width:100%;border-collapse:collapse;font-size:14px\"><tr>"
                + "<th style=\"" + th + "\">Estúdio</th><th style=\"" + th + "\">NIF</th>"
                + "<th style=\"" + th + "\">Período</th><th style=\"" + th + "text-align:right\">Valor</th>"
                + "<th style=\"" + th + "\">Estado</th></tr>" + rows
                + "<tr><td colspan=\"3\" style=\"" + td + "font-weight:700\">Total</td><td style=\"" + td
                + "text-align:right;font-weight:700\">" + euros(total) + "</td><td style=\"" + td + "\"></td></tr>"
                + "</table><p style=\"margin-top:16px\">Carregue os recibos em <b>Billing</b> até dia 5: "
                + "seguem em anexo com o aviso de pagamento aos estúdios.</p></div>";
        h.setText(txt.toString(), html);
        mailSender.send(msg);
        return lista.size();
    }

    private static String capitalizar(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
