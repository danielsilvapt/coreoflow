package pt.studioflow.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.checkbox.CheckboxGroupVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.tabs.TabSheetVariant;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MemoryBuffer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.textfield.NumberField;
import pt.studioflow.model.CampoAluno;
import pt.studioflow.model.DashboardCard;
import pt.studioflow.model.Idioma;
import pt.studioflow.model.Studio;
import pt.studioflow.model.StudioModulo;
import pt.studioflow.service.LogoUploadService;
import pt.studioflow.service.StudioRemocaoService;
import pt.studioflow.service.StudioService;
import pt.studioflow.service.TocOnlineApiService;
import pt.studioflow.view.component.ColorPickerField;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.UnorderedList;
import com.vaadin.flow.data.value.ValueChangeMode;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Vista de administração de estúdios (SUPERADMIN only).
 */
@Route(value = "admin/studios", layout = MainLayout.class)
@PageTitle("Gestão de Estúdios | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class StudioAdminView extends VerticalLayout {

    private final StudioService studioService;
    private final LogoUploadService logoUploadService;
    private final TocOnlineApiService tocOnlineApiService;
    private final StudioRemocaoService studioRemocaoService;
    private final pt.studioflow.service.VendusApiService vendusApiService;
    private final pt.studioflow.service.ImpersonacaoService impersonacaoService;
    private final Grid<Studio> grid = new Grid<>(Studio.class, false);

    public StudioAdminView(StudioService studioService, LogoUploadService logoUploadService,
            TocOnlineApiService tocOnlineApiService, StudioRemocaoService studioRemocaoService,
            pt.studioflow.service.VendusApiService vendusApiService,
            pt.studioflow.service.ImpersonacaoService impersonacaoService) {
        this.impersonacaoService = impersonacaoService;
        this.studioService = studioService;
        this.logoUploadService = logoUploadService;
        this.tocOnlineApiService = tocOnlineApiService;
        this.studioRemocaoService = studioRemocaoService;
        this.vendusApiService = vendusApiService;
        setSizeFull();
        setPadding(false);
        addClassName("cf-page");

        ViewUtils.injetarEstiloBotoesAcao();
        H2 titulo = new H2("Gestão de Estúdios");
        titulo.getStyle().set("margin-top", "0");

        Button btnNovo = new Button("Novo Estúdio", VaadinIcon.PLUS.create());
        btnNovo.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        btnNovo.addClickListener(e -> abrirFormulario(new Studio()));

        HorizontalLayout toolbar = new HorizontalLayout(titulo, btnNovo);
        toolbar.setWidthFull();
        toolbar.setAlignItems(Alignment.CENTER);
        toolbar.setJustifyContentMode(JustifyContentMode.BETWEEN);

        configurarGrid();
        add(toolbar, grid);
        carregarDados();
    }

    private void configurarGrid() {
        grid.addComponentColumn(studio -> {
            Button edit = ViewUtils.botaoEditar(e -> abrirFormulario(studio));

            Button toggle = ViewUtils.botaoAcao(studio.isAtivo() ? VaadinIcon.PAUSE : VaadinIcon.PLAY, "btn-neutral",
                    studio.isAtivo() ? "Desativar" : "Ativar", e -> {
                        studio.setAtivo(!studio.isAtivo());
                        studioService.save(studio);
                        carregarDados();
                    });

            Button eliminar = ViewUtils.botaoEliminar(e -> confirmarRemocao(studio));

            Button verComo = ViewUtils.botaoAcao(VaadinIcon.EYE, "btn-neutral", "Ver como o estúdio (admin)", e -> verComo(studio));
            verComo.setEnabled(studio.isAtivo());

            return new HorizontalLayout(edit, verComo, toggle, eliminar);
        }).setHeader("Ações").setWidth("200px").setFlexGrow(0);

        grid.addColumn(Studio::getId).setHeader("ID").setWidth("60px").setFlexGrow(0);

        grid.addComponentColumn(studio -> {
            if (studio.getLogoPath() != null && !studio.getLogoPath().isBlank()) {
                Image img = new Image(pt.studioflow.util.LogoUrl.comVersao(studio.getLogoPath()), studio.getNome());
                img.setHeight("32px");
                img.getStyle().set("object-fit", "contain");
                return img;
            }
            return new Span("—");
        }).setHeader("Logo").setWidth("80px").setFlexGrow(0);

        grid.addColumn(Studio::getNome).setHeader("Nome").setFlexGrow(2);
        grid.addColumn(Studio::getSlug).setHeader("Slug (login)").setFlexGrow(1);
        grid.addColumn(Studio::getEmailContacto).setHeader("Email").setFlexGrow(2);

        grid.addComponentColumn(studio -> {
            Span badge = new Span(studio.isAtivo() ? "Ativo" : "Inativo");
            badge.getStyle()
                    .set("background", studio.isAtivo() ? "#27AE60" : "#E74C3C")
                    .set("color", "white")
                    .set("padding", "2px 10px")
                    .set("border-radius", "12px")
                    .set("font-size", "12px");
            return badge;
        }).setHeader("Estado").setWidth("100px").setFlexGrow(0);

        grid.addComponentColumn(studio -> {
            Span badge = new Span(studio.isEnviarEmails() ? "Emails ON" : "Emails OFF");
            badge.getStyle()
                    .set("background", studio.isEnviarEmails() ? "#27AE60" : "#E74C3C")
                    .set("color", "white")
                    .set("padding", "2px 10px")
                    .set("border-radius", "12px")
                    .set("font-size", "12px");
            return badge;
        }).setHeader("Emails").setWidth("110px").setFlexGrow(0);

        grid.setSizeFull();
    }

    /** Entra na app como o admin do estúdio, para dar suporte a ver exatamente o que ele vê. */
    private void verComo(Studio studio) {
        var admin = impersonacaoService.adminDoEstudio(studio);
        if (admin.isEmpty()) {
            Notification.show(studio.getNome() + " não tem nenhum utilizador admin.", 4000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }
        com.vaadin.flow.component.confirmdialog.ConfirmDialog c = new com.vaadin.flow.component.confirmdialog.ConfirmDialog();
        c.setHeader("Ver como " + studio.getNome() + "?");
        c.setText("Vai navegar como " + admin.get().getUsername() + " (admin do estúdio), com os mesmos dados e "
                + "permissões. Tudo o que alterar fica registado na auditoria em seu nome. Para voltar, use o botão "
                + "\"Voltar ao superadmin\" no topo.");
        c.setCancelable(true);
        c.setCancelText("Cancelar");
        c.setConfirmText("Ver como o estúdio");
        c.addConfirmListener(ev -> {
            try {
                impersonacaoService.entrar(studio);
                getUI().ifPresent(ui -> ui.getPage().setLocation("/dashboard"));
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        c.open();
    }

    private void carregarDados() {
        grid.setItems(studioService.findAll());
    }

    /**
     * Remoção definitiva: só para estúdios inativos, mostra o que vai ser apagado e
     * exige escrever o slug para confirmar.
     */
    private void confirmarRemocao(Studio studio) {
        if (studio.isAtivo()) {
            Notification.show("Desative o estúdio antes de o remover.", 4000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }

        Map<String, Long> contagens;
        try {
            contagens = studioRemocaoService.contarDados(studio.getId());
        } catch (IllegalStateException ex) {
            Notification.show(ex.getMessage(), 8000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Remover estúdio \"" + studio.getNome() + "\"");
        dialog.setWidth("520px");

        Paragraph aviso = new Paragraph("Esta ação é definitiva e não pode ser desfeita. Serão apagados "
                + "o estúdio e todos os seus dados:");
        aviso.getStyle().set("color", "var(--lumo-error-text-color)").set("font-weight", "600");

        UnorderedList lista = new UnorderedList();
        contagens.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .forEach(c -> lista.add(new ListItem(c.getKey() + ": " + c.getValue())));
        lista.getStyle().set("max-height", "240px").set("overflow", "auto").set("font-size", "0.9rem");

        Paragraph nota = new Paragraph("Ficheiros externos (logótipo, vídeos e fotos no R2) não são apagados.");
        nota.getStyle().set("font-size", "0.85rem").set("color", "var(--lumo-secondary-text-color)");

        TextField confirmacao = new TextField("Escreva \"" + studio.getSlug() + "\" para confirmar");
        confirmacao.setWidthFull();

        Button remover = new Button("Remover definitivamente", e -> {
            try {
                Map<String, Long> apagadas = studioRemocaoService.remover(studio.getId());
                long total = apagadas.values().stream().mapToLong(Long::longValue).sum();
                dialog.close();
                carregarDados();
                Notification.show("Estúdio removido (" + total + " registos apagados).", 5000,
                        Notification.Position.BOTTOM_CENTER).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (IllegalStateException ex) {
                Notification.show(ex.getMessage(), 8000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        remover.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        remover.setEnabled(false);
        confirmacao.setValueChangeMode(ValueChangeMode.EAGER);
        confirmacao.addValueChangeListener(e -> remover.setEnabled(studio.getSlug().equals(e.getValue().trim())));

        dialog.add(new VerticalLayout(aviso, lista, nota, confirmacao));
        dialog.getFooter().add(new Button("Cancelar", e -> dialog.close()), remover);
        dialog.open();
    }

    private void atualizarEstadoTocOnline(Span destino, Studio studio) {
        destino.setText(studio.isTocOnlineLigado() ? "✅ Ligado" : "⚠️ Não ligado");
        destino.getStyle().set("font-size", "13px").set("font-weight", "600")
                .set("color", studio.isTocOnlineLigado() ? "var(--lumo-success-color)" : "var(--lumo-secondary-text-color)");
    }

    private void abrirFormulario(Studio studio) {
        Dialog dialog = new Dialog();
        dialog.setWidth("min(1120px, 96vw)");
        dialog.setHeight("min(860px, 92vh)");
        dialog.setMaxWidth("100%");
        dialog.addClassName("cf-studio-cfg-dialog");
        dialog.setHeaderTitle(studio.getId() == null ? "Novo Estúdio" : "Editar: " + studio.getNome());

        // --- Logotipo ---
        Image logoPreview = new Image();
        logoPreview.setHeight("56px");
        logoPreview.getStyle().set("object-fit", "contain").set("display",
                (studio.getLogoPath() != null && !studio.getLogoPath().isBlank()) ? "block" : "none");
        if (studio.getLogoPath() != null && !studio.getLogoPath().isBlank()) {
            logoPreview.setSrc(pt.studioflow.util.LogoUrl.comVersao(studio.getLogoPath()));
            logoPreview.setAlt(studio.getNome());
        }

        // Guardar o logo path temporariamente durante o upload
        final String[] pendingLogoPath = { studio.getLogoPath() };

        MemoryBuffer buffer = new MemoryBuffer();
        Upload upload = new Upload(buffer);
        upload.setAcceptedFileTypes("image/png", "image/jpeg", "image/jpg", "image/svg+xml");
        upload.setMaxFiles(1);
        upload.setMaxFileSize(2 * 1024 * 1024); // 2MB
        upload.setUploadButton(new Button("Escolher imagem"));
        upload.setDropLabel(new Span("ou arrastar aqui (PNG, JPG, SVG • máx 2MB)"));

        String slugParaUpload = (studio.getSlug() != null && !studio.getSlug().isBlank())
                ? studio.getSlug() : "studio-" + System.currentTimeMillis();

        upload.addSucceededListener(event -> {
            try {
                String path = logoUploadService.saveLogo(slugParaUpload, buffer.getInputStream(), event.getMIMEType());
                pendingLogoPath[0] = path;
                logoPreview.setSrc(path + "?t=" + System.currentTimeMillis());
                logoPreview.getStyle().set("display", "block");
                Notification.show("Logo carregado — guarda o estúdio para confirmar")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Erro ao guardar logo: " + ex.getMessage())
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        upload.addFileRejectedListener(event ->
                Notification.show("Ficheiro rejeitado: " + event.getErrorMessage())
                        .addThemeVariants(NotificationVariant.LUMO_ERROR));

        VerticalLayout logoSection = new VerticalLayout(logoPreview, upload);
        logoSection.setPadding(false);
        logoSection.setSpacing(false);
        logoSection.getStyle().set("gap", "8px");

        // --- Formulário principal ---
        FormLayout form = new FormLayout();
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("520px", 2));

        TextField nome = new TextField("Nome");
        nome.setValue(studio.getNome() != null ? studio.getNome() : "");
        nome.setRequired(true);

        TextField slug = new TextField("Slug (login)");
        slug.setValue(studio.getSlug() != null ? studio.getSlug() : "");
        slug.setHelperText("Ex: meuestudio — usado no formato slug:username para login");
        slug.setRequired(true);

        TextField email = new TextField("Email de Contacto");
        email.setValue(studio.getEmailContacto() != null ? studio.getEmailContacto() : "");

        ColorPickerField corPrimaria = new ColorPickerField("Cor Primária",
                studio.getCorPrimaria() != null ? studio.getCorPrimaria() : "#4A90E2");
        ColorPickerField corSecundaria = new ColorPickerField("Cor Secundária",
                studio.getCorSecundaria() != null ? studio.getCorSecundaria() : "#2D3436");

        TextField vendusApiKey = new TextField("Chave API Vendus");
        vendusApiKey.setValue(studio.getVendusApiKey() != null ? studio.getVendusApiKey() : "");

        TextField mollieApiKey = new TextField("Chave API Mollie (pagamentos online)");
        mollieApiKey.setValue(studio.getMollieApiKey() != null ? studio.getMollieApiKey() : "");
        mollieApiKey.setHelperText("Inscrições, renovações, mensalidades no portal e aulas avulso. Vazio = sem pagamento online (\"pagar no estúdio\").");

        NumberField checkinJanelaAntes = new NumberField("Checkin: minutos antes da aula");
        checkinJanelaAntes.setValue(studio.getCheckinJanelaAntesMin() != null
                ? studio.getCheckinJanelaAntesMin().doubleValue() : 5.0);
        checkinJanelaAntes.setMin(0);
        checkinJanelaAntes.setStep(1);

        NumberField checkinJanelaDepois = new NumberField("Checkin: minutos depois do início");
        checkinJanelaDepois.setValue(studio.getCheckinJanelaDepoisMin() != null
                ? studio.getCheckinJanelaDepoisMin().doubleValue() : 15.0);
        checkinJanelaDepois.setMin(0);
        checkinJanelaDepois.setStep(1);

        TextField emailCriador = new TextField("Email Criador Transferências");
        emailCriador.setValue(studio.getEmailCriadorTransferencias() != null ? studio.getEmailCriadorTransferencias() : "");

        TextField emailAssinante1 = new TextField("Email Assinante 1");
        emailAssinante1.setValue(studio.getEmailAssinante1() != null ? studio.getEmailAssinante1() : "");

        TextField emailAssinante2 = new TextField("Email Assinante 2");
        emailAssinante2.setValue(studio.getEmailAssinante2() != null ? studio.getEmailAssinante2() : "");

        NumberField mensalidadeCrianca1x = new NumberField("Mensalidade Criança 1x/sem");
        mensalidadeCrianca1x.setValue(studio.getMensalidadeCrianca1x());

        NumberField mensalidadeCrianca2x = new NumberField("Mensalidade Criança 2x/sem");
        mensalidadeCrianca2x.setValue(studio.getMensalidadeCrianca2x());

        NumberField mensalidadeAdulto1x = new NumberField("Mensalidade Adulto 1x/sem");
        mensalidadeAdulto1x.setValue(studio.getMensalidadeAdulto1x());

        NumberField mensalidadeAdulto2x = new NumberField("Mensalidade Adulto 2x/sem");
        mensalidadeAdulto2x.setValue(studio.getMensalidadeAdulto2x());

        NumberField naoSocioAdicional = new NumberField("Adicional Não Sócio (€)");
        naoSocioAdicional.setValue(studio.getMensalidadeNaoSocioAdicional());

        ComboBox<String> modeloPrecario = new ComboBox<>("Modelo de Preçário");
        modeloPrecario.setItems("PADRAO", "HORAS_SEMANA", "MODALIDADES");
        modeloPrecario.setItemLabelGenerator(v -> switch (v) {
            case "HORAS_SEMANA" -> "Tabela por horas/semana (pacote único)";
            case "MODALIDADES" -> "Por modalidades (aula fixa / 1 / 2 / livre trânsito)";
            default -> "Criança/Adulto × 1x/2x";
        });
        modeloPrecario.setValue(studio.getModeloPrecario() != null ? studio.getModeloPrecario() : "PADRAO");
        modeloPrecario.setWidthFull();
        modeloPrecario.setHelperText("\"Tabela por horas/semana\": soma as aulas/semana de todas as turmas do "
                + "aluno e cobra um valor único de pacote. Desliga os descontos automáticos de família e "
                + "+modalidades.");

        NumberField tabelaHoras1 = new NumberField("1h/semana — mensalidade completa (€)");
        tabelaHoras1.setValue(studio.getTabelaHoras1() != null ? studio.getTabelaHoras1() : 35.0);
        tabelaHoras1.setMin(0);

        NumberField tabelaHoras2 = new NumberField("2h/semana — mensalidade completa (€)");
        tabelaHoras2.setValue(studio.getTabelaHoras2() != null ? studio.getTabelaHoras2() : 43.0);
        tabelaHoras2.setMin(0);

        NumberField tabelaHoras3 = new NumberField("3h/semana — mensalidade completa (€)");
        tabelaHoras3.setValue(studio.getTabelaHoras3() != null ? studio.getTabelaHoras3() : 49.0);
        tabelaHoras3.setMin(0);

        NumberField tabelaHoras4 = new NumberField("4h/semana — mensalidade completa (€)");
        tabelaHoras4.setValue(studio.getTabelaHoras4() != null ? studio.getTabelaHoras4() : 56.0);
        tabelaHoras4.setMin(0);

        NumberField tabelaHoras5 = new NumberField("5h/semana — mensalidade completa (€)");
        tabelaHoras5.setValue(studio.getTabelaHoras5() != null ? studio.getTabelaHoras5() : 60.0);
        tabelaHoras5.setMin(0);

        NumberField tabelaHoras6Mais = new NumberField("6+ horas/semana — passe (€)");
        tabelaHoras6Mais.setValue(studio.getTabelaHoras6Mais() != null ? studio.getTabelaHoras6Mais() : 65.0);
        tabelaHoras6Mais.setMin(0);

        Checkbox meiaMensalidade = new Checkbox("Meia mensalidade automática em Setembro, Dezembro e Julho");
        meiaMensalidade.setValue(studio.isMeiaMensalidadeAutomatica());

        FormLayout grupoPadrao = new FormLayout(mensalidadeCrianca1x, mensalidadeCrianca2x,
                mensalidadeAdulto1x, mensalidadeAdulto2x, naoSocioAdicional);
        grupoPadrao.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("520px", 2), new FormLayout.ResponsiveStep("860px", 3));
        grupoPadrao.setWidthFull();

        FormLayout grupoHorasSemana = new FormLayout(tabelaHoras1, tabelaHoras2, tabelaHoras3,
                tabelaHoras4, tabelaHoras5, tabelaHoras6Mais);
        grupoHorasSemana.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("520px", 2), new FormLayout.ResponsiveStep("860px", 3));
        grupoHorasSemana.setWidthFull();

        NumberField tabelaModAulaFixa = new NumberField("Aula fixa — 1 aula/semana (€)");
        tabelaModAulaFixa.setValue(studio.getTabelaModAulaFixa() != null ? studio.getTabelaModAulaFixa() : 25.0);
        tabelaModAulaFixa.setMin(0);

        NumberField tabelaMod1 = new NumberField("1 modalidade (€)");
        tabelaMod1.setValue(studio.getTabelaMod1() != null ? studio.getTabelaMod1() : 40.0);
        tabelaMod1.setMin(0);

        NumberField tabelaMod2 = new NumberField("2 modalidades (€)");
        tabelaMod2.setValue(studio.getTabelaMod2() != null ? studio.getTabelaMod2() : 50.0);
        tabelaMod2.setMin(0);

        NumberField tabelaModLivre = new NumberField("Livre trânsito — 3+ modalidades (€)");
        tabelaModLivre.setValue(studio.getTabelaModLivre() != null ? studio.getTabelaModLivre() : 65.0);
        tabelaModLivre.setMin(0);

        FormLayout grupoModalidades = new FormLayout(tabelaModAulaFixa, tabelaMod1, tabelaMod2, tabelaModLivre);
        grupoModalidades.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("520px", 2), new FormLayout.ResponsiveStep("860px", 3));
        grupoModalidades.setWidthFull();

        Runnable ajustarVisibilidadeModelo = () -> {
            String modelo = modeloPrecario.getValue();
            grupoPadrao.setVisible(!"HORAS_SEMANA".equals(modelo) && !"MODALIDADES".equals(modelo));
            grupoHorasSemana.setVisible("HORAS_SEMANA".equals(modelo));
            grupoModalidades.setVisible("MODALIDADES".equals(modelo));
            meiaMensalidade.setVisible("HORAS_SEMANA".equals(modelo) || "MODALIDADES".equals(modelo));
        };
        modeloPrecario.addValueChangeListener(e -> ajustarVisibilidadeModelo.run());
        ajustarVisibilidadeModelo.run();

        NumberField diaLimitePagamento = new NumberField("Dia limite de pagamento (1–28)");
        if (studio.getDiaLimitePagamento() != null) {
            diaLimitePagamento.setValue(studio.getDiaLimitePagamento().doubleValue());
        }
        diaLimitePagamento.setMin(1);
        diaLimitePagamento.setMax(28);
        diaLimitePagamento.setStep(1);
        diaLimitePagamento.setClearButtonVisible(true);
        diaLimitePagamento.setHelperText("Vazio = sem vencimento automático (nunca passa a \"Em dívida\" por si só).");
        diaLimitePagamento.getElement().setProperty("title",
                "Dia do mês em que a mensalidade vence. Passado esse dia sem pagamento, "
                        + "aparece como \"Em dívida\" para o aluno. Deixa vazio para desligar esta transição automática.");

        NumberField multaAtraso = new NumberField("Multa por Atraso (%)");
        multaAtraso.setValue(studio.getMultaAtrasoPercentagem() != null ? studio.getMultaAtrasoPercentagem() : 0.0);
        multaAtraso.setMin(0);
        multaAtraso.setStep(1);
        multaAtraso.setHelperText("Aplicada sobre o valor da mensalidade enquanto estiver \"Em dívida\". 0% = sem multa.");

        NumberField descontoFamiliares = new NumberField("Desconto Familiares (€)");
        descontoFamiliares.setValue(studio.getDescontoFamiliaresEuros());

        NumberField descontoFamiliaresPct = new NumberField("Desconto Familiares/Irmãos (%)");
        descontoFamiliaresPct.setValue(studio.getDescontoFamiliaresPercentagem());
        descontoFamiliaresPct.setHelperText("Se preenchido, substitui o valor em €.");

        NumberField descontoDirecao = new NumberField("Desconto Direção (%)");
        descontoDirecao.setValue(studio.getDescontoDirecaoPercentagem());

        NumberField descontoMaisModal = new NumberField("Desconto +Modalidades (%)");
        descontoMaisModal.setValue(studio.getDescontoMaisModalidadesPercentagem());

        NumberField descontoMais65 = new NumberField("Desconto +65 anos (%)");
        descontoMais65.setValue(studio.getDescontoMais65Percentagem());

        NumberField taxaInscricao = new NumberField("Taxa de Inscrição (€)");
        taxaInscricao.setValue(studio.getTaxaInscricao() != null ? studio.getTaxaInscricao() : 0.0);
        taxaInscricao.setMin(0);

        NumberField taxaRenovacao = new NumberField("Taxa de Renovação (€)");
        taxaRenovacao.setValue(studio.getTaxaRenovacao() != null ? studio.getTaxaRenovacao() : 0.0);
        taxaRenovacao.setMin(0);

        NumberField valorSeguro = new NumberField("Seguro Desportivo (€)");
        valorSeguro.setValue(studio.getValorSeguro() != null ? studio.getValorSeguro() : 0.0);
        valorSeguro.setMin(0);
        valorSeguro.setHelperText("Cobrado no 1º pagamento a quem escolhe o seguro do estúdio (não a quem tem seguro próprio).");

        CheckboxGroup<String> segurosPermitidos = new CheckboxGroup<>("Seguros aceites na inscrição");
        segurosPermitidos.setItems(Studio.SEGUROS);
        segurosPermitidos.setItemLabelGenerator(studio::rotuloSeguro);
        segurosPermitidos.setValue(new java.util.HashSet<>(studio.getListaSegurosPermitidos()));
        segurosPermitidos.setHelperText("Com uma só opção, fica escolhida automaticamente na inscrição.");

        Checkbox primeiraGratis = new Checkbox("1ª mensalidade gratuita para alunos novos");
        primeiraGratis.setValue(studio.isPrimeiraMensalidadeGratis());

        Checkbox isentarJaAlunos = new Checkbox("Isentar taxa de inscrição a quem já é aluno");
        isentarJaAlunos.setValue(studio.isIsentarTaxaAlunosExistentes());

        Checkbox lembreteMensalidade = new Checkbox(
                "Enviar aos alunos, no dia 30, o aviso da mensalidade do mês seguinte");
        lembreteMensalidade.setValue(studio.isLembreteMensalidade());
        lembreteMensalidade.getElement().setProperty("title",
                "No dia 30 de cada mês (último dia em fevereiro), às 9h, envia a cada aluno com "
                        + "mensalidade do mês seguinte por pagar um email com o valor e o link do portal "
                        + "para pagar online. A partir desse dia o portal deixa pagar já essa mensalidade.");

        Checkbox ativo = new Checkbox("Estúdio ativo");
        ativo.setValue(studio.isAtivo());

        Checkbox enviarEmails = new Checkbox("Enviar emails da plataforma");
        enviarEmails.setValue(studio.isEnviarEmails());
        enviarEmails.getElement().setProperty("title",
                "Quando desligado, a plataforma não envia nenhum email (convites do portal, "
                        + "notificações, avisos, aniversários, etc.) para este estúdio.");

        form.add(nome, slug, email);
        form.setColspan(email, 2);

        // --- Modelo de Preçário ---

        // --- Campos do aluno ---

        CheckboxGroup<CampoAluno> camposGroup = new CheckboxGroup<>();
        camposGroup.setLabel("Seleciona os campos opcionais visíveis no formulário de aluno");
        camposGroup.setItems(CampoAluno.values());
        camposGroup.setItemLabelGenerator(CampoAluno::getLabel);
        camposGroup.addClassName("cf-check-columns");
        camposGroup.setWidthFull();

        Set<CampoAluno> camposSel;
        if (studio.getCamposAluno() == null || studio.getCamposAluno().isBlank()) {
            camposSel = new HashSet<>(Arrays.asList(CampoAluno.values()));
        } else {
            camposSel = Arrays.stream(studio.getCamposAluno().split(","))
                    .map(String::trim)
                    .filter(s -> { try { CampoAluno.valueOf(s); return true; } catch (Exception ex) { return false; } })
                    .map(CampoAluno::valueOf)
                    .collect(Collectors.toSet());
        }
        camposGroup.setValue(camposSel);

        // --- Faturação automática ---
        Checkbox faturacaoAuto = new Checkbox("Emitir fatura automaticamente ao marcar mensalidade como Faturado");
        faturacaoAuto.setValue(studio.isFaturacaoAutomatica());

        ComboBox<String> programaFaturacao = new ComboBox<>("Programa de Faturação");
        programaFaturacao.setItems("VENDUS", "TOCONLINE");
        programaFaturacao.setItemLabelGenerator(v -> "TOCONLINE".equals(v) ? "TOCOnline" : "Vendus");
        programaFaturacao.setValue(studio.getProgramaFaturacao() != null ? studio.getProgramaFaturacao() : "VENDUS");
        programaFaturacao.setWidthFull();

        TextField tocClientId = new TextField("Client ID (TOCOnline)");
        tocClientId.setValue(studio.getTocOnlineClientId() != null ? studio.getTocOnlineClientId() : "");
        tocClientId.setHelperText("Gerado no TOCOnline em Empresa > Dados API, convidando \"CoreoFlow\" como integrador.");

        com.vaadin.flow.component.textfield.PasswordField tocClientSecret =
                new com.vaadin.flow.component.textfield.PasswordField("Client Secret (TOCOnline)");
        tocClientSecret.setValue(studio.getTocOnlineClientSecret() != null ? studio.getTocOnlineClientSecret() : "");

        Span tocEstado = new Span();
        atualizarEstadoTocOnline(tocEstado, studio);

        Button tocLigar = new Button("Ligar ao TOCOnline", e -> {
            String cid = tocClientId.getValue() != null ? tocClientId.getValue().trim() : "";
            String secret = tocClientSecret.getValue() != null ? tocClientSecret.getValue().trim() : "";
            if (cid.isBlank() || secret.isBlank()) {
                Notification.show("Preenche o Client ID e o Client Secret antes de ligar.", 4000,
                        Notification.Position.MIDDLE).addThemeVariants(NotificationVariant.LUMO_WARNING);
                return;
            }
            studio.setTocOnlineClientId(cid);
            studio.setTocOnlineClientSecret(secret);
            studio.setProgramaFaturacao(programaFaturacao.getValue());
            studioService.save(studio);
            try {
                String url = tocOnlineApiService.gerarUrlAutorizacao(studio);
                getUI().ifPresent(ui -> ui.getPage().open(url, "_blank"));
            } catch (Exception ex) {
                Notification.show("Erro: " + ex.getMessage(), 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        Button tocTestar = new Button("Testar Ligação", e -> {
            String resultado = tocOnlineApiService.testarLigacao(studio);
            Notification.show(resultado, 5000, Notification.Position.MIDDLE).addThemeVariants(
                    resultado.startsWith("Ligação OK") ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_ERROR);
        });

        HorizontalLayout tocBotoes = new HorizontalLayout(tocLigar, tocTestar, tocEstado);
        tocBotoes.setAlignItems(Alignment.CENTER);
        tocBotoes.setSpacing(true);

        VerticalLayout tocSecao = new VerticalLayout(tocClientId, tocClientSecret, tocBotoes);
        tocSecao.setPadding(false);
        tocSecao.setSpacing(true);
        tocSecao.setVisible("TOCONLINE".equals(programaFaturacao.getValue()));

        // --- Ligação Mollie → Vendus (recibo automático) ---
        Checkbox vendusRecibo = new Checkbox(
                "Emitir Fatura-Recibo no Vendus assim que um pagamento Mollie é confirmado (enviada por email ao cliente)");
        vendusRecibo.setValue(studio.isVendusReciboMollie());

        ComboBox<pt.studioflow.service.VendusApiService.Opcao> vendusMetodo =
                new ComboBox<>("Método de pagamento no recibo");
        ComboBox<pt.studioflow.service.VendusApiService.Opcao> vendusCaixa = new ComboBox<>("Caixa (register)");
        for (var cb : java.util.List.of(vendusMetodo, vendusCaixa)) {
            cb.setItemLabelGenerator(o -> o.nome() + " (" + o.id() + ")");
            cb.setClearButtonVisible(true);
            cb.setWidthFull();
        }
        vendusMetodo.setHelperText("Vazio = um método com \"Mollie\"/\"online\" no nome, senão o primeiro eletrónico (ex.: Multibanco).");
        vendusCaixa.setHelperText("Vazio = caixa associada à chave API.");
        if (studio.getVendusMetodoPagamentoId() != null) {
            var o = new pt.studioflow.service.VendusApiService.Opcao(studio.getVendusMetodoPagamentoId(), "Guardado");
            vendusMetodo.setItems(o);
            vendusMetodo.setValue(o);
        }
        if (studio.getVendusRegisterId() != null) {
            var o = new pt.studioflow.service.VendusApiService.Opcao(studio.getVendusRegisterId(), "Guardada");
            vendusCaixa.setItems(o);
            vendusCaixa.setValue(o);
        }

        Button vendusCarregar = new Button("Carregar do Vendus", VaadinIcon.REFRESH.create(), e -> {
            String key = vendusApiKey.getValue() != null ? vendusApiKey.getValue().trim() : "";
            if (key.isBlank()) {
                Notification.show("Preenche primeiro a chave API Vendus.", 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_WARNING);
                return;
            }
            try {
                var metodos = vendusApiService.listarMetodosPagamento(key);
                var caixas = vendusApiService.listarCaixas(key);
                String metodoAtual = vendusMetodo.getValue() != null ? vendusMetodo.getValue().id() : null;
                String caixaAtual = vendusCaixa.getValue() != null ? vendusCaixa.getValue().id() : null;
                vendusMetodo.setItems(metodos);
                vendusCaixa.setItems(caixas);
                metodos.stream().filter(o -> o.id().equals(metodoAtual)).findFirst().ifPresent(vendusMetodo::setValue);
                caixas.stream().filter(o -> o.id().equals(caixaAtual)).findFirst().ifPresent(vendusCaixa::setValue);
                Notification.show("Ligação OK: " + metodos.size() + " métodos de pagamento, " + caixas.size()
                        + " caixas.", 4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Erro: " + ex.getMessage(), 6000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        ComboBox<String> vendusTaxa = new ComboBox<>("IVA das linhas");
        vendusTaxa.setItems("", "NOR", "INT", "RED", "ISE");
        vendusTaxa.setItemLabelGenerator(t -> switch (t) {
            case "NOR" -> "Taxa normal";
            case "INT" -> "Taxa intermédia";
            case "RED" -> "Taxa reduzida";
            case "ISE" -> "Isento";
            default -> "Predefinida da conta Vendus";
        });
        vendusTaxa.setValue(studio.getVendusTaxa() != null ? studio.getVendusTaxa() : "");
        vendusTaxa.setWidthFull();
        TextField vendusIsencao = new TextField("Código de isenção");
        vendusIsencao.setValue(studio.getVendusIsencao() != null ? studio.getVendusIsencao() : "");
        vendusIsencao.setHelperText("Ex.: M07 (art. 9.º CIVA), M10 (regime de isenção).");
        vendusIsencao.setVisible("ISE".equals(vendusTaxa.getValue()));
        vendusTaxa.addValueChangeListener(e -> vendusIsencao.setVisible("ISE".equals(e.getValue())));

        Checkbox vendusTestes = new Checkbox("Modo de testes (documentos sem validade fiscal)");
        vendusTestes.setValue(studio.isVendusModoTestes());

        // Mensalidades marcadas à mão (ex.: pagas em numerário)
        com.vaadin.flow.component.radiobutton.RadioButtonGroup<Boolean> vendusFluxoManual =
                new com.vaadin.flow.component.radiobutton.RadioButtonGroup<>("Mensalidades marcadas à mão");
        vendusFluxoManual.setItems(false, true);
        vendusFluxoManual.setItemLabelGenerator(v -> v
                ? "Fatura ao passar a Faturado e Recibo ao passar a Pago"
                : "Só Fatura-Recibo ao passar a Pago");
        vendusFluxoManual.setValue(studio.isVendusFaturaAntesRecibo());
        vendusFluxoManual.setHelperText("Em ambos os casos pergunta-se antes de emitir.");

        VerticalLayout vendusReciboDetalhes = new VerticalLayout(
                grelha(vendusMetodo, vendusCaixa, vendusTaxa, vendusIsencao), vendusCarregar, vendusTestes,
                vendusFluxoManual);
        vendusReciboDetalhes.setPadding(false);
        vendusReciboDetalhes.setVisible(vendusRecibo.getValue());
        vendusRecibo.addValueChangeListener(e -> vendusReciboDetalhes.setVisible(e.getValue()));
        VerticalLayout vendusReciboSecao = new VerticalLayout(vendusRecibo, vendusReciboDetalhes);
        vendusReciboSecao.setPadding(false);
        vendusReciboSecao.setVisible(!"TOCONLINE".equals(programaFaturacao.getValue()));

        vendusApiKey.setVisible(!"TOCONLINE".equals(programaFaturacao.getValue()));
        programaFaturacao.addValueChangeListener(e -> {
            tocSecao.setVisible("TOCONLINE".equals(programaFaturacao.getValue()));
            vendusApiKey.setVisible(!"TOCONLINE".equals(programaFaturacao.getValue()));
            vendusReciboSecao.setVisible(!"TOCONLINE".equals(programaFaturacao.getValue()));
        });

        // --- Remuneração de professores ---


        ComboBox<String> tipoRemun = new ComboBox<>("Tipo de remuneração");
        tipoRemun.setItems("HORA", "PERCENTAGEM");
        tipoRemun.setItemLabelGenerator(t -> "HORA".equals(t) ? "Valor por hora (€/h)" : "Percentagem da mensalidade (%)");
        tipoRemun.setValue(studio.getTipoRemuneracaoProf() != null ? studio.getTipoRemuneracaoProf() : "HORA");
        tipoRemun.setWidthFull();

        // --- Grupo HORA (€/h por tipo de atividade) ---
        NumberField valorRemun = new NumberField("€/hora — aula regular");
        valorRemun.setValue(studio.getValorRemuneracaoProf() != null ? studio.getValorRemuneracaoProf() : 0.0);
        valorRemun.setMin(0);

        NumberField valorEnsaio = new NumberField("€/hora — ensaio");
        valorEnsaio.setValue(studio.getValorHoraEnsaioProf());
        valorEnsaio.setMin(0);
        valorEnsaio.setHelperText("Vazio = usa o valor da aula regular");

        NumberField valorPrivada = new NumberField("€/hora — privada / workshop");
        valorPrivada.setValue(studio.getValorHoraPrivadaProf());
        valorPrivada.setMin(0);
        valorPrivada.setHelperText("Vazio = usa o valor da aula regular");

        FormLayout grupoHora = new FormLayout(valorRemun, valorEnsaio, valorPrivada);
        grupoHora.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("520px", 2), new FormLayout.ResponsiveStep("860px", 3));
        grupoHora.setWidthFull();

        // --- Grupo PERCENTAGEM (% por frequência semanal) ---
        NumberField perc1x = new NumberField("% — aluno 1x/semana");
        perc1x.setValue(studio.getPercProf1x());
        perc1x.setMin(0);
        perc1x.setMax(100);

        NumberField perc2x = new NumberField("% — aluno 2x/semana");
        perc2x.setValue(studio.getPercProf2x());
        perc2x.setMin(0);
        perc2x.setMax(100);

        NumberField perc3x = new NumberField("% — aluno 3x/semana");
        perc3x.setValue(studio.getPercProf3x());
        perc3x.setMin(0);
        perc3x.setMax(100);

        NumberField percOutras = new NumberField("% — outras frequências");
        percOutras.setValue(studio.getPercProfOutras());
        percOutras.setMin(0);
        percOutras.setMax(100);
        percOutras.setHelperText("Usada quando a frequência do aluno não tem valor próprio. Ensaios/privadas são sempre pagos à hora.");

        FormLayout grupoPerc = new FormLayout(perc1x, perc2x, perc3x, percOutras);
        grupoPerc.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("520px", 2));
        grupoPerc.setWidthFull();

        Checkbox bonusProf = new Checkbox("Bónus de professores por meta de alunos");
        bonusProf.setValue(studio.isBonusProfessores());
        bonusProf.setTooltipText("Mostra aos professores, no dashboard, o progresso para o bónus");
        NumberField metaBonus = new NumberField("Meta de alunos ativos para bónus");
        metaBonus.setValue((double) studio.getMetaBonusAlunos());
        metaBonus.setMin(1);
        metaBonus.setStep(1);
        metaBonus.setVisible(bonusProf.getValue());
        bonusProf.addValueChangeListener(e -> metaBonus.setVisible(e.getValue()));

        Runnable ajustarVisibilidadeRemun = () -> {
            boolean hora = !"PERCENTAGEM".equals(tipoRemun.getValue());
            grupoHora.setVisible(hora);
            grupoPerc.setVisible(!hora);
        };
        tipoRemun.addValueChangeListener(e -> ajustarVisibilidadeRemun.run());
        ajustarVisibilidadeRemun.run();

        // --- Módulos ativos ---

        CheckboxGroup<StudioModulo> modulosGroup = new CheckboxGroup<>();
        modulosGroup.setLabel("Seleciona os módulos visíveis para este estúdio");
        modulosGroup.setItems(StudioModulo.values());
        modulosGroup.setItemLabelGenerator(StudioModulo::getLabel);
        modulosGroup.addClassName("cf-check-columns");
        modulosGroup.setWidthFull();

        // Pré-selecionar: se nulo/vazio = todos; senão, os que estão na string
        Set<StudioModulo> selecionados;
        if (studio.getModulosAtivos() == null || studio.getModulosAtivos().isBlank()) {
            selecionados = new HashSet<>(Arrays.asList(StudioModulo.values()));
        } else {
            selecionados = Arrays.stream(studio.getModulosAtivos().split(","))
                    .map(String::trim)
                    .filter(s -> {
                        try { StudioModulo.valueOf(s); return true; } catch (Exception ex) { return false; }
                    })
                    .map(StudioModulo::valueOf)
                    .collect(Collectors.toSet());
        }
        modulosGroup.setValue(selecionados);

        // --- Cards do Dashboard ---

        CheckboxGroup<DashboardCard> dashboardCardsGroup = new CheckboxGroup<>();
        dashboardCardsGroup.setLabel("Seleciona os cards de KPI visíveis no Dashboard do administrador");
        dashboardCardsGroup.setItems(DashboardCard.values());
        dashboardCardsGroup.setItemLabelGenerator(DashboardCard::getLabel);
        dashboardCardsGroup.addClassName("cf-check-columns");
        dashboardCardsGroup.setWidthFull();

        Set<DashboardCard> dashboardCardsSel;
        if (studio.getDashboardCardsAtivos() == null || studio.getDashboardCardsAtivos().isBlank()) {
            dashboardCardsSel = new HashSet<>(Arrays.asList(DashboardCard.values()));
        } else {
            dashboardCardsSel = Arrays.stream(studio.getDashboardCardsAtivos().split(","))
                    .map(String::trim)
                    .filter(s -> { try { DashboardCard.valueOf(s); return true; } catch (Exception ex) { return false; } })
                    .map(DashboardCard::valueOf)
                    .collect(Collectors.toSet());
        }
        dashboardCardsGroup.setValue(dashboardCardsSel);

        // --- Idiomas do formulário público ---

        CheckboxGroup<Idioma> idiomasGroup = new CheckboxGroup<>();
        idiomasGroup.setLabel("Idiomas disponíveis na inscrição/renovação online");
        idiomasGroup.setItems(Idioma.values());
        idiomasGroup.setItemLabelGenerator(Idioma::getLabel);
        idiomasGroup.addClassName("cf-check-columns");
        idiomasGroup.setWidthFull();
        idiomasGroup.setValue(new HashSet<>(studio.getIdiomasDisponiveisList()));

        // --- Organização por secções (separadores) ---
        HorizontalLayout cores = new HorizontalLayout(corPrimaria, corSecundaria);
        cores.setWidthFull();
        cores.setSpacing(true);
        cores.getStyle().set("flex-wrap", "wrap");

        TabSheet tabs = new TabSheet();
        tabs.setSizeFull();
        tabs.addClassName("cf-studio-cfg");

        Tab tabGeral = tabs.add(tab(VaadinIcon.COG, "Geral"), painel(
                secao("Identificação", "Nome, slug de login e contacto principal do estúdio.", form),
                secao("Imagem", "Logotipo e cores aplicados à app e às páginas públicas do estúdio.",
                        logoSection, cores),
                secao("Estado", null, ativo, enviarEmails)));

        tabs.add(tab(VaadinIcon.EURO, "Preçário"), painel(
                secao("Modelo de preçário", "Como se calcula a mensalidade de cada aluno.",
                        modeloPrecario, grupoPadrao, grupoHorasSemana, grupoModalidades, meiaMensalidade),
                secao("Vencimento", "Quando uma mensalidade passa a \"Em dívida\" e a multa aplicada.",
                        grelha(diaLimitePagamento, multaAtraso)),
                secao("Aviso de pagamento", "Email automático aos alunos com a mensalidade do mês seguinte.",
                        lembreteMensalidade)));

        tabs.add(tab(VaadinIcon.TAGS, "Descontos"), painel(
                secao("Descontos automáticos", "Aplicados ao gerar mensalidades e no resumo da inscrição.",
                        grelha(descontoFamiliares, descontoFamiliaresPct, descontoDirecao,
                                descontoMaisModal, descontoMais65))));

        tabs.add(tab(VaadinIcon.CLIPBOARD_USER, "Inscrições & Alunos"), painel(
                secao("Taxas", "Cobradas no primeiro pagamento da inscrição ou da renovação.",
                        grelha(taxaInscricao, taxaRenovacao), primeiraGratis, isentarJaAlunos),
                secao("Seguro desportivo", null, grelha(valorSeguro, segurosPermitidos)),
                secao("Formulário público", "Idiomas disponíveis na inscrição/renovação online.", idiomasGroup),
                secao("Ficha do aluno", "Campos opcionais visíveis no formulário de aluno.", camposGroup)));

        tabs.add(tab(VaadinIcon.INVOICE, "Faturação & Pagamentos"), painel(
                secao("Faturação", null, faturacaoAuto, grelha(programaFaturacao, vendusApiKey), tocSecao),
                secao("Pagamentos online", "Mollie: inscrições, renovações, mensalidades no portal e aulas avulso.",
                        mollieApiKey),
                secao("Recibo automático (Mollie → Vendus)",
                        "Cria o cliente no Vendus se não existir e emite a Fatura-Recibo de cada pagamento online confirmado.",
                        vendusReciboSecao)));

        tabs.add(tab(VaadinIcon.ACADEMY_CAP, "Professores"), painel(
                secao("Remuneração", "Valores por defeito do estúdio. Cada professor pode sobrepô-los na página Professores.",
                        tipoRemun, grupoHora, grupoPerc),
                secao("Bónus", "Cartão \"Metas do Professor\" no dashboard dos professores.",
                        bonusProf, metaBonus)));

        tabs.add(tab(VaadinIcon.CHECK_SQUARE_O, "Check-in & Documentos"), painel(
                secao("Janela de check-in", "Período em que o aluno pode registar a presença.",
                        grelha(checkinJanelaAntes, checkinJanelaDepois)),
                secao("Transferências e contratos", "Emails usados nas transferências e na assinatura de contratos.",
                        grelha(emailCriador, emailAssinante1, emailAssinante2))));

        tabs.add(tab(VaadinIcon.GRID_BIG_O, "Módulos"), painel(
                secao("Módulos ativos", "Áreas da app visíveis para este estúdio.", modulosGroup),
                secao("Cards do dashboard", "KPIs visíveis no dashboard do administrador.", dashboardCardsGroup)));

        Button salvar = new Button("Guardar", e -> {
            if (nome.getValue().isBlank() || slug.getValue().isBlank()) {
                Notification.show("Nome e Slug são obrigatórios.").addThemeVariants(NotificationVariant.LUMO_ERROR);
                tabs.setSelectedTab(tabGeral);
                return;
            }
            studio.setNome(nome.getValue().trim());
            studio.setSlug(slug.getValue().trim().toLowerCase());
            studio.setEmailContacto(email.getValue().trim());
            studio.setCorPrimaria(corPrimaria.getValue());
            studio.setCorSecundaria(corSecundaria.getValue());
            studio.setLogoPath(pendingLogoPath[0]);
            studio.setVendusApiKey(vendusApiKey.getValue().trim());
            studio.setMollieApiKey(mollieApiKey.getValue().trim());
            studio.setCheckinJanelaAntesMin(checkinJanelaAntes.getValue() != null
                    ? checkinJanelaAntes.getValue().intValue() : 5);
            studio.setCheckinJanelaDepoisMin(checkinJanelaDepois.getValue() != null
                    ? checkinJanelaDepois.getValue().intValue() : 15);
            studio.setEmailCriadorTransferencias(emailCriador.getValue().trim());
            studio.setEmailAssinante1(emailAssinante1.getValue().trim());
            studio.setEmailAssinante2(emailAssinante2.getValue().trim());
            studio.setMensalidadeCrianca1x(mensalidadeCrianca1x.getValue());
            studio.setMensalidadeCrianca2x(mensalidadeCrianca2x.getValue());
            studio.setMensalidadeAdulto1x(mensalidadeAdulto1x.getValue());
            studio.setMensalidadeAdulto2x(mensalidadeAdulto2x.getValue());
            studio.setMensalidadeNaoSocioAdicional(naoSocioAdicional.getValue());
            studio.setModeloPrecario(modeloPrecario.getValue());
            studio.setTabelaHoras1(tabelaHoras1.getValue());
            studio.setTabelaHoras2(tabelaHoras2.getValue());
            studio.setTabelaHoras3(tabelaHoras3.getValue());
            studio.setTabelaHoras4(tabelaHoras4.getValue());
            studio.setTabelaHoras5(tabelaHoras5.getValue());
            studio.setTabelaHoras6Mais(tabelaHoras6Mais.getValue());
            studio.setTabelaModAulaFixa(tabelaModAulaFixa.getValue());
            studio.setTabelaMod1(tabelaMod1.getValue());
            studio.setTabelaMod2(tabelaMod2.getValue());
            studio.setTabelaModLivre(tabelaModLivre.getValue());
            studio.setMeiaMensalidadeAutomatica(meiaMensalidade.getValue());
            studio.setDiaLimitePagamento(diaLimitePagamento.getValue() != null
                    ? Math.max(1, Math.min(28, (int) Math.round(diaLimitePagamento.getValue()))) : null);
            studio.setMultaAtrasoPercentagem(multaAtraso.getValue() != null ? Math.max(0, multaAtraso.getValue()) : 0.0);
            studio.setDescontoFamiliaresEuros(descontoFamiliares.getValue());
            studio.setDescontoFamiliaresPercentagem(descontoFamiliaresPct.getValue());
            studio.setDescontoDirecaoPercentagem(descontoDirecao.getValue());
            studio.setDescontoMaisModalidadesPercentagem(descontoMaisModal.getValue());
            studio.setDescontoMais65Percentagem(descontoMais65.getValue());
            studio.setTaxaInscricao(taxaInscricao.getValue());
            studio.setTaxaRenovacao(taxaRenovacao.getValue());
            studio.setValorSeguro(valorSeguro.getValue() != null ? Math.max(0, valorSeguro.getValue()) : 0.0);
            if (!segurosPermitidos.getValue().isEmpty()) {
                studio.setListaSegurosPermitidos(segurosPermitidos.getValue());
            }
            studio.setPrimeiraMensalidadeGratis(primeiraGratis.getValue());
            studio.setIsentarTaxaAlunosExistentes(isentarJaAlunos.getValue());
            studio.setLembreteMensalidade(lembreteMensalidade.getValue());
            studio.setAtivo(ativo.getValue());
            studio.setEnviarEmails(Boolean.TRUE.equals(enviarEmails.getValue()));

            // Faturação
            studio.setFaturacaoAutomatica(faturacaoAuto.getValue() ? true : false);
            if (vendusRecibo.getValue() && !studio.isVendusReciboMollie()) {
                // Só se emitem recibos de pagamentos confirmados a partir de agora (nunca retroativos).
                studio.setVendusReciboDesde(java.time.LocalDateTime.now());
            }
            studio.setVendusReciboMollie(vendusRecibo.getValue());
            studio.setVendusMetodoPagamentoId(vendusMetodo.getValue() != null ? vendusMetodo.getValue().id() : null);
            studio.setVendusRegisterId(vendusCaixa.getValue() != null ? vendusCaixa.getValue().id() : null);
            studio.setVendusTaxa(vendusTaxa.getValue() == null || vendusTaxa.getValue().isBlank()
                    ? null : vendusTaxa.getValue());
            studio.setVendusIsencao("ISE".equals(vendusTaxa.getValue()) && !vendusIsencao.getValue().isBlank()
                    ? vendusIsencao.getValue().trim().toUpperCase() : null);
            studio.setVendusModoTestes(vendusTestes.getValue());
            studio.setVendusFaturaAntesRecibo(Boolean.TRUE.equals(vendusFluxoManual.getValue()));
            studio.setProgramaFaturacao(programaFaturacao.getValue());
            studio.setTocOnlineClientId(tocClientId.getValue().trim());
            studio.setTocOnlineClientSecret(tocClientSecret.getValue().trim());

            // Campos do aluno
            studio.setCamposAluno(camposGroup.getValue().stream()
                    .map(CampoAluno::name).collect(Collectors.joining(",")));

            // Remuneração de professores (valores por defeito do estúdio)
            studio.setTipoRemuneracaoProf(tipoRemun.getValue());
            studio.setValorRemuneracaoProf(valorRemun.getValue());
            studio.setValorHoraEnsaioProf(valorEnsaio.getValue());
            studio.setValorHoraPrivadaProf(valorPrivada.getValue());
            studio.setPercProf1x(perc1x.getValue());
            studio.setPercProf2x(perc2x.getValue());
            studio.setPercProf3x(perc3x.getValue());
            studio.setPercProfOutras(percOutras.getValue());
            studio.setBonusProfessores(bonusProf.getValue());
            studio.setMetaBonusAlunos(metaBonus.getValue() != null ? metaBonus.getValue().intValue() : null);

            // Módulos
            String modulosStr = modulosGroup.getValue().stream()
                    .map(StudioModulo::name).collect(Collectors.joining(","));
            studio.setModulosAtivos(modulosStr);

            // Cards do Dashboard
            studio.setDashboardCardsAtivos(dashboardCardsGroup.getValue().stream()
                    .map(DashboardCard::name).collect(Collectors.joining(",")));

            // Idiomas
            studio.setIdiomasDisponiveis(idiomasGroup.getValue().stream()
                    .map(Idioma::name).collect(Collectors.joining(",")));

            studioService.save(studio);
            Notification.show("Estúdio guardado!").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            dialog.close();
            carregarDados();
        });
        salvar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        dialog.add(tabs);
        dialog.getFooter().add(new Button("Cancelar", e -> dialog.close()), salvar);
        dialog.open();
    }

    // --- Blocos de layout do formulário de estúdio ---

    private static Tab tab(VaadinIcon icon, String texto) {
        return new Tab(icon.create(), new Span(texto));
    }

    /** Conteúdo de um separador: secções empilhadas. */
    private static Component painel(Component... secoes) {
        Div d = new Div(secoes);
        d.addClassName("cf-studio-cfg-panel");
        return d;
    }

    /** Secção com título, descrição opcional e conteúdo. */
    private static Component secao(String titulo, String descricao, Component... conteudo) {
        Div sec = new Div();
        sec.addClassName("cf-studio-cfg-section");
        H4 h = new H4(titulo);
        h.addClassName("cf-studio-cfg-title");
        sec.add(h);
        if (descricao != null) {
            Span d = new Span(descricao);
            d.addClassName("cf-studio-cfg-desc");
            sec.add(d);
        }
        Div corpo = new Div(conteudo);
        corpo.addClassName("cf-studio-cfg-body");
        sec.add(corpo);
        return sec;
    }

    /** Grelha responsiva de campos: 1 coluna no telemóvel, até 3 em ecrãs largos. */
    private static FormLayout grelha(Component... campos) {
        FormLayout f = new FormLayout(campos);
        f.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("520px", 2),
                new FormLayout.ResponsiveStep("860px", 3));
        f.setWidthFull();
        return f;
    }
}
