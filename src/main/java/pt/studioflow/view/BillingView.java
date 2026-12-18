package pt.studioflow.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.PlanoSubscricao;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.PlanoSubscricaoRepository;
import pt.studioflow.repository.StudioRepository;
import pt.studioflow.service.AvisoPagamentoEstudioService;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.IntStream;

@Route(value = "admin/billing", layout = MainLayout.class)
@PageTitle("Billing | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class BillingView extends VerticalLayout {

    private final FaturaStudioRepository faturaRepo;
    private final StudioRepository studioRepo;
    private final AlunoRepository alunoRepo;
    private final AvisoPagamentoEstudioService avisoPagamento;
    private final PlanoSubscricaoRepository planoRepo;
    private Grid<FaturaStudio> grid;
    private Grid<Studio> gridEstudios;
    private final Checkbox mostrarInativos = new Checkbox("Mostrar estúdios inativos");
    private TabSheet tabs;
    /** Mês mostrado no separador Faturas; nulo = todos os meses. */
    private YearMonth mesFaturas = YearMonth.now(ZoneId.of("Europe/Lisbon"));
    private final Span rotuloMes = new Span();
    private final Span totaisMes = new Span();
    private final HorizontalLayout resumo = new HorizontalLayout();
    private final ComboBox<Studio> filtroStudio = new ComboBox<>();

    public BillingView(FaturaStudioRepository faturaRepo,
                       StudioRepository studioRepo,
                       AlunoRepository alunoRepo,
                       AvisoPagamentoEstudioService avisoPagamento,
                       PlanoSubscricaoRepository planoRepo) {
        this.faturaRepo = faturaRepo;
        this.studioRepo = studioRepo;
        this.alunoRepo = alunoRepo;
        this.avisoPagamento = avisoPagamento;
        this.planoRepo = planoRepo;

        setSizeFull();
        setPadding(false);
        addClassName("cf-page");

        H2 titulo = new H2("Billing dos Estúdios");
        titulo.getStyle().set("margin-top", "0");

        // Resumo rápido (recalculado em atualizar())
        resumo.setWidthFull();
        resumo.getStyle().set("flex-wrap", "wrap").set("gap", "12px").set("margin-bottom", "16px");

        Button gerarMes = new Button("Gerar Faturas do Mês Atual", VaadinIcon.INVOICE.create(),
                e -> gerarFaturasMesAtual());
        gerarMes.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        gerarMes.getStyle().set("background-color", "#2B3A6B");

        Button enviarAvisos = new Button("Enviar Avisos de Pagamento", VaadinIcon.ENVELOPE.create(),
                e -> enviarAvisos());
        enviarAvisos.getElement().setAttribute("title",
                "Gera as faturas do mês que faltem e envia o aviso (valor + prazo dia 10 + IBAN) "
                + "aos estúdios ainda não avisados, com o recibo em anexo se carregado. Corre sozinho todos os dias 5 às 9h "
                + "(as faturas são criadas no dia 3).");

        Button enviarExemplo = new Button("Enviar Exemplo", VaadinIcon.PAPERPLANE.create(),
                e -> abrirExemplo());
        enviarExemplo.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        enviarExemplo.getElement().setAttribute("title",
                "Testar o aviso de pagamento (com recibo em anexo) para o meu email, sem enviar ao estúdio nem gravar nada.");

        HorizontalLayout acoes = new HorizontalLayout(gerarMes, enviarAvisos, enviarExemplo);
        acoes.setAlignItems(FlexComponent.Alignment.BASELINE);
        acoes.getStyle().set("flex-wrap", "wrap");

        filtroStudio.setPlaceholder("Todos os estúdios");
        filtroStudio.setClearButtonVisible(true);
        filtroStudio.setItemLabelGenerator(Studio::getNome);
        filtroStudio.setItems(studioRepo.findAll().stream()
                .sorted(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER)).toList());
        filtroStudio.setWidth("260px");
        filtroStudio.addValueChangeListener(e -> atualizar());
        Button anterior = new Button(VaadinIcon.ANGLE_LEFT.create(), e -> mudarMes(-1));
        Button seguinte = new Button(VaadinIcon.ANGLE_RIGHT.create(), e -> mudarMes(1));
        anterior.getElement().setAttribute("title", "Mês anterior");
        seguinte.getElement().setAttribute("title", "Mês seguinte");
        Button hoje = new Button("Este mês", e -> { mesFaturas = YearMonth.now(LISBOA); atualizar(); });
        Button todos = new Button("Todos", e -> { mesFaturas = null; atualizar(); });
        for (Button b : List.of(anterior, seguinte, hoje, todos)) b.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        rotuloMes.getStyle().set("font-size", "18px").set("font-weight", "700")
                .set("min-width", "170px").set("text-align", "center");
        totaisMes.getStyle().set("font-size", "13px").set("color", "var(--cf-text-secondary)");
        HorizontalLayout navMes = new HorizontalLayout(anterior, rotuloMes, seguinte, hoje, todos);
        navMes.setAlignItems(FlexComponent.Alignment.CENTER);
        navMes.setSpacing(false);
        VerticalLayout historico = new VerticalLayout(navMes, totaisMes);
        historico.setPadding(false);
        historico.setSpacing(false);
        HorizontalLayout cabecalhoGrid = new HorizontalLayout(historico, filtroStudio);
        cabecalhoGrid.setWidthFull();
        cabecalhoGrid.setAlignItems(FlexComponent.Alignment.BASELINE);
        cabecalhoGrid.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);

        Button lembreteRecibos = new Button("Lembrete de Recibos", VaadinIcon.FILE_TEXT_O.create(),
                e -> enviarLembreteRecibos());
        lembreteRecibos.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        lembreteRecibos.getElement().setAttribute("title",
                "Envia-me agora a lista dos recibos de subscrição por emitir (estúdios com \"Necessita recibo\"). "
                + "Também sai sozinho todos os dias 3 às 9h, depois de criar as faturas do mês.");
        acoes.add(lembreteRecibos);

        VerticalLayout tabFaturas = new VerticalLayout(cabecalhoGrid, criarGrid());
        tabFaturas.setPadding(false);
        tabFaturas.setSizeFull();

        mostrarInativos.addValueChangeListener(e -> atualizar());
        VerticalLayout tabEstudios = new VerticalLayout(mostrarInativos, criarGridEstudios());
        tabEstudios.setPadding(false);
        tabEstudios.setSizeFull();

        tabs = new TabSheet();
        tabs.setSizeFull();
        tabs.add("Estúdios", tabEstudios);
        tabs.add("Faturas", tabFaturas);

        add(titulo, resumo, acoes, tabs);
        atualizar();
    }

    private Grid<FaturaStudio> criarGrid() {
        grid = new Grid<>(FaturaStudio.class, false);
        grid.setSizeFull();
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);

        grid.addComponentColumn(f -> {
            if (f.getEstado() == FaturaStudio.Estado.PENDENTE || f.getEstado() == FaturaStudio.Estado.VENCIDA) {
                Button pagar = new Button("Marcar Paga", e -> {
                    f.setEstado(FaturaStudio.Estado.PAGA);
                    f.setDataPagamento(LocalDate.now(LISBOA));
                    faturaRepo.save(f);
                    atualizar();
                    Notification.show("Fatura marcada como paga")
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                });
                pagar.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_SMALL);
                return pagar;
            }
            return new Span(pt.studioflow.util.DataUtil.formatar(f.getDataPagamento()));
        }).setHeader("Pagamento").setAutoWidth(true);

        grid.addColumn(f -> f.getStudio().getNome()).setHeader("Estúdio").setFlexGrow(1).setSortable(true);
        grid.addColumn(f -> f.getPlano() != null ? f.getPlano().getNome() : "—").setHeader("Plano").setAutoWidth(true);
        grid.addColumn(BillingView::periodoCurto).setHeader("Período").setAutoWidth(true)
                .setComparator(FaturaStudio::getInicio);
        grid.addColumn(f -> String.format("%.2f €", f.getValor())).setHeader("Valor").setAutoWidth(true);
        grid.addColumn(f -> f.getAlunosAtivos() + " alunos").setHeader("Alunos").setAutoWidth(true);

        grid.addComponentColumn(f -> {
            String[] cfg = switch (f.getEstado()) {
                case PENDENTE -> new String[]{"#fff3e0","#E67E22","Pendente"};
                case PAGA     -> new String[]{"#e8f5e9","#27AE60","Paga"};
                case VENCIDA  -> new String[]{"#fce4ec","#C62828","Vencida"};
            };
            Span b = new Span(cfg[2]);
            b.getStyle().set("background",cfg[0]).set("color",cfg[1])
                    .set("padding","2px 8px").set("border-radius","10px")
                    .set("font-size","11px").set("font-weight","600");
            return b;
        }).setHeader("Estado").setAutoWidth(true);

        grid.addColumn(f -> pt.studioflow.util.DataUtil.formatar(f.getDataVencimento()))
                .setHeader("Vencimento").setAutoWidth(true);
        grid.addColumn(f -> f.getAvisoEnviadoEm() != null
                ? pt.studioflow.util.DataUtil.formatar(f.getAvisoEnviadoEm()) : "—")
                .setHeader("Aviso enviado").setAutoWidth(true);

        grid.addComponentColumn(this::celulaRecibo).setHeader("Recibo").setAutoWidth(true);

        grid.addComponentColumn(f -> {
            Button editar = iconButton(VaadinIcon.EDIT, "Editar fatura", () -> abrirEditor(f));
            Button aviso = iconButton(VaadinIcon.ENVELOPE, f.getAvisoEnviadoEm() != null
                    ? "Reenviar aviso de pagamento" : "Enviar aviso de pagamento", () -> confirmarEnvioAviso(f));
            aviso.setEnabled(f.getEstado() != FaturaStudio.Estado.PAGA);
            Button eliminar = iconButton(VaadinIcon.TRASH, "Eliminar fatura", () -> confirmarEliminar(f));
            eliminar.addThemeVariants(ButtonVariant.LUMO_ERROR);
            HorizontalLayout h = new HorizontalLayout(editar, aviso, eliminar);
            h.setSpacing(false);
            return h;
        }).setHeader("Ações").setAutoWidth(true).setFlexGrow(0);

        return grid;
    }

    private static Button iconButton(VaadinIcon icon, String titulo, Runnable acao) {
        Button b = new Button(icon.create(), e -> acao.run());
        b.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE, ButtonVariant.LUMO_SMALL);
        b.getElement().setAttribute("title", titulo);
        b.getElement().setAttribute("aria-label", titulo);
        b.getStyle().set("margin", "0 4px");
        return b;
    }

    private static String periodo(FaturaStudio f) {
        return AvisoPagamentoEstudioService.descricaoPeriodo(f);
    }

    private static String mesCurto(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.SHORT, PT) + " " + ym.getYear();
    }

    private static String periodoCurto(FaturaStudio f) {
        return f.isAnual() ? "Anual: " + mesCurto(f.getInicio()) + " – " + mesCurto(f.getFim()) : mesCurto(f.getInicio());
    }

    private static Span badge(String texto, String fundo, String cor) {
        Span b = new Span(texto);
        b.getStyle().set("background", fundo).set("color", cor)
                .set("padding", "2px 8px").set("border-radius", "10px")
                .set("font-size", "11px").set("font-weight", "600").set("white-space", "nowrap");
        return b;
    }

    private static Span badgeEstado(FaturaStudio.Estado e) {
        return switch (e) {
            case PENDENTE -> badge("Pendente", "#fff3e0", "#E67E22");
            case PAGA -> badge("Paga", "#e8f5e9", "#27AE60");
            case VENCIDA -> badge("Vencida", "#fce4ec", "#C62828");
        };
    }

    /**
     * Recibo: ícone para carregar o ficheiro (segue em anexo com o aviso), link para o
     * descarregar e remover; sem ficheiro, "Marcar emitido" nos estúdios que pedem recibo.
     */
    private com.vaadin.flow.component.Component celulaRecibo(FaturaStudio f) {
        return celulaRecibo(f, () -> { });
    }

    private com.vaadin.flow.component.Component celulaRecibo(FaturaStudio f, Runnable depois) {
        HorizontalLayout h = new HorizontalLayout();
        h.setSpacing(false);
        h.setAlignItems(FlexComponent.Alignment.CENTER);
        h.getStyle().set("gap", "2px");
        Runnable refrescar = () -> { atualizar(); depois.run(); };

        if (f.temReciboFicheiro()) {
            com.vaadin.flow.component.html.Anchor link = new com.vaadin.flow.component.html.Anchor(
                    new com.vaadin.flow.server.StreamResource(f.getReciboNome(), () -> new java.io.ByteArrayInputStream(
                            avisoPagamento.obterRecibo(f).map(r -> r.getDados()).orElse(new byte[0]))),
                    "");
            link.getElement().setAttribute("download", true);
            link.getElement().setAttribute("title", f.getReciboNome()
                    + (f.getAvisoEnviadoEm() == null ? " — segue em anexo com o aviso" : ""));
            link.add(VaadinIcon.FILE_TEXT_O.create());
            link.getStyle().set("color", "#27AE60").set("margin", "0 4px");
            h.add(link);
            Button remover = iconButton(VaadinIcon.CLOSE_SMALL, "Remover ficheiro do recibo", () -> {
                ConfirmDialog c = new ConfirmDialog("Remover recibo",
                        "Remover o ficheiro " + f.getReciboNome() + "? O recibo volta a ficar por emitir.",
                        "Remover", ev -> { avisoPagamento.removerRecibo(f); refrescar.run(); });
                c.setCancelable(true);
                c.setCancelText("Cancelar");
                c.setConfirmButtonTheme("error primary");
                c.open();
            });
            remover.addThemeVariants(ButtonVariant.LUMO_ERROR);
            h.add(remover);
            return h;
        }

        h.add(iconButton(VaadinIcon.UPLOAD, "Carregar recibo (segue em anexo com o aviso de pagamento)",
                () -> abrirUploadRecibo(f, refrescar)));
        if (f.getReciboEmitidoEm() != null) {
            Button b = new Button(pt.studioflow.util.DataUtil.formatar(f.getReciboEmitidoEm()), e -> {
                f.setReciboEmitidoEm(null);
                faturaRepo.save(f);
                refrescar.run();
            });
            b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY_INLINE, ButtonVariant.LUMO_SUCCESS);
            b.getElement().setAttribute("title", "Recibo emitido (sem ficheiro) — clicar para voltar a \"por emitir\"");
            h.add(b);
        } else if (f.getStudio().isBillingNecessitaRecibo()) {
            Button b = new Button("Marcar emitido", e -> {
                f.setReciboEmitidoEm(LocalDate.now(LISBOA));
                faturaRepo.save(f);
                refrescar.run();
            });
            b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST, ButtonVariant.LUMO_TERTIARY);
            b.getElement().setAttribute("title", "Recibo por emitir — marcar como emitido sem carregar ficheiro");
            h.add(b);
        }
        return h;
    }

    private void abrirUploadRecibo(FaturaStudio f, Runnable depois) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Recibo — " + f.getStudio().getNome() + ", " + periodo(f));
        d.setWidth("480px");
        com.vaadin.flow.component.upload.receivers.MemoryBuffer buffer =
                new com.vaadin.flow.component.upload.receivers.MemoryBuffer();
        com.vaadin.flow.component.upload.Upload upload = new com.vaadin.flow.component.upload.Upload(buffer);
        upload.setAcceptedFileTypes("application/pdf", ".pdf", "image/png", "image/jpeg", ".png", ".jpg", ".jpeg");
        upload.setMaxFiles(1);
        upload.setMaxFileSize(10 * 1024 * 1024);
        upload.setDropLabel(new Span("Largue aqui o PDF do recibo (máx. 10 MB)"));
        upload.addSucceededListener(e -> {
            try {
                byte[] dados = buffer.getInputStream().readAllBytes();
                avisoPagamento.guardarRecibo(f, e.getFileName(), e.getMIMEType(), dados);
                d.close();
                depois.run();
                Notification.show("Recibo carregado" + (f.getAvisoEnviadoEm() == null
                        ? " — segue em anexo com o aviso de pagamento" : ". O aviso já foi enviado: use \"Reenviar aviso\" para o mandar."))
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Falha ao guardar: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        upload.addFileRejectedListener(e -> Notification.show(e.getErrorMessage())
                .addThemeVariants(NotificationVariant.LUMO_ERROR));
        Span info = new Span("O ficheiro segue em anexo com o aviso de pagamento ("
                + String.format("%.2f €", f.getValor()) + ") enviado no dia 5, ou ao reenviar o aviso.");
        info.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
        d.add(new VerticalLayout(upload, info));
        d.getFooter().add(new Button("Cancelar", e -> d.close()));
        d.open();
    }

    // ---------------------------------------------------------------- Estúdios

    private Grid<Studio> criarGridEstudios() {
        gridEstudios = new Grid<>(Studio.class, false);
        gridEstudios.setSizeFull();
        gridEstudios.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);

        gridEstudios.addColumn(Studio::getNome).setHeader("Estúdio").setFlexGrow(1).setSortable(true)
                .setComparator(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER));
        gridEstudios.addComponentColumn(st -> {
            if (st.getPlano() == null) return badge("Sem plano", "#eceff1", "#607d8b");
            PlanoSubscricao p = st.getPlano();
            return badge(p.getNome(), p.getCor() != null ? p.getCor() : "#4A90E2", "white");
        }).setHeader("Plano").setAutoWidth(true);
        gridEstudios.addColumn(st -> st.getPlano() == null ? "—" : st.isBillingAnual()
                ? "Anual (renova em " + Month.of(AvisoPagamentoEstudioService.mesRenovacao(st))
                        .getDisplayName(TextStyle.FULL, PT) + ")" : "Mensal")
                .setHeader("Periodicidade").setAutoWidth(true);
        gridEstudios.addColumn(st -> st.getPlano() == null ? "—"
                : String.format("%.2f € /%s%s", AvisoPagamentoEstudioService.valorPeriodo(st),
                        st.isBillingAnual() ? "ano" : "mês", st.getBillingValor() != null ? " *" : ""))
                .setHeader("Valor").setAutoWidth(true);
        gridEstudios.addColumn(st -> pt.studioflow.util.DataUtil.formatar(st.getBillingInicio()))
                .setHeader("Início").setAutoWidth(true);
        gridEstudios.addComponentColumn(st -> st.isBillingNecessitaRecibo()
                ? badge("Sim", "#e3f2fd", "#1976D2") : new Span("Não")).setHeader("Recibo").setAutoWidth(true);
        gridEstudios.addComponentColumn(this::situacaoEstudio).setHeader("Situação").setAutoWidth(true);

        gridEstudios.addComponentColumn(st -> {
            Button cfg = iconButton(VaadinIcon.COG, "Configurar billing", () -> abrirConfigEstudio(st));
            Button hist = iconButton(VaadinIcon.CALENDAR, "Histórico mês a mês", () -> abrirHistorico(st));
            Button fat = iconButton(VaadinIcon.INVOICE, "Ver faturas", () -> {
                mesFaturas = null;
                filtroStudio.setValue(st);
                atualizar();
                tabs.setSelectedIndex(1);
            });
            HorizontalLayout h = new HorizontalLayout(cfg, hist, fat);
            h.setSpacing(false);
            return h;
        }).setHeader("Ações").setAutoWidth(true).setFlexGrow(0);
        gridEstudios.addItemDoubleClickListener(e -> abrirConfigEstudio(e.getItem()));
        return gridEstudios;
    }

    /** Em dia / N meses em falta / valor em dívida. */
    private com.vaadin.flow.component.Component situacaoEstudio(Studio st) {
        List<FaturaStudio> faturas = faturaRepo.findByStudioOrderByAnoDescMesDesc(st);
        double divida = faturas.stream().filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA)
                .mapToDouble(FaturaStudio::getValor).sum();
        long emFalta = st.getPlano() == null ? 0
                : avisoPagamento.historico(st).stream().filter(AvisoPagamentoEstudioService.LinhaMes::emFalta).count();
        HorizontalLayout h = new HorizontalLayout();
        h.setSpacing(false);
        h.getStyle().set("gap", "4px");
        if (divida > 0.004) h.add(badge(String.format("%.2f € por pagar", divida), "#fce4ec", "#C62828"));
        if (emFalta > 0) h.add(badge(emFalta + (emFalta == 1 ? " fatura em falta" : " faturas em falta"), "#fff3e0", "#E67E22"));
        if (h.getComponentCount() == 0) {
            if (st.getPlano() == null) h.add(new Span("—"));
            else h.add(badge("Em dia", "#e8f5e9", "#27AE60"));
        }
        return h;
    }

    private void abrirConfigEstudio(Studio st) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Billing — " + st.getNome());
        d.setWidth("620px");

        ComboBox<PlanoSubscricao> plano = new ComboBox<>("Plano");
        List<PlanoSubscricao> planos = new ArrayList<>(planoRepo.findAll().stream()
                .filter(p -> p.isAtivo() || (st.getPlano() != null && Objects.equals(p.getId(), st.getPlano().getId())))
                .toList());
        plano.setItems(planos);
        plano.setItemLabelGenerator(p -> p.getNome() + String.format(" (%.2f €/mês · %.2f €/ano)",
                p.getPrecoMensal(), p.getPrecoAnualEfetivo()));
        plano.setPlaceholder("Sem plano (não fatura)");
        plano.setClearButtonVisible(true);
        planos.stream().filter(p -> st.getPlano() != null && Objects.equals(p.getId(), st.getPlano().getId()))
                .findFirst().ifPresent(plano::setValue);

        Select<String> periodicidade = new Select<>();
        periodicidade.setLabel("Periodicidade");
        periodicidade.setItems("MENSAL", "ANUAL");
        periodicidade.setItemLabelGenerator(v -> "ANUAL".equals(v) ? "Anual" : "Mensal");
        periodicidade.setValue(st.getBillingPeriodicidade());

        DatePicker inicio = new DatePicker("Início da faturação");
        inicio.setLocale(new Locale("pt", "PT"));
        inicio.setValue(st.getBillingInicio());
        inicio.setHelperText("Nos anuais, o mês de início é o mês de renovação.");

        NumberField valor = new NumberField("Valor personalizado (€)");
        valor.setMin(0);
        valor.setStep(0.01);
        valor.setClearButtonVisible(true);
        valor.setValue(st.getBillingValor());
        Runnable atualizarPlaceholder = () -> {
            PlanoSubscricao p = plano.getValue();
            boolean anual = "ANUAL".equals(periodicidade.getValue());
            valor.setPlaceholder(p == null ? "" : String.format("%.2f (preço do plano)",
                    anual ? p.getPrecoAnualEfetivo() : p.getPrecoMensal()));
            valor.setHelperText(anual ? "Por ano. Vazio = preço anual do plano." : "Por mês. Vazio = preço mensal do plano.");
        };
        atualizarPlaceholder.run();
        plano.addValueChangeListener(e -> {
            atualizarPlaceholder.run();
            if (e.getValue() != null && inicio.getValue() == null) {
                inicio.setValue(YearMonth.now(LISBOA).atDay(1));
            }
        });
        periodicidade.addValueChangeListener(e -> atualizarPlaceholder.run());

        Checkbox recibo = new Checkbox("Necessita recibo");
        recibo.setValue(st.isBillingNecessitaRecibo());
        recibo.setTooltipText("Entra no lembrete do dia 3 com os recibos a emitir; o recibo carregado segue com o aviso do dia 5.");
        TextField nif = new TextField("NIF (para o recibo)");
        nif.setValue(st.getBillingNif() != null ? st.getBillingNif() : "");
        nif.setVisible(recibo.getValue());
        recibo.addValueChangeListener(e -> nif.setVisible(e.getValue()));

        TextArea notas = new TextArea("Notas internas");
        notas.setValue(st.getBillingNotas() != null ? st.getBillingNotas() : "");
        notas.setMaxHeight("140px");

        Span info = new Span("Email de contacto (avisos): " + (st.getEmailContacto() != null && !st.getEmailContacto().isBlank()
                ? st.getEmailContacto() : "— sem email, não recebe avisos"));
        info.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");

        FormLayout form = new FormLayout(plano, periodicidade, inicio, valor, recibo, nif, notas);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("440px", 2));
        form.setColspan(plano, 2);
        form.setColspan(notas, 2);
        d.add(form, info);

        Button guardar = new Button("Guardar", e -> {
            boolean anual = "ANUAL".equals(periodicidade.getValue());
            if (plano.getValue() != null && anual && inicio.getValue() == null) {
                Notification.show("Indique o início: define o mês de renovação da anuidade")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            boolean tinhaPlano = st.getPlano() != null;
            st.setPlano(plano.getValue());
            st.setBillingPeriodicidade(anual ? "ANUAL" : "MENSAL");
            st.setBillingInicio(inicio.getValue());
            st.setBillingValor(valor.getValue() != null ? Math.round(valor.getValue() * 100) / 100.0 : null);
            st.setBillingNecessitaRecibo(recibo.getValue());
            st.setBillingNif(nif.getValue().isBlank() ? null : nif.getValue().trim());
            st.setBillingNotas(notas.getValue().isBlank() ? null : notas.getValue().trim());
            studioRepo.save(st);
            d.close();
            atualizar();
            Notification.show(tinhaPlano && st.getPlano() == null
                    ? "Plano retirado a " + st.getNome() + " — deixa de ter faturas e avisos"
                    : "Billing de " + st.getNome() + " guardado")
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        guardar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button historico = new Button("Histórico", VaadinIcon.CALENDAR.create(), e -> { d.close(); abrirHistorico(st); });
        historico.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        d.getFooter().add(historico, new Button("Cancelar", e -> d.close()), guardar);
        d.open();
    }

    /** Histórico mês a mês: cada mês com a fatura que o cobre, ou "em falta" com botão para gerar. */
    private void abrirHistorico(Studio st) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Histórico de billing — " + st.getNome());
        d.setWidth("860px");
        d.setHeight("80vh");

        Grid<AvisoPagamentoEstudioService.LinhaMes> g = new Grid<>();
        g.setSizeFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);
        Runnable recarregar = () -> g.setItems(avisoPagamento.historico(st));

        g.addColumn(l -> capitalizar(l.mes().getMonth().getDisplayName(TextStyle.FULL, PT)) + " " + l.mes().getYear())
                .setHeader("Mês").setAutoWidth(true);
        g.addComponentColumn(l -> {
            if (l.fatura() != null) {
                if (!l.fatura().isAnual()) return badgeEstado(l.fatura().getEstado());
                HorizontalLayout h = new HorizontalLayout(badgeEstado(l.fatura().getEstado()),
                        new Span(l.inicioDaFatura() ? "Anuidade" : "↳ coberto pela anuidade de " + mesCurto(l.fatura().getInicio())));
                h.setAlignItems(FlexComponent.Alignment.CENTER);
                h.getStyle().set("gap", "6px").set("font-size", "12px");
                return h;
            }
            if (l.emFalta()) return badge("Sem fatura", "#fff3e0", "#E67E22");
            return new Span("—");
        }).setHeader("Situação").setAutoWidth(true);
        g.addColumn(l -> l.fatura() != null && l.inicioDaFatura() ? String.format("%.2f €", l.fatura().getValor()) : "")
                .setHeader("Valor").setAutoWidth(true);
        g.addColumn(l -> l.fatura() != null && l.inicioDaFatura() && l.fatura().getDataPagamento() != null
                ? pt.studioflow.util.DataUtil.formatar(l.fatura().getDataPagamento()) : "")
                .setHeader("Paga em").setAutoWidth(true);
        g.addColumn(l -> l.fatura() != null && l.inicioDaFatura() && l.fatura().getAvisoEnviadoEm() != null
                ? pt.studioflow.util.DataUtil.formatar(l.fatura().getAvisoEnviadoEm().toLocalDate()) : "")
                .setHeader("Aviso").setAutoWidth(true);
        g.addComponentColumn(l -> l.fatura() != null && l.inicioDaFatura() ? celulaRecibo(l.fatura(), recarregar) : new Span(""))
                .setHeader("Recibo").setAutoWidth(true);
        g.addComponentColumn(l -> {
            HorizontalLayout h = new HorizontalLayout();
            h.setSpacing(false);
            FaturaStudio f = l.fatura();
            if (f != null && l.inicioDaFatura()) {
                if (f.getEstado() != FaturaStudio.Estado.PAGA) {
                    h.add(iconButton(VaadinIcon.CHECK, "Marcar paga", () -> {
                        f.setEstado(FaturaStudio.Estado.PAGA);
                        f.setDataPagamento(LocalDate.now(LISBOA));
                        faturaRepo.save(f);
                        recarregar.run();
                        atualizar();
                    }));
                }
                h.add(iconButton(VaadinIcon.EDIT, "Editar fatura", () -> abrirEditor(f, () -> { recarregar.run(); })));
            } else if (f == null && st.getPlano() != null) {
                Button gerar = new Button(l.emFalta() ? "Gerar fatura" : "Gerar", VaadinIcon.PLUS.create(), e -> {
                    faturaRepo.save(avisoPagamento.novaFatura(st, l.mes()));
                    recarregar.run();
                    atualizar();
                    Notification.show("Fatura de " + mesCurto(l.mes()) + " criada (sem aviso enviado)")
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                });
                gerar.addThemeVariants(ButtonVariant.LUMO_SMALL, l.emFalta() ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
                h.add(gerar);
            }
            return h;
        }).setHeader("Ações").setAutoWidth(true).setFlexGrow(0);
        recarregar.run();

        Span legenda = new Span(st.getPlano() == null ? "Sem plano: não são esperadas faturas."
                : (st.isBillingAnual() ? "Anual" : "Mensal") + " · "
                + String.format("%.2f €", AvisoPagamentoEstudioService.valorPeriodo(st))
                + (st.getBillingInicio() != null ? " · desde " + pt.studioflow.util.DataUtil.formatar(st.getBillingInicio()) : "")
                + ". \"Gerar\" cria a fatura com o valor atual, sem enviar aviso.");
        legenda.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");

        VerticalLayout conteudo = new VerticalLayout(legenda, g);
        conteudo.setPadding(false);
        conteudo.setSizeFull();
        d.add(conteudo);
        d.getFooter().add(new Button("Fechar", e -> d.close()));
        d.open();
    }

    private static String capitalizar(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void enviarLembreteRecibos() {
        try {
            int n = avisoPagamento.enviarLembreteRecibos();
            Notification.show(n == 0 ? "Não há recibos por emitir — nada enviado"
                    : "Lembrete enviado (" + n + (n == 1 ? " recibo" : " recibos") + " por emitir)")
                    .addThemeVariants(n == 0 ? NotificationVariant.LUMO_CONTRAST : NotificationVariant.LUMO_SUCCESS);
        } catch (Exception ex) {
            Notification.show("Falha ao enviar: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void abrirEditor(FaturaStudio f) {
        abrirEditor(f, () -> { });
    }

    private void abrirEditor(FaturaStudio f, Runnable depois) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Editar fatura — " + f.getStudio().getNome());
        d.setWidth("520px");

        ComboBox<PlanoSubscricao> plano = new ComboBox<>("Plano");
        List<PlanoSubscricao> planos = new java.util.ArrayList<>(planoRepo.findAll());
        if (f.getPlano() != null && planos.stream().noneMatch(p -> Objects.equals(p.getId(), f.getPlano().getId()))) {
            planos.add(f.getPlano());
        }
        plano.setItems(planos);
        plano.setItemLabelGenerator(p -> p.getNome() + " (" + String.format("%.2f €", p.getPrecoMensal()) + ")");
        planos.stream().filter(p -> f.getPlano() != null && Objects.equals(p.getId(), f.getPlano().getId()))
                .findFirst().ifPresent(plano::setValue);
        plano.setClearButtonVisible(true);

        NumberField valor = new NumberField("Valor (€)");
        valor.setValue(f.getValor());
        valor.setMin(0);
        valor.setStep(0.01);
        valor.setRequiredIndicatorVisible(true);
        Select<String> periodicidade = new Select<>();
        periodicidade.setLabel("Periodicidade");
        periodicidade.setItems("MENSAL", "ANUAL");
        periodicidade.setItemLabelGenerator(v -> "ANUAL".equals(v) ? "Anual (12 meses)" : "Mensal");
        periodicidade.setValue(f.getPeriodicidade());
        plano.addValueChangeListener(e -> {
            if (e.isFromClient() && e.getValue() != null) valor.setValue("ANUAL".equals(periodicidade.getValue())
                    ? e.getValue().getPrecoAnualEfetivo() : e.getValue().getPrecoMensal());
        });

        Select<Integer> mes = new Select<>();
        mes.setLabel("Mês");
        mes.setItems(IntStream.rangeClosed(1, 12).boxed().toList());
        mes.setItemLabelGenerator(m -> Month.of(m).getDisplayName(TextStyle.FULL, new Locale("pt")));
        mes.setValue(f.getMes());
        IntegerField ano = new IntegerField("Ano");
        ano.setValue(f.getAno());
        ano.setMin(2020);
        ano.setMax(2100);

        IntegerField alunos = new IntegerField("Alunos ativos");
        alunos.setValue(f.getAlunosAtivos());
        alunos.setMin(0);

        DatePicker vencimento = new DatePicker("Vencimento");
        vencimento.setValue(f.getDataVencimento());
        Select<FaturaStudio.Estado> estado = new Select<>();
        estado.setLabel("Estado");
        estado.setItems(FaturaStudio.Estado.values());
        estado.setItemLabelGenerator(e -> switch (e) {
            case PENDENTE -> "Pendente";
            case PAGA -> "Paga";
            case VENCIDA -> "Vencida";
        });
        estado.setValue(f.getEstado());
        DatePicker pagamento = new DatePicker("Data de pagamento");
        pagamento.setValue(f.getDataPagamento());
        pagamento.setEnabled(f.getEstado() == FaturaStudio.Estado.PAGA);
        estado.addValueChangeListener(e -> {
            boolean paga = e.getValue() == FaturaStudio.Estado.PAGA;
            pagamento.setEnabled(paga);
            if (paga && pagamento.getValue() == null) pagamento.setValue(LocalDate.now(LISBOA));
            if (!paga) pagamento.clear();
        });

        for (var c : List.of(vencimento, pagamento)) c.setLocale(new Locale("pt", "PT"));

        FormLayout form = new FormLayout(plano, valor, periodicidade, alunos, mes, ano, estado, vencimento, pagamento);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("400px", 2));
        d.add(form);

        Button cancelar = new Button("Cancelar", e -> d.close());
        Button guardar = new Button("Guardar", e -> {
            if (valor.getValue() == null || valor.getValue() < 0 || mes.getValue() == null
                    || ano.getValue() == null || ano.isInvalid()) {
                Notification.show("Preencha o valor, o mês e o ano").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            boolean mudouPeriodo = mes.getValue() != f.getMes() || ano.getValue() != f.getAno();
            if (mudouPeriodo && faturaRepo.findByStudioAndAnoAndMes(f.getStudio(), ano.getValue(), mes.getValue())
                    .filter(o -> !Objects.equals(o.getId(), f.getId())).isPresent()) {
                Notification.show("Este estúdio já tem uma fatura para esse mês")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            f.setPlano(plano.getValue());
            f.setPeriodicidade(periodicidade.getValue());
            f.setValor(Math.round(valor.getValue() * 100) / 100.0);
            f.setMes(mes.getValue());
            f.setAno(ano.getValue());
            f.setAlunosAtivos(alunos.getValue() != null ? alunos.getValue() : 0);
            f.setDataVencimento(vencimento.getValue());
            f.setEstado(estado.getValue());
            f.setDataPagamento(estado.getValue() == FaturaStudio.Estado.PAGA ? pagamento.getValue() : null);
            faturaRepo.save(f);
            d.close();
            atualizar();
            depois.run();
            Notification.show("Fatura atualizada").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        guardar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancelar, guardar);
        d.open();
    }

    private void confirmarEliminar(FaturaStudio f) {
        ConfirmDialog c = new ConfirmDialog();
        c.setHeader("Eliminar fatura");
        c.setText("Eliminar a fatura de " + periodo(f) + " de " + f.getStudio().getNome() + " ("
                + String.format("%.2f €", f.getValor()) + ")? Esta ação não pode ser desfeita.");
        c.setCancelable(true);
        c.setCancelText("Cancelar");
        c.setConfirmText("Eliminar");
        c.setConfirmButtonTheme("error primary");
        c.addConfirmListener(e -> {
            avisoPagamento.eliminarFatura(f);
            atualizar();
            Notification.show("Fatura eliminada").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        c.open();
    }

    private void confirmarEnvioAviso(FaturaStudio f) {
        String email = f.getStudio().getEmailContacto();
        if (email == null || email.isBlank()) {
            Notification.show(f.getStudio().getNome() + " não tem email de contacto")
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }
        ConfirmDialog c = new ConfirmDialog();
        c.setHeader(f.getAvisoEnviadoEm() != null ? "Reenviar aviso de pagamento" : "Enviar aviso de pagamento");
        c.setText("Enviar o aviso de " + periodo(f) + " (" + String.format("%.2f €", f.getValor())
                + ") para " + email.trim() + "?"
                + (f.temReciboFicheiro() ? " Leva em anexo o recibo " + f.getReciboNome() + "." : "")
                + (f.getAvisoEnviadoEm() != null
                    ? " Já foi enviado a " + pt.studioflow.util.DataUtil.formatar(f.getAvisoEnviadoEm()) + "." : ""));
        c.setCancelable(true);
        c.setCancelText("Cancelar");
        c.setConfirmText("Enviar");
        c.addConfirmListener(e -> {
            try {
                avisoPagamento.enviarAviso(f);
                atualizar();
                Notification.show("Aviso enviado para " + email.trim())
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Falha ao enviar: " + ex.getMessage())
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        c.open();
    }

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = new Locale("pt", "PT");

    private void gerarFaturasMesAtual() {
        YearMonth periodo = YearMonth.now(LISBOA);
        int geradas = 0;

        for (Studio studio : studioRepo.findAll().stream().filter(Studio::isAtivo).toList()) {
            if (studio.getPlano() == null) continue;
            // Não gerar se já existe para este mês, ou se não é mês de fatura (anuais fora da renovação)
            if (faturaRepo.findByStudioAndAnoAndMes(studio, periodo.getYear(), periodo.getMonthValue()).isPresent()) continue;
            if (!avisoPagamento.deveFaturar(studio, periodo)) continue;
            faturaRepo.save(avisoPagamento.novaFatura(studio, periodo));
            geradas++;
        }

        atualizar();
        Notification.show(geradas > 0
                ? "Geradas " + geradas + " faturas para " + periodo.getMonth().getDisplayName(TextStyle.FULL, new Locale("pt")) + " " + periodo.getYear()
                : "Nenhuma fatura a gerar este mês (já existem, ou anuais fora do mês de renovação)")
                .addThemeVariants(geradas > 0 ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_CONTRAST);
    }

    private void enviarAvisos() {
        AvisoPagamentoEstudioService.Resultado r = avisoPagamento.gerarEEnviar(YearMonth.now(LISBOA));
        atualizar();
        Notification.show(r.avisosEnviados() + " avisos enviados, " + r.faturasCriadas() + " faturas criadas"
                + (r.falhas() > 0 ? ", " + r.falhas() + " falhas (ver logs)" : ""))
                .addThemeVariants(r.falhas() > 0 ? NotificationVariant.LUMO_ERROR : NotificationVariant.LUMO_SUCCESS);
    }

    /**
     * Teste do aviso de pagamento: escolhe o estúdio, o email e (opcional) um recibo de
     * teste. Usa a fatura do mês do estúdio, se existir (com o recibo carregado), ou uma
     * simulada. Não grava nada nem envia ao estúdio.
     */
    private void mudarMes(int delta) {
        mesFaturas = (mesFaturas != null ? mesFaturas : YearMonth.now(LISBOA)).plusMonths(delta);
        atualizar();
    }

    private void abrirExemplo() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Testar aviso de pagamento");
        d.setWidth("520px");
        YearMonth periodo = YearMonth.now(LISBOA);

        ComboBox<Studio> studio = new ComboBox<>("Estúdio");
        List<Studio> comPlano = studioRepo.findAll().stream().filter(st -> st.isAtivo() && st.getPlano() != null)
                .sorted(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER)).toList();
        studio.setItems(comPlano);
        studio.setItemLabelGenerator(st -> st.getNome() + (st.isBillingAnual() ? " (anual)" : ""));
        studio.setWidthFull();
        if (!comPlano.isEmpty()) studio.setValue(comPlano.get(0));

        com.vaadin.flow.component.textfield.EmailField para = new com.vaadin.flow.component.textfield.EmailField("Enviar para");
        para.setValue("dfc.daniel@gmail.com");
        para.setWidthFull();

        Span estadoFatura = new Span();
        estadoFatura.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
        Runnable descrever = () -> {
            Studio st = studio.getValue();
            if (st == null) { estadoFatura.setText(""); return; }
            FaturaStudio f = faturaRepo.findByStudioAndAnoAndMes(st, periodo.getYear(), periodo.getMonthValue()).orElse(null);
            estadoFatura.setText(f == null
                    ? "Sem fatura este mês: o exemplo usa uma fatura simulada de " + String.format("%.2f €", AvisoPagamentoEstudioService.valorPeriodo(st)) + "."
                    : "Usa a fatura de " + periodo(f) + " (" + String.format("%.2f €", f.getValor()) + ")"
                      + (f.temReciboFicheiro() ? ", com o recibo carregado " + f.getReciboNome() + "." : ", sem recibo carregado."));
        };
        studio.addValueChangeListener(e -> descrever.run());
        descrever.run();

        AvisoPagamentoEstudioService.Anexo[] anexo = new AvisoPagamentoEstudioService.Anexo[1];
        com.vaadin.flow.component.upload.receivers.MemoryBuffer buffer =
                new com.vaadin.flow.component.upload.receivers.MemoryBuffer();
        com.vaadin.flow.component.upload.Upload upload = new com.vaadin.flow.component.upload.Upload(buffer);
        upload.setAcceptedFileTypes("application/pdf", ".pdf", "image/png", "image/jpeg", ".png", ".jpg", ".jpeg");
        upload.setMaxFiles(1);
        upload.setMaxFileSize(10 * 1024 * 1024);
        upload.setDropLabel(new Span("Recibo de teste (opcional, não é gravado)"));
        upload.addSucceededListener(e -> {
            try {
                anexo[0] = new AvisoPagamentoEstudioService.Anexo(e.getFileName(), e.getMIMEType(),
                        buffer.getInputStream().readAllBytes());
            } catch (java.io.IOException ex) {
                Notification.show("Falha ao ler o ficheiro").addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        upload.addFileRemovedListener(e -> anexo[0] = null);

        d.add(new VerticalLayout(studio, estadoFatura, para, upload));
        Button enviar = new Button("Enviar teste", VaadinIcon.PAPERPLANE.create(), e -> {
            Studio st = studio.getValue();
            if (st == null || para.isEmpty() || para.isInvalid()) {
                Notification.show("Escolha o estúdio e um email válido").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                FaturaStudio f = faturaRepo.findByStudioAndAnoAndMes(st, periodo.getYear(), periodo.getMonthValue())
                        .orElseGet(() -> avisoPagamento.novaFatura(st, periodo));
                avisoPagamento.enviarExemplo(f, para.getValue().trim(), anexo[0]);
                d.close();
                Notification.show("Exemplo (" + st.getNome() + ") enviado para " + para.getValue().trim())
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Falha ao enviar: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        enviar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancelar", e -> d.close()), enviar);
        d.open();
    }

    private void atualizar() {
        Studio filtro = filtroStudio.getValue();
        List<FaturaStudio> lista = filtro != null
                ? faturaRepo.findByStudioOrderByAnoDescMesDesc(filtro)
                : faturaRepo.findAllByOrderByAnoDescMesDesc();
        if (mesFaturas != null) {
            YearMonth m = mesFaturas;
            lista = lista.stream().filter(f -> f.cobre(m))
                    .sorted(Comparator.comparing((FaturaStudio f) -> f.getStudio().getNome(), String.CASE_INSENSITIVE_ORDER))
                    .toList();
            rotuloMes.setText(capitalizar(m.getMonth().getDisplayName(TextStyle.FULL, PT)) + " " + m.getYear());
        } else {
            rotuloMes.setText("Todos os meses");
        }
        // totais: só faturas que começam no mês (uma anuidade conta no mês em que é emitida)
        List<FaturaStudio> doMes = mesFaturas == null ? lista
                : lista.stream().filter(f -> f.getInicio().equals(mesFaturas)).toList();
        double faturado = doMes.stream().mapToDouble(FaturaStudio::getValor).sum();
        double pago = doMes.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA)
                .mapToDouble(FaturaStudio::getValor).sum();
        long cobertasAnuais = lista.size() - doMes.size();
        totaisMes.setText(String.format("%d %s · Faturado %.2f € · Pago %.2f € · Por pagar %.2f €",
                doMes.size(), doMes.size() == 1 ? "fatura" : "faturas", faturado, pago, faturado - pago)
                + (cobertasAnuais > 0 ? " · + " + cobertasAnuais + " coberto(s) por anuidade" : ""));
        grid.setItems(lista);

        List<Studio> estudios = studioRepo.findAll().stream()
                .filter(st -> mostrarInativos.getValue() || st.isAtivo())
                .sorted(Comparator.comparing((Studio st) -> st.getPlano() == null)
                        .thenComparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER))
                .toList();
        gridEstudios.setItems(estudios);

        List<FaturaStudio> porPagar = faturaRepo.findAllByOrderByAnoDescMesDesc().stream()
                .filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA).toList();
        double totalPendente = porPagar.stream().mapToDouble(FaturaStudio::getValor).sum();
        List<Studio> comPlano = studioRepo.findAll().stream().filter(st -> st.isAtivo() && st.getPlano() != null).toList();
        double mrr = comPlano.stream().mapToDouble(st -> AvisoPagamentoEstudioService.valorPeriodo(st)
                / (st.isBillingAnual() ? 12 : 1)).sum();
        resumo.removeAll();
        resumo.add(
            resumoCard("Faturas por Pagar", String.valueOf(porPagar.size()), "#E67E22"),
            resumoCard("Valor por Pagar", String.format("%.2f €", totalPendente), "#E74C3C"),
            resumoCard("Estúdios com Plano", comPlano.size() + " (" + comPlano.stream().filter(Studio::isBillingAnual).count()
                    + " anuais)", "#1976D2"),
            resumoCard("Receita Mensal Média", String.format("%.2f €", mrr), "#27AE60"),
            resumoCard("Recibos por Emitir", String.valueOf(avisoPagamento.recibosPorEmitir().size()), "#8E44AD")
        );
    }

    private VerticalLayout resumoCard(String label, String valor, String cor) {
        Span v = new Span(valor);
        v.getStyle().set("font-size", "24px").set("font-weight", "700").set("color", cor);
        Span l = new Span(label);
        l.getStyle().set("font-size", "11px").set("color", "var(--cf-text-tertiary)").set("text-transform", "uppercase");
        VerticalLayout card = new VerticalLayout(v, l);
        card.setAlignItems(FlexComponent.Alignment.CENTER);
        card.setSpacing(false);
        card.setPadding(true);
        card.getStyle()
                .set("background", "var(--cf-surface)").set("border-radius", "12px")
                .set("box-shadow", "var(--cf-shadow-sm)").set("min-width", "140px");
        return card;
    }
}
