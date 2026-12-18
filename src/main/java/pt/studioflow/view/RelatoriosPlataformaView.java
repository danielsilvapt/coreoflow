package pt.studioflow.view;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.StreamResource;

import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.service.RelatorioPlataformaService;

/** Relatório da plataforma a pedido, para qualquer período (o mesmo que chega por email às 8h30). */
@Route(value = "admin/relatorios", layout = MainLayout.class)
@PageTitle("Relatórios | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class RelatoriosPlataformaView extends VerticalLayout {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");

    private final RelatorioPlataformaService service;
    private final Select<String> periodo = new Select<>();
    private final DatePicker de = new DatePicker("De");
    private final DatePicker ate = new DatePicker("Até (inclusive)");
    private final Div preview = new Div();
    private final Anchor descarregar = new Anchor();
    private LocalDateTime inicio;
    private LocalDateTime fim;
    private String htmlAtual;

    public RelatoriosPlataformaView(RelatorioPlataformaService service) {
        this.service = service;
        setSizeFull();
        setPadding(true);

        H2 titulo = new H2("Relatórios");
        titulo.addClassName("cf-page-title");
        Span sub = new Span("Acessos, alterações, erros, segurança, faturação e sistema, para o período que quiseres. "
                + "Todos os dias às 8h30 recebes o de ontem em " + service.getAdminEmail() + ".");
        sub.addClassName("cf-page-subtitle");

        periodo.setLabel("Período");
        periodo.setItems("Últimas 24 horas", "Hoje", "Ontem", "Últimos 7 dias", "Este mês", "Mês passado", "Personalizado");
        periodo.setValue("Ontem");
        LocalDate hoje = LocalDate.now(LISBOA);
        de.setValue(hoje.minusDays(7));
        ate.setValue(hoje.minusDays(1));
        de.setMax(hoje);
        ate.setMax(hoje);
        de.setVisible(false);
        ate.setVisible(false);
        periodo.addValueChangeListener(e -> {
            boolean p = "Personalizado".equals(e.getValue());
            de.setVisible(p);
            ate.setVisible(p);
            gerar();
        });
        de.addValueChangeListener(e -> { if (de.isVisible()) gerar(); });
        ate.addValueChangeListener(e -> { if (ate.isVisible()) gerar(); });

        Button enviar = new Button("Enviar-me por email", VaadinIcon.ENVELOPE_O.create(), e -> enviar());
        enviar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button atualizar = new Button("Atualizar", VaadinIcon.REFRESH.create(), e -> gerar());
        atualizar.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        Button btnDescarregar = new Button("Descarregar", VaadinIcon.DOWNLOAD.create());
        btnDescarregar.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        descarregar.add(btnDescarregar);
        descarregar.getElement().setAttribute("download", true);

        HorizontalLayout filtros = new HorizontalLayout(periodo, de, ate, atualizar, descarregar, enviar);
        filtros.setAlignItems(FlexComponent.Alignment.BASELINE);
        filtros.getStyle().set("flex-wrap", "wrap");

        preview.setWidthFull();
        preview.getStyle().set("overflow", "auto").set("flex", "1").set("border-radius", "14px");

        add(new VerticalLayout(titulo, sub) {{ setPadding(false); setSpacing(false); }}, filtros, preview);
        gerar();
    }

    private boolean calcularPeriodo() {
        LocalDate hoje = LocalDate.now(LISBOA);
        LocalDateTime agora = LocalDateTime.now(LISBOA);
        switch (periodo.getValue()) {
            case "Últimas 24 horas" -> { inicio = agora.minusHours(24); fim = agora; }
            case "Hoje" -> { inicio = hoje.atStartOfDay(); fim = agora; }
            case "Últimos 7 dias" -> { inicio = hoje.minusDays(7).atStartOfDay(); fim = hoje.atStartOfDay(); }
            case "Este mês" -> { inicio = hoje.withDayOfMonth(1).atStartOfDay(); fim = agora; }
            case "Mês passado" -> {
                inicio = hoje.withDayOfMonth(1).minusMonths(1).atStartOfDay();
                fim = hoje.withDayOfMonth(1).atStartOfDay();
            }
            case "Personalizado" -> {
                if (de.getValue() == null || ate.getValue() == null || ate.getValue().isBefore(de.getValue())) return false;
                inicio = de.getValue().atStartOfDay();
                fim = ate.getValue().plusDays(1).atStartOfDay();
            }
            default -> { inicio = hoje.minusDays(1).atStartOfDay(); fim = hoje.atStartOfDay(); }
        }
        return true;
    }

    private void gerar() {
        if (!calcularPeriodo()) {
            Notification.show("Escolha datas válidas (o \"até\" não pode ser antes do \"de\").");
            return;
        }
        try {
            htmlAtual = service.html(service.gerar(inicio, fim));
            preview.removeAll();
            preview.add(new Html("<div>" + htmlAtual + "</div>"));
            String nome = "relatorio-coreoflow-" + inicio.toLocalDate() + ".html";
            byte[] bytes = ("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Relatório CoreoFlow</title></head><body style=\"margin:0\">"
                    + htmlAtual + "</body></html>").getBytes(StandardCharsets.UTF_8);
            descarregar.setHref(new StreamResource(nome, () -> new ByteArrayInputStream(bytes)));
        } catch (Exception ex) {
            preview.removeAll();
            preview.add(new Span("Não foi possível gerar o relatório: " + ex.getMessage()));
        }
    }

    private void enviar() {
        if (inicio == null) return;
        try {
            service.enviar(service.getAdminEmail(), inicio, fim, null);
            Notification.show("Relatório enviado para " + service.getAdminEmail())
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        } catch (Exception ex) {
            Notification.show("Não foi possível enviar: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }
}
