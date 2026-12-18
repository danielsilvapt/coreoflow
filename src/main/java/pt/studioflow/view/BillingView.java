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
    private final pt.studioflow.service.RelatorioBillingService relatorio;
    private Grid<AvisoPagamentoEstudioService.LinhaEstudioMes> gridMes;
    private Grid<FaturaStudio> gridPorPagar;
    private Grid<Studio> gridEstudios;
    private final Checkbox mostrarInativos = new Checkbox("Mostrar estúdios inativos");
    private TabSheet tabs;
    private com.vaadin.flow.component.tabs.Tab tabPorPagar;
    /** Mês mostrado no separador Mês. */
    private YearMonth mes = YearMonth.now(ZoneId.of("Europe/Lisbon"));
    private final Span rotuloMes = new Span();
    private final HorizontalLayout passos = new HorizontalLayout();
    private final Span totalPorPagar = new Span();

    public BillingView(FaturaStudioRepository faturaRepo,
                       StudioRepository studioRepo,
                       AlunoRepository alunoRepo,
                       AvisoPagamentoEstudioService avisoPagamento,
                       PlanoSubscricaoRepository planoRepo,
                       pt.studioflow.service.RelatorioBillingService relatorio) {
        this.relatorio = relatorio;
        this.faturaRepo = faturaRepo;
        this.studioRepo = studioRepo;
        this.alunoRepo = alunoRepo;
        this.avisoPagamento = avisoPagamento;
        this.planoRepo = planoRepo;

        setSizeFull();
        setPadding(false);
        addClassName("cf-page");

        H2 titulo = new H2("Billing");
        titulo.getStyle().set("margin", "0");

        // Ferramentas secundárias num só menu
        com.vaadin.flow.component.menubar.MenuBar mais = new com.vaadin.flow.component.menubar.MenuBar();
        mais.addThemeVariants(com.vaadin.flow.component.menubar.MenuBarVariant.LUMO_TERTIARY);
        var raiz = mais.addItem(new HorizontalLayout(new Span("Mais"), VaadinIcon.CHEVRON_DOWN_SMALL.create()));
        raiz.getSubMenu().addItem("Testar aviso para o meu email…", e -> abrirExemplo());
        raiz.getSubMenu().addItem("Enviar-me agora o lembrete de recibos", e -> enviarLembreteRecibos());
        raiz.getSubMenu().addItem("Exportar recebimentos do ano (Excel)…", e -> abrirExportacaoAnual());
        raiz.getSubMenu().addItem("Planos de subscrição", e -> getUI().ifPresent(ui -> ui.navigate(PlanosSubscricaoView.class)));
        HorizontalLayout topo = new HorizontalLayout(titulo, mais);
        topo.setWidthFull();
        topo.setAlignItems(FlexComponent.Alignment.CENTER);
        topo.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);

        tabs = new TabSheet();
        tabs.setSizeFull();
        tabs.add("Mês", criarTabMes());
        tabPorPagar = tabs.add("Por pagar", criarTabPorPagar());
        tabs.add("Estúdios", criarTabEstudios());

        add(topo, tabs);
        atualizar();
    }

    // ---------------------------------------------------------------- Mês

    private VerticalLayout criarTabMes() {
        Button anterior = new Button(VaadinIcon.ANGLE_LEFT.create(), e -> mudarMes(-1));
        Button seguinte = new Button(VaadinIcon.ANGLE_RIGHT.create(), e -> mudarMes(1));
        anterior.getElement().setAttribute("title", "Mês anterior");
        seguinte.getElement().setAttribute("title", "Mês seguinte");
        Button hoje = new Button("Este mês", e -> { mes = YearMonth.now(LISBOA); atualizar(); });
        for (Button b : List.of(anterior, seguinte, hoje)) b.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        rotuloMes.getStyle().set("font-size", "20px").set("font-weight", "700")
                .set("min-width", "190px").set("text-align", "center");
        HorizontalLayout nav = new HorizontalLayout(anterior, rotuloMes, seguinte, hoje);
        nav.setAlignItems(FlexComponent.Alignment.CENTER);
        nav.setSpacing(false);

        passos.setWidthFull();
        passos.getStyle().set("flex-wrap", "wrap").set("gap", "12px");

        VerticalLayout v = new VerticalLayout(nav, passos, criarGridMes());
        v.setPadding(false);
        v.setSizeFull();
        return v;
    }

    private void mudarMes(int delta) {
        mes = mes.plusMonths(delta);
        atualizar();
    }

    private static String nomeMes(YearMonth ym) {
        return capitalizar(ym.getMonth().getDisplayName(TextStyle.FULL, PT)) + " " + ym.getYear();
    }

    /** Um passo do mês: título, progresso "x de y" e (opcional) um botão de ação. */
    private com.vaadin.flow.component.Component passo(String numero, String titulo, long feitos, long total,
                                                      String dica, Button acao) {
        boolean completo = total > 0 && feitos >= total;
        Span n = new Span(completo ? "✓" : numero);
        n.getStyle().set("display", "inline-flex").set("align-items", "center").set("justify-content", "center")
                .set("width", "24px").set("height", "24px").set("border-radius", "50%")
                .set("font-size", "12px").set("font-weight", "700")
                .set("background", completo ? "#27AE60" : "var(--cf-surface-2, #eef1f6)")
                .set("color", completo ? "white" : "var(--cf-text-secondary)");
        Span t = new Span(titulo);
        t.getStyle().set("font-weight", "700");
        HorizontalLayout cab = new HorizontalLayout(n, t);
        cab.setAlignItems(FlexComponent.Alignment.CENTER);
        cab.getStyle().set("gap", "8px");
        Span prog = new Span(total == 0 ? "—" : feitos + " de " + total);
        prog.getStyle().set("font-size", "22px").set("font-weight", "700")
                .set("color", completo ? "#27AE60" : "var(--cf-text-primary)");
        Span d = new Span(dica);
        d.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
        VerticalLayout card = new VerticalLayout(cab, prog, d);
        card.setSpacing(false);
        card.getStyle().set("gap", "4px");
        if (acao != null) card.add(acao);
        card.getStyle().set("background", "var(--cf-surface)").set("border-radius", "12px")
                .set("box-shadow", "var(--cf-shadow-sm)").set("flex", "1 1 200px").set("min-width", "200px")
                .set("padding", "14px 16px");
        return card;
    }

    private void atualizarPassos(List<AvisoPagamentoEstudioService.LinhaEstudioMes> linhas) {
        passos.removeAll();
        List<FaturaStudio> doMes = linhas.stream().filter(l -> l.faturaDoMes(mes)).map(l -> l.fatura()).toList();
        long emFalta = linhas.stream().filter(AvisoPagamentoEstudioService.LinhaEstudioMes::emFalta).count();
        long aFaturar = doMes.size() + emFalta;

        Button criar = null;
        if (emFalta > 0) {
            criar = new Button("Criar " + emFalta + (emFalta == 1 ? " fatura" : " faturas"), VaadinIcon.PLUS.create(), e -> {
                int n = avisoPagamento.criarFaturasEmFalta(mes);
                atualizar();
                Notification.show(n + (n == 1 ? " fatura criada" : " faturas criadas") + " (sem enviar avisos)")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            });
            criar.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
        }
        passos.add(passo("1", "Faturas", doMes.size(), aFaturar, "Criadas sozinhas no dia 3", criar));

        List<AvisoPagamentoEstudioService.LinhaEstudioMes> pedemRecibo = linhas.stream()
                .filter(l -> l.studio().isBillingNecessitaRecibo() && (l.emFalta() || l.faturaDoMes(mes))).toList();
        long recibos = pedemRecibo.stream().filter(l -> l.fatura() != null
                && (l.fatura().temReciboFicheiro() || l.fatura().getReciboEmitidoEm() != null)).count();
        passos.add(passo("2", "Recibos", recibos, pedemRecibo.size(),
                pedemRecibo.isEmpty() ? "Nenhum estúdio pede recibo este mês" : "Carregue na coluna Recibo até dia 5", null));

        List<FaturaStudio> porAvisar = doMes.stream()
                .filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA && f.getAvisoEnviadoEm() == null).toList();
        long avisados = doMes.stream().filter(f -> f.getAvisoEnviadoEm() != null).count();
        long avisaveis = doMes.stream().filter(f -> f.getAvisoEnviadoEm() != null || f.getEstado() != FaturaStudio.Estado.PAGA).count();
        Button enviar = null;
        if (!porAvisar.isEmpty()) {
            enviar = new Button("Enviar " + porAvisar.size() + (porAvisar.size() == 1 ? " aviso" : " avisos"),
                    VaadinIcon.ENVELOPE.create(), e -> confirmarEnviarAvisosMes(porAvisar));
            enviar.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
        }
        passos.add(passo("3", "Avisos", avisados, avisaveis, "Enviados sozinhos no dia 5, com o recibo", enviar));

        long pagas = doMes.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA).count();
        double total = doMes.stream().mapToDouble(FaturaStudio::getValor).sum();
        double pago = doMes.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA).mapToDouble(FaturaStudio::getValor).sum();
        passos.add(passo("4", "Pagamentos", pagas, doMes.size(),
                String.format("%.2f € de %.2f € recebidos", pago, total), null));
    }

    private void confirmarEnviarAvisosMes(List<FaturaStudio> porAvisar) {
        ConfirmDialog c = new ConfirmDialog();
        c.setHeader("Enviar avisos de " + nomeMes(mes));
        long semEmail = porAvisar.stream().filter(f -> f.getStudio().getEmailContacto() == null
                || f.getStudio().getEmailContacto().isBlank()).count();
        c.setText("Enviar o aviso de pagamento a " + porAvisar.size()
                + (porAvisar.size() == 1 ? " estúdio" : " estúdios") + " (com o recibo em anexo, se carregado)?"
                + (semEmail > 0 ? " " + semEmail + " sem email de contacto vão falhar." : ""));
        c.setCancelable(true);
        c.setCancelText("Cancelar");
        c.setConfirmText("Enviar");
        c.addConfirmListener(e -> {
            AvisoPagamentoEstudioService.Resultado r = avisoPagamento.enviarAvisosPendentes(mes);
            atualizar();
            Notification.show(r.avisosEnviados() + " avisos enviados" + (r.falhas() > 0 ? ", " + r.falhas() + " falhas" : ""))
                    .addThemeVariants(r.falhas() > 0 ? NotificationVariant.LUMO_ERROR : NotificationVariant.LUMO_SUCCESS);
        });
        c.open();
    }

    private Grid<AvisoPagamentoEstudioService.LinhaEstudioMes> criarGridMes() {
        gridMes = new Grid<>();
        gridMes.setSizeFull();
        gridMes.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);

        gridMes.addComponentColumn(l -> {
            Span nome = new Span(l.studio().getNome());
            nome.getStyle().set("font-weight", "600");
            String plano = l.fatura() != null && l.fatura().getPlano() != null ? l.fatura().getPlano().getNome()
                    : l.studio().getPlano() != null ? l.studio().getPlano().getNome() : "—";
            boolean anual = l.fatura() != null ? l.fatura().isAnual() : l.studio().isBillingAnual();
            Span sub = new Span(plano + " · " + (anual ? "anual" : "mensal"));
            sub.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
            VerticalLayout v = new VerticalLayout(nome, sub);
            v.setPadding(false);
            v.setSpacing(false);
            return v;
        }).setHeader("Estúdio").setFlexGrow(1);

        gridMes.addColumn(l -> l.faturaDoMes(mes) ? String.format("%.2f €", l.fatura().getValor())
                : l.emFalta() ? String.format("%.2f €", AvisoPagamentoEstudioService.valorPeriodo(l.studio())) : "")
                .setHeader("Valor").setAutoWidth(true);

        gridMes.addComponentColumn(l -> {
            if (l.emFalta()) {
                Button criar = new Button("Criar fatura", VaadinIcon.PLUS.create(), e -> {
                    faturaRepo.save(avisoPagamento.novaFatura(l.studio(), mes));
                    atualizar();
                });
                criar.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
                HorizontalLayout h = new HorizontalLayout(badge("Sem fatura", "", "#E67E22"), criar);
                h.setAlignItems(FlexComponent.Alignment.CENTER);
                return h;
            }
            if (l.cobertaPorAnuidade(mes)) {
                return badge("Coberto pela anuidade de " + mesCurto(l.fatura().getInicio())
                        + (l.fatura().getEstado() == FaturaStudio.Estado.PAGA ? "" : " (por pagar)"),
                        "#eceff1", "#7f8c9b");
            }
            FaturaStudio f = l.fatura();
            if (f.getEstado() == FaturaStudio.Estado.PAGA) return badge("Paga", "", "#27AE60");
            if (f.aguardaConfirmacao()) return badge("Comprovativo recebido", "", "#1976D2");
            if (f.getDataVencimento() != null && f.getDataVencimento().isBefore(LocalDate.now(LISBOA))) {
                Span atraso = badge("Em atraso", "", "#E74C3C");
                Span conta = badgeConta(l.studio());
                if (conta == null) return atraso;
                HorizontalLayout h = new HorizontalLayout(atraso, conta);
                h.setSpacing(false);
                h.getStyle().set("gap", "4px").set("flex-wrap", "wrap");
                return h;
            }
            return badge("Por pagar", "", "#E67E22");
        }).setHeader("Estado").setAutoWidth(true);

        gridMes.addComponentColumn(l -> l.faturaDoMes(mes) ? celulaRecibo(l.fatura()) : new Span(""))
                .setHeader("Recibo").setAutoWidth(true);

        gridMes.addComponentColumn(l -> {
            if (!l.faturaDoMes(mes)) return new Span("");
            FaturaStudio f = l.fatura();
            if (f.getAvisoEnviadoEm() != null) {
                Span s = new Span("Enviado " + pt.studioflow.util.DataUtil.formatar(f.getAvisoEnviadoEm().toLocalDate())
                        + (f.getLembreteEnviadoEm() != null ? " · lembrete " + pt.studioflow.util.DataUtil.formatar(f.getLembreteEnviadoEm().toLocalDate()) : ""));
                s.getStyle().set("font-size", "13px").set("color", "var(--cf-text-secondary)");
                return s;
            }
            if (f.getEstado() == FaturaStudio.Estado.PAGA) return new Span("—");
            Button b = new Button("Enviar", VaadinIcon.ENVELOPE.create(), e -> confirmarEnvioAviso(f));
            b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            return b;
        }).setHeader("Aviso").setAutoWidth(true);

        gridMes.addComponentColumn(l -> l.faturaDoMes(mes) ? celulaPagamento(l.fatura()) : new Span(""))
                .setHeader("Pagamento").setWidth("290px").setFlexGrow(0);

        gridMes.addComponentColumn(l -> menuLinha(l.studio(), l.faturaDoMes(mes) ? l.fatura() : null))
                .setWidth("80px").setFlexGrow(0);
        return gridMes;
    }

    /**
     * Pagamento: "Marcar paga" (abre a janela com data e comprovativo) e o prazo; se paga,
     * a data e o comprovativo (📎 para abrir) ou "Anexar comprovativo".
     */
    private com.vaadin.flow.component.Component celulaPagamento(FaturaStudio f) {
        return celulaPagamento(f, () -> { });
    }

    private com.vaadin.flow.component.Component celulaPagamento(FaturaStudio f, Runnable depois) {
        HorizontalLayout h = new HorizontalLayout();
        h.setAlignItems(FlexComponent.Alignment.CENTER);
        h.getStyle().set("gap", "6px");
        if (f.getEstado() == FaturaStudio.Estado.PAGA) {
            Span r = new Span("Recebido " + pt.studioflow.util.DataUtil.formatar(f.getDataPagamento()));
            r.getStyle().set("font-size", "13px").set("color", "#27AE60");
            h.add(r);
            if (f.temComprovativo()) {
                h.add(linkComprovativo(f));
            } else {
                Button anexar = new Button("Anexar", VaadinIcon.PAPERCLIP.create(),
                        e -> abrirPagamento(f, depois));
                anexar.getElement().setAttribute("title", "Anexar o comprovativo de pagamento");
                anexar.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY_INLINE);
                anexar.getStyle().set("font-size", "12px");
                h.add(anexar);
            }
            return h;
        }
        Button pagar = new Button(f.aguardaConfirmacao() ? "Confirmar" : "Marcar paga", VaadinIcon.CHECK.create(),
                e -> abrirPagamento(f, depois));
        pagar.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS);
        if (f.aguardaConfirmacao()) {
            pagar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            pagar.getElement().setAttribute("title", "O estúdio enviou o comprovativo: confirmar o pagamento");
        }
        if (f.temComprovativo()) h.add(linkComprovativo(f));
        boolean atrasada = f.getDataVencimento() != null && f.getDataVencimento().isBefore(LocalDate.now(LISBOA));
        Span venc = new Span((atrasada ? "Venceu " : "Vence ") + pt.studioflow.util.DataUtil.formatar(f.getDataVencimento()));
        venc.getStyle().set("font-size", "12px").set("color", atrasada ? "#C62828" : "var(--cf-text-tertiary)");
        h.add(pagar, venc);
        return h;
    }

    /** 📎 que descarrega o comprovativo de pagamento. */
    private com.vaadin.flow.component.html.Anchor linkComprovativo(FaturaStudio f) {
        com.vaadin.flow.component.html.Anchor link = new com.vaadin.flow.component.html.Anchor(
                new com.vaadin.flow.server.StreamResource(f.getComprovativoNome(), () -> new java.io.ByteArrayInputStream(
                        avisoPagamento.obterComprovativo(f).map(c -> c.getDados()).orElse(new byte[0]))), "");
        link.getElement().setAttribute("download", true);
        link.getElement().setAttribute("title", "Comprovativo: " + f.getComprovativoNome());
        link.add(VaadinIcon.PAPERCLIP.create());
        link.getStyle().set("color", "#27AE60");
        return link;
    }

    /**
     * Registar o pagamento: data (hoje por omissão) e comprovativo opcional. Numa fatura
     * já paga serve para anexar/substituir/remover o comprovativo.
     */
    private void abrirPagamento(FaturaStudio f, Runnable depois) {
        boolean jaPaga = f.getEstado() == FaturaStudio.Estado.PAGA;
        Dialog d = new Dialog();
        d.setHeaderTitle((jaPaga ? "Comprovativo — " : "Pagamento — ") + f.getStudio().getNome());
        d.setWidth("480px");

        Span resumo = new Span(periodo(f) + " · " + String.format("%.2f €", f.getValor()));
        resumo.getStyle().set("font-weight", "600");

        DatePicker data = new DatePicker("Data do pagamento");
        data.setLocale(new Locale("pt", "PT"));
        data.setValue(f.getDataPagamento() != null ? f.getDataPagamento() : LocalDate.now(LISBOA));
        data.setMax(LocalDate.now(LISBOA));
        data.setWidthFull();

        AvisoPagamentoEstudioService.Anexo[] anexo = new AvisoPagamentoEstudioService.Anexo[1];
        com.vaadin.flow.component.upload.receivers.MemoryBuffer buffer =
                new com.vaadin.flow.component.upload.receivers.MemoryBuffer();
        com.vaadin.flow.component.upload.Upload upload = new com.vaadin.flow.component.upload.Upload(buffer);
        upload.setAcceptedFileTypes("application/pdf", ".pdf", "image/png", "image/jpeg", ".png", ".jpg", ".jpeg");
        upload.setMaxFiles(1);
        upload.setUploadButton(new Button("Escolher ficheiro", VaadinIcon.UPLOAD.create()));
        upload.setMaxFileSize(10 * 1024 * 1024);
        upload.setDropLabel(new Span(f.temComprovativo()
                ? "Largue aqui outro ficheiro para substituir o comprovativo"
                : "Largue aqui o comprovativo (PDF ou imagem, opcional)"));
        upload.addSucceededListener(e -> {
            try {
                anexo[0] = new AvisoPagamentoEstudioService.Anexo(e.getFileName(), e.getMIMEType(),
                        buffer.getInputStream().readAllBytes());
            } catch (java.io.IOException ex) {
                Notification.show("Falha ao ler o ficheiro").addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        upload.addFileRemovedListener(e -> anexo[0] = null);
        upload.addFileRejectedListener(e -> Notification.show(e.getErrorMessage())
                .addThemeVariants(NotificationVariant.LUMO_ERROR));

        VerticalLayout conteudo = new VerticalLayout(resumo, data, upload);
        conteudo.setPadding(false);
        if (f.temComprovativo()) {
            HorizontalLayout atual = new HorizontalLayout(linkComprovativo(f), new Span(f.getComprovativoNome()));
            atual.setAlignItems(FlexComponent.Alignment.CENTER);
            Button remover = new Button("Remover", e -> {
                avisoPagamento.removerComprovativo(f);
                d.close();
                atualizar();
                depois.run();
                Notification.show("Comprovativo removido").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            });
            remover.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY_INLINE, ButtonVariant.LUMO_SMALL);
            atual.add(remover);
            conteudo.addComponentAtIndex(1, atual);
        }
        d.add(conteudo);

        Button guardar = new Button(jaPaga ? "Guardar" : "Marcar paga", VaadinIcon.CHECK.create(), e -> {
            if (data.getValue() == null) {
                Notification.show("Indique a data do pagamento").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            avisoPagamento.registarPagamento(f, data.getValue(), anexo[0]);
            d.close();
            atualizar();
            depois.run();
            Notification.show(f.getStudio().getNome() + ": " + periodo(f) + " paga"
                    + (anexo[0] != null ? ", com comprovativo" : ""))
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        guardar.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SUCCESS);
        d.getFooter().add(new Button("Cancelar", e -> d.close()), guardar);
        d.open();
    }

    /** Menu ⋮ de uma linha: ações da fatura (se houver) e do estúdio. */
    private com.vaadin.flow.component.Component menuLinha(Studio st, FaturaStudio f) {
        Button m = new Button(VaadinIcon.ELLIPSIS_DOTS_V.create());
        m.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ICON, ButtonVariant.LUMO_SMALL);
        m.getElement().setAttribute("title", "Mais ações");
        m.getElement().setAttribute("aria-label", "Mais ações");
        com.vaadin.flow.component.contextmenu.ContextMenu sub = new com.vaadin.flow.component.contextmenu.ContextMenu(m);
        sub.setOpenOnClick(true);
        if (f != null) {
            sub.addItem("Editar fatura", e -> abrirEditor(f));
            if (f.getAvisoEnviadoEm() != null) sub.addItem("Reenviar aviso", e -> confirmarEnvioAviso(f));
            if (f.getEstado() == FaturaStudio.Estado.PAGA) {
                sub.addItem(f.temComprovativo() ? "Comprovativo…" : "Anexar comprovativo", e -> abrirPagamento(f, () -> { }));
                sub.addItem("Desmarcar paga", e -> {
                    f.setEstado(FaturaStudio.Estado.PENDENTE);
                    f.setDataPagamento(null);
                    faturaRepo.save(f);
                    atualizar();
                });
            }
        }
        sub.addItem("Histórico do estúdio", e -> abrirHistorico(st));
        sub.addItem("Configurar estúdio", e -> abrirConfigEstudio(st));
        if (f != null) {
            var eliminar = sub.addItem("Eliminar fatura", e -> confirmarEliminar(f));
            eliminar.getElement().getStyle().set("color", "var(--lumo-error-text-color)");
        }
        return m;
    }

    // ---------------------------------------------------------------- Por pagar

    private VerticalLayout criarTabPorPagar() {
        gridPorPagar = new Grid<>(FaturaStudio.class, false);
        gridPorPagar.setSizeFull();
        gridPorPagar.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        gridPorPagar.addColumn(f -> f.getStudio().getNome()).setHeader("Estúdio").setFlexGrow(1).setSortable(true);
        gridPorPagar.addColumn(BillingView::periodoCurto).setHeader("Período").setAutoWidth(true)
                .setComparator(FaturaStudio::getInicio);
        gridPorPagar.addColumn(f -> String.format("%.2f €", f.getValor())).setHeader("Valor").setAutoWidth(true)
                .setComparator(FaturaStudio::getValor);
        gridPorPagar.addColumn(f -> f.getAvisoEnviadoEm() == null ? "Não enviado"
                : pt.studioflow.util.DataUtil.formatar(f.getAvisoEnviadoEm().toLocalDate())
                  + (f.getLembreteEnviadoEm() != null ? " · lembrete " + pt.studioflow.util.DataUtil.formatar(f.getLembreteEnviadoEm().toLocalDate()) : ""))
                .setHeader("Aviso").setAutoWidth(true);
        gridPorPagar.addComponentColumn(this::celulaPagamento).setHeader("Pagamento").setWidth("290px").setFlexGrow(0);
        gridPorPagar.addComponentColumn(f -> menuLinha(f.getStudio(), f)).setWidth("80px").setFlexGrow(0);

        totalPorPagar.getStyle().set("font-weight", "600");
        VerticalLayout v = new VerticalLayout(totalPorPagar, gridPorPagar);
        v.setPadding(false);
        v.setSizeFull();
        return v;
    }

    // ---------------------------------------------------------------- Estúdios (tab)

    private VerticalLayout criarTabEstudios() {
        mostrarInativos.addValueChangeListener(e -> atualizar());
        Span dica = new Span("Clique num estúdio para configurar o plano, a periodicidade, o valor e se pede recibo.");
        dica.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
        HorizontalLayout cab = new HorizontalLayout(dica, mostrarInativos);
        cab.setWidthFull();
        cab.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        cab.setAlignItems(FlexComponent.Alignment.CENTER);
        VerticalLayout v = new VerticalLayout(cab, criarGridEstudios());
        v.setPadding(false);
        v.setSizeFull();
        return v;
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

    /** Etiqueta colorida; o fundo é a própria cor translúcida, para ler bem em claro e escuro. */
    private static Span badge(String texto, String fundo, String cor) {
        Span b = new Span(texto);
        boolean solido = "white".equals(cor);
        b.getStyle().set("background", solido ? fundo : cor + "26").set("color", solido ? cor : cor)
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

        Button carregar = new Button("Carregar", VaadinIcon.UPLOAD.create(), e -> abrirUploadRecibo(f, refrescar));
        carregar.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        carregar.getElement().setAttribute("title", "Carregar o recibo (segue em anexo com o aviso de pagamento)");
        h.add(carregar);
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
            Button b = new Button("Emitido sem ficheiro", e -> {
                f.setReciboEmitidoEm(LocalDate.now(LISBOA));
                faturaRepo.save(f);
                refrescar.run();
            });
            b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY_INLINE);
            b.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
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
        upload.setUploadButton(new Button("Escolher ficheiro", VaadinIcon.UPLOAD.create()));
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
            Button cfg = iconButton(VaadinIcon.COG, "Configurar", () -> abrirConfigEstudio(st));
            Button hist = iconButton(VaadinIcon.CALENDAR, "Histórico mês a mês", () -> abrirHistorico(st));
            HorizontalLayout h = new HorizontalLayout(cfg, hist);
            h.setSpacing(false);
            return h;
        }).setAutoWidth(true).setFlexGrow(0);
        gridEstudios.addItemClickListener(e -> abrirConfigEstudio(e.getItem()));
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
        Span conta = badgeConta(st);
        if (conta != null) h.add(conta);
        if (emFalta > 0) h.add(badge(emFalta + (emFalta == 1 ? " fatura em falta" : " faturas em falta"), "#fff3e0", "#E67E22"));
        if (h.getComponentCount() == 0) {
            if (st.getPlano() == null) h.add(new Span("—"));
            else h.add(badge("Em dia", "#e8f5e9", "#27AE60"));
        }
        return h;
    }

    /**
     * O que o estúdio está a ver na app por causa do atraso: "Aviso na app" (faixa ao admin)
     * ou "Acesso suspenso"; e "Sem avisos até" quando há um acordo. Null = nada.
     */
    private Span badgeConta(Studio st) {
        LocalDate hoje = LocalDate.now(LISBOA);
        if (st.getBillingDesbloqueadoAte() != null && !hoje.isAfter(st.getBillingDesbloqueadoAte())) {
            Span b = badge("Sem avisos até " + pt.studioflow.util.DataUtil.formatar(st.getBillingDesbloqueadoAte()), "", "#7f8c9b");
            b.getElement().setAttribute("title", "Acordo de pagamento: não vê avisos nem é suspenso até esta data.");
            return b;
        }
        AvisoPagamentoEstudioService.SituacaoConta sc = avisoPagamento.situacaoConta(st, hoje);
        if (sc.suspensa()) {
            Span b = badge("🔒 Acesso suspenso", "", "#C62828");
            b.getElement().setAttribute("title", "A equipa só consegue abrir a página da subscrição. Atraso de "
                    + sc.diasAtraso() + " dias.");
            return b;
        }
        if (sc.aviso()) {
            Span b = badge("⚠ Aviso na app", "", "#E67E22");
            b.getElement().setAttribute("title", "O admin do estúdio vê a faixa de pagamento em atraso (" + sc.diasAtraso()
                    + " dias). " + (sc.suspendeEm() != null
                    ? "Acesso suspenso a " + pt.studioflow.util.DataUtil.formatar(sc.suspendeEm()) + "."
                    : "Sem suspensão automática."));
            return b;
        }
        return null;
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

        Checkbox bloqueio = new Checkbox("Suspender o acesso se houver uma fatura em atraso há mais de "
                + avisoPagamento.getDiasSuspensao() + " dias");
        bloqueio.setValue(st.isBillingBloqueioAuto());
        bloqueio.setTooltipText("A equipa do estúdio só consegue abrir a página da subscrição até pagar ou enviar o "
                + "comprovativo. Alunos e kiosk não são afetados. Com mais de " + avisoPagamento.getDiasAvisoAtraso()
                + " dias de atraso o admin vê sempre um aviso.");
        DatePicker desbloqueado = new DatePicker("Sem avisos nem suspensão até");
        desbloqueado.setLocale(new Locale("pt", "PT"));
        desbloqueado.setValue(st.getBillingDesbloqueadoAte());
        desbloqueado.setClearButtonVisible(true);
        desbloqueado.setHelperText("Para dar mais tempo a um estúdio (acordo de pagamento).");

        FormLayout form = new FormLayout(plano, periodicidade, inicio, valor, recibo, nif, bloqueio, desbloqueado, notas);
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("440px", 2));
        form.setColspan(plano, 2);
        form.setColspan(bloqueio, 2);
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
            boolean mudouPlano = plano.getValue() != null && (st.getPlano() == null
                    || !Objects.equals(st.getPlano().getId(), plano.getValue().getId()));
            st.setPlano(plano.getValue());
            if (mudouPlano) st.aplicarModulosDoPlano();
            st.setBillingPeriodicidade(anual ? "ANUAL" : "MENSAL");
            st.setBillingInicio(inicio.getValue());
            st.setBillingValor(valor.getValue() != null ? Math.round(valor.getValue() * 100) / 100.0 : null);
            st.setBillingNecessitaRecibo(recibo.getValue());
            st.setBillingNif(nif.getValue().isBlank() ? null : nif.getValue().trim());
            st.setBillingNotas(notas.getValue().isBlank() ? null : notas.getValue().trim());
            st.setBillingBloqueioAuto(bloqueio.getValue());
            st.setBillingDesbloqueadoAte(desbloqueado.getValue());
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
        g.addComponentColumn(l -> {
            if (l.fatura() == null || !l.inicioDaFatura() || l.fatura().getDataPagamento() == null) return new Span("");
            HorizontalLayout h = new HorizontalLayout(new Span(pt.studioflow.util.DataUtil.formatar(l.fatura().getDataPagamento())));
            h.setAlignItems(FlexComponent.Alignment.CENTER);
            h.getStyle().set("gap", "6px");
            if (l.fatura().temComprovativo()) h.add(linkComprovativo(l.fatura()));
            return h;
        }).setHeader("Paga em").setAutoWidth(true);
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
                    h.add(iconButton(VaadinIcon.CHECK, "Marcar paga", () -> abrirPagamento(f, recarregar)));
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

    /**
     * Teste do aviso de pagamento: escolhe o estúdio, o email e (opcional) um recibo de
     * teste. Usa a fatura do mês do estúdio, se existir (com o recibo carregado), ou uma
     * simulada. Não grava nada nem envia ao estúdio.
     */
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
        upload.setUploadButton(new Button("Escolher ficheiro", VaadinIcon.UPLOAD.create()));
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
        rotuloMes.setText(nomeMes(mes));
        List<AvisoPagamentoEstudioService.LinhaEstudioMes> linhas = avisoPagamento.situacaoMes(mes);
        gridMes.setItems(linhas);
        atualizarPassos(linhas);

        List<FaturaStudio> porPagar = faturaRepo.findAllByOrderByAnoDescMesDesc().stream()
                .filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA)
                .sorted(Comparator.comparing((FaturaStudio f) -> f.getDataVencimento() != null
                        ? f.getDataVencimento() : f.getInicio().atDay(1)))
                .toList();
        gridPorPagar.setItems(porPagar);
        double total = porPagar.stream().mapToDouble(FaturaStudio::getValor).sum();
        totalPorPagar.setText(porPagar.isEmpty() ? "Nada por pagar."
                : String.format("%d %s por pagar · %.2f €", porPagar.size(),
                        porPagar.size() == 1 ? "fatura" : "faturas", total));
        tabPorPagar.setLabel(porPagar.isEmpty() ? "Por pagar" : "Por pagar (" + porPagar.size() + ")");

        gridEstudios.setItems(studioRepo.findAll().stream()
                .filter(st -> mostrarInativos.getValue() || st.isAtivo())
                .sorted(Comparator.comparing((Studio st) -> st.getPlano() == null)
                        .thenComparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER))
                .toList());
    }

    /** Excel com tudo o que foi recebido num ano, por estúdio e por mês (para o contabilista). */
    private void abrirExportacaoAnual() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Exportar recebimentos");
        d.setWidth("420px");
        int esteAno = LocalDate.now(LISBOA).getYear();
        Select<Integer> ano = new Select<>();
        ano.setLabel("Ano");
        ano.setItems(esteAno, esteAno - 1, esteAno - 2);
        ano.setValue(LocalDate.now(LISBOA).getMonthValue() == 1 ? esteAno - 1 : esteAno);
        Span resumo = new Span();
        resumo.getStyle().set("font-size", "13px").set("color", "var(--cf-text-secondary)");
        com.vaadin.flow.component.html.Anchor link = new com.vaadin.flow.component.html.Anchor();
        link.getElement().setAttribute("download", true);
        Button descarregar = new Button("Descarregar Excel", VaadinIcon.DOWNLOAD.create());
        descarregar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        link.add(descarregar);
        Runnable atualizar = () -> {
            int a = ano.getValue();
            var pagas = relatorio.pagasNoAno(a);
            resumo.setText(pagas.size() + (pagas.size() == 1 ? " pagamento" : " pagamentos") + String.format(
                    " em %d, total %.2f €. Inclui uma folha por estúdio e mês.", a,
                    pagas.stream().mapToDouble(FaturaStudio::getValor).sum()));
            link.setHref(new com.vaadin.flow.server.StreamResource("CoreoFlow_recebimentos_" + a + ".xlsx", () -> {
                try {
                    return new java.io.ByteArrayInputStream(relatorio.excelAno(a));
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }));
        };
        ano.addValueChangeListener(e -> atualizar.run());
        atualizar.run();
        d.add(new VerticalLayout(ano, resumo) {{ setPadding(false); }});
        d.getFooter().add(new Button("Fechar", e -> d.close()), link);
        d.open();
    }
}
