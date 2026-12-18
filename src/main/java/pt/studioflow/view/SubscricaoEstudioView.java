package pt.studioflow.view;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MemoryBuffer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.StreamResource;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import pt.studioflow.config.TenantContext;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.service.AvisoPagamentoEstudioService;
import pt.studioflow.util.DataUtil;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Subscrição CoreoFlow vista pelo estúdio (perfil ADMIN): o plano, os dados para
 * pagamento, o histórico das faturas da plataforma, o recibo de cada uma e o envio do
 * comprovativo de pagamento (fica "a aguardar confirmação" até o superadmin confirmar).
 * Só mostra as faturas do estúdio da sessão.
 */
@Route(value = "subscricao", layout = MainLayout.class)
@PageTitle("Subscrição CoreoFlow | CoreoFlow")
@RolesAllowed("ADMIN")
public class SubscricaoEstudioView extends VerticalLayout {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = new Locale("pt", "PT");

    private final FaturaStudioRepository faturaRepo;
    private final AvisoPagamentoEstudioService billing;
    private final Studio studio;
    private final Grid<FaturaStudio> grid = new Grid<>(FaturaStudio.class, false);
    private final HorizontalLayout resumo = new HorizontalLayout();

    public SubscricaoEstudioView(FaturaStudioRepository faturaRepo, AvisoPagamentoEstudioService billing) {
        this.faturaRepo = faturaRepo;
        this.billing = billing;
        this.studio = TenantContext.getCurrentStudio();
        setSizeFull();
        setPadding(false);
        addClassName("cf-page");

        H2 titulo = new H2("Subscrição CoreoFlow");
        titulo.getStyle().set("margin", "0");
        if (studio == null) {
            add(titulo, new Span("Sem estúdio associado à sessão."));
            return;
        }

        resumo.setWidthFull();
        resumo.getStyle().set("flex-wrap", "wrap").set("gap", "12px");

        H3 hist = new H3("Histórico de pagamentos");
        hist.getStyle().set("margin", "8px 0 0");
        criarGrid();
        add(titulo, resumo, hist, grid);
        atualizar();
    }

    private static Span badge(String texto, String cor) {
        Span b = new Span(texto);
        b.getStyle().set("background", cor + "26").set("color", cor).set("padding", "2px 8px")
                .set("border-radius", "10px").set("font-size", "12px").set("font-weight", "600")
                .set("white-space", "nowrap");
        return b;
    }

    private static String periodo(FaturaStudio f) {
        String ini = Month.of(f.getMes()).getDisplayName(TextStyle.SHORT, PT) + " " + f.getAno();
        if (!f.isAnual()) return ini;
        return "Anual: " + ini + " – " + f.getFim().getMonth().getDisplayName(TextStyle.SHORT, PT) + " " + f.getFim().getYear();
    }

    private Div card(String titulo, Component... conteudo) {
        Span t = new Span(titulo);
        t.getStyle().set("font-size", "12px").set("text-transform", "uppercase")
                .set("color", "var(--cf-text-tertiary)").set("font-weight", "600");
        VerticalLayout v = new VerticalLayout(t);
        v.setPadding(false);
        v.setSpacing(false);
        v.getStyle().set("gap", "4px");
        v.add(conteudo);
        Div d = new Div(v);
        d.getStyle().set("background", "var(--cf-surface)").set("border-radius", "12px")
                .set("box-shadow", "var(--cf-shadow-sm)").set("padding", "14px 18px")
                .set("flex", "1 1 260px").set("min-width", "240px");
        return d;
    }

    private static Span forte(String s) {
        Span x = new Span(s);
        x.getStyle().set("font-size", "18px").set("font-weight", "700");
        return x;
    }

    private static Span fraco(String s) {
        Span x = new Span(s);
        x.getStyle().set("font-size", "13px").set("color", "var(--cf-text-secondary)");
        return x;
    }

    private void atualizar() {
        List<FaturaStudio> faturas = faturaRepo.findByStudioOrderByAnoDescMesDesc(studio);
        grid.setItems(faturas);

        resumo.removeAll();
        if (studio.getPlano() != null) {
            resumo.add(card("O seu plano", forte(studio.getPlano().getNome()),
                    fraco(String.format(PT, "%.2f € por %s", AvisoPagamentoEstudioService.valorPeriodo(studio),
                            studio.isBillingAnual() ? "ano" : "mês")
                            + (studio.isBillingAnual() ? " · renova em "
                            + Month.of(AvisoPagamentoEstudioService.mesRenovacao(studio)).getDisplayName(TextStyle.FULL, PT) : ""))));
        }
        List<FaturaStudio> abertas = faturas.stream().filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA).toList();
        double emAberto = abertas.stream().filter(f -> !f.aguardaConfirmacao()).mapToDouble(FaturaStudio::getValor).sum();
        resumo.add(card("Por pagar", forte(String.format(PT, "%.2f €", emAberto)),
                fraco(abertas.isEmpty() ? "Está tudo pago. Obrigado!"
                        : abertas.stream().anyMatch(FaturaStudio::aguardaConfirmacao)
                        ? "Comprovativos enviados aguardam confirmação" : "Pague por transferência e envie o comprovativo")));
        Span iban = forte(billing.getIban());
        iban.getStyle().set("font-size", "15px").set("font-family", "monospace");
        resumo.add(card("Pagamento por transferência", iban,
                fraco("Titular: " + billing.getTitular()),
                fraco("Depois de pagar, use \"Enviar comprovativo\" na fatura.")));
    }

    private void criarGrid() {
        grid.setSizeFull();
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        grid.setEmptyStateText("Ainda não há faturas da subscrição.");
        grid.addColumn(SubscricaoEstudioView::periodo).setHeader("Período").setAutoWidth(true);
        grid.addColumn(f -> String.format(PT, "%.2f €", f.getValor())).setHeader("Valor").setAutoWidth(true);
        grid.addColumn(f -> DataUtil.formatar(f.getDataVencimento())).setHeader("Prazo").setAutoWidth(true);
        grid.addComponentColumn(f -> {
            if (f.getEstado() == FaturaStudio.Estado.PAGA)
                return badge("Paga" + (f.getDataPagamento() != null ? " " + DataUtil.formatar(f.getDataPagamento()) : ""), "#27AE60");
            if (f.aguardaConfirmacao()) return badge("Comprovativo enviado — a confirmar", "#1976D2");
            if (f.getDataVencimento() != null && f.getDataVencimento().isBefore(LocalDate.now(LISBOA)))
                return badge("Em atraso", "#E74C3C");
            return badge("Por pagar", "#E67E22");
        }).setHeader("Estado").setAutoWidth(true);
        grid.addComponentColumn(f -> f.temReciboFicheiro()
                ? download(f.getReciboNome(), VaadinIcon.FILE_TEXT_O, "Recibo",
                        () -> billing.obterRecibo(f).map(r -> r.getDados()).orElse(new byte[0]))
                : new Span("—")).setHeader("Recibo").setAutoWidth(true);
        grid.addComponentColumn(f -> {
            HorizontalLayout h = new HorizontalLayout();
            h.setAlignItems(FlexComponent.Alignment.CENTER);
            h.getStyle().set("gap", "8px");
            if (f.temComprovativo()) {
                h.add(download(f.getComprovativoNome(), VaadinIcon.PAPERCLIP, "Comprovativo",
                        () -> billing.obterComprovativo(f).map(c -> c.getDados()).orElse(new byte[0])));
            }
            if (f.getEstado() != FaturaStudio.Estado.PAGA) {
                Button enviar = new Button(f.temComprovativo() ? "Substituir" : "Enviar comprovativo",
                        VaadinIcon.UPLOAD.create(), e -> abrirEnvio(f));
                enviar.addThemeVariants(ButtonVariant.LUMO_SMALL,
                        f.temComprovativo() ? ButtonVariant.LUMO_TERTIARY : ButtonVariant.LUMO_PRIMARY);
                h.add(enviar);
            }
            return h;
        }).setHeader("Comprovativo").setAutoWidth(true);
    }

    private Anchor download(String nome, VaadinIcon icone, String texto, java.util.function.Supplier<byte[]> dados) {
        Anchor a = new Anchor(new StreamResource(nome, () -> new ByteArrayInputStream(dados.get())), "");
        a.getElement().setAttribute("download", true);
        a.getElement().setAttribute("title", nome);
        HorizontalLayout h = new HorizontalLayout(icone.create(), new Span(texto));
        h.setSpacing(false);
        h.getStyle().set("gap", "4px");
        h.setAlignItems(FlexComponent.Alignment.CENTER);
        a.add(h);
        return a;
    }

    private void abrirEnvio(FaturaStudio f) {
        // segurança: só faturas do próprio estúdio
        if (f.getStudio() == null || !Objects.equals(f.getStudio().getId(), studio.getId())) return;
        Dialog d = new Dialog();
        d.setHeaderTitle("Comprovativo de pagamento — " + periodo(f));
        d.setWidth("480px");
        Span info = new Span(String.format(PT, "Valor: %.2f €. Envie o comprovativo da transferência "
                + "(PDF ou imagem, máx. 10 MB). A fatura passa a paga assim que confirmarmos.", f.getValor()));
        info.getStyle().set("font-size", "13px");
        MemoryBuffer buffer = new MemoryBuffer();
        Upload upload = new Upload(buffer);
        upload.setAcceptedFileTypes("application/pdf", ".pdf", "image/png", "image/jpeg", ".png", ".jpg", ".jpeg");
        upload.setMaxFiles(1);
        upload.setMaxFileSize(10 * 1024 * 1024);
        upload.setUploadButton(new Button("Escolher ficheiro", VaadinIcon.UPLOAD.create()));
        upload.setDropLabel(new Span("Largue aqui o comprovativo"));
        upload.addSucceededListener(e -> {
            try {
                AvisoPagamentoEstudioService.Anexo a = new AvisoPagamentoEstudioService.Anexo(
                        e.getFileName(), e.getMIMEType(), buffer.getInputStream().readAllBytes());
                billing.comprovativoDoEstudio(f, a, utilizador());
                d.close();
                atualizar();
                Notification.show("Comprovativo enviado. Obrigado! Vamos confirmar o pagamento.")
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Não foi possível enviar: " + ex.getMessage())
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        upload.addFileRejectedListener(e -> Notification.show(e.getErrorMessage())
                .addThemeVariants(NotificationVariant.LUMO_ERROR));
        VerticalLayout v = new VerticalLayout(info, upload);
        v.setPadding(false);
        d.add(v);
        d.getFooter().add(new Button("Fechar", e -> d.close()));
        d.open();
    }

    private static String utilizador() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null ? a.getName() : null;
    }
}
