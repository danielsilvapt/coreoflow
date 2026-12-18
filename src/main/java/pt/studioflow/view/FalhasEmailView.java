package pt.studioflow.view;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.RegistoEmail;
import pt.studioflow.model.RegistoEmailDestinatario;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.RegistoEmailDestinatarioRepository;
import pt.studioflow.repository.RegistoEmailRepository;
import pt.studioflow.repository.StudioRepository;
import pt.studioflow.service.AlertaFalhaEmailService;
import pt.studioflow.util.DataUtil;

/** Emails que falharam em todos os estúdios, com o motivo e o que fazer. */
@Route(value = "admin/falhas-email", layout = MainLayout.class)
@PageTitle("Falhas de email | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class FalhasEmailView extends VerticalLayout {

    private final RegistoEmailRepository registoRepo;
    private final RegistoEmailDestinatarioRepository destRepo;
    private final Map<Long, String> nomes = new HashMap<>();
    private final Grid<RegistoEmail> grid = new Grid<>(RegistoEmail.class, false);
    private final ComboBox<Integer> periodo = new ComboBox<>("Período");

    public FalhasEmailView(RegistoEmailRepository registoRepo, RegistoEmailDestinatarioRepository destRepo,
                           StudioRepository studioRepo) {
        this.registoRepo = registoRepo;
        this.destRepo = destRepo;
        for (Studio s : studioRepo.findAll()) nomes.put(s.getId(), s.getNome());
        addClassName("cf-page");
        setSizeFull();

        H2 titulo = new H2("Falhas de email");
        titulo.getStyle().set("margin", "0");
        Span sub = new Span("Envios recusados ou com destinatários que não receberam, em todos os estúdios. "
                + "Clique numa linha para ver quem falhou e porquê.");
        sub.getStyle().set("color", "var(--cf-text-secondary)").set("font-size", "14px");

        periodo.setItems(7, 30, 90);
        periodo.setItemLabelGenerator(d -> "Últimos " + d + " dias");
        periodo.setValue(30);
        periodo.addValueChangeListener(e -> carregar());
        HorizontalLayout topo = new HorizontalLayout(new Div(titulo, sub), periodo);
        topo.setWidthFull();
        topo.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);
        topo.setAlignItems(FlexComponent.Alignment.END);

        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.setSizeFull();
        grid.addColumn(r -> DataUtil.formatar(r.getData().toLocalDate()) + " " + String.format("%02d:%02d",
                r.getData().getHour(), r.getData().getMinute())).setHeader("Data").setAutoWidth(true).setFlexGrow(0);
        grid.addColumn(r -> nomes.getOrDefault(r.getStudioId(), "—")).setHeader("Estúdio").setAutoWidth(true).setSortable(true);
        grid.addColumn(RegistoEmail::getAssunto).setHeader("Assunto").setFlexGrow(2);
        grid.addComponentColumn(r -> {
            boolean recusado = r.getEstado() == RegistoEmail.Estado.FALHOU;
            Span p = new Span(recusado ? "Envio recusado" : r.getNumFalhados() + " de " + r.getNumDestinatarios() + " falharam");
            p.addClassNames("cf-pill", "cf-pill--error");
            return p;
        }).setHeader("Falha").setAutoWidth(true);
        grid.addColumn(r -> r.getErro() != null ? r.getErro() : "").setHeader("Erro").setFlexGrow(2);
        grid.setItemDetailsRenderer(new com.vaadin.flow.data.renderer.ComponentRenderer<>(this::detalhe));
        grid.setDetailsVisibleOnClick(true);

        add(topo, grid);
        carregar();
    }

    private void carregar() {
        int dias = periodo.getValue() != null ? periodo.getValue() : 30;
        grid.setItems(registoRepo.comFalhasDesde(LocalDateTime.now().minusDays(dias), PageRequest.of(0, 500)));
    }

    private Div detalhe(RegistoEmail r) {
        Div d = new Div();
        d.getStyle().set("padding", "8px 12px");
        List<RegistoEmailDestinatario> falhas = destRepo.findByRegistoIdOrderByNomeAsc(r.getId()).stream()
                .filter(x -> x.getEstado() != null && x.getEstado().isFalha()).toList();
        if (falhas.isEmpty()) {
            d.add(new Span(r.getErro() != null ? "Motivo: " + r.getErro() : "Sem detalhe por destinatário."));
            return d;
        }
        for (RegistoEmailDestinatario x : falhas) {
            var diag = AlertaFalhaEmailService.diagnosticar(x.getEstado(), x.getDetalhe());
            Div linha = new Div();
            linha.getStyle().set("margin-bottom", "10px");
            Span quem = new Span((x.getNome() != null ? x.getNome() + " · " : "") + x.getEmail() + " — " + x.getEstado().getLabel());
            quem.getStyle().set("font-weight", "600").set("display", "block");
            Span causa = new Span(diag.causa() + ". " + diag.acao());
            causa.getStyle().set("font-size", "13px").set("color", "var(--cf-text-secondary)");
            linha.add(quem, causa);
            d.add(linha);
        }
        return d;
    }
}
