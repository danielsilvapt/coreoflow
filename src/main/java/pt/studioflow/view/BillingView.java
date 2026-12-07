package pt.studioflow.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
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
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.StudioRepository;
import pt.studioflow.service.AvisoPagamentoEstudioService;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

@Route(value = "admin/billing", layout = MainLayout.class)
@PageTitle("Billing | CoreoFlow")
@RolesAllowed("SUPERADMIN")
public class BillingView extends VerticalLayout {

    private final FaturaStudioRepository faturaRepo;
    private final StudioRepository studioRepo;
    private final AlunoRepository alunoRepo;
    private final AvisoPagamentoEstudioService avisoPagamento;
    private Grid<FaturaStudio> grid;

    public BillingView(FaturaStudioRepository faturaRepo,
                       StudioRepository studioRepo,
                       AlunoRepository alunoRepo,
                       AvisoPagamentoEstudioService avisoPagamento) {
        this.faturaRepo = faturaRepo;
        this.studioRepo = studioRepo;
        this.alunoRepo = alunoRepo;
        this.avisoPagamento = avisoPagamento;

        setSizeFull();
        setPadding(false);
        addClassName("cf-page");

        H2 titulo = new H2("Billing dos Estúdios");
        titulo.getStyle().set("margin-top", "0");

        // Resumo rápido
        List<FaturaStudio> pendentes = faturaRepo.findByEstadoOrderByDataVencimentoAsc(FaturaStudio.Estado.PENDENTE);
        double totalPendente = pendentes.stream().mapToDouble(FaturaStudio::getValor).sum();

        HorizontalLayout resumo = new HorizontalLayout();
        resumo.setWidthFull();
        resumo.getStyle().set("flex-wrap", "wrap").set("gap", "12px").set("margin-bottom", "16px");
        resumo.add(
            resumoCard("Faturas Pendentes", String.valueOf(pendentes.size()), "#E67E22"),
            resumoCard("Valor Pendente", String.format("%.2f €", totalPendente), "#E74C3C"),
            resumoCard("Estúdios com Plano",
                String.valueOf(studioRepo.findAll().stream().filter(s -> s.getPlano() != null).count()),
                "#1976D2")
        );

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

        add(titulo, resumo, acoes, new H3("Histórico de Faturas"), criarGrid());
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
                    f.setDataPagamento(LocalDate.now());
                    faturaRepo.save(f);
                    atualizar();
                    Notification.show("Fatura marcada como paga")
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                });
                pagar.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_SMALL);
                return pagar;
            }
            return new Span(pt.studioflow.util.DataUtil.formatar(f.getDataPagamento()));
        }).setHeader("Ação").setAutoWidth(true);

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

        return grid;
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
        grid.setItems(faturaRepo.findAllByOrderByAnoDescMesDesc());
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
