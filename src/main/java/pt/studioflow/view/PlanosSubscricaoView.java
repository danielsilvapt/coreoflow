package pt.studioflow.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.checkbox.CheckboxGroupVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.PlanoSubscricao;
import pt.studioflow.model.Studio;
import pt.studioflow.model.StudioModulo;
import pt.studioflow.repository.PlanoSubscricaoRepository;
import pt.studioflow.repository.StudioRepository;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Route(value = "admin/planos", layout = MainLayout.class)
@PageTitle("Planos de Subscrição | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class PlanosSubscricaoView extends VerticalLayout {

    private final PlanoSubscricaoRepository planoRepo;
    private final StudioRepository studioRepo;
    private final pt.studioflow.repository.FaturaStudioRepository faturaRepo;
    private final com.vaadin.flow.component.checkbox.Checkbox mostrarArquivados =
            new com.vaadin.flow.component.checkbox.Checkbox("Mostrar arquivados");
    private Grid<PlanoSubscricao> grid;

    public PlanosSubscricaoView(PlanoSubscricaoRepository planoRepo, StudioRepository studioRepo,
                                pt.studioflow.repository.FaturaStudioRepository faturaRepo) {
        this.planoRepo = planoRepo;
        this.studioRepo = studioRepo;
        this.faturaRepo = faturaRepo;
        setSizeFull();
        setPadding(false);
        addClassName("cf-page");
        setSpacing(false);

        ViewUtils.injetarEstiloBotoesAcao();
        H2 titulo = new H2("Planos de Subscrição");
        titulo.getStyle().set("margin", "0 0 8px 0");

        mostrarArquivados.addValueChangeListener(e -> atualizar());
        add(titulo, ViewUtils.toolbar(mostrarArquivados, ViewUtils.botaoNovo("Novo Plano", e -> abrirDialogPlano(null))),
            criarGrid());
        atualizar();
    }

    private Grid<PlanoSubscricao> criarGrid() {
        grid = new Grid<>(PlanoSubscricao.class, false);
        grid.setSizeFull();
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);

        grid.addComponentColumn(p -> {
            HorizontalLayout h = new HorizontalLayout();
            h.setAlignItems(FlexComponent.Alignment.CENTER);
            h.add(ViewUtils.botaoEditar(e -> abrirDialogPlano(p)));
            if (p.isAtivo()) {
                Button atribuir = new Button("Estúdios", VaadinIcon.BUILDING.create(), e -> abrirAtribuirStudio(p));
                atribuir.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                h.add(atribuir);
                h.add(ViewUtils.botaoEliminar(e -> abrirEliminar(p)));
            } else {
                Button reativar = new Button("Reativar", VaadinIcon.REFRESH.create(), e -> {
                    p.setAtivo(true);
                    planoRepo.save(p);
                    atualizar();
                    Notification.show("Plano " + p.getNome() + " reativado").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                });
                reativar.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                h.add(reativar);
            }
            return h;
        }).setHeader("Ações").setAutoWidth(true);

        grid.addComponentColumn(p -> {
            Span b = new Span(p.getNome());
            b.getStyle().set("background", p.getCor() != null ? p.getCor() : "#4A90E2")
                    .set("color", "white").set("padding", "3px 10px")
                    .set("border-radius", "12px").set("font-weight", "700");
            if (!p.isAtivo()) {
                b.getStyle().set("opacity", "0.5");
                Span arq = new Span("Arquivado");
                arq.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)").set("margin-left", "8px");
                return new HorizontalLayout(b, arq);
            }
            return b;
        }).setHeader("Plano").setAutoWidth(true);

        grid.addColumn(p -> String.format("%.2f €/mês · %.2f €/ano", p.getPrecoMensal(), p.getPrecoAnualEfetivo()))
                .setHeader("Preço").setAutoWidth(true).setSortable(true);
        grid.addColumn(p -> p.getLimiteAlunos() < 0 ? "Ilimitado" : p.getLimiteAlunos() + " alunos")
                .setHeader("Limite").setAutoWidth(true);

        grid.addComponentColumn(p -> {
            long count = studioRepo.findAll().stream()
                    .filter(s -> s.getPlano() != null && s.getPlano().getId().equals(p.getId())).count();
            Span s = new Span(count + " estúdios");
            s.getStyle().set("font-weight", count > 0 ? "700" : "400")
                    .set("color", count > 0 ? "#1976D2" : "#888");
            return s;
        }).setHeader("Utilizadores").setAutoWidth(true);

        return grid;
    }

    private void abrirDialogPlano(PlanoSubscricao p) {
        boolean novo = p == null;
        PlanoSubscricao plano = novo ? new PlanoSubscricao() : p;

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(novo ? "Novo Plano" : "Editar " + plano.getNome());
        dialog.setWidth("560px");

        TextField nome = new TextField("Nome do Plano");
        nome.setWidthFull();
        nome.setValue(plano.getNome() != null ? plano.getNome() : "");

        TextField cor = new TextField("Cor (hex)");
        cor.setWidthFull();
        cor.setValue(plano.getCor() != null ? plano.getCor() : "#4A90E2");

        NumberField preco = new NumberField("Preço mensal (€)");
        preco.setMin(0); preco.setWidthFull();
        preco.setValue(plano.getPrecoMensal());

        NumberField precoAnual = new NumberField("Preço anual (€)");
        precoAnual.setMin(0); precoAnual.setWidthFull();
        precoAnual.setClearButtonVisible(true);
        precoAnual.setValue(plano.getPrecoAnual());
        precoAnual.setHelperText("Vazio = 12 × mensal");
        preco.addValueChangeListener(e -> precoAnual.setPlaceholder(
                e.getValue() != null ? String.format("%.2f", e.getValue() * 12) : ""));
        precoAnual.setPlaceholder(String.format("%.2f", plano.getPrecoMensal() * 12));

        IntegerField limite = new IntegerField("Limite de alunos (-1 = ilimitado)");
        limite.setWidthFull();
        limite.setValue(plano.getLimiteAlunos() == 0 ? -1 : plano.getLimiteAlunos());

        TextArea descricao = new TextArea("Descrição");
        descricao.setWidthFull();
        descricao.setValue(plano.getDescricao() != null ? plano.getDescricao() : "");

        // Módulos incluídos
        CheckboxGroup<StudioModulo> modulos = new CheckboxGroup<>();
        modulos.setLabel("Módulos incluídos (vazio = todos)");
        modulos.setItems(StudioModulo.values());
        modulos.setItemLabelGenerator(StudioModulo::getLabel);
        modulos.addThemeVariants(CheckboxGroupVariant.LUMO_VERTICAL);
        modulos.setWidthFull();
        if (plano.getModulosIncluidos() != null && !plano.getModulosIncluidos().isBlank()) {
            Set<StudioModulo> sel = Arrays.stream(plano.getModulosIncluidos().split(","))
                    .map(String::trim)
                    .filter(m -> { try { StudioModulo.valueOf(m); return true; } catch (Exception ex) { return false; } })
                    .map(StudioModulo::valueOf)
                    .collect(Collectors.toSet());
            modulos.setValue(sel);
        } else {
            modulos.setValue(new HashSet<>(Arrays.asList(StudioModulo.values())));
        }

        Button guardar = new Button("Guardar", e -> {
            if (nome.isEmpty()) { Notification.show("Nome obrigatório"); return; }
            plano.setNome(nome.getValue().trim());
            plano.setCor(cor.getValue().trim());
            plano.setPrecoMensal(preco.getValue() != null ? preco.getValue() : 0);
            plano.setPrecoAnual(precoAnual.getValue());
            plano.setLimiteAlunos(limite.getValue() != null ? limite.getValue() : -1);
            plano.setDescricao(descricao.getValue().trim());
            plano.setModulosIncluidos(modulos.getValue().stream()
                    .map(StudioModulo::name).collect(Collectors.joining(",")));
            planoRepo.save(plano);
            atualizar();
            dialog.close();
            Notification.show("Plano guardado").addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        guardar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        dialog.add(new VerticalLayout(new FormLayout(nome, cor, preco, precoAnual, limite, descricao), modulos));
        dialog.getFooter().add(new Button("Cancelar", e -> dialog.close()), guardar);
        dialog.open();
    }

    /**
     * Estúdios do plano: lista os que o têm (com "Retirar" em cada um) e permite atribuí-lo
     * a vários de uma vez. Periodicidade, valor e recibo configuram-se em Billing → Estúdios.
     */
    private void abrirAtribuirStudio(PlanoSubscricao plano) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Estúdios no plano " + plano.getNome());
        dialog.setWidth("640px");

        Grid<Studio> noPlano = new Grid<>(Studio.class, false);
        noPlano.setAllRowsVisible(true);
        noPlano.addThemeVariants(GridVariant.LUMO_COMPACT);
        MultiSelectComboBox<Studio> adicionar = new MultiSelectComboBox<>("Atribuir a");
        adicionar.setWidthFull();
        adicionar.setItemLabelGenerator(st -> st.getNome()
                + (st.getPlano() != null ? " (hoje: " + st.getPlano().getNome() + ")" : ""));
        Span vazio = new Span("Nenhum estúdio neste plano.");
        vazio.getStyle().set("color", "var(--cf-text-tertiary)");

        Runnable recarregar = () -> {
            List<Studio> todos = studioRepo.findAll().stream()
                    .sorted(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER)).toList();
            List<Studio> deste = todos.stream()
                    .filter(st -> st.getPlano() != null && st.getPlano().getId().equals(plano.getId())).toList();
            noPlano.setItems(deste);
            noPlano.setVisible(!deste.isEmpty());
            vazio.setVisible(deste.isEmpty());
            adicionar.clear();
            adicionar.setItems(todos.stream().filter(Studio::isAtivo)
                    .filter(st -> st.getPlano() == null || !st.getPlano().getId().equals(plano.getId())).toList());
            atualizar();
        };

        noPlano.addColumn(st -> st.getNome() + (st.isAtivo() ? "" : " (inativo)")).setHeader("Estúdio").setFlexGrow(1);
        noPlano.addColumn(st -> st.isBillingAnual() ? "Anual" : "Mensal").setHeader("Periodicidade").setAutoWidth(true);
        noPlano.addColumn(st -> st.getBillingValor() != null
                ? String.format("%.2f € (pers.)", st.getBillingValor())
                : String.format("%.2f €", st.isBillingAnual() ? plano.getPrecoAnualEfetivo() : plano.getPrecoMensal()))
                .setHeader("Valor").setAutoWidth(true);
        noPlano.addComponentColumn(st -> {
            Button retirar = new Button("Retirar", VaadinIcon.CLOSE_SMALL.create(), e -> {
                ConfirmDialog c = new ConfirmDialog();
                c.setHeader("Retirar plano a " + st.getNome() + "?");
                c.setText("Deixa de ter faturas e avisos de pagamento da plataforma. As faturas já emitidas mantêm-se. "
                        + "Os módulos do estúdio não mudam.");
                c.setCancelable(true);
                c.setCancelText("Cancelar");
                c.setConfirmText("Retirar");
                c.setConfirmButtonTheme("error primary");
                c.addConfirmListener(ev -> {
                    st.setPlano(null);
                    studioRepo.save(st);
                    recarregar.run();
                    Notification.show("Plano retirado a " + st.getNome())
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                });
                c.open();
            });
            retirar.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
            return retirar;
        }).setAutoWidth(true).setFlexGrow(0);

        Button atribuir = new Button("Atribuir", VaadinIcon.PLUS.create(), e -> {
            if (adicionar.getValue().isEmpty()) { Notification.show("Seleciona pelo menos um estúdio"); return; }
            int n = 0;
            for (Studio st : adicionar.getValue()) {
                st.setPlano(plano);
                st.aplicarModulosDoPlano();
                if (st.getBillingInicio() == null) {
                    st.setBillingInicio(YearMonth.now(ZoneId.of("Europe/Lisbon")).atDay(1));
                }
                studioRepo.save(st);
                n++;
            }
            recarregar.run();
            Notification.show("Plano " + plano.getNome() + " atribuído a " + n + (n == 1 ? " estúdio" : " estúdios")
                    + "; módulos ajustados ao plano")
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        atribuir.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        HorizontalLayout linhaAdd = new HorizontalLayout(adicionar, atribuir);
        linhaAdd.setWidthFull();
        linhaAdd.setAlignItems(FlexComponent.Alignment.BASELINE);
        linhaAdd.expand(adicionar);

        Span dica = new Span("Mensal por omissão, a começar este mês. Ao atribuir, os módulos do estúdio passam a ser "
                + "os do plano. Anual, valor personalizado e recibo: em Billing → Estúdios.");
        Button reaplicar = new Button("Reaplicar módulos do plano", VaadinIcon.PUZZLE_PIECE.create(), e -> {
            List<Studio> deste = studioRepo.findAll().stream()
                    .filter(st -> st.getPlano() != null && st.getPlano().getId().equals(plano.getId())).toList();
            ConfirmDialog c = new ConfirmDialog();
            c.setHeader("Reaplicar módulos do plano " + plano.getNome() + "?");
            c.setText("Os " + deste.size() + " estúdios deste plano passam a ter exatamente os módulos do plano. "
                    + "Ajustes feitos à mão a cada estúdio perdem-se.");
            c.setCancelable(true);
            c.setCancelText("Cancelar");
            c.setConfirmText("Reaplicar");
            c.addConfirmListener(ev -> {
                int n = 0;
                for (Studio st : deste) {
                    if (st.aplicarModulosDoPlano()) { studioRepo.save(st); n++; }
                }
                Notification.show(n == 0 ? "Os módulos já estavam de acordo com o plano"
                        : "Módulos atualizados em " + n + (n == 1 ? " estúdio" : " estúdios"))
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            });
            c.open();
        });
        reaplicar.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
        reaplicar.setVisible(plano.getModulosIncluidos() != null && !plano.getModulosIncluidos().isBlank());
        dica.getStyle().set("font-size", "12px").set("color", "var(--cf-text-tertiary)");

        recarregar.run();
        dialog.add(new VerticalLayout(noPlano, vazio, linhaAdd, dica, reaplicar));
        Button billing = new Button("Abrir Billing", e -> { dialog.close(); getUI().ifPresent(ui -> ui.navigate(BillingView.class)); });
        billing.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        dialog.getFooter().add(billing, new Button("Fechar", e -> dialog.close()));
        dialog.open();
    }

    private List<Studio> estudiosDoPlano(PlanoSubscricao p) {
        return studioRepo.findAll().stream()
                .filter(st -> st.getPlano() != null && st.getPlano().getId().equals(p.getId()))
                .sorted(Comparator.comparing(Studio::getNome, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /**
     * Eliminar um plano: os estúdios que o têm passam para outro plano (ou ficam sem plano);
     * se houver faturas com este plano, fica arquivado (não aparece para atribuir, mas o
     * histórico mantém o nome); se não houver, é apagado.
     */
    private void abrirEliminar(PlanoSubscricao plano) {
        List<Studio> estudios = estudiosDoPlano(plano);
        long faturas = faturaRepo.countByPlano(plano);

        Dialog d = new Dialog();
        d.setHeaderTitle("Eliminar plano " + plano.getNome());
        d.setWidth("520px");
        VerticalLayout v = new VerticalLayout();
        v.setPadding(false);

        ComboBox<PlanoSubscricao> destino = new ComboBox<>("Passar estes estúdios para");
        if (!estudios.isEmpty()) {
            v.add(new Span(estudios.size() + (estudios.size() == 1 ? " estúdio usa" : " estúdios usam") + " este plano: "
                    + estudios.stream().map(Studio::getNome).collect(Collectors.joining(", ")) + "."));
            List<PlanoSubscricao> outros = planoRepo.findAll().stream()
                    .filter(p -> p.isAtivo() && !p.getId().equals(plano.getId())).toList();
            destino.setItems(outros);
            destino.setItemLabelGenerator(p -> p.getNome() + String.format(" (%.2f €/mês)", p.getPrecoMensal()));
            destino.setPlaceholder("Sem plano (deixam de ser faturados)");
            destino.setClearButtonVisible(true);
            destino.setWidthFull();
            v.add(destino);
        }
        Span efeito = new Span(faturas > 0
                ? "Tem " + faturas + (faturas == 1 ? " fatura" : " faturas") + " no histórico, por isso o plano fica "
                  + "arquivado em vez de apagado: deixa de aparecer para atribuir, as faturas mantêm o nome e pode reativá-lo."
                : "O plano é apagado definitivamente.");
        efeito.getStyle().set("font-size", "13px").set("color", "var(--cf-text-secondary)");
        v.add(efeito);
        d.add(v);

        Button confirmar = new Button(faturas > 0 ? "Arquivar" : "Eliminar", e -> {
            for (Studio st : estudios) {
                st.setPlano(destino.getValue());
                st.aplicarModulosDoPlano();
                studioRepo.save(st);
            }
            if (faturas > 0) {
                plano.setAtivo(false);
                planoRepo.save(plano);
            } else {
                planoRepo.delete(plano);
            }
            d.close();
            atualizar();
            Notification.show("Plano " + plano.getNome() + (faturas > 0 ? " arquivado" : " eliminado")
                    + (estudios.isEmpty() ? "" : "; " + estudios.size() + (estudios.size() == 1 ? " estúdio passou" : " estúdios passaram")
                    + " para " + (destino.getValue() != null ? destino.getValue().getNome() : "sem plano")))
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });
        confirmar.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        d.getFooter().add(new Button("Cancelar", e -> d.close()), confirmar);
        d.open();
    }

    private void atualizar() {
        grid.setItems(planoRepo.findAll().stream()
                .filter(p -> mostrarArquivados.getValue() || p.isAtivo())
                .sorted(Comparator.comparing(PlanoSubscricao::isAtivo).reversed()
                        .thenComparing(PlanoSubscricao::getPrecoMensal))
                .toList());
    }
}
