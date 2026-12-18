package pt.studioflow.view;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasElement;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.Aluno;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Lead;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.LeadRepository;
import pt.studioflow.repository.LogEntryRepository;
import pt.studioflow.repository.NovidadeRepository;
import pt.studioflow.repository.PedidoSuporteRepository;
import pt.studioflow.repository.StudioRepository;
import pt.studioflow.repository.TurmaRepository;
import pt.studioflow.repository.UserRepository;
import pt.studioflow.service.AvisoPagamentoEstudioService;
import pt.studioflow.service.AvisoPagamentoEstudioService.LinhaEstudioMes;
import pt.studioflow.service.SessaoAtivaService;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Dashboard do superadmin: ao entrar, controlo de toda a plataforma.
 * Hierarquia: faturação (recebido / por receber / próximos vencimentos) → números da
 * plataforma → "precisa da tua atenção" → resumo por estúdio.
 */
@Route(value = "admin/dashboard", layout = MainLayout.class)
@PageTitle("Dashboard | SuperAdmin")
@RolesAllowed("SUPERADMIN")
public class SuperAdminDashboardView extends VerticalLayout {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = Locale.forLanguageTag("pt-PT");
    private static final String SESSAO_PLATAFORMA = "Plataforma (superadmin)";
    /** Quantas faturas por receber se mostram no cartão de faturação. */
    private static final int MAX_POR_RECEBER = 5;

    private final LocalDate hoje = LocalDate.now(LISBOA);
    private final YearMonth mesAtual = YearMonth.from(hoje);

    public SuperAdminDashboardView(StudioRepository studioRepository,
                                   UserRepository userRepository,
                                   AlunoRepository alunoRepository,
                                   TurmaRepository turmaRepository,
                                   SessaoAtivaService sessaoAtivaService,
                                   FaturaStudioRepository faturaRepository,
                                   AvisoPagamentoEstudioService avisoPagamento,
                                   PedidoSuporteRepository pedidoSuporteRepository,
                                   LeadRepository leadRepository,
                                   NovidadeRepository novidadeRepository,
                                   LogEntryRepository logEntryRepository,
                                   pt.studioflow.service.ClientesService clientesService,
                                   pt.studioflow.repository.RegistoEmailRepository registoEmailRepository,
                                   pt.studioflow.service.RelatorioPlataformaService relatorioService) {
        this.clientesService = clientesService;
        this.registoEmailRepository = registoEmailRepository;
        this.relatorioService = relatorioService;
        this.avisoPagamentoRef = avisoPagamento;

        setWidthFull();
        setPadding(false);
        setSpacing(false);
        addClassName("cf-page");

        // ---------------------------------------------------------------- dados
        List<Studio> studios = studioRepository.findAll();
        Map<String, Long> ligadosPorEstudio = sessaoAtivaService.contarPorEstudio();
        long totalLigados = ligadosPorEstudio.values().stream().mapToLong(Long::longValue).sum();
        long estudiosLigados = ligadosPorEstudio.entrySet().stream()
                .filter(e -> !SESSAO_PLATAFORMA.equals(e.getKey()) && e.getValue() > 0).count();

        // Uma ida à BD por estúdio e por tabela (antes eram três para os alunos)
        List<StudioStats> stats = new ArrayList<>();
        for (Studio s : studios) {
            List<Aluno> alunos = alunoRepository.findAllByStudio(s);
            int ativos = (int) alunos.stream().filter(a -> a.getStatus() == Aluno.AlunoStatus.ATIVO).count();
            stats.add(new StudioStats(s,
                    userRepository.findAllByStudio(s).size(),
                    alunos.size(), ativos,
                    turmaRepository.findAllByStudio(s).size(),
                    ligadosPorEstudio.getOrDefault(s.getNome(), 0L)));
        }

        List<FaturaStudio> faturas = faturaRepository.findAllByOrderByAnoDescMesDesc();
        List<LinhaEstudioMes> situacao = avisoPagamento.situacaoMes(mesAtual);
        Map<Long, LinhaEstudioMes> situacaoPorEstudio = new HashMap<>();
        for (LinhaEstudioMes l : situacao) situacaoPorEstudio.put(l.studio().getId(), l);

        // ---------------------------------------------------------------- página
        Div dash = new Div();
        dash.addClassName("cf-dash");
        dash.add(criarCabecalho());
        dash.add(criarCartaoFaturacao(faturas, situacao));

        dash.add(tituloSecao("A plataforma", null));
        dash.add(criarKpis(studios, stats, totalLigados, estudiosLigados));

        dash.add(criarPainelAtencao(studios, faturas, situacao, avisoPagamento, pedidoSuporteRepository,
                leadRepository, novidadeRepository, logEntryRepository));

        dash.add(tituloSecao("Estúdios", plural(studios.size(), "estúdio", "estúdios")));
        dash.add(criarPainelEstudios(stats, situacaoPorEstudio));

        add(dash);
    }

    private final pt.studioflow.service.ClientesService clientesService;
    private final pt.studioflow.repository.RegistoEmailRepository registoEmailRepository;
    private final pt.studioflow.service.RelatorioPlataformaService relatorioService;
    private final AvisoPagamentoEstudioService avisoPagamentoRef;

    private record StudioStats(Studio studio, int users, int alunos, int alunosAtivos, int turmas, long ligados) {}

    /** Uma linha da lista "precisa da tua atenção". */
    private record Tarefa(VaadinIcon icone, String tom, String titulo, String detalhe, String valor, String rota) {}

    // ==================================================================== cabeçalho

    private Component criarCabecalho() {
        Div cab = new Div();
        cab.addClassNames("cf-page-header", "cf-dash-header");

        Div texto = new Div();
        texto.addClassName("cf-dash-hello-text");
        H2 titulo = new H2("Visão geral da plataforma");
        titulo.addClassName("cf-page-title");
        String dia = hoje.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT));
        Span sub = new Span(capitalizar(dia) + " · atualizado às "
                + LocalDateTime.now(LISBOA).format(DateTimeFormatter.ofPattern("HH:mm")));
        sub.addClassName("cf-page-subtitle");
        texto.add(titulo, sub);

        Button atualizar = new Button("Atualizar", VaadinIcon.REFRESH.create(),
                e -> getUI().ifPresent(ui -> ui.getPage().reload()));
        atualizar.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        Button resumo = new Button("Enviar-me o relatório", VaadinIcon.ENVELOPE_O.create(), e -> {
            try {
                LocalDateTime agora = LocalDateTime.now(LISBOA);
                relatorioService.enviar(relatorioService.getAdminEmail(), agora.minusHours(24), agora, null);
                com.vaadin.flow.component.notification.Notification.show("Relatório das últimas 24 h enviado para "
                        + relatorioService.getAdminEmail()).addThemeVariants(
                        com.vaadin.flow.component.notification.NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                com.vaadin.flow.component.notification.Notification.show("Não foi possível enviar: " + ex.getMessage())
                        .addThemeVariants(com.vaadin.flow.component.notification.NotificationVariant.LUMO_ERROR);
            }
        });
        resumo.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        resumo.setTooltipText("O mesmo resumo chega sozinho todas as segundas-feiras às 8h30.");

        Div botoes = new Div(resumo, atualizar);
        botoes.getStyle().set("display", "flex").set("gap", "4px").set("flex-wrap", "wrap");
        cab.add(texto, botoes);
        return cab;
    }

    // ==================================================================== faturação (destaque)

    private Component criarCartaoFaturacao(List<FaturaStudio> faturas, List<LinhaEstudioMes> situacao) {
        // Recebido: faturas pagas, pela data de pagamento
        double recebidoMes = 0, recebidoAno = 0;
        int pagasMes = 0;
        for (FaturaStudio f : faturas) {
            if (f.getEstado() != FaturaStudio.Estado.PAGA || f.getDataPagamento() == null) continue;
            if (f.getDataPagamento().getYear() == hoje.getYear()) {
                recebidoAno += f.getValor();
                if (YearMonth.from(f.getDataPagamento()).equals(mesAtual)) {
                    recebidoMes += f.getValor();
                    pagasMes++;
                }
            }
        }

        // Por receber: todas as faturas não pagas, separadas em atraso / a vencer
        List<FaturaStudio> porPagar = faturas.stream().filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA).toList();
        double emAtraso = 0, aVencer = 0;
        LocalDate proximoVenc = null;
        for (FaturaStudio f : porPagar) {
            if (emAtraso(f)) {
                emAtraso += f.getValor();
            } else {
                aVencer += f.getValor();
                if (f.getDataVencimento() != null && (proximoVenc == null || f.getDataVencimento().isBefore(proximoVenc)))
                    proximoVenc = f.getDataVencimento();
            }
        }
        final LocalDate proximo = proximoVenc;
        List<FaturaStudio> noProximo = proximo == null ? List.of()
                : porPagar.stream().filter(f -> !emAtraso(f) && proximo.equals(f.getDataVencimento())).toList();
        long nAtraso = porPagar.stream().filter(this::emAtraso).count();

        // Progresso do mês: faturas que começam neste mês (e as que ainda faltam criar)
        double esperadoMes = 0, pagoDoMes = 0;
        int porCriar = 0;
        for (LinhaEstudioMes l : situacao) {
            if (l.emFalta()) {
                esperadoMes += AvisoPagamentoEstudioService.valorPeriodo(l.studio());
                porCriar++;
            } else if (l.faturaDoMes(mesAtual)) {
                esperadoMes += l.fatura().getValor();
                if (l.fatura().getEstado() == FaturaStudio.Estado.PAGA) pagoDoMes += l.fatura().getValor();
            }
        }

        Div card = new Div();
        card.addClassNames("cf-card", "cf-sa-hero");

        // Cabeçalho
        Div cab = new Div();
        cab.addClassName("cf-sa-hero-head");
        Div tit = new Div();
        tit.addClassName("cf-sa-hero-title");
        Icon ic = VaadinIcon.WALLET.create();
        ic.getElement().setAttribute("aria-hidden", "true");
        H3 h = new H3("Faturação dos estúdios");
        tit.add(ic, h, pill(nomeMes(mesAtual), "neutral", VaadinIcon.CALENDAR));
        Button abrir = new Button("Abrir Billing", VaadinIcon.ARROW_RIGHT.create(), e -> navegar(BillingView.class));
        abrir.setIconAfterText(true);
        abrir.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        cab.add(tit, abrir);
        card.add(cab);

        // Três números grandes
        Div metricas = new Div();
        metricas.addClassName("cf-sa-metrics");

        Div subRecebido = new Div();
        subRecebido.add(new Span(euros(recebidoAno) + " recebidos em " + hoje.getYear()));
        if (pagasMes > 0) subRecebido.add(pill(plural(pagasMes, "pagamento", "pagamentos"), "success", null));
        metricas.add(metrica("Recebido em " + nomeMesCurto(mesAtual), euros(recebidoMes), "success", subRecebido));

        Div subPorReceber = new Div();
        if (porPagar.isEmpty()) {
            subPorReceber.add(pill("Nada por receber", "success", VaadinIcon.CHECK));
        } else {
            if (emAtraso > 0) subPorReceber.add(pill(euros(emAtraso) + " em atraso", "error", VaadinIcon.EXCLAMATION_CIRCLE));
            if (aVencer > 0) subPorReceber.add(pill(euros(aVencer) + " a vencer", "warning", VaadinIcon.CLOCK));
        }
        metricas.add(metrica("Por receber", euros(emAtraso + aVencer),
                emAtraso > 0 ? "error" : null, subPorReceber));

        Div subProximo = new Div();
        String valorProximo;
        if (proximo != null) {
            valorProximo = proximo.format(DateTimeFormatter.ofPattern("d 'de' MMM", PT)).replace(".", "");
            subProximo.add(new Span(quandoVence(proximo) + " · " + plural(noProximo.size(), "fatura", "faturas")
                    + " · " + euros(noProximo.stream().mapToDouble(FaturaStudio::getValor).sum())));
        } else if (nAtraso > 0) {
            valorProximo = "Em atraso";
            subProximo.add(new Span("Nada a vencer: só faltam as " + plural(nAtraso, "fatura", "faturas") + " em atraso"));
        } else {
            valorProximo = "—";
            subProximo.add(new Span("Sem faturas a vencer"));
        }
        metricas.add(metrica("Próximo vencimento", valorProximo, proximo == null && nAtraso > 0 ? "error" : null, subProximo));
        card.add(metricas);

        // Progresso do mês
        if (esperadoMes > 0) {
            Div prog = new Div();
            prog.addClassName("cf-sa-progress");
            Div linha = new Div();
            linha.addClassName("cf-sa-progress-text");
            Span esq = new Span("Faturas de " + nomeMes(mesAtual).toLowerCase(PT) + ": " + euros(pagoDoMes)
                    + " de " + euros(esperadoMes) + " recebidos");
            esq.addClassName("cf-semibold");
            double fracao = pagoDoMes / esperadoMes;
            Span dir = new Span(Math.round(fracao * 100) + "%"
                    + (porCriar > 0 ? " · inclui " + plural(porCriar, "fatura por criar", "faturas por criar") : ""));
            linha.add(esq, dir);
            String tom = fracao >= 1 ? "success" : (hoje.getDayOfMonth() > AvisoPagamentoEstudioService.DIA_VENCIMENTO ? "warning" : "info");
            prog.add(linha, barraProgresso(fracao, tom, "Recebido das faturas de " + nomeMes(mesAtual)));
            card.add(prog);
        }

        // Lista do que está por receber (em atraso primeiro, depois por data de vencimento)
        Span tituloLista = new Span("Por receber");
        tituloLista.addClassName("cf-sa-list-title");
        card.add(tituloLista);
        if (porPagar.isEmpty()) {
            card.add(estadoVazio(VaadinIcon.CHECK_CIRCLE, "success", "Tudo recebido ✓",
                    "Não há faturas por pagar. Bom trabalho!"));
        } else {
            List<FaturaStudio> ordenadas = porPagar.stream()
                    .sorted(Comparator.comparing((FaturaStudio f) -> !emAtraso(f))
                            .thenComparing(FaturaStudio::getDataVencimento, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(f -> f.getStudio().getNome(), String.CASE_INSENSITIVE_ORDER))
                    .toList();
            Div lista = new Div();
            lista.addClassName("cf-dash-tasks");
            ordenadas.stream().limit(MAX_POR_RECEBER).forEach(f -> lista.add(linhaFatura(f)));
            card.add(lista);
            if (ordenadas.size() > MAX_POR_RECEBER) {
                Button todas = new Button("Ver todas (" + ordenadas.size() + ")", VaadinIcon.ARROW_RIGHT.create(),
                        e -> navegar(BillingView.class));
                todas.setIconAfterText(true);
                todas.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
                todas.addClassName("cf-dash-more");
                card.add(todas);
            }
        }
        return card;
    }

    private boolean emAtraso(FaturaStudio f) {
        return f.getEstado() != FaturaStudio.Estado.PAGA
                && f.getDataVencimento() != null && f.getDataVencimento().isBefore(hoje);
    }

    /** "vence hoje", "vence amanhã", "vence daqui a 5 dias", "venceu há 3 dias". */
    private String quandoVence(LocalDate venc) {
        long dias = ChronoUnit.DAYS.between(hoje, venc);
        if (dias == 0) return "vence hoje";
        if (dias == 1) return "vence amanhã";
        if (dias > 1) return "vence daqui a " + dias + " dias";
        if (dias == -1) return "venceu ontem";
        return "venceu há " + (-dias) + " dias";
    }

    private Component linhaFatura(FaturaStudio f) {
        String tom, detalhe;
        VaadinIcon icone;
        String periodo = AvisoPagamentoEstudioService.descricaoPeriodo(f) + (f.isAnual() ? " (anual)" : "");
        if (f.aguardaConfirmacao()) {
            tom = "info";
            icone = VaadinIcon.FILE_TEXT_O;
            detalhe = periodo + " · comprovativo enviado, falta confirmar";
        } else if (emAtraso(f)) {
            tom = "error";
            icone = VaadinIcon.EXCLAMATION_CIRCLE;
            detalhe = periodo + " · " + quandoVence(f.getDataVencimento())
                    + (f.getLembreteEnviadoEm() != null ? " · lembrete enviado" : "");
        } else {
            tom = "warning";
            icone = VaadinIcon.CLOCK;
            detalhe = periodo + (f.getDataVencimento() != null ? " · " + quandoVence(f.getDataVencimento()) : "")
                    + (f.getAvisoEnviadoEm() == null ? " · aviso por enviar" : "");
        }
        return linhaTarefa(new Tarefa(icone, tom, f.getStudio().getNome(), detalhe, euros(f.getValor()), "admin/billing"));
    }

    private Component metrica(String rotulo, String valor, String tom, Div sub) {
        Div m = new Div();
        m.addClassName("cf-sa-metric");
        Span l = new Span(rotulo);
        l.addClassName("cf-kpi-label");
        Span v = new Span(valor);
        v.addClassName("cf-sa-metric-value");
        if (tom != null) v.addClassName("cf-tone-" + tom);
        sub.addClassName("cf-sa-metric-sub");
        m.add(l, v, sub);
        return m;
    }

    // ==================================================================== KPIs da plataforma

    private Component criarKpis(List<Studio> studios, List<StudioStats> stats, long totalLigados, long estudiosLigados) {
        long ativos = studios.stream().filter(Studio::isAtivo).count();
        long comPlano = studios.stream().filter(s -> s.isAtivo() && s.getPlano() != null).count();
        double mrr = studios.stream()
                .filter(s -> s.isAtivo() && s.getPlano() != null)
                .mapToDouble(s -> AvisoPagamentoEstudioService.valorPeriodo(s) / (s.isBillingAnual() ? 12.0 : 1.0))
                .sum();
        long alunos = stats.stream().mapToLong(StudioStats::alunos).sum();
        long alunosAtivos = stats.stream().mapToLong(StudioStats::alunosAtivos).sum();
        long users = stats.stream().mapToLong(StudioStats::users).sum();
        long turmas = stats.stream().mapToLong(StudioStats::turmas).sum();

        Div linha = new Div();
        linha.addClassNames("cf-dash-kpis", "cf-dash-kpis--compact");
        linha.add(
                kpi("Estúdios ativos", String.valueOf(ativos), "info", VaadinIcon.BUILDING,
                        "de " + studios.size() + " · " + comPlano + " com plano", "admin/studios"),
                kpi("Receita mensal (MRR)", euros(mrr), "success", VaadinIcon.TRENDING_UP,
                        "≈ " + euros(mrr * 12) + " por ano", "previsao-receita"),
                kpi("Alunos ativos", fmtInt(alunosAtivos), "violet", VaadinIcon.USER_HEART,
                        fmtInt(alunos) + " no total", null),
                kpi("Ligados agora", String.valueOf(totalLigados), totalLigados > 0 ? "success" : "neutral",
                        VaadinIcon.SIGNAL, estudiosLigados == 0 ? "nenhum estúdio"
                                : "em " + plural(estudiosLigados, "estúdio", "estúdios"), "admin/acessos"),
                kpi("Utilizadores", fmtInt(users), "neutral", VaadinIcon.USERS,
                        "contas da equipa dos estúdios", "utilizadores"),
                kpi("Turmas", fmtInt(turmas), "neutral", VaadinIcon.GROUP, null, null)
        );
        return linha;
    }

    private Div kpi(String titulo, String valor, String tom, VaadinIcon icone, String meta, String rota) {
        Div card = ViewUtils.statCardTom(titulo, new Span(valor), tom, icone, false);
        card.addClassName("cf-dash-kpi");
        if (meta != null) {
            Div m = new Div();
            m.addClassName("cf-dash-kpi-meta");
            m.add(new Span(meta));
            card.add(m);
        }
        if (rota != null) tornarAcionavel(card, titulo + ": " + valor + (meta != null ? ", " + meta : ""), () -> navegar(rota));
        return card;
    }

    // ==================================================================== precisa da tua atenção

    private Component criarPainelAtencao(List<Studio> studios, List<FaturaStudio> faturas, List<LinhaEstudioMes> situacao,
                                         AvisoPagamentoEstudioService avisoPagamento,
                                         PedidoSuporteRepository pedidoSuporteRepository, LeadRepository leadRepository,
                                         NovidadeRepository novidadeRepository, LogEntryRepository logEntryRepository) {
        List<Tarefa> tarefas = new ArrayList<>();

        // 1. Faturas em atraso
        List<FaturaStudio> atrasadas = faturas.stream().filter(this::emAtraso).toList();
        if (!atrasadas.isEmpty()) {
            long semLembrete = atrasadas.stream().filter(f -> f.getLembreteEnviadoEm() == null).count();
            tarefas.add(new Tarefa(VaadinIcon.EXCLAMATION_CIRCLE, "error",
                    plural(atrasadas.size(), "fatura em atraso", "faturas em atraso"),
                    estudiosDe(atrasadas) + (semLembrete > 0 ? " · " + plural(semLembrete, "sem lembrete", "sem lembrete") : ""),
                    euros(atrasadas.stream().mapToDouble(FaturaStudio::getValor).sum()), "admin/billing"));
        }

        // 2. Comprovativos enviados pelos estúdios, por confirmar
        List<FaturaStudio> porConfirmar = faturas.stream().filter(FaturaStudio::aguardaConfirmacao).toList();
        if (!porConfirmar.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.FILE_TEXT_O, "warning",
                    plural(porConfirmar.size(), "comprovativo por confirmar", "comprovativos por confirmar"),
                    estudiosDe(porConfirmar), euros(porConfirmar.stream().mapToDouble(FaturaStudio::getValor).sum()),
                    "admin/billing"));
        }

        // 3. Faturas deste mês que ainda não foram criadas
        List<LinhaEstudioMes> emFalta = situacao.stream().filter(LinhaEstudioMes::emFalta).toList();
        if (!emFalta.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.PLUS_CIRCLE, "warning",
                    plural(emFalta.size(), "fatura por criar", "faturas por criar") + " em " + nomeMes(mesAtual).toLowerCase(PT),
                    String.join(", ", emFalta.stream().map(l -> l.studio().getNome()).limit(4).toList())
                            + (emFalta.size() > 4 ? "…" : ""),
                    null, "admin/billing"));
        }

        // 4. Avisos de pagamento por enviar (faturas do mês por pagar, sem aviso)
        long semAviso = faturas.stream().filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA
                && f.getInicio().equals(mesAtual) && f.getAvisoEnviadoEm() == null).count();
        if (semAviso > 0) {
            tarefas.add(new Tarefa(VaadinIcon.ENVELOPE_O, "info",
                    plural(semAviso, "aviso de pagamento por enviar", "avisos de pagamento por enviar"),
                    "Faturas de " + nomeMes(mesAtual).toLowerCase(PT), null, "admin/billing"));
        }

        // 5. Recibos por emitir
        List<FaturaStudio> recibos = seguro(avisoPagamento::recibosPorEmitir, List.of());
        if (!recibos.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.INVOICE, "info",
                    plural(recibos.size(), "recibo por emitir", "recibos por emitir"),
                    estudiosDe(recibos), null, "admin/billing"));
        }

        // 6. Pedidos de suporte
        long suporte = seguro(pedidoSuporteRepository::countByResolvidoFalse, 0L);
        if (suporte > 0) {
            long semResposta = seguro(pedidoSuporteRepository::countByResolvidoFalseAndRespostaIsNull, 0L);
            tarefas.add(new Tarefa(VaadinIcon.HEADSET, "warning",
                    plural(suporte, "pedido de suporte por resolver", "pedidos de suporte por resolver"),
                    semResposta > 0 ? plural(semResposta, "ainda sem resposta", "ainda sem resposta") : "Todos já com resposta",
                    null, "admin/suporte"));
        }

        // 7. Erros nas últimas 24 h
        long erros = seguro(() -> logEntryRepository.countByNivelAndDataAfter("ERROR", LocalDateTime.now().minusHours(24)), 0L);
        if (erros > 0) {
            tarefas.add(new Tarefa(VaadinIcon.BUG, "error",
                    plural(erros, "erro registado", "erros registados") + " nas últimas 24 h",
                    "Ver em Logs & Erros", null, "admin/logs"));
        }

        // 8. Leads em aberto
        List<Lead> leads = seguro(leadRepository::findAll, List.<Lead>of());
        long leadsAbertos = leads.stream()
                .filter(l -> l.getEstado() != Lead.EstadoLead.GANHO && l.getEstado() != Lead.EstadoLead.PERDIDO).count();
        if (leadsAbertos > 0) {
            long novos = leads.stream().filter(l -> l.getEstado() == Lead.EstadoLead.NOVO).count();
            tarefas.add(new Tarefa(VaadinIcon.PHONE, "violet",
                    plural(leadsAbertos, "lead em aberto", "leads em aberto"),
                    novos > 0 ? plural(novos, "novo por contactar", "novos por contactar") : "Em acompanhamento",
                    null, "admin/leads"));
        }

        // 9. Estúdios ativos sem plano (não são faturados)
        List<Studio> semPlano = studios.stream().filter(s -> s.isAtivo() && s.getPlano() == null).toList();
        if (!semPlano.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.PACKAGE, "neutral",
                    plural(semPlano.size(), "estúdio ativo sem plano", "estúdios ativos sem plano"),
                    String.join(", ", semPlano.stream().map(Studio::getNome).limit(4).toList())
                            + (semPlano.size() > 4 ? "…" : "") + " · não são faturados",
                    null, "admin/studios"));
        }

        // 10. Novidades em rascunho
        // Estúdios que estão a ver o aviso de pagamento em atraso na app
        List<AvisoPagamentoEstudioService.SituacaoConta> avisos = new ArrayList<>();
        List<String> comAviso = seguro(() -> studios.stream().filter(Studio::isAtivo).map(st -> {
                    var sc = avisoPagamentoRef.situacaoConta(st);
                    if (!sc.aviso()) return null;
                    avisos.add(sc);
                    return st.getNome() + " (" + sc.diasAtraso() + " dias"
                            + (sc.suspendeEm() != null ? ", suspende a " + pt.studioflow.util.DataUtil.formatar(sc.suspendeEm()) : "")
                            + ")";
                }).filter(Objects::nonNull).toList(), List.of());
        if (!comAviso.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.WARNING, "warning",
                    plural(comAviso.size(), "estúdio a ver o aviso de atraso", "estúdios a ver o aviso de atraso"),
                    String.join(", ", comAviso),
                    euros(avisos.stream().mapToDouble(sc -> sc.fatura().getValor()).sum()), "admin/billing"));
        }

        // Estúdios suspensos por falta de pagamento
        List<Studio> suspensos = seguro(() -> studios.stream().filter(Studio::isAtivo)
                .filter(st -> avisoPagamentoRef.situacaoConta(st).suspensa()).toList(), List.of());
        if (!suspensos.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.LOCK, "error",
                    plural(suspensos.size(), "estúdio suspenso", "estúdios suspensos") + " por falta de pagamento",
                    String.join(", ", suspensos.stream().map(Studio::getNome).toList()), null, "admin/billing"));
        }

        // Clientes em risco / arranque por concluir
        List<pt.studioflow.service.ClientesService.Cliente> clientes = seguro(clientesService::clientes, List.of());
        List<String> emRisco = clientes.stream().filter(c -> c.nivel() == pt.studioflow.service.ClientesService.Nivel.RISCO)
                .map(c -> c.studio().getNome()).toList();
        if (!emRisco.isEmpty()) {
            tarefas.add(new Tarefa(VaadinIcon.HEART, "error",
                    plural(emRisco.size(), "cliente em risco", "clientes em risco"),
                    "Pouca utilização da app: " + String.join(", ", emRisco.stream().limit(4).toList())
                            + (emRisco.size() > 4 ? "…" : ""), null, "admin/clientes"));
        }
        long arranque = clientes.stream().filter(c -> !c.onboardingCompleto()).count();
        if (arranque > 0) {
            tarefas.add(new Tarefa(VaadinIcon.ROCKET, "info",
                    plural(arranque, "estúdio com arranque por concluir", "estúdios com arranque por concluir"),
                    "Turmas, alunos, preçário, mensalidades ou presenças em falta", null, "admin/clientes"));
        }

        // Falhas de email nos últimos 7 dias
        long falhasEmail = seguro(() -> registoEmailRepository.contarComFalhasDesde(LocalDateTime.now().minusDays(7)), 0L);
        if (falhasEmail > 0) {
            tarefas.add(new Tarefa(VaadinIcon.ENVELOPE_O, "warning",
                    plural(falhasEmail, "envio de email com falhas", "envios de email com falhas") + " (7 dias)",
                    "Destinatários que não receberam, com o motivo", null, "admin/falhas-email"));
        }

        long rascunhos = seguro(() -> novidadeRepository.findAll().stream().filter(n -> n.getEnviadaEm() == null).count(), 0L);
        if (rascunhos > 0) {
            tarefas.add(new Tarefa(VaadinIcon.MEGAPHONE, "neutral",
                    plural(rascunhos, "novidade por enviar", "novidades por enviar"),
                    "Rascunhos ainda não enviados aos estúdios", null, "admin/novidades"));
        }

        Span contador = tarefas.isEmpty()
                ? pill("Tudo em dia", "success", VaadinIcon.CHECK)
                : pill(String.valueOf(tarefas.size()), "warning", null);
        if (!tarefas.isEmpty()) {
            contador.getElement().setAttribute("aria-label", plural(tarefas.size(), "assunto pendente", "assuntos pendentes"));
        }

        Component corpo;
        if (tarefas.isEmpty()) {
            corpo = estadoVazio(VaadinIcon.CHECK_CIRCLE, "success", "Tudo em dia ✓",
                    "Sem faturas em atraso, pedidos de suporte, erros ou leads por tratar.");
        } else {
            Div lista = new Div();
            lista.addClassName("cf-dash-tasks");
            tarefas.forEach(t -> lista.add(linhaTarefa(t)));
            corpo = lista;
        }
        return criarPainel("Precisa da tua atenção", VaadinIcon.BELL, contador, corpo);
    }

    /** Nomes dos estúdios (sem repetir), até 4. */
    private static String estudiosDe(List<FaturaStudio> faturas) {
        List<String> nomes = faturas.stream().map(f -> f.getStudio().getNome()).filter(Objects::nonNull).distinct().toList();
        return String.join(", ", nomes.stream().limit(4).toList()) + (nomes.size() > 4 ? " e mais " + (nomes.size() - 4) : "");
    }

    private Component linhaTarefa(Tarefa t) {
        Div linha = new Div();
        linha.addClassNames("cf-dash-task", "cf-dash-task--" + t.tom());

        Icon icone = t.icone().create();
        icone.addClassName("cf-dash-task-icon");
        icone.getElement().setAttribute("aria-hidden", "true");

        Div corpo = new Div();
        corpo.addClassName("cf-dash-task-body");
        Span titulo = new Span(t.titulo());
        titulo.addClassName("cf-dash-task-title");
        corpo.add(titulo);
        if (t.detalhe() != null && !t.detalhe().isBlank()) {
            Span detalhe = new Span(t.detalhe());
            detalhe.addClassName("cf-dash-task-sub");
            corpo.add(detalhe);
        }
        linha.add(icone, corpo);

        if (t.valor() != null) {
            Span valor = new Span(t.valor());
            valor.addClassName("cf-dash-task-value");
            linha.add(valor);
        }
        if (t.rota() != null) {
            Icon seta = VaadinIcon.ANGLE_RIGHT.create();
            seta.addClassName("cf-dash-chevron");
            seta.getElement().setAttribute("aria-hidden", "true");
            linha.add(seta);
            tornarAcionavel(linha, t.titulo() + (t.valor() != null ? ", " + t.valor() : "")
                    + (t.detalhe() != null ? ". " + t.detalhe() : ""), () -> navegar(t.rota()));
        }
        return linha;
    }

    // ==================================================================== resumo por estúdio

    private Component criarPainelEstudios(List<StudioStats> stats, Map<Long, LinhaEstudioMes> situacaoPorEstudio) {
        Grid<StudioStats> grid = new Grid<>();
        grid.setWidthFull();
        grid.setAllRowsVisible(true);
        grid.addThemeVariants(GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_ROW_STRIPES);

        grid.addComponentColumn(st -> {
            Div d = new Div();
            Span nome = new Span(st.studio().getNome());
            nome.addClassName("cf-cell-title");
            d.add(nome);
            String contacto = st.studio().getEmailContacto() != null ? st.studio().getEmailContacto() : st.studio().getSlug();
            if (contacto != null) {
                Span sub = new Span(contacto);
                sub.addClassName("cf-cell-sub");
                d.add(sub);
            }
            return d;
        }).setHeader("Estúdio").setAutoWidth(true).setFlexGrow(1).setFrozen(true)
                .setComparator(st -> st.studio().getNome() == null ? "" : st.studio().getNome().toLowerCase(PT))
                .setSortable(true);

        grid.addComponentColumn(st -> st.studio().isAtivo()
                        ? pill("Ativo", "success", null) : pill("Inativo", "neutral", null))
                .setHeader("Estado").setAutoWidth(true).setFlexGrow(0)
                .setComparator(st -> st.studio().isAtivo()).setSortable(true);

        grid.addComponentColumn(st -> {
            Studio s = st.studio();
            Div d = new Div();
            if (s.getPlano() == null) {
                d.add(pill("Sem plano", "neutral", null));
                return d;
            }
            Span nome = new Span(s.getPlano().getNome());
            nome.addClassName("cf-cell-title");
            Span sub = new Span((s.isBillingAnual() ? "Anual · " : "Mensal · ")
                    + euros(AvisoPagamentoEstudioService.valorPeriodo(s)));
            sub.addClassName("cf-cell-sub");
            d.add(nome, sub);
            return d;
        }).setHeader("Plano").setAutoWidth(true).setFlexGrow(0);

        grid.addComponentColumn(st -> estadoFaturacao(st.studio(), situacaoPorEstudio.get(st.studio().getId())))
                .setHeader("Fatura de " + nomeMesCurto(mesAtual)).setAutoWidth(true).setFlexGrow(0);

        grid.addColumn(st -> st.alunosAtivos() + " / " + st.alunos())
                .setHeader("Alunos ativos").setAutoWidth(true).setFlexGrow(0)
                .setComparator(StudioStats::alunosAtivos).setSortable(true);

        grid.addColumn(StudioStats::users)
                .setHeader("Utilizadores").setAutoWidth(true).setFlexGrow(0).setSortable(true);

        grid.addColumn(StudioStats::turmas)
                .setHeader("Turmas").setAutoWidth(true).setFlexGrow(0).setSortable(true);

        grid.addComponentColumn(st -> st.ligados() > 0
                        ? pill(String.valueOf(st.ligados()), "success", VaadinIcon.CIRCLE)
                        : pill("0", "neutral", null))
                .setHeader("Ligados agora").setAutoWidth(true).setFlexGrow(0)
                .setComparator(StudioStats::ligados).setSortable(true);

        List<StudioStats> ordenados = stats.stream()
                .sorted(Comparator.comparing((StudioStats st) -> !st.studio().isAtivo())
                        .thenComparing(st -> st.studio().getNome() == null ? "" : st.studio().getNome(),
                                String.CASE_INSENSITIVE_ORDER))
                .toList();
        grid.setItems(ordenados);

        Div card = new Div();
        card.addClassNames("cf-card", "cf-sa-studios");
        card.add(grid);
        return card;
    }

    /** Estado da faturação do mês atual para um estúdio. */
    private Component estadoFaturacao(Studio s, LinhaEstudioMes l) {
        if (l == null) {
            return s.getPlano() == null || !s.isAtivo() ? pill("—", "neutral", null) : pill("Sem fatura", "neutral", null);
        }
        if (l.emFalta()) return pill("Por criar", "warning", VaadinIcon.PLUS);
        FaturaStudio f = l.fatura();
        if (f.getEstado() == FaturaStudio.Estado.PAGA) {
            return pill(l.cobertaPorAnuidade(mesAtual) ? "Anuidade paga" : "Paga", "success", VaadinIcon.CHECK);
        }
        if (f.aguardaConfirmacao()) return pill("Por confirmar", "info", VaadinIcon.FILE_TEXT_O);
        if (emAtraso(f)) return pill("Em atraso", "error", VaadinIcon.EXCLAMATION_CIRCLE);
        return pill("Por pagar", "warning", VaadinIcon.CLOCK);
    }

    // ==================================================================== utilitários

    private Div criarPainel(String titulo, VaadinIcon icone, Component extraCabecalho, Component corpo) {
        Div card = new Div();
        card.addClassNames("cf-card", "cf-dash-panel");
        Div cabecalho = new Div();
        cabecalho.addClassName("cf-card-header");
        Icon i = icone.create();
        i.getElement().setAttribute("aria-hidden", "true");
        H3 h = new H3(titulo);
        h.addClassName("cf-dash-panel-title");
        cabecalho.add(i, h);
        if (extraCabecalho != null) cabecalho.add(extraCabecalho);
        card.add(cabecalho, corpo);
        return card;
    }

    private Component tituloSecao(String titulo, String meta) {
        Div d = new Div();
        d.addClassName("cf-dash-section");
        H3 h = new H3(titulo);
        h.addClassName("cf-dash-section-title");
        d.add(h);
        if (meta != null) {
            Span s = new Span(meta);
            s.addClassName("cf-dash-section-meta");
            d.add(s);
        }
        return d;
    }

    private Span pill(String texto, String tom, VaadinIcon icone) {
        Span s = new Span();
        s.addClassNames("cf-pill", "cf-pill--" + (tom != null ? tom : "neutral"));
        if (icone != null) {
            Icon i = icone.create();
            i.getElement().setAttribute("aria-hidden", "true");
            s.add(i);
        }
        s.add(new Span(texto));
        return s;
    }

    private ProgressBar barraProgresso(double valor, String tom, String rotulo) {
        ProgressBar pb = new ProgressBar();
        pb.setValue(Math.max(0.0, Math.min(1.0, valor)));
        pb.addClassNames("cf-dash-progress", "cf-dash-progress--" + tom);
        pb.getElement().setAttribute("aria-label", rotulo);
        return pb;
    }

    private Component estadoVazio(VaadinIcon icone, String tom, String titulo, String texto) {
        Div d = new Div();
        d.addClassNames("cf-empty", "cf-dash-empty");
        Icon i = icone.create();
        i.addClassNames("cf-dash-empty-icon", "cf-tone-" + tom);
        i.getElement().setAttribute("aria-hidden", "true");
        Span t = new Span(titulo);
        t.addClassName("cf-dash-empty-title");
        Span s = new Span(texto);
        s.addClassName("cf-dash-empty-text");
        d.add(i, t, s);
        return d;
    }

    /** Bloco clicável e acessível por teclado (foco, Enter/Espaço, papel de link). */
    private void tornarAcionavel(HasElement componente, String rotulo, Runnable acao) {
        var el = componente.getElement();
        el.getClassList().add("cf-dash-link");
        el.setAttribute("role", "link");
        el.setAttribute("tabindex", "0");
        if (rotulo != null) el.setAttribute("aria-label", rotulo);
        el.addEventListener("click", e -> acao.run());
        el.addEventListener("keydown", e -> acao.run())
                .setFilter("event.key === 'Enter' || event.key === ' '")
                .addEventData("(event.key === 'Enter' || event.key === ' ') && event.preventDefault()");
    }

    private void navegar(String rota) {
        getUI().ifPresent(ui -> ui.navigate(rota));
    }

    private void navegar(Class<? extends Component> vista) {
        getUI().ifPresent(ui -> ui.navigate(vista));
    }

    /** Um painel não deve partir o dashboard inteiro se uma consulta falhar. */
    private static <T> T seguro(Supplier<T> s, T omissao) {
        try {
            return s.get();
        } catch (RuntimeException e) {
            return omissao;
        }
    }

    private static String plural(long n, String singular, String plural) {
        return n + " " + (n == 1 ? singular : plural);
    }

    private static String nomeMes(YearMonth ym) {
        return capitalizar(ym.getMonth().getDisplayName(TextStyle.FULL, PT)) + " de " + ym.getYear();
    }

    private static String nomeMesCurto(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.FULL, PT);
    }

    private static String capitalizar(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String fmtInt(long v) {
        return NumberFormat.getIntegerInstance(PT).format(v);
    }

    /** Euros em pt-PT: sem casas decimais quando o valor é redondo ("1 250 €", "37,50 €"). */
    private static String euros(double v) {
        NumberFormat f = NumberFormat.getNumberInstance(PT);
        boolean redondo = Math.abs(v - Math.rint(v)) < 0.005;
        f.setMinimumFractionDigits(redondo ? 0 : 2);
        f.setMaximumFractionDigits(redondo ? 0 : 2);
        f.setGroupingUsed(true);
        return f.format(v) + " €";
    }
}
