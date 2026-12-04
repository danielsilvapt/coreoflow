package pt.studioflow.view;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.config.TenantContext;
import pt.studioflow.model.Studio;
import pt.studioflow.service.ReciboVendusService;
import pt.studioflow.service.ReciboVendusService.DocumentoLinha;
import pt.studioflow.service.ReciboVendusService.OrigemDocumento;

/**
 * Documentos emitidos no Vendus pelo CoreoFlow (recibos dos pagamentos Mollie e das mensalidades
 * marcadas à mão): para quem, valor, PDF; totais e filtros por mês.
 */
@Route(value = "recibos", layout = MainLayout.class)
@PageTitle("Recibos | CoreoFlow")
@RolesAllowed("ADMIN")
public class RecibosView extends VerticalLayout {

    private static final Locale PT = new Locale("pt", "PT");
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final String TODOS = "Todos";

    private final ReciboVendusService service;
    private final Studio studio;

    private final Grid<DocumentoLinha> grid = new Grid<>(DocumentoLinha.class, false);
    private List<DocumentoLinha> todos = new ArrayList<>();

    private final Span recebidoLabel = new Span("0.00€");
    private final Span faturadoLabel = new Span("0.00€");
    private final Span documentosLabel = new Span("0");
    private final Span falhasLabel = new Span("0");

    private final TextField pesquisa = new TextField("Cliente / aluno");
    private final ComboBox<Integer> ano = new ComboBox<>("Ano");
    private final ComboBox<Object> mes = new ComboBox<>("Mês");
    private final ComboBox<String> tipo = new ComboBox<>("Tipo");
    private final ComboBox<Object> origem = new ComboBox<>("Origem");
    private final ComboBox<String> estado = new ComboBox<>("Estado");

    public RecibosView(ReciboVendusService service) {
        this.service = service;
        this.studio = TenantContext.getCurrentStudio();

        setSizeFull();
        setPadding(false);
        setSpacing(false);
        addClassName("cf-page");
        ViewUtils.injetarEstiloBotoesAcao();

        configurarFiltros();
        configurarGrid();
        add(criarHeader(), criarStats(), criarFiltros(), grid);
        carregar();
    }

    private Component criarHeader() {
        HorizontalLayout header = new HorizontalLayout();
        header.setWidthFull();
        header.setAlignItems(Alignment.CENTER);
        header.setJustifyContentMode(JustifyContentMode.BETWEEN);
        header.addClassName("cf-page-header");
        Button refresh = new Button(VaadinIcon.REFRESH.create(), e -> carregar());
        refresh.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        refresh.getElement().setAttribute("aria-label", "Atualizar");
        header.add(new H2("Recibos e Faturas"), refresh);
        return header;
    }

    private Component criarStats() {
        Div row = ViewUtils.statsRow(
                ViewUtils.statCard("Recebido (FR + RG)", recebidoLabel, "#1E8E3E", VaadinIcon.CHECK_CIRCLE),
                ViewUtils.statCard("Faturado (FT)", faturadoLabel, "#1967D2", VaadinIcon.FILE_TEXT),
                ViewUtils.statCard("Documentos", documentosLabel, "#5F6368", VaadinIcon.FILE_O),
                ViewUtils.statCard("Com falha", falhasLabel, "#D93025", VaadinIcon.WARNING));
        row.getStyle().set("margin-top", "var(--lumo-space-m)");
        return row;
    }

    private Component criarFiltros() {
        HorizontalLayout l = new HorizontalLayout(pesquisa, ano, mes, tipo, origem, estado);
        l.addClassName("filter-bar");
        l.setWidthFull();
        l.setAlignItems(Alignment.END);
        l.getStyle().set("flex-wrap", "wrap");
        return l;
    }

    private void configurarFiltros() {
        pesquisa.setPlaceholder("Pesquisar...");
        pesquisa.setPrefixComponent(VaadinIcon.SEARCH.create());
        pesquisa.setClearButtonVisible(true);
        pesquisa.setValueChangeMode(ValueChangeMode.EAGER);

        List<Object> meses = new ArrayList<>();
        meses.add(TODOS);
        for (Month m : Month.values()) meses.add(m);
        mes.setItems(meses);
        mes.setItemLabelGenerator(o -> o instanceof Month m ? capitalizar(m.getDisplayName(TextStyle.FULL, PT)) : TODOS);
        mes.setValue(LocalDate.now().getMonth());
        // O ano é preenchido em carregar(), com os anos que têm documentos.

        tipo.setItems(TODOS, "FR", "RG", "FT");
        tipo.setItemLabelGenerator(t -> switch (t) {
            case "FR" -> "Fatura-Recibo";
            case "RG" -> "Recibo";
            case "FT" -> "Fatura";
            default -> TODOS;
        });
        tipo.setValue(TODOS);

        List<Object> origens = new ArrayList<>();
        origens.add("Todas");
        origens.addAll(List.of(OrigemDocumento.values()));
        origem.setItems(origens);
        origem.setItemLabelGenerator(o -> o instanceof OrigemDocumento od ? od.nome() : "Todas");
        origem.setValue("Todas");

        estado.setItems(TODOS, "Emitidos", "Com falha");
        estado.setValue(TODOS);

        pesquisa.addValueChangeListener(e -> filtrar());
        ano.addValueChangeListener(e -> filtrar());
        mes.addValueChangeListener(e -> filtrar());
        tipo.addValueChangeListener(e -> filtrar());
        origem.addValueChangeListener(e -> filtrar());
        estado.addValueChangeListener(e -> filtrar());
    }

    private void configurarGrid() {
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.setSizeFull();
        grid.addColumn(d -> d.data() != null ? d.data().format(DATA) : "—").setHeader("Data")
                .setAutoWidth(true).setFlexGrow(0)
                .setComparator((a, b) -> a.data() == null ? -1 : b.data() == null ? 1 : a.data().compareTo(b.data()));
        grid.addComponentColumn(this::documento).setHeader("Documento").setAutoWidth(true).setFlexGrow(0);
        grid.addComponentColumn(this::cliente).setHeader("Cliente").setFlexGrow(1);
        grid.addColumn(DocumentoLinha::descricao).setHeader("Descrição").setFlexGrow(2);
        grid.addColumn(d -> d.origem().nome()).setHeader("Origem").setAutoWidth(true).setFlexGrow(0);
        grid.addColumn(d -> euros(d.valor())).setHeader("Valor").setTextAlign(ColumnTextAlign.END)
                .setAutoWidth(true).setFlexGrow(0);
        grid.addComponentColumn(this::acoes).setHeader("").setAutoWidth(true).setFlexGrow(0);
        grid.setEmptyStateText("Sem documentos para os filtros escolhidos.");
    }

    private Component documento(DocumentoLinha d) {
        if (d.falhou()) {
            Span s = new Span("Falhou");
            s.getElement().getThemeList().add("badge error");
            s.getElement().setAttribute("title", d.erro() != null ? d.erro() : "");
            return s;
        }
        Span numero = new Span(d.numero());
        numero.getStyle().set("font-weight", "600");
        return numero;
    }

    private Component cliente(DocumentoLinha d) {
        Div div = new Div(new Span(d.cliente()));
        if (d.aluno() != null && !d.aluno().equals(d.cliente())) {
            Span aluno = new Span("Aluno: " + d.aluno());
            aluno.getStyle().set("display", "block").set("font-size", "var(--lumo-font-size-xs)")
                    .set("color", "var(--lumo-secondary-text-color)");
            div.add(aluno);
        }
        return div;
    }

    private Component acoes(DocumentoLinha d) {
        HorizontalLayout l = new HorizontalLayout();
        l.setSpacing(false);
        if (!d.falhou()) {
            l.add(VendusPdf.link(service, studio, d.referencia(), d.numero()));
        } else if (d.origem() != OrigemDocumento.MENSALIDADE) {
            l.add(ViewUtils.botaoAcao(VaadinIcon.REFRESH, "btn-vendus", "Tentar emitir de novo", e -> {
                service.repetir(d.origem(), d.origemId());
                carregar();
                Notification.show("Pedido repetido no Vendus.", 3000, Notification.Position.BOTTOM_START)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            }));
        }
        return l;
    }

    private void carregar() {
        if (studio == null) return;
        todos = service.documentos(studio);
        TreeSet<Integer> anos = new TreeSet<>(java.util.Comparator.reverseOrder());
        anos.add(LocalDate.now().getYear());
        todos.stream().filter(d -> d.data() != null).forEach(d -> anos.add(d.data().getYear()));
        Integer atual = ano.getValue();
        ano.setItems(anos);
        ano.setValue(atual != null && anos.contains(atual) ? atual : LocalDate.now().getYear());
        filtrar();
    }

    private void filtrar() {
        String q = pesquisa.getValue() != null ? pesquisa.getValue().trim().toLowerCase() : "";
        List<DocumentoLinha> filtrados = todos.stream()
                .filter(d -> ano.getValue() == null || (d.data() != null && d.data().getYear() == ano.getValue()))
                .filter(d -> !(mes.getValue() instanceof Month m) || (d.data() != null && d.data().getMonth() == m))
                .filter(d -> tipo.getValue() == null || TODOS.equals(tipo.getValue()) || tipo.getValue().equals(d.tipo()))
                .filter(d -> !(origem.getValue() instanceof OrigemDocumento o) || d.origem() == o)
                .filter(d -> estado.getValue() == null || TODOS.equals(estado.getValue())
                        || ("Com falha".equals(estado.getValue()) == d.falhou()))
                .filter(d -> q.isEmpty() || contem(d.cliente(), q) || contem(d.aluno(), q) || contem(d.numero(), q))
                .toList();
        grid.setItems(filtrados);

        BigDecimal recebido = filtrados.stream().filter(DocumentoLinha::recebimento).map(this::valor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal faturado = filtrados.stream().filter(d -> !d.falhou() && "FT".equals(d.tipo())).map(this::valor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        recebidoLabel.setText(euros(recebido));
        faturadoLabel.setText(euros(faturado));
        documentosLabel.setText(String.valueOf(filtrados.stream().filter(d -> !d.falhou()).count()));
        falhasLabel.setText(String.valueOf(filtrados.stream().filter(DocumentoLinha::falhou).count()));
    }

    private BigDecimal valor(DocumentoLinha d) {
        return d.valor() != null ? d.valor() : BigDecimal.ZERO;
    }

    private static boolean contem(String s, String q) {
        return s != null && s.toLowerCase().contains(q);
    }

    private static String euros(BigDecimal v) {
        return v == null ? "—" : String.format(PT, "%.2f€", v);
    }

    private static String capitalizar(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
