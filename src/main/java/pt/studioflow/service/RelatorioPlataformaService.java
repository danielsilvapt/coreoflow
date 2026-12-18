package pt.studioflow.service;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.mail.internet.MimeMessage;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import pt.studioflow.model.EstadoMensalidade;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Lead;
import pt.studioflow.model.RegistoAuditoria.Tipo;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.ConfiguracaoPlataformaRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.LeadRepository;
import pt.studioflow.repository.PedidoSuporteRepository;
import pt.studioflow.repository.StudioRepository;

/**
 * Relatório da plataforma para o superadmin: acessos e alterações por estúdio, erros (sem o
 * ruído conhecido), segurança, faturação, clientes, comercial e sistema. Enviado todos os dias
 * às 8h30 (dia anterior) e gerado a pedido para qualquer período em admin/relatorios.
 */
@Service
public class RelatorioPlataformaService {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = Locale.forLanguageTag("pt-PT");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    /** Avisos/erros normais (arranque, ecrã de login, modo de desenvolvimento): não contam. */
    static final List<String> RUIDO = List.of(
            "com.vaadin.flow.component.login.LoginForm",
            "Using the action attribute together with login listeners",
            "spring.jpa.open-in-view",
            "Global AuthenticationManager configured",
            "SessionIdGeneratorBase",
            "Creation of SecureRandom instance",
            "ThemeLiveUpdater",
            "Unable to perform hot update",
            "com.vaadin.base.devserver");

    // ---- Modelo do relatório ----

    public record Pessoa(String nome, long acoes) {}

    public record LinhaEstudio(Long id, String nome, String plano, long logins, List<Pessoa> pessoas, long paginas,
                               long criados, long alterados, long apagados, Map<String, long[]> porEntidade,
                               long alunosNovos, long presencas, double recebido, long pagamentos,
                               long emails, long emailsFalhados) {
        public long alteracoes() { return criados + alterados + apagados; }
        public boolean semAtividade() { return pessoas.isEmpty(); }
    }

    public record GrupoErro(String nivel, String origem, String mensagem, long vezes, LocalDateTime ultima, String estudio) {}

    public record LoginFalhado(String utilizador, String ip, long vezes, LocalDateTime ultima) {}

    public record Relatorio(LocalDateTime de, LocalDateTime ate, List<LinhaEstudio> estudios,
                            List<GrupoErro> erros, List<GrupoErro> avisos, long ruidoIgnorado,
                            List<LoginFalhado> loginsFalhados, List<String> passwordMestra, List<String> verComo,
                            List<String> superadminAlteracoes, List<String> alertas,
                            Map<String, String> faturacao, Map<String, String> clientes,
                            Map<String, String> comercial, Map<String, String> sistema) {
        public long totalLogins() { return estudios.stream().mapToLong(LinhaEstudio::logins).sum(); }
        public long totalPessoas() { return estudios.stream().mapToLong(e -> e.pessoas().size()).sum(); }
        public long totalAlteracoes() { return estudios.stream().mapToLong(LinhaEstudio::alteracoes).sum(); }
        public long totalErros() { return erros.stream().mapToLong(GrupoErro::vezes).sum(); }
        public double totalRecebidoEstudios() { return estudios.stream().mapToDouble(LinhaEstudio::recebido).sum(); }
        public long totalAlunosNovos() { return estudios.stream().mapToLong(LinhaEstudio::alunosNovos).sum(); }
    }

    @PersistenceContext
    private EntityManager em;

    private final StudioRepository studioRepo;
    private final FaturaStudioRepository faturaRepo;
    private final ClientesService clientesService;
    private final PedidoSuporteRepository suporteRepo;
    private final LeadRepository leadRepo;
    private final ConfiguracaoPlataformaRepository configRepo;
    private final JdbcTemplate jdbc;
    private final JavaMailSender mailSender;

    @Value("${app.mail.from:${spring.mail.username:noreply@coreoflow.me}}")
    private String mailFrom;

    @Value("${app.billing.admin-email:dfc.daniel@gmail.com}")
    private String adminEmail;

    @Value("${app.base-url:https://app.coreoflow.me}")
    private String baseUrl;

    @Value("${app.relatorio.exemplo-no-arranque:true}")
    private boolean exemploNoArranque;

    public RelatorioPlataformaService(StudioRepository studioRepo, FaturaStudioRepository faturaRepo,
                                      ClientesService clientesService, PedidoSuporteRepository suporteRepo,
                                      LeadRepository leadRepo, ConfiguracaoPlataformaRepository configRepo,
                                      JdbcTemplate jdbc, JavaMailSender mailSender) {
        this.studioRepo = studioRepo;
        this.faturaRepo = faturaRepo;
        this.clientesService = clientesService;
        this.suporteRepo = suporteRepo;
        this.leadRepo = leadRepo;
        this.configRepo = configRepo;
        this.jdbc = jdbc;
        this.mailSender = mailSender;
    }

    public String getAdminEmail() { return adminEmail; }

    // ---- Envio automático ----

    /** Todos os dias às 8h30: o dia de ontem. */
    @Scheduled(cron = "0 30 8 * * *", zone = "Europe/Lisbon")
    public void tarefaDiaria() {
        LocalDate hoje = LocalDate.now(LISBOA);
        try {
            enviar(adminEmail, hoje.minusDays(1).atStartOfDay(), hoje.atStartOfDay(), null);
            System.out.println("Relatório diário do superadmin enviado.");
        } catch (Exception e) {
            System.err.println("Relatório diário do superadmin: falha ao enviar: " + e.getMessage());
        }
    }

    /** Uma única vez (a primeira vez que arranca com esta versão): envia um exemplo das últimas 24 h. */
    @EventListener(ApplicationReadyEvent.class)
    public void exemploAoArrancar() {
        if (!exemploNoArranque) return;
        try {
            var cfg = configRepo.findById(1L).orElse(null);
            if (cfg == null || Boolean.TRUE.equals(cfg.getRelatorioExemploEnviado())) return;
            LocalDateTime agora = LocalDateTime.now(LISBOA);
            enviar(adminEmail, agora.minusHours(24), agora, "Exemplo");
            cfg.setRelatorioExemploEnviado(true);
            configRepo.save(cfg);
            System.out.println("Relatório de exemplo enviado para " + adminEmail);
        } catch (Exception e) {
            System.err.println("Relatório de exemplo: falha ao enviar: " + e.getMessage());
        }
    }

    public void enviar(String para, LocalDateTime de, LocalDateTime ate, String etiqueta) throws Exception {
        Relatorio r = gerar(de, ate);
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(para);
        h.setSubject((etiqueta != null ? "[" + etiqueta + "] " : "") + "CoreoFlow — " + assunto(r));
        h.setText(html(r), true);
        mailSender.send(msg);
    }

    static String assunto(Relatorio r) {
        String resumo = r.totalLogins() + " acessos · " + r.totalAlteracoes() + " alterações · "
                + (r.totalErros() == 0 ? "sem erros" : r.totalErros() + (r.totalErros() == 1 ? " erro" : " erros"));
        return "Relatório " + periodo(r.de(), r.ate()) + " (" + resumo + ")";
    }

    // ---- Recolha ----

    @Transactional(readOnly = true)
    public Relatorio gerar(LocalDateTime de, LocalDateTime ate) {
        LocalDate d1 = de.toLocalDate();
        LocalDate d2 = ate.minusNanos(1).toLocalDate();
        List<Studio> studios = studioRepo.findAll().stream().filter(Studio::isAtivo)
                .sorted(Comparator.comparing(s -> s.getNome().toLowerCase(PT))).toList();

        String filtroEquipa = " AND r.studioId IS NOT NULL AND (r.papel IS NULL OR r.papel <> 'SUPERADMIN')"
                + " AND (r.utilizador IS NULL OR (r.utilizador <> 'sistema' AND r.utilizador <> 'público'"
                + " AND r.utilizador NOT LIKE '%(por %'))";

        // Acessos por estúdio e tipo
        Map<Long, Map<Tipo, Long>> porTipo = new HashMap<>();
        for (Object[] o : lista("SELECT r.studioId, r.tipo, COUNT(r) FROM RegistoAuditoria r WHERE r.data >= :de AND r.data < :ate"
                + filtroEquipa + " GROUP BY r.studioId, r.tipo", de, ate)) {
            porTipo.computeIfAbsent((Long) o[0], k -> new HashMap<>()).put((Tipo) o[1], (Long) o[2]);
        }
        // Pessoas (quem fez alguma coisa) por estúdio
        Map<Long, List<Pessoa>> pessoas = new HashMap<>();
        for (Object[] o : lista("SELECT r.studioId, r.utilizador, COUNT(r) FROM RegistoAuditoria r WHERE r.data >= :de AND r.data < :ate"
                + " AND r.tipo <> pt.studioflow.model.RegistoAuditoria.Tipo.LOGIN_FALHADO" + filtroEquipa
                + " GROUP BY r.studioId, r.utilizador", de, ate)) {
            pessoas.computeIfAbsent((Long) o[0], k -> new ArrayList<>()).add(new Pessoa(semEstudio((String) o[1]), (Long) o[2]));
        }
        pessoas.values().forEach(l -> l.sort(Comparator.comparingLong(Pessoa::acoes).reversed()));
        // Alterações por entidade (criados / alterados / apagados)
        Map<Long, Map<String, long[]>> entidades = new HashMap<>();
        for (Object[] o : lista("SELECT r.studioId, r.entidade, r.tipo, COUNT(r) FROM RegistoAuditoria r WHERE r.data >= :de AND r.data < :ate"
                + " AND r.tipo IN (pt.studioflow.model.RegistoAuditoria.Tipo.CRIACAO, pt.studioflow.model.RegistoAuditoria.Tipo.ALTERACAO,"
                + " pt.studioflow.model.RegistoAuditoria.Tipo.REMOCAO)" + filtroEquipa
                + " GROUP BY r.studioId, r.entidade, r.tipo", de, ate)) {
            String entidade = Objects.toString(o[1], "?");
            Tipo t = (Tipo) o[2];
            // "User" alterado = último acesso gravado em cada login: não é uma alteração de dados.
            if ("User".equals(entidade) && t == Tipo.ALTERACAO) continue;
            long[] c = entidades.computeIfAbsent((Long) o[0], k -> new LinkedHashMap<>())
                    .computeIfAbsent(nomeEntidade(entidade), k -> new long[3]);
            c[t == Tipo.CRIACAO ? 0 : t == Tipo.ALTERACAO ? 1 : 2] += (Long) o[3];
        }

        Map<Long, Long> alunosNovos = contagem("SELECT a.studio.id, COUNT(a) FROM Aluno a WHERE a.dataInscricao >= :d1"
                + " AND a.dataInscricao <= :d2 GROUP BY a.studio.id", d1, d2);
        Map<Long, Long> presencas = contagem("SELECT p.turma.studio.id, COUNT(p) FROM Presenca p WHERE p.horaRegisto >= :de"
                + " AND p.horaRegisto < :ate AND p.presente = true GROUP BY p.turma.studio.id", de, ate);
        Map<Long, double[]> recebido = new HashMap<>();
        for (Object[] o : em.createQuery("SELECT m.studio.id, SUM(m.valor), COUNT(m) FROM Mensalidade m WHERE m.estado = :pago"
                        + " AND m.diaPagamento >= :d1 AND m.diaPagamento <= :d2 GROUP BY m.studio.id", Object[].class)
                .setParameter("pago", EstadoMensalidade.PAGO).setParameter("d1", d1).setParameter("d2", d2).getResultList()) {
            recebido.put((Long) o[0], new double[] { ((Number) o[1]).doubleValue(), ((Number) o[2]).doubleValue() });
        }
        Map<Long, long[]> emails = new HashMap<>();
        for (Object[] o : lista("SELECT e.studioId, SUM(e.numDestinatarios), SUM(e.numFalhados) FROM RegistoEmail e"
                + " WHERE e.data >= :de AND e.data < :ate AND e.studioId IS NOT NULL GROUP BY e.studioId", de, ate)) {
            emails.put((Long) o[0], new long[] { num(o[1]), num(o[2]) });
        }

        List<LinhaEstudio> linhas = new ArrayList<>();
        for (Studio s : studios) {
            Map<Tipo, Long> t = porTipo.getOrDefault(s.getId(), Map.of());
            Map<String, long[]> ent = entidades.getOrDefault(s.getId(), Map.of());
            long criados = ent.values().stream().mapToLong(c -> c[0]).sum();
            long alterados = ent.values().stream().mapToLong(c -> c[1]).sum();
            long apagados = ent.values().stream().mapToLong(c -> c[2]).sum();
            double[] rec = recebido.getOrDefault(s.getId(), new double[2]);
            long[] em2 = emails.getOrDefault(s.getId(), new long[2]);
            linhas.add(new LinhaEstudio(s.getId(), s.getNome(), s.getPlano() == null ? null : s.getPlano().getNome(),
                    t.getOrDefault(Tipo.LOGIN, 0L), pessoas.getOrDefault(s.getId(), List.of()),
                    t.getOrDefault(Tipo.NAVEGACAO, 0L), criados, alterados, apagados, ent,
                    alunosNovos.getOrDefault(s.getId(), 0L), presencas.getOrDefault(s.getId(), 0L),
                    rec[0], (long) rec[1], em2[0], em2[1]));
        }
        linhas.sort(Comparator.comparing(LinhaEstudio::semAtividade)
                .thenComparing(Comparator.comparingLong(LinhaEstudio::alteracoes).reversed())
                .thenComparing(Comparator.comparingLong(LinhaEstudio::logins).reversed()));

        // Erros e avisos (sem ruído), agrupados por origem + mensagem normalizada
        long[] ruido = new long[1];
        Map<String, GrupoErro> grupos = new LinkedHashMap<>();
        for (Object[] o : lista("SELECT l.nivel, l.logger, l.mensagem, COUNT(l), MAX(l.data), MAX(l.studioSlug) FROM LogEntry l"
                + " WHERE l.data >= :de AND l.data < :ate AND l.nivel IN ('ERROR', 'WARN')"
                + " GROUP BY l.nivel, l.logger, l.mensagem", de, ate)) {
            String nivel = (String) o[0], logger = Objects.toString(o[1], ""), mensagem = Objects.toString(o[2], "");
            long vezes = (Long) o[3];
            if (eRuido(logger, mensagem)) { ruido[0] += vezes; continue; }
            if (mensagem.isBlank()) mensagem = "(erro sem mensagem — ver detalhes em Logs & Erros)";
            String msgCurta = mensagem.length() > 220 ? mensagem.substring(0, 220) + "…" : mensagem;
            String chave = nivel + "|" + logger + "|" + msgCurta.replaceAll("\\d+", "#");
            GrupoErro g = grupos.get(chave);
            LocalDateTime ultima = (LocalDateTime) o[4];
            if (g == null) {
                grupos.put(chave, new GrupoErro(nivel, curto(logger), msgCurta, vezes, ultima, (String) o[5]));
            } else {
                grupos.put(chave, new GrupoErro(nivel, g.origem(), g.mensagem(), g.vezes() + vezes,
                        ultima != null && (g.ultima() == null || ultima.isAfter(g.ultima())) ? ultima : g.ultima(),
                        g.estudio() != null ? g.estudio() : (String) o[5]));
            }
        }
        Comparator<GrupoErro> porVezes = Comparator.comparingLong(GrupoErro::vezes).reversed();
        List<GrupoErro> erros = grupos.values().stream().filter(g -> "ERROR".equals(g.nivel())).sorted(porVezes).toList();
        List<GrupoErro> avisos = grupos.values().stream().filter(g -> "WARN".equals(g.nivel())).sorted(porVezes).toList();

        // Segurança
        List<LoginFalhado> falhados = em.createQuery("SELECT r.utilizador, r.ip, COUNT(r), MAX(r.data) FROM RegistoAuditoria r"
                        + " WHERE r.tipo = pt.studioflow.model.RegistoAuditoria.Tipo.LOGIN_FALHADO AND r.data >= :de AND r.data < :ate"
                        + " GROUP BY r.utilizador, r.ip ORDER BY COUNT(r) DESC", Object[].class)
                .setParameter("de", de).setParameter("ate", ate).setMaxResults(10).getResultList().stream()
                .map(o -> new LoginFalhado((String) o[0], (String) o[1], (Long) o[2], (LocalDateTime) o[3])).toList();
        List<String> mestra = em.createQuery("SELECT r.utilizador, r.studioNome, r.data, r.ip FROM RegistoAuditoria r"
                        + " WHERE r.passwordMestra = true AND r.tipo = pt.studioflow.model.RegistoAuditoria.Tipo.LOGIN"
                        + " AND r.data >= :de AND r.data < :ate ORDER BY r.data DESC", Object[].class)
                .setParameter("de", de).setParameter("ate", ate).setMaxResults(20).getResultList().stream()
                .map(o -> o[0] + (o[1] != null ? " · " + o[1] : "") + " · " + ((LocalDateTime) o[2]).format(HORA)
                        + (o[3] != null ? " · IP " + o[3] : "")).toList();
        List<String> verComo = em.createQuery("SELECT r.descricao, r.data FROM RegistoAuditoria r WHERE r.entidade = 'VerComo'"
                        + " AND r.descricao LIKE '%entrou%' AND r.data >= :de AND r.data < :ate ORDER BY r.data DESC", Object[].class)
                .setParameter("de", de).setParameter("ate", ate).setMaxResults(20).getResultList().stream()
                .map(o -> ((LocalDateTime) o[1]).format(HORA) + " · " + o[0]).toList();
        List<String> superAlt = em.createQuery("SELECT r.entidade, COUNT(r) FROM RegistoAuditoria r WHERE r.papel = 'SUPERADMIN'"
                        + " AND r.tipo IN (pt.studioflow.model.RegistoAuditoria.Tipo.CRIACAO, pt.studioflow.model.RegistoAuditoria.Tipo.ALTERACAO,"
                        + " pt.studioflow.model.RegistoAuditoria.Tipo.REMOCAO) AND (r.entidade IS NULL OR r.entidade <> 'VerComo')"
                        + " AND r.data >= :de AND r.data < :ate GROUP BY r.entidade ORDER BY COUNT(r) DESC", Object[].class)
                .setParameter("de", de).setParameter("ate", ate).getResultList().stream()
                .map(o -> nomeEntidade(Objects.toString(o[0], "?")) + " (" + o[1] + ")").toList();

        // Faturação, clientes, comercial
        LocalDate hoje = LocalDate.now(LISBOA);
        List<FaturaStudio> faturas = faturaRepo.findAllByOrderByAnoDescMesDesc();
        double recebidoPeriodo = faturas.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA && f.getDataPagamento() != null
                && !f.getDataPagamento().isBefore(d1) && !f.getDataPagamento().isAfter(d2)).mapToDouble(FaturaStudio::getValor).sum();
        double recebidoMes = faturas.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA && f.getDataPagamento() != null
                && f.getDataPagamento().getYear() == hoje.getYear() && f.getDataPagamento().getMonthValue() == hoje.getMonthValue())
                .mapToDouble(FaturaStudio::getValor).sum();
        List<FaturaStudio> porPagar = faturas.stream().filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA).toList();
        List<FaturaStudio> atrasadas = porPagar.stream().filter(f -> !f.aguardaConfirmacao() && f.getDataVencimento() != null
                && f.getDataVencimento().isBefore(hoje)).toList();
        long comprovativos = porPagar.stream().filter(FaturaStudio::aguardaConfirmacao).count();
        double mrr = studios.stream().filter(s -> s.getPlano() != null).mapToDouble(s -> s.getPlano().getPrecoMensal()).sum();

        Map<String, String> fat = new LinkedHashMap<>();
        fat.put("Recebido no período", euros(recebidoPeriodo));
        fat.put("Recebido este mês", euros(recebidoMes));
        fat.put("Receita mensal (MRR)", euros(mrr));
        fat.put("Por receber", euros(porPagar.stream().mapToDouble(FaturaStudio::getValor).sum()) + " (" + porPagar.size() + " faturas)");
        fat.put("Em atraso", atrasadas.isEmpty() ? "nada ✓" : euros(atrasadas.stream().mapToDouble(FaturaStudio::getValor).sum())
                + " — " + String.join(", ", atrasadas.stream().map(f -> f.getStudio().getNome()).distinct().toList()));
        if (comprovativos > 0) fat.put("Comprovativos por confirmar", String.valueOf(comprovativos));

        Map<String, String> cli = new LinkedHashMap<>();
        List<ClientesService.Cliente> clientes = clientesService.clientes();
        List<String> risco = clientes.stream().filter(c -> c.nivel() == ClientesService.Nivel.RISCO)
                .map(c -> c.studio().getNome() + " (" + c.score() + ")").toList();
        List<String> parados = clientes.stream().filter(c -> c.diasSemAtividade() == null || c.diasSemAtividade() >= 7)
                .map(c -> c.studio().getNome() + (c.diasSemAtividade() == null ? " (nunca entrou)" : " (há " + c.diasSemAtividade() + " dias)")).toList();
        List<String> arranque = clientes.stream().filter(c -> !c.onboardingCompleto())
                .map(c -> c.studio().getNome() + " (" + c.passosFeitos() + "/" + c.onboarding().size() + ")").toList();
        cli.put("Estúdios ativos", String.valueOf(studios.size()));
        cli.put("Alunos ativos (total)", String.valueOf(num(em.createQuery("SELECT COUNT(a) FROM Aluno a WHERE a.ativo = 1").getSingleResult())));
        cli.put("Em risco", risco.isEmpty() ? "nenhum ✓" : String.join(", ", risco));
        cli.put("Sem entrar há 7+ dias", parados.isEmpty() ? "nenhum ✓" : String.join(", ", parados));
        cli.put("Arranque por concluir", arranque.isEmpty() ? "nenhum ✓" : String.join(", ", arranque));

        Map<String, String> com = new LinkedHashMap<>();
        List<Lead> leads = leadRepo.findAllByOrderByCreatedAtDesc();
        com.put("Leads novas no período", String.valueOf(leads.stream().filter(l -> l.getCreatedAt() != null
                && !l.getCreatedAt().isBefore(de) && l.getCreatedAt().isBefore(ate)).count()));
        com.put("Leads em aberto", String.valueOf(leads.stream().filter(l -> l.getEstado() != Lead.EstadoLead.GANHO
                && l.getEstado() != Lead.EstadoLead.PERDIDO).count()));
        long pedidosNovos = num(em.createQuery("SELECT COUNT(p) FROM PedidoSuporte p WHERE p.dataCriacao >= :de AND p.dataCriacao < :ate")
                .setParameter("de", de).setParameter("ate", ate).getSingleResult());
        long suporteAberto = suporteRepo.countByResolvidoFalse();
        long suporteSemResposta = suporteRepo.countByResolvidoFalseAndRespostaIsNull();
        com.put("Pedidos de suporte novos", String.valueOf(pedidosNovos));
        com.put("Suporte por resolver", suporteAberto + (suporteSemResposta > 0 ? " (" + suporteSemResposta + " sem resposta)" : ""));

        Map<String, String> sis = sistema();

        // O que precisa de atenção
        List<String> alertas = new ArrayList<>();
        long totalErros = erros.stream().mapToLong(GrupoErro::vezes).sum();
        if (totalErros > 0) alertas.add("🐞 " + totalErros + (totalErros == 1 ? " erro" : " erros") + " na app ("
                + erros.size() + (erros.size() == 1 ? " tipo" : " tipos") + ") — ver abaixo");
        long totalFalhados = falhados.stream().mapToLong(LoginFalhado::vezes).sum();
        if (totalFalhados >= 10 || falhados.stream().anyMatch(f -> f.vezes() >= 5))
            alertas.add("🔐 " + totalFalhados + " tentativas de login falhadas — confirma se é alguém a tentar entrar");
        if (!mestra.isEmpty()) alertas.add("🗝️ Password mestra usada " + mestra.size() + (mestra.size() == 1 ? " vez" : " vezes"));
        if (!atrasadas.isEmpty()) alertas.add("💶 " + atrasadas.size() + (atrasadas.size() == 1 ? " fatura em atraso" : " faturas em atraso")
                + " (" + euros(atrasadas.stream().mapToDouble(FaturaStudio::getValor).sum()) + ")");
        if (comprovativos > 0) alertas.add("📎 " + comprovativos + " comprovativo(s) de pagamento por confirmar");
        long falhasEmail = linhas.stream().mapToLong(LinhaEstudio::emailsFalhados).sum();
        if (falhasEmail > 0) alertas.add("✉️ " + falhasEmail + " email(s) dos estúdios não chegaram ao destino");
        if (suporteSemResposta > 0) alertas.add("🎧 " + suporteSemResposta + " pedido(s) de suporte sem resposta");
        List<String> semNinguem = linhas.stream().filter(l -> l.semAtividade() && l.plano() != null).map(LinhaEstudio::nome).toList();
        if (!semNinguem.isEmpty()) alertas.add("💤 Ninguém entrou em: " + String.join(", ", semNinguem));
        if (!risco.isEmpty()) alertas.add("❤️‍🩹 Clientes em risco: " + String.join(", ", risco));
        String disco = sis.get("_discoPct");
        if (disco != null && Integer.parseInt(disco) >= 85) alertas.add("💾 Disco do servidor a " + disco + "% — libertar espaço");
        sis.remove("_discoPct");

        return new Relatorio(de, ate, linhas, erros, avisos, ruido[0], falhados, mestra, verComo, superAlt, alertas,
                fat, cli, com, sis);
    }

    private Map<String, String> sistema() {
        Map<String, String> s = new LinkedHashMap<>();
        Duration up = Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime());
        s.put("Servidor ligado há", up.toDays() > 0 ? up.toDays() + " dias e " + up.toHoursPart() + " h" : up.toHours() + " h " + up.toMinutesPart() + " min");
        Runtime rt = Runtime.getRuntime();
        long usada = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        s.put("Memória da app", usada + " MB de " + rt.maxMemory() / (1024 * 1024) + " MB");
        File raiz = new File("/");
        if (raiz.getTotalSpace() > 0) {
            long total = raiz.getTotalSpace(), livre = raiz.getUsableSpace();
            int pct = (int) Math.round(100.0 * (total - livre) / total);
            s.put("Disco", pct + "% ocupado (" + gb(livre) + " livres de " + gb(total) + ")");
            s.put("_discoPct", String.valueOf(pct));
        }
        try {
            Long bytes = jdbc.queryForObject("SELECT COALESCE(SUM(data_length + index_length), 0) FROM information_schema.tables"
                    + " WHERE table_schema = DATABASE()", Long.class);
            if (bytes != null) s.put("Base de dados", String.format(PT, "%.1f MB", bytes / 1024.0 / 1024.0));
        } catch (Exception ignored) {
            // sem acesso ao information_schema: omite
        }
        return s;
    }

    private List<Object[]> lista(String jpql, LocalDateTime de, LocalDateTime ate) {
        return em.createQuery(jpql, Object[].class).setParameter("de", de).setParameter("ate", ate).getResultList();
    }

    private Map<Long, Long> contagem(String jpql, Object a, Object b) {
        boolean datas = a instanceof LocalDate;
        Map<Long, Long> m = new HashMap<>();
        for (Object[] o : em.createQuery(jpql, Object[].class).setParameter(datas ? "d1" : "de", a)
                .setParameter(datas ? "d2" : "ate", b).getResultList()) {
            if (o[0] != null) m.put((Long) o[0], num(o[1]));
        }
        return m;
    }

    static boolean eRuido(String logger, String mensagem) {
        for (String r : RUIDO) {
            if ((logger != null && logger.contains(r)) || (mensagem != null && mensagem.contains(r))) return true;
        }
        return false;
    }

    private static long num(Object o) { return o == null ? 0 : ((Number) o).longValue(); }

    private static String semEstudio(String u) {
        if (u == null) return "?";
        int i = u.indexOf(':');
        return i >= 0 ? u.substring(i + 1) : u;
    }

    private static String curto(String logger) {
        int i = logger.lastIndexOf('.');
        return i >= 0 ? logger.substring(i + 1) : logger;
    }

    private static final Map<String, String> NOMES = Map.ofEntries(
            Map.entry("Aluno", "Alunos"), Map.entry("Mensalidade", "Mensalidades"), Map.entry("Presenca", "Presenças"),
            Map.entry("Turma", "Turmas"), Map.entry("Professor", "Professores"), Map.entry("Modalidade", "Modalidades"),
            Map.entry("RegistoHoras", "Registo de horas"), Map.entry("Evento", "Eventos"), Map.entry("User", "Utilizadores"),
            Map.entry("Studio", "Estúdio"), Map.entry("PedidoSuporte", "Pedidos de suporte"), Map.entry("AulaExperimental", "Aulas experimentais"),
            Map.entry("Socio", "Sócios"), Map.entry("Despesa", "Despesas"), Map.entry("Receita", "Receitas"),
            Map.entry("FaturaStudio", "Faturas CoreoFlow"), Map.entry("Novidade", "Novidades"), Map.entry("PlanoSubscricao", "Planos"));

    static String nomeEntidade(String e) {
        return NOMES.getOrDefault(e, e);
    }

    // ---- HTML (email e pré-visualização) ----

    static String periodo(LocalDateTime de, LocalDateTime ate) {
        boolean diasInteiros = de.toLocalTime().equals(java.time.LocalTime.MIDNIGHT) && ate.toLocalTime().equals(java.time.LocalTime.MIDNIGHT);
        if (diasInteiros && Duration.between(de, ate).toDays() == 1) {
            String dia = de.toLocalDate().getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, PT);
            return "de " + dia + ", " + de.format(DIA);
        }
        if (diasInteiros) return "de " + de.format(DIA) + " a " + ate.minusDays(1).format(DIA);
        return "de " + de.format(HORA) + " a " + ate.format(HORA);
    }

    public String html(Relatorio r) {
        StringBuilder b = new StringBuilder(16_000);
        String azul = "#2B3A6B";
        b.append("<div style=\"background:#f3f4f8;padding:16px 0\">")
                .append("<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:720px;margin:0 auto;color:#1f2937;background:#fff;border-radius:14px;overflow:hidden;border:1px solid #e5e7eb\">")
                .append("<div style=\"background:linear-gradient(135deg,#2B3A6B,#1aa9b8);background-color:#2B3A6B;color:#fff;padding:22px 26px\">")
                .append("<div style=\"font-size:12px;letter-spacing:.08em;text-transform:uppercase;opacity:.85\">CoreoFlow · Relatório da plataforma</div>")
                .append("<div style=\"font-size:22px;font-weight:700;margin-top:6px\">").append(esc(cap(periodo(r.de(), r.ate()).replaceFirst("^de ", ""))))
                .append("</div><div style=\"font-size:13px;opacity:.85;margin-top:4px\">Gerado a ")
                .append(LocalDateTime.now(LISBOA).format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm"))).append("</div></div>")
                .append("<div style=\"padding:20px 26px;font-size:14px\">");

        // KPIs
        b.append("<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"border-collapse:separate;border-spacing:6px\"><tr>");
        kpi(b, "Acessos", String.valueOf(r.totalLogins()), r.totalPessoas() + (r.totalPessoas() == 1 ? " pessoa" : " pessoas"));
        kpi(b, "Alterações", String.valueOf(r.totalAlteracoes()), "registos de dados");
        kpi(b, "Erros", String.valueOf(r.totalErros()), r.totalErros() == 0 ? "tudo limpo ✓" : r.erros().size() + " tipos");
        kpi(b, "Alunos novos", String.valueOf(r.totalAlunosNovos()), "inscritos");
        kpi(b, "Pago aos estúdios", euros(r.totalRecebidoEstudios()), "mensalidades");
        b.append("</tr></table>");

        // Atenção
        secao(b, "🚦 Precisa da tua atenção");
        if (r.alertas().isEmpty()) {
            b.append("<div style=\"background:#e8f5e9;color:#1b5e20;padding:10px 14px;border-radius:8px\">Tudo tranquilo — nada a tratar ✓</div>");
        } else {
            b.append("<div style=\"background:#fff8e1;border:1px solid #ffe0a3;padding:6px 14px;border-radius:8px\">");
            for (String a : r.alertas()) b.append("<div style=\"padding:5px 0\">").append(esc(a)).append("</div>");
            b.append("</div>");
        }

        // Estúdios
        secao(b, "🏠 Estúdios — acessos e trabalho feito");
        b.append("<table width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"border-collapse:collapse;font-size:12px\">")
                .append("<tr style=\"background:#f3f4f8;color:#6b7280;text-align:right\">");
        th(b, "Estúdio", true); th(b, "Acessos", false); th(b, "Páginas", false); th(b, "Alterações", false);
        th(b, "Alunos novos", false); th(b, "Presenças", false); th(b, "Pago", false); th(b, "Emails", false);
        b.append("</tr>");
        for (LinhaEstudio l : r.estudios()) {
            String cor = l.semAtividade() ? "#9ca3af" : "#1f2937";
            b.append("<tr style=\"border-top:1px solid #eceef3;color:").append(cor).append("\">")
                    .append("<td style=\"padding:8px 6px 2px;font-weight:700;text-align:left\">").append(esc(l.nome()))
                    .append(l.plano() == null ? "<span style=\"font-weight:400;color:#9ca3af\"> · sem plano</span>" : "").append("</td>");
            td(b, l.logins() + (l.pessoas().isEmpty() ? "" : " <span style=\"color:#9ca3af\">(" + l.pessoas().size() + "p)</span>"));
            td(b, String.valueOf(l.paginas()));
            td(b, l.alteracoes() == 0 ? "0" : "<b>" + l.alteracoes() + "</b>");
            td(b, String.valueOf(l.alunosNovos()));
            td(b, String.valueOf(l.presencas()));
            td(b, l.recebido() > 0 ? euros(l.recebido()) : "—");
            td(b, l.emails() == 0 ? "—" : l.emails() + (l.emailsFalhados() > 0 ? " <span style=\"color:#c62828\">(" + l.emailsFalhados() + " ✗)</span>" : ""));
            b.append("</tr><tr><td colspan=\"8\" style=\"padding:0 6px 8px;font-size:11px;color:#6b7280;text-align:left\">");
            if (l.semAtividade()) {
                b.append("Ninguém entrou neste período.");
            } else {
                b.append("👤 ").append(esc(String.join(", ", l.pessoas().stream().limit(8)
                        .map(p -> p.nome() + " (" + p.acoes() + ")").toList())));
                if (l.pessoas().size() > 8) b.append(" +").append(l.pessoas().size() - 8);
                if (!l.porEntidade().isEmpty()) {
                    b.append("<br>✏️ ").append(esc(String.join(" · ", l.porEntidade().entrySet().stream()
                            .sorted((x, y) -> Long.compare(soma(y.getValue()), soma(x.getValue())))
                            .map(e -> e.getKey() + " " + contagens(e.getValue())).toList())));
                }
            }
            b.append("</td></tr>");
        }
        b.append("</table><div style=\"font-size:11px;color:#9ca3af;margin-top:4px\">Acessos = logins (p = pessoas diferentes). ")
                .append("Alterações = registos criados (+), alterados (~) e apagados (−). Não conta o superadmin.</div>");

        // Erros
        secao(b, "🐞 Erros da app");
        if (r.erros().isEmpty()) {
            b.append("<div style=\"color:#1b5e20\">Sem erros ✓</div>");
        } else {
            tabelaErros(b, r.erros(), "#c62828");
        }
        if (!r.avisos().isEmpty()) {
            b.append("<div style=\"font-weight:700;margin:12px 0 4px;color:#b45309;font-size:13px\">Avisos (").append(r.avisos().stream().mapToLong(GrupoErro::vezes).sum())
                    .append(")</div>");
            tabelaErros(b, r.avisos().stream().limit(8).toList(), "#b45309");
        }
        if (r.ruidoIgnorado() > 0) {
            b.append("<div style=\"font-size:11px;color:#9ca3af;margin-top:6px\">").append(r.ruidoIgnorado())
                    .append(" avisos normais ignorados (ecrã de login, arranque da app).</div>");
        }

        // Segurança
        secao(b, "🔐 Segurança");
        if (r.loginsFalhados().isEmpty()) {
            linha(b, "Logins falhados", "nenhum ✓");
        } else {
            linha(b, "Logins falhados", String.valueOf(r.loginsFalhados().stream().mapToLong(LoginFalhado::vezes).sum()));
            for (LoginFalhado f : r.loginsFalhados()) {
                linha(b, "   " + Objects.toString(f.utilizador(), "?") + (f.ip() != null ? " · IP " + f.ip() : ""),
                        f.vezes() + "× (última " + (f.ultima() == null ? "?" : f.ultima().format(HORA)) + ")");
            }
        }
        linha(b, "Password mestra", r.passwordMestra().isEmpty() ? "não usada ✓" : String.join("; ", r.passwordMestra()));
        linha(b, "\"Ver como\" o estúdio", r.verComo().isEmpty() ? "—" : String.join("; ", r.verComo()));
        if (!r.superadminAlteracoes().isEmpty()) linha(b, "Alterações do superadmin", String.join(", ", r.superadminAlteracoes()));

        secao(b, "💶 Faturação CoreoFlow");
        r.faturacao().forEach((k, v) -> linha(b, k, v));
        secao(b, "❤️ Clientes");
        r.clientes().forEach((k, v) -> linha(b, k, v));
        secao(b, "📈 Comercial e suporte");
        r.comercial().forEach((k, v) -> linha(b, k, v));
        secao(b, "🖥️ Sistema");
        r.sistema().forEach((k, v) -> linha(b, k, v));

        b.append("<p style=\"margin:26px 0 6px\"><a href=\"").append(esc(baseUrl)).append("/admin/dashboard\" ")
                .append("style=\"background:").append(azul).append(";color:#fff;padding:11px 20px;border-radius:8px;text-decoration:none;font-weight:700\">Abrir o dashboard</a>")
                .append(" &nbsp; <a href=\"").append(esc(baseUrl)).append("/admin/relatorios\" style=\"color:").append(azul)
                .append(";font-weight:700\">Gerar outro relatório</a></p>")
                .append("<div style=\"font-size:11px;color:#9ca3af;margin-top:16px\">Enviado todos os dias às 8h30 para ")
                .append(esc(adminEmail)).append(".</div></div></div></div>");
        return b.toString();
    }

    private static long soma(long[] c) { return c[0] + c[1] + c[2]; }

    private static String contagens(long[] c) {
        List<String> p = new ArrayList<>();
        if (c[0] > 0) p.add("+" + c[0]);
        if (c[1] > 0) p.add("~" + c[1]);
        if (c[2] > 0) p.add("−" + c[2]);
        return String.join(" ", p);
    }

    private static void tabelaErros(StringBuilder b, List<GrupoErro> lista, String cor) {
        b.append("<table width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"border-collapse:collapse;font-size:12px\">");
        for (GrupoErro g : lista) {
            b.append("<tr style=\"border-top:1px solid #eceef3\"><td style=\"padding:6px;width:44px;vertical-align:top;font-weight:700;color:")
                    .append(cor).append("\">").append(g.vezes()).append("×</td><td style=\"padding:6px;vertical-align:top\">")
                    .append("<div style=\"word-break:break-word\">").append(esc(g.mensagem())).append("</div>")
                    .append("<div style=\"color:#9ca3af;font-size:11px;margin-top:2px\">").append(esc(g.origem()))
                    .append(g.estudio() != null ? " · " + esc(g.estudio()) : "")
                    .append(g.ultima() != null ? " · última " + g.ultima().format(HORA) : "").append("</div></td></tr>");
        }
        b.append("</table>");
    }

    private static void kpi(StringBuilder b, String rotulo, String valor, String sub) {
        b.append("<td style=\"background:#f6f7fb;border-radius:10px;padding:10px 12px;vertical-align:top\">")
                .append("<div style=\"font-size:11px;color:#6b7280;text-transform:uppercase;letter-spacing:.04em\">").append(esc(rotulo)).append("</div>")
                .append("<div style=\"font-size:20px;font-weight:700;color:#2B3A6B;margin-top:2px\">").append(esc(valor)).append("</div>")
                .append("<div style=\"font-size:11px;color:#9ca3af\">").append(esc(sub)).append("</div></td>");
    }

    private static void th(StringBuilder b, String t, boolean esquerda) {
        b.append("<th style=\"padding:6px;font-weight:600;").append(esquerda ? "text-align:left" : "text-align:right").append("\">")
                .append(esc(t)).append("</th>");
    }

    /** Conteúdo já escapado (pode ter spans). */
    private static void td(StringBuilder b, String html) {
        b.append("<td style=\"padding:8px 6px 2px;text-align:right;white-space:nowrap\">").append(html).append("</td>");
    }

    private static void secao(StringBuilder b, String titulo) {
        b.append("<div style=\"font-weight:700;font-size:15px;margin:22px 0 8px;color:#2B3A6B\">").append(esc(titulo)).append("</div>");
    }

    private static void linha(StringBuilder b, String rotulo, String valor) {
        b.append("<table width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"border-collapse:collapse;border-top:1px solid #f0f0f0\"><tr>")
                .append("<td style=\"padding:6px 0;color:#6b7280;vertical-align:top;white-space:pre\">").append(esc(rotulo)).append("</td>")
                .append("<td style=\"padding:6px 0;text-align:right;font-weight:600;vertical-align:top\">").append(esc(valor)).append("</td></tr></table>");
    }

    private static String gb(long bytes) {
        return String.format(PT, "%.1f GB", bytes / 1024.0 / 1024.0 / 1024.0);
    }

    static String euros(double v) {
        return String.format(PT, "%.2f €", v);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
