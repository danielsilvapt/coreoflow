package pt.studioflow.view;

import java.util.List;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.service.ClientesService;
import pt.studioflow.service.ClientesService.Cliente;
import pt.studioflow.service.ImpersonacaoService;

/** Sucesso dos clientes: envolvimento e onboarding de cada estúdio. */
@Route(value = "admin/clientes", layout = MainLayout.class)
@PageTitle("Clientes | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class ClientesView extends VerticalLayout {

    private final ClientesService clientesService;
    private final ImpersonacaoService impersonacaoService;
    private final Grid<Cliente> grid = new Grid<>(Cliente.class, false);
    private final HorizontalLayout resumo = new HorizontalLayout();

    public ClientesView(ClientesService clientesService, ImpersonacaoService impersonacaoService) {
        this.clientesService = clientesService;
        this.impersonacaoService = impersonacaoService;
        addClassName("cf-page");
        setSizeFull();

        H2 titulo = new H2("Clientes");
        titulo.getStyle().set("margin", "0");
        Span sub = new Span("Quanto cada estúdio usa a app (últimos 30 dias) e em que ponto está o arranque.");
        sub.getStyle().set("color", "var(--cf-text-secondary)").set("font-size", "14px");
        Button atualizar = new Button("Atualizar", VaadinIcon.REFRESH.create(), e -> carregar());
        atualizar.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        HorizontalLayout topo = new HorizontalLayout(new VerticalLayout(titulo, sub) {{ setPadding(false); setSpacing(false); }}, atualizar);
        topo.setWidthFull();
        topo.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        topo.setAlignItems(FlexComponent.Alignment.CENTER);

        resumo.getStyle().set("flex-wrap", "wrap");
        resumo.setSpacing(true);

        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.setSizeFull();
        grid.addComponentColumn(c -> {
            Div d = new Div();
            Span nome = new Span(c.studio().getNome());
            nome.getStyle().set("font-weight", "700").set("display", "block");
            Span plano = new Span(c.studio().getPlano() != null ? c.studio().getPlano().getNome() : "Sem plano");
            plano.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");
            d.add(nome, plano);
            return d;
        }).setHeader("Estúdio").setFlexGrow(2).setSortable(true)
                .setComparator((a, b) -> a.studio().getNome().compareToIgnoreCase(b.studio().getNome()));
        grid.addComponentColumn(c -> {
            Span p = new Span(c.score() + " · " + c.nivel().getLabel());
            p.addClassNames("cf-pill", "cf-pill--" + c.nivel().getTom());
            return p;
        }).setHeader("Envolvimento").setAutoWidth(true).setSortable(true).setComparator(Cliente::score);
        grid.addColumn(c -> {
            Long d = c.diasSemAtividade();
            return d == null ? "Nunca" : d == 0 ? "Hoje" : d == 1 ? "Ontem" : "Há " + d + " dias";
        }).setHeader("Última atividade").setAutoWidth(true).setSortable(true)
                .setComparator((a, b) -> Long.compare(a.diasSemAtividade() == null ? 9999 : a.diasSemAtividade(),
                        b.diasSemAtividade() == null ? 9999 : b.diasSemAtividade()));
        grid.addColumn(Cliente::logins30).setHeader("Logins 30d").setAutoWidth(true).setSortable(true);
        grid.addColumn(Cliente::alteracoes30).setHeader("Registos 30d").setAutoWidth(true).setSortable(true);
        grid.addColumn(c -> c.alunosAtivos() + (c.alunosNovos30() > 0 ? " (+" + c.alunosNovos30() + ")" : ""))
                .setHeader("Alunos ativos (novos)").setAutoWidth(true).setSortable(true)
                .setComparator(Cliente::alunosAtivos);
        grid.addComponentColumn(c -> {
            Div d = new Div();
            Span p = new Span(c.passosFeitos() + "/" + c.onboarding().size());
            p.addClassNames("cf-pill", c.onboardingCompleto() ? "cf-pill--success" : "cf-pill--warning");
            d.add(p);
            if (!c.onboardingCompleto()) {
                Span falta = new Span("Falta: " + String.join(", ", c.emFalta()));
                falta.getStyle().set("display", "block").set("font-size", "12px").set("color", "var(--cf-text-secondary)")
                        .set("margin-top", "4px");
                d.add(falta);
            }
            return d;
        }).setHeader("Onboarding").setFlexGrow(2).setSortable(true).setComparator(Cliente::passosFeitos);
        grid.addComponentColumn(c -> {
            Button ver = new Button("Ver como", VaadinIcon.EYE.create(), e -> verComo(c));
            ver.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            return ver;
        }).setAutoWidth(true).setFlexGrow(0);

        add(topo, resumo, grid);
        carregar();
    }

    private void carregar() {
        List<Cliente> lista = clientesService.clientes();
        grid.setItems(lista);
        resumo.removeAll();
        long risco = lista.stream().filter(c -> c.nivel() == ClientesService.Nivel.RISCO).count();
        long atencao = lista.stream().filter(c -> c.nivel() == ClientesService.Nivel.ATENCAO).count();
        long saudaveis = lista.size() - risco - atencao;
        long onb = lista.stream().filter(c -> !c.onboardingCompleto()).count();
        resumo.add(pill(saudaveis + " saudáveis", "success"), pill(atencao + " a precisar de atenção", "warning"),
                pill(risco + " em risco", "error"), pill(onb + " com arranque por concluir", "info"));
    }

    private static Span pill(String t, String tom) {
        Span s = new Span(t);
        s.addClassNames("cf-pill", "cf-pill--" + tom);
        return s;
    }

    private void verComo(Cliente c) {
        ConfirmDialog d = new ConfirmDialog();
        d.setHeader("Ver como " + c.studio().getNome() + "?");
        d.setText("Vai navegar como o admin do estúdio. Tudo o que alterar fica registado na auditoria em seu nome. "
                + "Para voltar, use o botão \"Voltar ao superadmin\" no topo.");
        d.setCancelable(true);
        d.setCancelText("Cancelar");
        d.setConfirmText("Ver como o estúdio");
        d.addConfirmListener(e -> {
            try {
                impersonacaoService.entrar(c.studio());
                getUI().ifPresent(ui -> ui.getPage().setLocation("/dashboard"));
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        d.open();
    }
}
