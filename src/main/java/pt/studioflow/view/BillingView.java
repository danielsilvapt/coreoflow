package pt.studioflow.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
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
                + "aos estúdios ainda não avisados. Corre sozinho todos os dias 5 às 9h.");

        com.vaadin.flow.component.textfield.EmailField emailExemplo =
                new com.vaadin.flow.component.textfield.EmailField();
        emailExemplo.setPlaceholder("email para o exemplo");
        emailExemplo.setValue("dfc.daniel@gmail.com");
        Button enviarExemplo = new Button("Enviar Exemplo", VaadinIcon.PAPERPLANE.create(),
                e -> enviarExemplo(emailExemplo.getValue()));
        enviarExemplo.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        HorizontalLayout acoes = new HorizontalLayout(gerarMes, enviarAvisos, emailExemplo, enviarExemplo);
        acoes.setAlignItems(FlexComponent.Alignment.BASELINE);
        acoes.getStyle().set("flex-wrap", "wrap");

        filtroStudio.setPlaceholder("Todos os estúdios");
        filtroStudio.setClearButtonVisible(true);
        filtroStudio.setItemLabelGenerator(Studio::getNome);
        filtroStudio.setItems(studioRepo.findAll().stream()
                .sorted(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER)).toList());
        filtroStudio.setWidth("260px");
        filtroStudio.addValueChangeListener(e -> atualizar());
        H3 historico = new H3("Histórico de Faturas");
        HorizontalLayout cabecalhoGrid = new HorizontalLayout(historico, filtroStudio);
        cabecalhoGrid.setWidthFull();
        cabecalhoGrid.setAlignItems(FlexComponent.Alignment.BASELINE);
        cabecalhoGrid.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);

        add(titulo, resumo, acoes, cabecalhoGrid, criarGrid());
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
        grid.addColumn(f -> Month.of(f.getMes()).getDisplayName(TextStyle.SHORT, new Locale("pt"))
                + " " + f.getAno()).setHeader("Período").setAutoWidth(true).setSortable(true);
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
        return Month.of(f.getMes()).getDisplayName(TextStyle.FULL, new Locale("pt")) + " " + f.getAno();
    }

    private void abrirEditor(FaturaStudio f) {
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
        plano.addValueChangeListener(e -> {
            if (e.isFromClient() && e.getValue() != null) valor.setValue(e.getValue().getPrecoMensal());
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

        FormLayout form = new FormLayout(plano, valor, mes, ano, alunos, estado, vencimento, pagamento);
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
            faturaRepo.deleteById(f.getId());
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

    private void gerarFaturasMesAtual() {
        YearMonth periodo = YearMonth.now(LISBOA);
        int geradas = 0;

        for (Studio studio : studioRepo.findAll().stream().filter(Studio::isAtivo).toList()) {
            if (studio.getPlano() == null) continue;
            // Não gerar se já existe para este mês
            if (faturaRepo.findByStudioAndAnoAndMes(studio, periodo.getYear(), periodo.getMonthValue()).isPresent()) continue;
            faturaRepo.save(avisoPagamento.novaFatura(studio, periodo));
            geradas++;
        }

        atualizar();
        Notification.show(geradas > 0
                ? "Geradas " + geradas + " faturas para " + periodo.getMonth().getDisplayName(TextStyle.FULL, new Locale("pt")) + " " + periodo.getYear()
                : "Todos os estúdios com plano já têm fatura para este mês")
                .addThemeVariants(geradas > 0 ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_CONTRAST);
    }

    private void enviarAvisos() {
        AvisoPagamentoEstudioService.Resultado r = avisoPagamento.gerarEEnviar(YearMonth.now(LISBOA));
        atualizar();
        Notification.show(r.avisosEnviados() + " avisos enviados, " + r.faturasCriadas() + " faturas criadas"
                + (r.falhas() > 0 ? ", " + r.falhas() + " falhas (ver logs)" : ""))
                .addThemeVariants(r.falhas() > 0 ? NotificationVariant.LUMO_ERROR : NotificationVariant.LUMO_SUCCESS);
    }

    /** Envia para o email indicado o aviso de um estúdio com plano, sem gravar nem alterar faturas. */
    private void enviarExemplo(String para) {
        if (para == null || para.isBlank()) {
            Notification.show("Indique o email para o exemplo").addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }
        YearMonth periodo = YearMonth.now(LISBOA);
        Studio studio = studioRepo.findAll().stream()
                .filter(s -> s.isAtivo() && s.getPlano() != null)
                .reduce((a, b) -> b) // o último criado: os primeiros costumam ser de teste
                .orElse(null);
        if (studio == null) {
            Notification.show("Nenhum estúdio ativo com plano").addThemeVariants(NotificationVariant.LUMO_ERROR);
            return;
        }
        try {
            FaturaStudio f = faturaRepo.findByStudioAndAnoAndMes(studio, periodo.getYear(), periodo.getMonthValue())
                    .orElseGet(() -> avisoPagamento.novaFatura(studio, periodo));
            avisoPagamento.enviarExemplo(f, para.trim());
            Notification.show("Exemplo (" + studio.getNome() + ") enviado para " + para.trim())
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        } catch (Exception ex) {
            Notification.show("Falha ao enviar: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void atualizar() {
        Studio filtro = filtroStudio.getValue();
        grid.setItems(filtro != null
                ? faturaRepo.findByStudioOrderByAnoDescMesDesc(filtro)
                : faturaRepo.findAllByOrderByAnoDescMesDesc());

        List<FaturaStudio> pendentes = faturaRepo.findByEstadoOrderByDataVencimentoAsc(FaturaStudio.Estado.PENDENTE);
        double totalPendente = pendentes.stream().mapToDouble(FaturaStudio::getValor).sum();
        resumo.removeAll();
        resumo.add(
            resumoCard("Faturas Pendentes", String.valueOf(pendentes.size()), "#E67E22"),
            resumoCard("Valor Pendente", String.format("%.2f €", totalPendente), "#E74C3C"),
            resumoCard("Estúdios com Plano",
                String.valueOf(studioRepo.findAll().stream().filter(s -> s.getPlano() != null).count()),
                "#1976D2")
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
