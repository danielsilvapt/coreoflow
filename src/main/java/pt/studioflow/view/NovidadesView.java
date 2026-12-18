package pt.studioflow.view;

import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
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
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.Novidade;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.NovidadeRepository;
import pt.studioflow.repository.StudioRepository;
import pt.studioflow.service.NovidadeService;
import pt.studioflow.util.DataUtil;

import java.util.Comparator;
import java.util.List;

/**
 * Novidades da plataforma e comunicados aos estúdios: lista (rascunho/enviada), editor
 * com pré-visualização do email, envio de teste e envio aos estúdios escolhidos.
 */
@Route(value = "admin/novidades", layout = MainLayout.class)
@PageTitle("Novidades | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class NovidadesView extends VerticalLayout {

    private final NovidadeRepository repo;
    private final StudioRepository studioRepo;
    private final NovidadeService service;
    private final Grid<Novidade> grid = new Grid<>(Novidade.class, false);

    public NovidadesView(NovidadeRepository repo, StudioRepository studioRepo, NovidadeService service) {
        this.repo = repo;
        this.studioRepo = studioRepo;
        this.service = service;
        setSizeFull();
        setPadding(false);
        addClassName("cf-page");

        H2 titulo = new H2("Novidades e comunicados");
        titulo.getStyle().set("margin", "0");
        Button nova = new Button("Nova", VaadinIcon.PLUS.create(), e -> abrirEditor(new Novidade()));
        nova.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        HorizontalLayout topo = new HorizontalLayout(titulo, nova);
        topo.setWidthFull();
        topo.setAlignItems(FlexComponent.Alignment.CENTER);
        topo.setJustifyContentMode(FlexComponent.JustifyContentMode.BETWEEN);

        Span dica = new Span("Registe aqui cada funcionalidade ou melhoria lançada e envie-a por email aos estúdios. "
                + "Os rascunhos ficam guardados até os enviar.");
        dica.getStyle().set("font-size", "13px").set("color", "var(--cf-text-tertiary)");

        criarGrid();
        add(topo, dica, grid);
        atualizar();
    }

    private static Span badge(String texto, String cor) {
        Span b = new Span(texto);
        b.getStyle().set("background", cor + "26").set("color", cor).set("padding", "2px 8px")
                .set("border-radius", "10px").set("font-size", "12px").set("font-weight", "600")
                .set("white-space", "nowrap");
        return b;
    }

    private void criarGrid() {
        grid.setSizeFull();
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        grid.setEmptyStateText("Ainda não há novidades.");
        grid.addColumn(n -> DataUtil.formatar(n.getCriadaEm().toLocalDate())).setHeader("Data").setAutoWidth(true);
        grid.addComponentColumn(n -> n.getTipo() == Novidade.Tipo.NOVIDADE
                ? badge("Novidade", "#7B61FF") : badge("Comunicado", "#16A085")).setHeader("Tipo").setAutoWidth(true);
        grid.addColumn(Novidade::getTitulo).setHeader("Título").setFlexGrow(1);
        grid.addComponentColumn(n -> n.getEnviadaEm() == null ? badge("Rascunho", "#E67E22")
                : badge("Enviada " + DataUtil.formatar(n.getEnviadaEm().toLocalDate()) + " · "
                        + n.getEnviadaPara() + " estúdios", "#27AE60")).setHeader("Estado").setAutoWidth(true);
        grid.addComponentColumn(n -> {
            Button ver = new Button("Ver e enviar", VaadinIcon.ENVELOPE_O.create(), e -> abrirPreview(n));
            ver.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            Button editar = new Button(VaadinIcon.EDIT.create(), e -> abrirEditor(n));
            editar.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            editar.getElement().setAttribute("title", "Editar");
            Button apagar = new Button(VaadinIcon.TRASH.create(), e -> confirmarApagar(n));
            apagar.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);
            apagar.getElement().setAttribute("title", "Eliminar");
            HorizontalLayout h = new HorizontalLayout(ver, editar, apagar);
            h.setSpacing(false);
            return h;
        }).setAutoWidth(true).setFlexGrow(0);
        grid.addItemDoubleClickListener(e -> abrirPreview(e.getItem()));
    }

    private void atualizar() {
        grid.setItems(repo.findAllByOrderByCriadaEmDesc());
    }

    private void abrirEditor(Novidade n) {
        Dialog d = new Dialog();
        d.setHeaderTitle(n.getId() == null ? "Nova novidade" : "Editar");
        d.setWidth("760px");

        Select<Novidade.Tipo> tipo = new Select<>();
        tipo.setLabel("Tipo");
        tipo.setItems(Novidade.Tipo.values());
        tipo.setItemLabelGenerator(t -> t == Novidade.Tipo.NOVIDADE ? "Novidade / melhoria" : "Comunicado");
        tipo.setValue(n.getTipo());
        TextField titulo = new TextField("Título");
        titulo.setWidthFull();
        titulo.setValue(n.getTitulo() != null ? n.getTitulo() : "");
        TextArea texto = new TextArea("Texto");
        texto.setWidthFull();
        texto.setMinHeight("320px");
        texto.setValue(n.getTexto() != null ? n.getTexto() : "");
        texto.setHelperText("Parágrafos separados por uma linha em branco. Linhas começadas por \"- \" ficam em lista. "
                + "**texto** fica a negrito. O email começa por \"Olá {estúdio},\" e termina com \"Equipa CoreoFlow\".");

        HorizontalLayout linha = new HorizontalLayout(tipo, titulo);
        linha.setWidthFull();
        linha.expand(titulo);
        d.add(new VerticalLayout(linha, texto));

        Button guardar = new Button("Guardar", e -> {
            if (titulo.isEmpty()) {
                Notification.show("Indique o título").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            n.setTipo(tipo.getValue());
            n.setTitulo(titulo.getValue().trim());
            n.setTexto(texto.getValue());
            Novidade gravada = repo.save(n);
            d.close();
            atualizar();
            abrirPreview(gravada);
        });
        guardar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancelar", e -> d.close()), guardar);
        d.open();
    }

    /** Pré-visualização do email, com envio de teste e envio aos estúdios. */
    private void abrirPreview(Novidade n) {
        Dialog d = new Dialog();
        d.setHeaderTitle(NovidadeService.assunto(n));
        d.setWidth("760px");
        d.setHeight("90vh");

        Div preview = new Div(new Html("<div>" + service.html(n, "Nome do Estúdio") + "</div>"));
        preview.getStyle().set("border-radius", "12px").set("overflow", "auto").set("flex", "1");

        EmailField para = new EmailField();
        para.setValue("dfc.daniel@gmail.com");
        para.setWidth("260px");
        Button teste = new Button("Enviar teste", VaadinIcon.PAPERPLANE.create(), e -> {
            if (para.isEmpty() || para.isInvalid()) {
                Notification.show("Email inválido").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            try {
                service.enviarTeste(n, para.getValue().trim(), "Nome do Estúdio");
                Notification.show("Teste enviado para " + para.getValue().trim())
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Falha ao enviar: " + ex.getMessage()).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        HorizontalLayout linhaTeste = new HorizontalLayout(para, teste);
        linhaTeste.setAlignItems(FlexComponent.Alignment.BASELINE);

        VerticalLayout v = new VerticalLayout(linhaTeste, preview);
        v.setPadding(false);
        v.setSizeFull();
        d.add(v);

        Button editar = new Button("Editar", VaadinIcon.EDIT.create(), e -> { d.close(); abrirEditor(n); });
        editar.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        Button enviar = new Button(n.getEnviadaEm() == null ? "Enviar aos estúdios…" : "Reenviar aos estúdios…",
                VaadinIcon.ENVELOPES.create(), e -> { d.close(); abrirEnvio(n); });
        enviar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(editar, new Button("Fechar", e -> d.close()), enviar);
        d.open();
    }

    private void abrirEnvio(Novidade n) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Enviar \"" + n.getTitulo() + "\"");
        d.setWidth("560px");

        List<Studio> ativos = studioRepo.findAll().stream().filter(Studio::isAtivo)
                .sorted(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER)).toList();
        MultiSelectComboBox<Studio> estudios = new MultiSelectComboBox<>("Estúdios");
        estudios.setWidthFull();
        estudios.setItems(ativos);
        estudios.setItemLabelGenerator(st -> st.getNome()
                + (st.getEmailContacto() == null || st.getEmailContacto().isBlank() ? " (sem email)" : ""));
        estudios.setValue(new java.util.HashSet<>(ativos.stream()
                .filter(st -> st.getEmailContacto() != null && !st.getEmailContacto().isBlank()).toList()));
        Span info = new Span("Cada estúdio recebe a sua mensagem no email de contacto, com \"Olá {estúdio}\". "
                + "Respostas vêm para o seu email.");
        info.getStyle().set("font-size", "13px").set("color", "var(--cf-text-tertiary)");
        if (n.getEnviadaEm() != null) {
            Span aviso = new Span("Atenção: já foi enviada a " + DataUtil.formatar(n.getEnviadaEm().toLocalDate())
                    + " para " + n.getEnviadaPara() + " estúdios.");
            aviso.getStyle().set("color", "#E67E22").set("font-size", "13px");
            d.add(aviso);
        }
        d.add(new VerticalLayout(estudios, info));

        Button enviar = new Button("Enviar", VaadinIcon.ENVELOPES.create(), e -> {
            if (estudios.getValue().isEmpty()) {
                Notification.show("Escolha pelo menos um estúdio").addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }
            ConfirmDialog c = new ConfirmDialog("Confirmar envio",
                    "Enviar para " + estudios.getValue().size() + " estúdios? Não é possível anular.",
                    "Enviar", ev -> {
                NovidadeService.Resultado r = service.enviarAEstudios(n, estudios.getValue());
                d.close();
                atualizar();
                Notification.show(r.enviados() + " enviados" + (r.falhas().isEmpty() ? ""
                        : ". Falharam: " + String.join(", ", r.falhas())))
                        .addThemeVariants(r.falhas().isEmpty() ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_ERROR);
            });
            c.setCancelable(true);
            c.setCancelText("Cancelar");
            c.open();
        });
        enviar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(new Button("Cancelar", e -> d.close()), enviar);
        d.open();
    }

    private void confirmarApagar(Novidade n) {
        ConfirmDialog c = new ConfirmDialog("Eliminar", "Eliminar \"" + n.getTitulo() + "\"?", "Eliminar", e -> {
            repo.delete(n);
            atualizar();
        });
        c.setCancelable(true);
        c.setCancelText("Cancelar");
        c.setConfirmButtonTheme("error primary");
        c.open();
    }
}
