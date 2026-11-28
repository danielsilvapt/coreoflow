package pt.studioflow.view;

import com.vaadin.flow.server.StreamResource; // ou o pacote do Vaadin correspondente à sua versão
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import software.xdev.vaadin.chartjs.ChartContainer;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.StreamResource;
import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.config.TenantContext;
import pt.studioflow.model.*;
import pt.studioflow.repository.*;
import pt.studioflow.service.RemuneracaoService;
import pt.studioflow.util.WhatsAppUtil;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;


@PageTitle("Relatórios | CoreoFlow")
@Route(value = "relatorios", layout = MainLayout.class)
@RolesAllowed("ADMIN")
public class RelatoriosView extends VerticalLayout {

        private final AlunoRepository alunoRepository;
        private final TurmaRepository turmaRepository;
        private final AlunoTurmaRepository alunoTurmaRepository;
        private final MensalidadeRepository mensalidadeRepository;
        private final RegistoHorasRepository registoHorasRepository;
        private final ProfessorRepository professorRepository;
        private final AulaRepository aulaRepository;
        private final RemuneracaoService remuneracaoService;
        private final pt.studioflow.repository.InterrupcaoLetivaRepository interrupcaoRepository;

        private final Color LARANJA_DANCE = new Color(255, 140, 0);
        private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        // Interrupções letivas do estúdio, carregadas ao abrir o relatório de rentabilidade.
        private List<pt.studioflow.model.InterrupcaoLetiva> interrupcoesLetivas = new ArrayList<>();

        public RelatoriosView(AlunoRepository alunoRepository, TurmaRepository turmaRepository,
                        AlunoTurmaRepository alunoTurmaRepository, MensalidadeRepository mensalidadeRepository,
                        RegistoHorasRepository registoHorasRepository, ProfessorRepository professorRepository,
                        AulaRepository aulaRepository, RemuneracaoService remuneracaoService,
                        pt.studioflow.repository.InterrupcaoLetivaRepository interrupcaoRepository) {
                this.interrupcaoRepository = interrupcaoRepository;
                this.alunoRepository = alunoRepository;
                this.turmaRepository = turmaRepository;
                this.alunoTurmaRepository = alunoTurmaRepository;
                this.mensalidadeRepository = mensalidadeRepository;
                this.registoHorasRepository = registoHorasRepository;
                this.professorRepository = professorRepository;
                this.aulaRepository = aulaRepository;
                this.remuneracaoService = remuneracaoService;

                setSizeFull();
                setPadding(false);
                setSpacing(false);
                addClassName("cf-page");

                H2 titulo = new H2("Centro de Relatórios");
                Span subtitulo = new Span("Listagens e exportações em PDF / Excel para o dia a dia do estúdio.");
                subtitulo.addClassName("cf-page-subtitle");
                Div cabecalho = new Div(new Div(titulo, subtitulo));
                cabecalho.addClassName("cf-page-header");
                add(cabecalho);

                Div body = new Div();
                body.setWidthFull();
                body.getStyle().set("padding-top", "var(--lumo-space-m)");
                add(body);

                Div gridLayout = new Div();
                gridLayout.setWidthFull();
                gridLayout.addClassName("cf-tile-grid");

                gridLayout.add(criarCardRelatorio("Listagem de Dívidas",
                                "Cobranças pendentes com atalho para WhatsApp.",
                                VaadinIcon.MONEY, "error", e -> abrirRelatorioDividas()));
                gridLayout.add(criarCardRelatorio("Pagamentos Profs",
                                "Cálculo de honorários e pedido de recibo por email.",
                                VaadinIcon.USER_CARD, "violet", e -> abrirRelatorioProfessores()));
                gridLayout.add(criarCardRelatorio("Rentabilidade Mensal",
                                "Lucro líquido detalhado e ordenado por turma.",
                                VaadinIcon.CHART_LINE, "success", e -> abrirRelatorioRentabilidade()));
                gridLayout.add(criarCardRelatorio("Listas por Turma", "Alunos ativos, idades e presenças semanais.",
                                VaadinIcon.USERS, "info", e -> abrirRelatorioAlunosPorTurma()));
                pt.studioflow.model.Studio studioRel = pt.studioflow.config.TenantContext.getCurrentStudio();
                gridLayout.add(criarCardRelatorio("Seguros " + (studioRel != null ? studioRel.getNome() : "do Estúdio"),
                                "Lista para envio mensal à seguradora.",
                                VaadinIcon.SHIELD, "warning", e -> abrirRelatorioSeguros()));
                gridLayout.add(criarCardRelatorio("Dados Pessoais",
                                "Nome, NIF, morada e contactos de todos os alunos (Excel).",
                                VaadinIcon.CLIPBOARD_USER, "info", e -> abrirRelatorioDadosPessoais()));
                gridLayout.add(criarCardRelatorio("Estatísticas de Alunos",
                                "Distribuição por localidade, idade, género, modalidade e mais.",
                                VaadinIcon.PIE_CHART, "success", e -> abrirRelatorioEstatisticas()));

                body.add(gridLayout);
        }


        /** Cartão de atalho clicável; {@code tom} é o tom semântico do tema (success, error, info, ...). */
        private Div criarCardRelatorio(String titulo, String desc, VaadinIcon icone, String tom,
                        ComponentEventListener<ClickEvent<Button>> listener) {
                Div card = new Div();
                card.addClassNames("cf-card", "cf-card-clickable", "cf-tile");
                Icon icon = icone.create();
                icon.addClassNames("cf-tile-icon", "cf-tone-" + tom);
                Span descricao = new Span(desc);
                descricao.addClassName("cf-tile-desc");
                Span cta = new Span(new Span("Abrir relatório"), VaadinIcon.ARROW_RIGHT.create());
                cta.addClassName("cf-tile-cta");
                card.add(icon, new H3(titulo), descricao, cta);
                card.getElement().setAttribute("role", "button");
                card.getElement().setAttribute("tabindex", "0");
                card.addClickListener(e -> listener.onComponentEvent(null));
                card.getElement().addEventListener("keydown", e -> listener.onComponentEvent(null))
                                .setFilter("event.key === 'Enter' || event.key === ' '");
                return card;
        }

        // --- HELPERS DE PERÍODO / REMUNERAÇÃO ---

        private String fmtEuro(double v) {
                return String.format("%.2f €", v);
        }

        private String mesLabel(YearMonth m) {
                return m.getMonth().getDisplayName(TextStyle.FULL, new Locale("pt")) + " " + m.getYear();
        }

        private ComboBox<YearMonth> criarSeletorMes(YearMonth inicial) {
                ComboBox<YearMonth> cb = new ComboBox<>("Mês");
                YearMonth base = YearMonth.now();
                List<YearMonth> opcoes = new ArrayList<>();
                for (int i = -24; i <= 12; i++) opcoes.add(base.plusMonths(i));
                cb.setItems(opcoes);
                cb.setItemLabelGenerator(this::mesLabel);
                cb.setAllowCustomValue(false);
                cb.setWidth("240px");
                cb.setValue(inicial);
                return cb;
        }

        private RemuneracaoService.Dados carregarDadosRemuneracao(Studio studio, List<Turma> turmas) {
                java.util.Set<Long> turmaIds = turmas.stream().map(Turma::getId).collect(Collectors.toSet());
                List<AlunoTurma> inscricoes = alunoTurmaRepository.findAll().stream()
                                .filter(at -> at.getTurma() != null && turmaIds.contains(at.getTurma().getId()))
                                .collect(Collectors.toList());
                return new RemuneracaoService.Dados()
                                .registos(studio != null ? registoHorasRepository.findAllByStudio(studio)
                                                : registoHorasRepository.findAll())
                                .mensalidades(studio != null ? mensalidadeRepository.findAllByStudio(studio)
                                                : mensalidadeRepository.findAll())
                                .inscricoes(inscricoes)
                                .aulas(studio != null ? aulaRepository.findByTurmaStudio(studio)
                                                : aulaRepository.findAll());
        }

        private HorizontalLayout linhaDownloads(String titulo, String[] headers, List<String[]> rows) {
                Anchor pdf = new Anchor(gerarPDFGenerico(titulo, LARANJA_DANCE, headers, rows), "");
                pdf.getElement().setAttribute("download", true);
                Button btnPdf = new Button("Download PDF", VaadinIcon.DOWNLOAD.create());
                btnPdf.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                pdf.add(btnPdf);

                Anchor xls = new Anchor(gerarExcelGenerico(titulo, LARANJA_DANCE, headers, rows), "");
                xls.getElement().setAttribute("download", true);
                Button btnXls = new Button("Download Excel", VaadinIcon.DOWNLOAD.create());
                btnXls.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                xls.add(btnXls);

                return new HorizontalLayout(pdf, xls);
        }

        // --- 1. RELATÓRIO PAGAMENTOS A PROFESSORES (com seletor de mês) ---
        private void abrirRelatorioProfessores() {
                Studio studio = TenantContext.getCurrentStudio();
                List<Professor> professores = studio != null ? professorRepository.findAllByStudio(studio)
                                : professorRepository.findAll();
                List<Turma> turmas = studio != null ? turmaRepository.findAllByStudio(studio)
                                : turmaRepository.findAll();
                RemuneracaoService.Dados dados = carregarDadosRemuneracao(studio, turmas);

                Dialog d = new Dialog();
                d.setHeaderTitle("Pagamentos a Professores");
                d.setWidth("950px");
                d.setHeight("650px");

                ComboBox<YearMonth> seletor = criarSeletorMes(YearMonth.now().minusMonths(1));
                Div container = new Div();
                container.setWidthFull();
                container.getStyle().set("flex-grow", "1").set("overflow", "auto");

                Runnable render = () -> {
                        container.removeAll();
                        YearMonth mes = seletor.getValue();
                        String nomeMes = mesLabel(mes);
                        boolean previsto = remuneracaoService.ehFuturo(mes);
                        List<RemuneracaoService.LinhaPagamento> linhas = remuneracaoService
                                        .pagamentosPorProfessor(professores, turmas, studio, mes, dados);

                        Grid<RemuneracaoService.LinhaPagamento> grid = new Grid<>();
                        grid.setItems(linhas);
                        grid.addComponentColumn(l -> botaoEmailPagamento(l, nomeMes)).setHeader("E-mail").setAutoWidth(true);
                        grid.addColumn(RemuneracaoService.LinhaPagamento::nome).setHeader("Professor");
                        grid.addColumn(l -> l.modo() == TipoRemuneracao.PERCENTAGEM ? "% mensalidade" : "€/hora")
                                        .setHeader("Modo").setAutoWidth(true);
                        grid.addColumn(l -> fmtEuro(l.base()))
                                        .setHeader("Aulas/Base").setAutoWidth(true);
                        grid.addColumn(l -> fmtEuro(l.ensaios())).setHeader("Ensaios").setAutoWidth(true);
                        grid.addColumn(l -> fmtEuro(l.privadas())).setHeader("Privadas/WS").setAutoWidth(true);
                        grid.addColumn(l -> fmtEuro(l.total())).setHeader("Total");
                        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);
                        grid.setSizeFull();

                        String[] headers = { "Professor", "Modo", "Aulas/Base", "Ensaios", "Privadas/WS", "Total" };
                        List<String[]> rows = linhas.stream()
                                        .map(l -> new String[] { l.nome(),
                                                        l.modo() == TipoRemuneracao.PERCENTAGEM ? "% mensalidade" : "€/hora",
                                                        fmtEuro(l.base()), fmtEuro(l.ensaios()), fmtEuro(l.privadas()),
                                                        fmtEuro(l.total()) })
                                        .collect(Collectors.toList());
                        double totalGeral = linhas.stream().mapToDouble(RemuneracaoService.LinhaPagamento::total).sum();
                        rows.add(new String[] { "TOTAL", "", "", "", "", fmtEuro(totalGeral) });

                        String tituloExport = "Pagamentos Profs - " + nomeMes + (previsto ? " (previsao)" : "");

                        Span aviso = new Span(previsto
                                        ? "⚠️ Mês futuro — estimativa a partir das inscrições ativas e das aulas agendadas."
                                        : "Valores reais do mês selecionado (registos de horas + mensalidades).");
                        aviso.addClassNames("cf-text-xs", previsto ? "cf-tone-warning" : "cf-muted");

                        VerticalLayout v = new VerticalLayout(aviso, grid, linhaDownloads(tituloExport, headers, rows));
                        v.setSizeFull();
                        v.setPadding(false);
                        v.expand(grid);
                        container.add(v);
                };
                seletor.addValueChangeListener(e -> render.run());
                render.run();

                VerticalLayout wrap = new VerticalLayout(seletor, container);
                wrap.setSizeFull();
                wrap.expand(container);
                d.add(wrap);
                d.getFooter().add(new Button("Fechar", e -> d.close()));
                d.open();
        }

        private Component botaoEmailPagamento(RemuneracaoService.LinhaPagamento l, String nomeMes) {
                Button btnEmail = new Button(VaadinIcon.ENVELOPE.create());
                btnEmail.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);

                String emailProf = l.professor() != null && l.professor().getEmail() != null
                                ? l.professor().getEmail() : "";
                if (emailProf.isBlank()) {
                        btnEmail.setEnabled(false);
                        btnEmail.getElement().setAttribute("title", "Professor sem email definido");
                        return btnEmail;
                }

                String pNome = l.nome().split(" ")[0];
                String valor = String.format("%.2f", l.total());
                String assunto = "Pagamento de Aulas - " + nomeMes;
                String corpo = String.format(
                                "Olá %s,\n\nA fim de podermos efetuar a transferência bancária referente às aulas do mês de %s, solicitamos o envio do recibo no valor de %s€.\n\nObrigada,\n\n---\n*** Mensagem enviada a partir da Plataforma CoreoFlow ***",
                                pNome, nomeMes, valor);
                String mailto = "mailto:" + emailProf + "?subject="
                                + URLEncoder.encode(assunto, StandardCharsets.UTF_8).replace("+", "%20")
                                + "&body="
                                + URLEncoder.encode(corpo, StandardCharsets.UTF_8).replace("+", "%20");

                // Âncora mailto nativa: o browser abre o cliente de email sem navegar a SPA
                // para fora (o open(mailto, "_self") anterior partia a ligação e deixava a
                // modal presa, impossível de fechar).
                Anchor link = new Anchor(mailto, btnEmail);
                link.setTarget("_blank");
                link.getElement().setAttribute("router-ignore", true);
                return link;
        }

        // --- 2. RELATÓRIO ALUNOS POR TURMA (ESPAÇAMENTO CORRIGIDO) ---
        private void abrirRelatorioAlunosPorTurma() {
                Grid<AlunoTurma> grid = new Grid<>();
                pt.studioflow.model.Studio _sRel1 = pt.studioflow.config.TenantContext.getCurrentStudio();
                grid.setItems(alunoTurmaRepository.findAll().stream()
                                .filter(at -> at.getAluno().isAtivo())
                                .filter(at -> _sRel1 == null || (at.getTurma().getStudio() != null && at.getTurma().getStudio().getId().equals(_sRel1.getId())))
                                .collect(Collectors.toList()));
                grid.addColumn(at -> at.getTurma().getDescricao()).setHeader("Turma").setSortable(true);
                grid.addColumn(at -> formatarNome(at.getAluno().getNomeCompleto())).setHeader("Aluno");
                grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);

                Anchor anchor = new Anchor(new StreamResource("Lista_Alunos_Turmas.pdf", () -> {
                        try {
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                Document doc = new Document(PageSize.A4);
                                PdfWriter.getInstance(doc, baos);
                                doc.open();
                                adicionarLogo(doc);

                                pt.studioflow.model.Studio _sRel2 = pt.studioflow.config.TenantContext.getCurrentStudio();
                                java.util.List<Turma> _turmasRel2 = _sRel2 != null ? turmaRepository.findAllByStudio(_sRel2) : turmaRepository.findAll();
                                for (Turma t : _turmasRel2) {
                                        List<AlunoTurma> insc = alunoTurmaRepository.findByTurma(t).stream()
                                                        .filter(at -> at.getAluno().isAtivo())
                                                        .collect(Collectors.toList());
                                        if (insc.isEmpty())
                                                continue;

                                        Paragraph pt = new Paragraph("Turma: " + t.getDescricao(),
                                                        FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14));
                                        pt.setSpacingBefore(25); // Espaço antes do título
                                        pt.setSpacingAfter(10); // Espaço depois do título (antes da tabela)
                                        doc.add(pt);

                                        PdfPTable tab = new PdfPTable(4);
                                        tab.setWidthPercentage(100);
                                        String[] h = { "Nome", "Idade", "Telemóvel", "V/Sem" };
                                        for (String s : h) {
                                                PdfPCell c = new PdfPCell(
                                                                new Phrase(s, FontFactory.getFont(
                                                                                FontFactory.HELVETICA_BOLD, 10,
                                                                                Color.WHITE)));
                                                c.setBackgroundColor(LARANJA_DANCE);
                                                c.setPadding(6);
                                                tab.addCell(c);
                                        }
                                        for (AlunoTurma at : insc) {
                                                tab.addCell(new Phrase(formatarNome(at.getAluno().getNomeCompleto()),
                                                                FontFactory.getFont(FontFactory.HELVETICA, 9)));
                                                tab.addCell(new Phrase(calcularIdade(at.getAluno().getDataNascimento()),
                                                                FontFactory.getFont(FontFactory.HELVETICA, 9)));
                                                tab.addCell(
                                                                new Phrase(at.getAluno().getTelemovel() != null
                                                                                ? at.getAluno().getTelemovel()
                                                                                : "-",
                                                                                FontFactory.getFont(
                                                                                                FontFactory.HELVETICA,
                                                                                                9)));
                                                tab.addCell(new Phrase(String.valueOf(at.getAulasPorSemana()),
                                                                FontFactory.getFont(FontFactory.HELVETICA, 9)));
                                        }
                                        doc.add(tab);
                                }
                                doc.close();
                                return new ByteArrayInputStream(baos.toByteArray());
                        } catch (Exception ex) {
                                return null;
                        }
                }), "");
                anchor.getElement().setAttribute("download", true);
                Button btnPdf = new Button("Download PDF", VaadinIcon.DOWNLOAD.create());
                btnPdf.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                anchor.add(btnPdf);

                Dialog d = new Dialog();
                d.setHeaderTitle("Listas de Alunos por Turma");
                d.setWidth("950px");
                d.setHeight("650px");
                VerticalLayout v = new VerticalLayout(grid, anchor);
                v.setSizeFull();
                v.expand(grid);
                d.add(v);
                d.getFooter().add(new Button("Fechar", e -> d.close()));
                d.open();
        }

        // --- MÉTODOS DE APOIO ---

        private void configurarDialogComGrid(String titulo, Grid grid, List<String[]> rows, String[] headers) {
                Dialog d = new Dialog();
                d.setHeaderTitle(titulo);
                d.setWidth("950px");
                d.setHeight("650px");
                grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);

                Anchor anchor = new Anchor(gerarPDFGenerico(titulo, LARANJA_DANCE, headers, rows), "");
                anchor.getElement().setAttribute("download", true);
                Button btn = new Button("Download PDF", VaadinIcon.DOWNLOAD.create());
                btn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                anchor.add(btn);

                Anchor anchor2 = new Anchor(gerarExcelGenerico(titulo, LARANJA_DANCE, headers, rows), "");
                anchor2.getElement().setAttribute("download", true);
                Button btn2 = new Button("Download Excel", VaadinIcon.DOWNLOAD.create());
                btn2.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                anchor2.add(btn2);

                VerticalLayout v = new VerticalLayout(grid, anchor, anchor2);
                v.setSizeFull();
                v.expand(grid);
                d.add(v);
                d.getFooter().add(new Button("Fechar", e -> d.close()));
                d.open();
        }

        private void adicionarLogo(Document doc) throws Exception {
                pt.studioflow.util.PdfLogo.adicionar(doc, TenantContext.getCurrentStudio(), 80, 14);
                Paragraph espaco = new Paragraph(" ");
                espaco.setSpacingAfter(5);
                doc.add(espaco);
        }

        private StreamResource gerarPDFGenerico(String titulo, Color color, String[] h, List<String[]> rows) {
                return new StreamResource(titulo.replace(" ", "_") + ".pdf", () -> {
                        try {
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                Document doc = new Document(PageSize.A4);
                                PdfWriter.getInstance(doc, baos);
                                doc.open();
                                adicionarLogo(doc);

                                Paragraph t = new Paragraph(titulo,
                                                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16));
                                t.setAlignment(Element.ALIGN_CENTER);
                                t.setSpacingAfter(20);
                                doc.add(t);

                                PdfPTable tab = new PdfPTable(h.length);
                                tab.setWidthPercentage(100);
                                for (String s : h) {
                                        PdfPCell c = new PdfPCell(
                                                        new Phrase(s, FontFactory.getFont(FontFactory.HELVETICA_BOLD,
                                                                        10, Color.WHITE)));
                                        c.setBackgroundColor(color);
                                        c.setPadding(6);
                                        tab.addCell(c);
                                }
                                for (String[] r : rows) {
                                        for (String cell : r) {
                                                PdfPCell c = new PdfPCell(new Phrase(cell,
                                                                FontFactory.getFont(FontFactory.HELVETICA, 9)));
                                                c.setPadding(5);
                                                tab.addCell(c);
                                        }
                                }
                                doc.add(tab);

                                Paragraph rodape = new Paragraph("\nGerado em: " + LocalDate.now().format(fmt),
                                                FontFactory.getFont(FontFactory.HELVETICA, 8, Font.COLOR_NORMAL, Color.GRAY));
                                rodape.setAlignment(Element.ALIGN_RIGHT);
                                doc.add(rodape);

                                doc.close();
                                return new ByteArrayInputStream(baos.toByteArray());
                        } catch (Exception e) {
                                return null;
                        }
                });
        }

        private StreamResource gerarExcelGenerico(String titulo, Color color, String[] h, List<String[]> rows) {
                return new StreamResource(titulo.replace(" ", "_") + ".xlsx",
                                () -> new ByteArrayInputStream(pt.studioflow.util.ExcelUtil.gerarTabela(titulo, color, h, rows)));
        }

        // --- OUTROS MÉTODOS ---

        private void abrirRelatorioDividas() {
                List<Map<String, Object>> dados = obterDadosDevedores();
                Grid<Map<String, Object>> grid = new Grid<>();
                grid.setItems(dados);
                grid.addComponentColumn(m -> {
                        Button b = new Button(VaadinIcon.CHAT.create(), e -> {
                                String pNome = m.get("nome").toString().split(" ")[0];
                                pt.studioflow.model.Studio _stCob = TenantContext.getCurrentStudio();
                                String nomeEsc = (_stCob != null && _stCob.getNome() != null
                                                && !_stCob.getNome().isBlank()) ? _stCob.getNome() : "escola";
                                String msg = "Olá " + pNome
                                                + "! Notamos que a mensalidade da " + nomeEsc + " está pendente ("
                                                + String.format("%.2f", (Double) m.get("total"))
                                                + "€). Pedimos que regularize. Obrigado!";
                                getUI().ifPresent(ui -> ui.getPage()
                                                .open(WhatsAppUtil.gerarLinkMensagem(m.get("telemovel").toString(),
                                                                msg), "_blank"));
                        });
                        b.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_SMALL);
                        return b;
                }).setHeader("WhatsApp");
                grid.addColumn(m -> m.get("nome")).setHeader("Aluno");
                grid.addColumn(m -> String.format("%.2f €", m.get("total"))).setHeader("Total");
                List<String[]> rows = dados.stream()
                                .map(m -> new String[] { m.get("nome").toString(), m.get("telemovel").toString(),
                                                m.get("email").toString(), String.format("%.2f €", m.get("total")) })
                                .collect(Collectors.toList());
                configurarDialogComGrid("Gestão de Dívidas", grid, rows,
                                new String[] { "Aluno", "Telemóvel", "Email", "Total" });
        }

        // --- 3. RELATÓRIO RENTABILIDADE MENSAL (com seletor de mês) ---
        private void abrirRelatorioRentabilidade() {
                Studio studio = TenantContext.getCurrentStudio();
                interrupcoesLetivas = studio != null
                                ? interrupcaoRepository.findByStudioOrderByDataInicioAsc(studio)
                                : new ArrayList<>();
                List<Turma> todasTurmas = studio != null ? turmaRepository.findAllByStudio(studio)
                                : turmaRepository.findAll();
                RemuneracaoService.Dados dados = carregarDadosRemuneracao(studio, todasTurmas);
                // Só turmas com aulas regulares planeadas no mapa de salas.
                List<Turma> turmas = todasTurmas.stream()
                                .filter(t -> temAulasRegularesPlaneadas(t, dados.aulas))
                                .collect(Collectors.toList());

                Dialog d = new Dialog();
                d.setHeaderTitle("Rentabilidade Mensal");
                dialogRedimensionavel(d, "1000px", "800px");

                ComboBox<YearMonth> seletor = criarSeletorMes(YearMonth.now().minusMonths(1));
                Div container = new Div();
                container.setWidthFull();
                container.getStyle().set("flex-grow", "1").set("overflow", "auto");

                // Cores das colunas Real/Estimado e totais: ver "Rentabilidade" no styles.css do tema.

                Runnable render = () -> {
                        container.removeAll();
                        YearMonth mes = seletor.getValue();
                        boolean previsto = remuneracaoService.ehFuturo(mes);
                        Map<Long, double[]> rent = remuneracaoService.rentabilidadeDetalhadaPorTurma(turmas, studio,
                                        mes, dados);

                        // Fração real do mês por turma (datas das aulas no mapa de salas),
                        // com o peso do mês letivo como chão. Aplicada às estimativas.
                        double peso = pesoMesLetivo(mes);
                        Map<Long, Turma> turmaPorId = turmas.stream()
                                        .collect(Collectors.toMap(Turma::getId, tt -> tt));
                        for (Map.Entry<Long, double[]> e2 : rent.entrySet()) {
                                Turma tt = turmaPorId.get(e2.getKey());
                                double frac = tt != null ? fracaoAtividadeTurma(tt, mes, dados.aulas) : 1.0;
                                double fator = Math.min(peso, frac);
                                if (fator == 1.0)
                                        continue;
                                double[] x = e2.getValue();
                                x[RemuneracaoService.REC_EST] *= fator;
                                x[RemuneracaoService.CUSTO_EST] *= fator;
                                x[RemuneracaoService.SALDO_EST] = x[RemuneracaoService.REC_EST]
                                                - x[RemuneracaoService.CUSTO_EST];
                        }

                        // Agrupar as turmas por professor, com subtotal por professor
                        Map<String, List<Turma>> porProf = new LinkedHashMap<>();
                        for (Turma t : turmas) {
                                double[] x = rent.get(t.getId());
                                if (x == null || java.util.Arrays.stream(x).allMatch(vv -> vv == 0))
                                        continue;
                                String prof = t.getProfessor() != null ? t.getProfessor().getNome() : "Sem professor";
                                porProf.computeIfAbsent(prof, k -> new ArrayList<>()).add(t);
                        }
                        List<LinhaRent> raizes = new ArrayList<>();
                        for (Map.Entry<String, List<Turma>> e : porProf.entrySet()) {
                                List<LinhaRent> filhos = e.getValue().stream()
                                                .map(t -> new LinhaRent(t.getDescricao(), false,
                                                                rent.get(t.getId()), List.of()))
                                                .sorted((a, b) -> Double.compare(b.v()[RemuneracaoService.SALDO_EST],
                                                                a.v()[RemuneracaoService.SALDO_EST]))
                                                .collect(Collectors.toList());
                                double[] soma = new double[6];
                                filhos.forEach(f -> {
                                        for (int i = 0; i < 6; i++)
                                                soma[i] += f.v()[i];
                                });
                                raizes.add(new LinhaRent(e.getKey(), true, soma, filhos));
                        }
                        raizes.sort((a, b) -> Double.compare(b.v()[RemuneracaoService.SALDO_EST],
                                        a.v()[RemuneracaoService.SALDO_EST]));

                        com.vaadin.flow.component.treegrid.TreeGrid<LinhaRent> grid =
                                        new com.vaadin.flow.component.treegrid.TreeGrid<>();
                        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);
                        grid.setSizeFull();
                        grid.setItems(raizes, LinhaRent::filhos);
                        grid.expandRecursively(raizes, 1);
                        grid.setPartNameGenerator(lr -> lr.grupo() ? "rent-grp" : null);

                        grid.addHierarchyColumn(LinhaRent::nome).setHeader("Professor / Turma")
                                        .setAutoWidth(true).setFlexGrow(1);
                        Grid.Column<LinhaRent> cRecR = colRent(grid, RemuneracaoService.REC_REAL, "Real", false, false, false);
                        Grid.Column<LinhaRent> cRecE = colRent(grid, RemuneracaoService.REC_EST, "Estimada", true, false, true);
                        Grid.Column<LinhaRent> cCusR = colRent(grid, RemuneracaoService.CUSTO_REAL, "Real", false, false, false);
                        Grid.Column<LinhaRent> cCusE = colRent(grid, RemuneracaoService.CUSTO_EST, "Estimado", true, false, true);
                        Grid.Column<LinhaRent> cSalR = colRent(grid, RemuneracaoService.SALDO_REAL, "Real", false, true, false);
                        Grid.Column<LinhaRent> cSalE = colRent(grid, RemuneracaoService.SALDO_EST, "Estimado", true, true, false);

                        com.vaadin.flow.component.grid.HeaderRow topo = grid.prependHeaderRow();
                        topo.join(cRecR, cRecE).setComponent(grupoHeader("Receita", true));
                        topo.join(cCusR, cCusE).setComponent(grupoHeader("Custo Prof.", true));
                        topo.join(cSalR, cSalE).setComponent(grupoHeader("Saldo", false));

                        String[] headers = { "Professor / Turma", "Receita Real", "Receita Estimada", "Custo Prof Real",
                                        "Custo Prof Estimado", "Saldo Real", "Saldo Estimado" };
                        List<String[]> rows = new ArrayList<>();
                        double[] tot = new double[6];
                        for (LinhaRent g : raizes) {
                                rows.add(linhaExport("[" + g.nome() + "]", g.v()));
                                for (LinhaRent f : g.filhos())
                                        rows.add(linhaExport("   " + f.nome(), f.v()));
                                for (int i = 0; i < 6; i++)
                                        tot[i] += g.v()[i];
                        }
                        rows.add(linhaExport("TOTAL", tot));

                        Span aviso = new Span(previsto
                                        ? "Mês futuro: as colunas Real ainda estão praticamente a zero (mensalidades por emitir, horas por registar) — orienta-te pelas colunas Estimadas."
                                        : "Real = faturado / horas registadas. Estimado = projeção das inscrições ativas e horário planeado.");
                        aviso.addClassNames("cf-text-xs", previsto ? "cf-tone-warning" : "cf-muted");

                        Span legendaCores = new Span();
                        legendaCores.getElement().setProperty("innerHTML",
                                        "<span class='cf-rent-chip cf-rent-chip--real'>Real</span>"
                                        + "&nbsp;&nbsp;"
                                        + "<span class='cf-rent-chip cf-rent-chip--est'>Estimado</span>");
                        legendaCores.getStyle().set("font-size", "12px");
                        HorizontalLayout linhaAviso = new HorizontalLayout(aviso, legendaCores);
                        linhaAviso.setWidthFull();
                        linhaAviso.setJustifyContentMode(com.vaadin.flow.component.orderedlayout.FlexComponent.JustifyContentMode.BETWEEN);
                        linhaAviso.setAlignItems(com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment.CENTER);

                        String tituloExport = "Rentabilidade - " + mesLabel(mes) + (previsto ? " (previsao)" : "");
                        List<BarraRent> barras = dadosGraficoRentabilidade(mes, turmas, studio, dados);
                        Component grafico = criarGraficoRentabilidadeMensal(barras);

                        Anchor aPdf = new Anchor(gerarPdfRentabilidade(tituloExport, raizes, tot,
                                        renderGraficoRentabilidadePng(barras)), "");
                        aPdf.getElement().setAttribute("download", true);
                        Button bPdf = new Button("Download PDF", VaadinIcon.DOWNLOAD.create());
                        bPdf.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                        aPdf.add(bPdf);
                        Anchor aXls = new Anchor(gerarExcelGenerico(tituloExport, LARANJA_DANCE, headers, rows), "");
                        aXls.getElement().setAttribute("download", true);
                        Button bXls = new Button("Download Excel", VaadinIcon.DOWNLOAD.create());
                        bXls.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                        aXls.add(bXls);
                        HorizontalLayout downloadsRent = new HorizontalLayout(aPdf, aXls);

                        VerticalLayout v = new VerticalLayout(grafico, linhaAviso, grid, downloadsRent);
                        v.setSizeFull();
                        v.setPadding(false);
                        v.expand(grid);
                        container.add(v);
                };
                seletor.addValueChangeListener(e -> render.run());
                render.run();

                VerticalLayout wrap = new VerticalLayout(seletor, container);
                wrap.setSizeFull();
                wrap.expand(container);
                d.add(wrap);
                d.getFooter().add(new Button("Fechar", e -> d.close()));
                d.open();
        }

        /**
         * Torna a modal redimensionável e arrastável, e acrescenta ao cabeçalho um
         * botão que alterna entre o tamanho normal e quase ecrã inteiro.
         */
        private void dialogRedimensionavel(Dialog d, String larguraDefault, String alturaDefault) {
                d.setWidth(larguraDefault);
                d.setHeight(alturaDefault);
                d.setResizable(true);
                d.setDraggable(true);

                boolean[] maximizado = { false };
                Button btn = new Button(VaadinIcon.EXPAND_FULL.create());
                btn.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                btn.getElement().setAttribute("aria-label", "Aumentar / reduzir janela");
                btn.getElement().setAttribute("title", "Aumentar / reduzir janela");
                btn.addClickListener(e -> {
                        maximizado[0] = !maximizado[0];
                        if (maximizado[0]) {
                                d.setWidth("96vw");
                                d.setHeight("94vh");
                                btn.setIcon(VaadinIcon.COMPRESS.create());
                        } else {
                                d.setWidth(larguraDefault);
                                d.setHeight(alturaDefault);
                                btn.setIcon(VaadinIcon.EXPAND_FULL.create());
                        }
                });
                d.getHeader().add(btn);
        }

        /** Linha do relatório de rentabilidade: grupo (professor) ou turma. v = [recR, recE, custoR, custoE, saldoR, saldoE]. */
        private record LinhaRent(String nome, boolean grupo, double[] v, List<LinhaRent> filhos) {
        }

        private Grid.Column<LinhaRent> colRent(Grid<LinhaRent> grid, int idx, String sub,
                        boolean estimado, boolean saldo, boolean separador) {
                Grid.Column<LinhaRent> c = grid.addColumn(lr -> fmtEuro(lr.v()[idx]))
                                .setHeader(subHeader(sub, estimado)).setAutoWidth(true)
                                .setTextAlign(ColumnTextAlign.CENTER);
                c.setPartNameGenerator(lr -> {
                        String base = estimado ? "rent-est" : "rent-real";
                        if (saldo)
                                base += lr.v()[idx] >= 0 ? " rent-pos" : " rent-neg";
                        if (separador)
                                base += " rent-sep";
                        return base;
                });
                return c;
        }

        private Span subHeader(String txt, boolean estimado) {
                Span s = new Span(txt);
                s.getStyle().set("width", "100%").set("text-align", "center")
                                .set("font-size", "0.78em").set("font-weight", "600")
                                .set("color", "var(--cf-warning-text)")
                                .set("opacity", estimado ? "0.75" : "1");
                return s;
        }

        private Span grupoHeader(String txt, boolean separador) {
                Span s = new Span(txt);
                s.getStyle().set("display", "block").set("width", "100%").set("text-align", "center")
                                .set("font-weight", "700");
                if (separador)
                        s.getStyle().set("border-right", "2px solid #b0bec5").set("padding-right", "0");
                return s;
        }

        private String[] linhaExport(String nome, double[] x) {
                return new String[] { nome, fmtEuro(x[0]), fmtEuro(x[1]), fmtEuro(x[2]), fmtEuro(x[3]),
                                fmtEuro(x[4]), fmtEuro(x[5]) };
        }

        // Peso do mês no ano letivo — usado como "chão" quando as aulas da turma não
        // têm datas de início/fim no mapa de salas. Julho/Agosto: 0. Setembro: 0,5.
        private double pesoMesLetivo(YearMonth mes) {
                return switch (mes.getMonthValue()) {
                        case 7, 8 -> 0.0;
                        case 9 -> 0.5;
                        default -> 1.0;
                };
        }

        // Fração do mês em que a turma tem aulas a decorrer (dentro do período
        // início/fim de cada aula e fora das interrupções letivas), face a um mês
        // cheio. 1,0 se nada limitar.
        private double fracaoAtividadeTurma(Turma t, YearMonth mes, List<Aula> aulas) {
                double reais = 0, cheio = 0;
                for (Aula a : aulas) {
                        if (a.getTurma() == null || !a.getTurma().getId().equals(t.getId()))
                                continue;
                        if (a.getDia() == null || "ENSAIO".equalsIgnoreCase(a.getTipo()))
                                continue;
                        reais += ocorrenciasNoMes(a.getDia(), mes, a.getDataInicio(), a.getDataFim(), true);
                        cheio += ocorrenciasNoMes(a.getDia(), mes, null, null, false);
                }
                return cheio == 0 ? 1.0 : Math.min(1.0, reais / cheio);
        }

        private long ocorrenciasNoMes(DayOfWeek dia, YearMonth mes, LocalDate ini, LocalDate fim,
                        boolean comInterrupcoes) {
                LocalDate from = mes.atDay(1);
                LocalDate to = mes.atEndOfMonth();
                if (ini != null && ini.isAfter(from))
                        from = ini;
                if (fim != null && fim.isBefore(to))
                        to = fim;
                long c = 0;
                for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                        if (d.getDayOfWeek() != dia)
                                continue;
                        final LocalDate dia0 = d;
                        if (comInterrupcoes && interrupcoesLetivas.stream().anyMatch(x -> x.contem(dia0)))
                                continue;
                        c++;
                }
                return c;
        }

        // Turma "no mapa de salas": tem pelo menos uma aula com sala, dia e horas
        // definidos. Só estas entram no relatório de rentabilidade.
        private boolean temAulasRegularesPlaneadas(Turma t, List<Aula> aulas) {
                return aulas.stream().anyMatch(a -> a.getTurma() != null
                                && a.getTurma().getId().equals(t.getId())
                                && a.getSala() != null && a.getDia() != null
                                && a.getHoraInicio() != null && a.getHoraFim() != null);
        }

        /** Uma barra do gráfico de rentabilidade mensal. */
        private record BarraRent(String label, double valor, boolean real, boolean selecionado) {
        }

        private List<BarraRent> dadosGraficoRentabilidade(YearMonth mesSel, List<Turma> turmas, Studio studio,
                        RemuneracaoService.Dados dados) {
                List<BarraRent> out = new ArrayList<>();
                YearMonth inicio = mesSel.minusMonths(6);
                for (int i = 0; i < 12; i++) {
                        YearMonth m = inicio.plusMonths(i);
                        boolean futuro = remuneracaoService.ehFuturo(m);
                        double total = remuneracaoService.rentabilidadePorTurma(turmas, studio, m, dados)
                                        .values().stream().mapToDouble(x -> x[2]).sum();
                        if (futuro)
                                total *= pesoMesLetivo(m);
                        out.add(new BarraRent(
                                        m.getMonth().getDisplayName(TextStyle.SHORT, new Locale("pt")).replace(".", "")
                                                        + " " + String.valueOf(m.getYear()).substring(2),
                                        Math.round(total * 100.0) / 100.0, !futuro, m.equals(mesSel)));
                }
                return out;
        }

        private byte[] renderGraficoRentabilidadePng(List<BarraRent> barras) {
                int w = 900, h = 300, padL = 55, padR = 15, padT = 18, padB = 38;
                BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, w, h);
                int plotW = w - padL - padR, plotH = h - padT - padB;
                double max = Math.max(0, barras.stream().mapToDouble(BarraRent::valor).max().orElse(0));
                double min = Math.min(0, barras.stream().mapToDouble(BarraRent::valor).min().orElse(0));
                double range = (max - min) == 0 ? 1 : (max - min);
                int zeroY = padT + (int) Math.round(plotH * (max / range));
                g.setColor(new Color(0xCC, 0xCC, 0xCC));
                g.drawLine(padL, zeroY, w - padR, zeroY);
                int n = Math.max(1, barras.size());
                double slot = plotW / (double) n;
                double bw = Math.min(42, slot * 0.6);
                g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 10));
                for (int i = 0; i < barras.size(); i++) {
                        BarraRent b = barras.get(i);
                        double cx = padL + slot * (i + 0.5);
                        int barH = Math.max(1, (int) Math.round(plotH * (Math.abs(b.valor()) / range)));
                        int y = b.valor() >= 0 ? zeroY - barH : zeroY;
                        g.setColor(b.real() ? new Color(255, 140, 0) : new Color(255, 193, 7));
                        g.fillRoundRect((int) (cx - bw / 2), y, (int) bw, barH, 6, 6);
                        if (b.selecionado()) {
                                g.setColor(new Color(0x2D, 0x34, 0x36));
                                g.setStroke(new BasicStroke(2f));
                                g.drawRoundRect((int) (cx - bw / 2), y, (int) bw, barH, 6, 6);
                        }
                        g.setColor(new Color(0x55, 0x55, 0x55));
                        int lw = g.getFontMetrics().stringWidth(b.label());
                        g.drawString(b.label(), (int) (cx - lw / 2), h - padB + 14);
                        String val = String.format("%.0f", b.valor());
                        int vw = g.getFontMetrics().stringWidth(val);
                        g.drawString(val, (int) (cx - vw / 2), b.valor() >= 0 ? y - 3 : y + barH + 12);
                }
                g.dispose();
                try {
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        ImageIO.write(img, "png", bos);
                        return bos.toByteArray();
                } catch (Exception e) {
                        return null;
                }
        }

        private PdfPCell celPdf(String txt, Color bg, boolean bold, int align, boolean textoBranco) {
                com.lowagie.text.Font f = FontFactory.getFont(
                                bold ? FontFactory.HELVETICA_BOLD : FontFactory.HELVETICA, 9,
                                com.lowagie.text.Font.NORMAL, textoBranco ? Color.WHITE : Color.BLACK);
                PdfPCell c = new PdfPCell(new Phrase(txt, f));
                c.setPadding(4);
                c.setHorizontalAlignment(align);
                c.setVerticalAlignment(Element.ALIGN_MIDDLE);
                if (bg != null)
                        c.setBackgroundColor(bg);
                return c;
        }

        private PdfPCell celPdf(String txt, Color bg, boolean bold, int align) {
                return celPdf(txt, bg, bold, align, false);
        }

        // PDF do relatório de rentabilidade: gráfico + tabela agrupada por professor
        // (mesmo layout da modal), em A4 horizontal.
        private StreamResource gerarPdfRentabilidade(String titulo, List<LinhaRent> raizes, double[] total,
                        byte[] graficoPng) {
                return new StreamResource(titulo.replace(" ", "_") + ".pdf", () -> {
                        try {
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                Document doc = new Document(PageSize.A4.rotate());
                                PdfWriter.getInstance(doc, baos);
                                doc.open();
                                adicionarLogo(doc);

                                Paragraph t = new Paragraph(titulo,
                                                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16));
                                t.setAlignment(Element.ALIGN_CENTER);
                                t.setSpacingAfter(14);
                                doc.add(t);

                                if (graficoPng != null) {
                                        Image img = Image.getInstance(graficoPng);
                                        img.scaleToFit(770, 250);
                                        img.setAlignment(Element.ALIGN_CENTER);
                                        img.setSpacingAfter(16);
                                        doc.add(img);
                                }

                                Color laranjaClaro = new Color(0xFF, 0xF3, 0xE0);
                                Color amareloClaro = new Color(0xFF, 0xFD, 0xE7);
                                Color cinza = new Color(0xEC, 0xEF, 0xF1);
                                Color[] bgCols = { null, laranjaClaro, amareloClaro, laranjaClaro, amareloClaro,
                                                laranjaClaro, amareloClaro };

                                PdfPTable tab = new PdfPTable(7);
                                tab.setWidthPercentage(100);
                                tab.setWidths(new float[] { 3.4f, 1, 1, 1, 1, 1, 1 });
                                tab.setHeaderRows(2);

                                PdfPCell cProfTurma = celPdf("Professor / Turma", LARANJA_DANCE, true,
                                                Element.ALIGN_LEFT, true);
                                cProfTurma.setRowspan(2);
                                tab.addCell(cProfTurma);
                                for (String gh : new String[] { "Receita", "Custo Prof.", "Saldo" }) {
                                        PdfPCell c = celPdf(gh, LARANJA_DANCE, true, Element.ALIGN_CENTER, true);
                                        c.setColspan(2);
                                        tab.addCell(c);
                                }
                                for (int i = 0; i < 3; i++) {
                                        tab.addCell(celPdf("Real", LARANJA_DANCE, true, Element.ALIGN_CENTER, true));
                                        tab.addCell(celPdf("Est.", LARANJA_DANCE, true, Element.ALIGN_CENTER, true));
                                }

                                for (LinhaRent g : raizes) {
                                        tab.addCell(celPdf(g.nome(), cinza, true, Element.ALIGN_LEFT));
                                        for (int i = 0; i < 6; i++)
                                                tab.addCell(celPdf(fmtEuro(g.v()[i]), cinza, true, Element.ALIGN_CENTER));
                                        for (LinhaRent f : g.filhos()) {
                                                tab.addCell(celPdf("   " + f.nome(), null, false, Element.ALIGN_LEFT));
                                                for (int i = 0; i < 6; i++)
                                                        tab.addCell(celPdf(fmtEuro(f.v()[i]), bgCols[i + 1], false,
                                                                        Element.ALIGN_CENTER));
                                        }
                                }
                                tab.addCell(celPdf("TOTAL", LARANJA_DANCE, true, Element.ALIGN_LEFT, true));
                                for (int i = 0; i < 6; i++)
                                        tab.addCell(celPdf(fmtEuro(total[i]), LARANJA_DANCE, true, Element.ALIGN_CENTER,
                                                        true));
                                doc.add(tab);

                                Paragraph rodape = new Paragraph("\nGerado em: " + LocalDate.now().format(fmt),
                                                FontFactory.getFont(FontFactory.HELVETICA, 8,
                                                                com.lowagie.text.Font.NORMAL, Color.GRAY));
                                rodape.setAlignment(Element.ALIGN_RIGHT);
                                doc.add(rodape);

                                doc.close();
                                return new ByteArrayInputStream(baos.toByteArray());
                        } catch (Exception e) {
                                return null;
                        }
                });
        }

        // Gráfico de barras com a rentabilidade geral (soma de todas as turmas) mês a
        // mês, numa janela de 12 meses à volta do mês selecionado. Meses fechados
        // mostram o valor real; os futuros mostram a estimativa, em cor distinta; o
        // mês selecionado fica realçado com contorno.
        private Component criarGraficoRentabilidadeMensal(List<BarraRent> barras) {
                List<String> labels = new ArrayList<>();
                List<Double> valores = new ArrayList<>();
                List<String> cores = new ArrayList<>();
                List<String> bordas = new ArrayList<>();
                List<Integer> larguraBorda = new ArrayList<>();

                for (BarraRent b : barras) {
                        labels.add(b.label());
                        valores.add(b.valor());
                        cores.add(b.real() ? "rgba(255,140,0,0.85)" : "rgba(255,193,7,0.55)");
                        boolean sel = b.selecionado();
                        bordas.add(sel ? "#2D3436" : "rgba(0,0,0,0)");
                        larguraBorda.add(sel ? 2 : 0);
                }

                Map<String, Object> dataset = new LinkedHashMap<>();
                dataset.put("data", valores);
                dataset.put("backgroundColor", cores);
                dataset.put("borderColor", bordas);
                dataset.put("borderWidth", larguraBorda);
                dataset.put("borderRadius", 6);
                dataset.put("maxBarThickness", 46);

                Map<String, Object> data = new LinkedHashMap<>();
                data.put("labels", labels);
                data.put("datasets", List.of(dataset));

                Map<String, Object> legend = new LinkedHashMap<>();
                legend.put("display", false);
                Map<String, Object> tooltip = new LinkedHashMap<>();
                tooltip.put("backgroundColor", "#2D3436");
                tooltip.put("padding", 10);
                tooltip.put("cornerRadius", 8);
                Map<String, Object> plugins = new LinkedHashMap<>();
                plugins.put("legend", legend);
                plugins.put("tooltip", tooltip);

                Map<String, Object> gridY = new LinkedHashMap<>();
                gridY.put("color", "rgba(128,128,128,0.18)");
                Map<String, Object> scaleY = new LinkedHashMap<>();
                scaleY.put("grid", gridY);
                Map<String, Object> gridX = new LinkedHashMap<>();
                gridX.put("display", false);
                Map<String, Object> scaleX = new LinkedHashMap<>();
                scaleX.put("grid", gridX);
                Map<String, Object> scales = new LinkedHashMap<>();
                scales.put("y", scaleY);
                scales.put("x", scaleX);

                Map<String, Object> options = new LinkedHashMap<>();
                options.put("responsive", true);
                options.put("maintainAspectRatio", false);
                options.put("plugins", plugins);
                options.put("scales", scales);

                Map<String, Object> config = new LinkedHashMap<>();
                config.put("type", "bar");
                config.put("data", data);
                config.put("options", options);

                String json;
                try {
                        json = new ObjectMapper().writeValueAsString(config);
                } catch (Exception ex) {
                        json = "{}";
                }

                ChartContainer chart = new ChartContainer() {
                };
                chart.setWidthFull();
                chart.setHeight("210px");
                chart.showChart(json);

                HorizontalLayout legenda = new HorizontalLayout(
                                legendaItem("rgba(255,140,0,0.85)", "Real (meses fechados)"),
                                legendaItem("rgba(255,193,7,0.75)", "Estimativa (meses futuros)"));
                legenda.getStyle().set("gap", "18px").set("flex-wrap", "wrap").set("margin-top", "8px")
                                .set("font-size", "0.8em").set("color", "var(--cf-text-secondary)");

                VerticalLayout wrap = new VerticalLayout(chart, legenda);
                wrap.setPadding(false);
                wrap.setSpacing(false);
                wrap.setWidthFull();
                wrap.addClassName("cf-chart-box");
                return wrap;
        }

        private Span legendaItem(String cor, String texto) {
                Span dot = new Span();
                dot.getStyle().set("display", "inline-block").set("width", "10px").set("height", "10px")
                                .set("border-radius", "3px").set("background", cor).set("margin-right", "6px");
                Span item = new Span(dot, new Span(texto));
                item.getStyle().set("display", "inline-flex").set("align-items", "center");
                return item;
        }

        private void abrirRelatorioSeguros() {
                pt.studioflow.model.Studio _sSeg = pt.studioflow.config.TenantContext.getCurrentStudio();
                List<Aluno> seguros = (_sSeg != null ? alunoRepository.findAllByStudio(_sSeg) : alunoRepository.findAll()).stream()
                                .filter(Aluno::isAtivo)
                                .sorted(Comparator.comparing(a -> a.getNomeCompleto() != null ? a.getNomeCompleto() : "",
                                                String.CASE_INSENSITIVE_ORDER))
                                .collect(Collectors.toList());
                Grid<Aluno> grid = new Grid<>();
                grid.setItems(seguros);
                grid.addColumn(Aluno::getNomeCompleto).setHeader("Nome").setAutoWidth(true);
                grid.addColumn(this::moradaCompleta).setHeader("Morada").setFlexGrow(1);
                grid.addColumn(a -> valorOuTraco(a.getSeguroDesportivo())).setHeader("Seguro").setAutoWidth(true);
                List<String[]> rows = seguros.stream().map(a -> new String[] { valorOuTraco(a.getNomeCompleto()),
                                a.getDataNascimento() != null ? a.getDataNascimento().format(fmt) : "-",
                                valorOuTraco(a.getNumeroContribuinte()),
                                a.getNumeroSocio() != null ? String.valueOf(a.getNumeroSocio()) : "-",
                                moradaCompleta(a),
                                valorOuTraco(a.getSeguroDesportivo()) })
                                .collect(Collectors.toList());
                configurarDialogComGrid("Seguros " + (_sSeg != null ? _sSeg.getNome() : "do Estúdio"), grid, rows,
                                new String[] { "Nome", "Data Nasc.", "NIF", "Nº Sócio", "Morada", "Seguro" });
        }

        private String moradaCompleta(Aluno a) {
                String cpLocal = java.util.stream.Stream.of(a.getCodigoPostal(), a.getLocalidade())
                                .filter(s -> s != null && !s.isBlank()).map(String::trim)
                                .collect(Collectors.joining(" "));
                String m = java.util.stream.Stream.of(a.getMorada(), cpLocal)
                                .filter(s -> s != null && !s.isBlank()).map(String::trim)
                                .collect(Collectors.joining(", "));
                return m.isEmpty() ? "-" : m;
        }

        private String valorOuTraco(String s) {
                return s != null && !s.isBlank() ? s : "-";
        }

        // --- DADOS PESSOAIS DE TODOS OS ALUNOS (EXCEL) ---
        private void abrirRelatorioDadosPessoais() {
                pt.studioflow.model.Studio _sDp = pt.studioflow.config.TenantContext.getCurrentStudio();
                java.text.Collator collator = java.text.Collator.getInstance(new Locale("pt", "PT"));
                collator.setStrength(java.text.Collator.PRIMARY); // ignora maiúsculas e acentos
                List<Aluno> todos = (_sDp != null ? alunoRepository.findAllByStudio(_sDp) : alunoRepository.findAll())
                                .stream()
                                // Ficam de fora os experimentais e as fichas sem dados para além do nome
                                .filter(a -> a.getStatus() != Aluno.AlunoStatus.EXPERIMENTAL)
                                .filter(this::temDadosPessoais)
                                .sorted(Comparator.comparing(
                                                (Aluno a) -> a.getNomeCompleto() != null ? a.getNomeCompleto().trim() : "",
                                                collator))
                                .collect(Collectors.toList());

                Grid<Aluno> grid = new Grid<>();
                grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);
                grid.addColumn(Aluno::getNomeCompleto).setHeader("Nome").setAutoWidth(true).setFlexGrow(1);
                grid.addColumn(a -> valorOuVazio(a.getNumeroContribuinte())).setHeader("NIF").setAutoWidth(true);
                grid.addColumn(a -> valorOuVazio(a.getMorada())).setHeader("Morada").setAutoWidth(true);
                grid.addColumn(a -> valorOuVazio(a.getLocalidade())).setHeader("Localidade").setAutoWidth(true);
                grid.addColumn(a -> valorOuVazio(a.getCodigoPostal())).setHeader("Cód. Postal").setAutoWidth(true);
                grid.addColumn(a -> valorOuVazio(a.getTelemovel())).setHeader("Telemóvel").setAutoWidth(true);
                grid.addColumn(a -> valorOuVazio(a.getEmail())).setHeader("Email").setAutoWidth(true);
                grid.addColumn(a -> a.isAtivo() ? "Ativo" : "Inativo").setHeader("Estado").setAutoWidth(true);

                com.vaadin.flow.component.checkbox.Checkbox soAtivos = new com.vaadin.flow.component.checkbox.Checkbox(
                                "Apenas alunos ativos");
                Span contador = new Span();
                Div downloads = new Div();

                Runnable render = () -> {
                        List<Aluno> lista = soAtivos.getValue()
                                        ? todos.stream().filter(Aluno::isAtivo).collect(Collectors.toList())
                                        : todos;
                        grid.setItems(lista);
                        contador.setText(lista.size() + " alunos");

                        List<String[]> rows = lista.stream().map(a -> new String[] {
                                        valorOuVazio(a.getNomeCompleto()),
                                        valorOuVazio(a.getNumeroContribuinte()),
                                        valorOuVazio(a.getMorada()),
                                        valorOuVazio(a.getLocalidade()),
                                        valorOuVazio(a.getCodigoPostal()),
                                        valorOuVazio(a.getTelemovel()),
                                        valorOuVazio(a.getEmail()),
                                        a.isAtivo() ? "Ativo" : "Inativo" })
                                        .collect(Collectors.toList());
                        String[] headers = { "Nome", "NIF", "Morada", "Localidade", "Código Postal", "Telemóvel",
                                        "Email", "Estado" };

                        downloads.removeAll();
                        Anchor aXls = new Anchor(gerarExcelGenerico("Dados Pessoais Alunos", LARANJA_DANCE, headers,
                                        rows), "");
                        aXls.getElement().setAttribute("download", true);
                        Button bXls = new Button("Download Excel", VaadinIcon.DOWNLOAD.create());
                        bXls.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                        aXls.add(bXls);
                        downloads.add(aXls);
                };
                soAtivos.addValueChangeListener(e -> render.run());
                render.run();

                HorizontalLayout topo = new HorizontalLayout(soAtivos, contador);
                topo.setAlignItems(com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment.CENTER);

                Dialog dlg = new Dialog();
                dlg.setHeaderTitle("Dados Pessoais dos Alunos");
                dialogRedimensionavel(dlg, "1100px", "650px");
                VerticalLayout v = new VerticalLayout(topo, grid, downloads);
                v.setSizeFull();
                v.setPadding(false);
                v.expand(grid);
                dlg.add(v);
                dlg.getFooter().add(new Button("Fechar", e -> dlg.close()));
                dlg.open();
        }

        private String valorOuVazio(String s) {
                return s != null ? s.trim() : "";
        }

        /** true se a ficha tiver pelo menos um dado pessoal além do nome. */
        private boolean temDadosPessoais(Aluno a) {
                return java.util.stream.Stream.of(a.getNumeroContribuinte(), a.getMorada(), a.getLocalidade(),
                                a.getCodigoPostal(), a.getTelemovel(), a.getEmail())
                                .anyMatch(s -> s != null && !s.isBlank());
        }

        // --- ESTATÍSTICAS DE ALUNOS (GRÁFICO CIRCULAR) ---
        private static final String[] CORES_ESTATISTICA = { "#FF8C00", "#2D9CDB", "#27AE60", "#9B51E0",
                        "#EB5757", "#F2C94C", "#56CCF2", "#6FCF97", "#BB6BD9", "#F2994A", "#828282" };
        private static final int MAX_FATIAS = 10;

        /** Ordem fixa das faixas etárias (o gráfico não as reordena por número de alunos). */
        private static final List<String> FAIXAS_ETARIAS = List.of("Até 5 anos", "6 a 9 anos", "10 a 12 anos",
                        "13 a 17 anos", "18 a 29 anos", "30 a 44 anos", "45 ou mais anos", "Sem data de nascimento");

        /**
         * Uma distribuição possível: dá a(s) categoria(s) de cada aluno. {@code ordemFixa}
         * mantém a ordem natural das categorias (ex.: idades) em vez de ordenar por contagem.
         * {@code multipla} indica que um aluno pode contar em mais do que uma categoria.
         */
        private record Distribuicao(String nome, java.util.function.Function<Aluno, List<String>> classificador,
                        List<String> ordemFixa, boolean multipla) {
        }

        private void abrirRelatorioEstatisticas() {
                pt.studioflow.model.Studio _sEst = pt.studioflow.config.TenantContext.getCurrentStudio();
                List<Aluno> base = (_sEst != null ? alunoRepository.findAllByStudio(_sEst) : alunoRepository.findAll())
                                .stream()
                                .filter(a -> a.getStatus() != Aluno.AlunoStatus.EXPERIMENTAL)
                                .collect(Collectors.toList());

                // Turmas ativas de cada aluno (para modalidade e nº de turmas)
                Map<Long, List<Turma>> turmasPorAluno = new HashMap<>();
                for (AlunoTurma at : alunoTurmaRepository.findAll()) {
                        if (at.getAluno() == null || at.getTurma() == null || !at.getTurma().isAtivo())
                                continue;
                        turmasPorAluno.computeIfAbsent(at.getAluno().getId(), k -> new ArrayList<>()).add(at.getTurma());
                }

                List<Distribuicao> distribuicoes = List.of(
                                new Distribuicao("Localidade", a -> List.of(valorOuVazio(a.getLocalidade())), null, false),
                                new Distribuicao("Faixa etária", a -> List.of(faixaEtaria(a.getDataNascimento())),
                                                FAIXAS_ETARIAS, false),
                                new Distribuicao("Género", a -> List.of(valorOuVazio(a.getGenero())), null, false),
                                new Distribuicao("Nacionalidade", a -> List.of(valorOuVazio(a.getNacionalidade())), null,
                                                false),
                                new Distribuicao("Modalidade", a -> turmasPorAluno.getOrDefault(a.getId(), List.of())
                                                .stream()
                                                .map(t -> t.getModalidade() != null ? valorOuVazio(t.getModalidade().getDescricao())
                                                                : "")
                                                .distinct().collect(Collectors.toList()), null, true),
                                new Distribuicao("Nº de turmas", a -> {
                                        int n = turmasPorAluno.getOrDefault(a.getId(), List.of()).size();
                                        return List.of(n == 0 ? "Sem turma" : n == 1 ? "1 turma" : n == 2 ? "2 turmas"
                                                        : "3 ou mais turmas");
                                }, List.of("Sem turma", "1 turma", "2 turmas", "3 ou mais turmas"), false),
                                new Distribuicao("Sócio", a -> List.of(a.isSocio() ? "Sócio" : "Não sócio"), null, false),
                                new Distribuicao("Seguro desportivo", a -> List.of(valorOuVazio(a.getSeguroDesportivo())),
                                                null, false),
                                new Distribuicao("Criança / Adulto", a -> List.of(a.isCrianca() ? "Criança" : "Adulto"),
                                                null, false));

                ComboBox<Distribuicao> seletor = new ComboBox<>("Distribuição");
                seletor.setItems(distribuicoes);
                seletor.setItemLabelGenerator(Distribuicao::nome);
                seletor.setValue(distribuicoes.get(0));
                seletor.setAllowCustomValue(false);
                seletor.setClearButtonVisible(false);
                seletor.setWidth("240px");

                com.vaadin.flow.component.checkbox.Checkbox incluirInativos = new com.vaadin.flow.component.checkbox.Checkbox(
                                "Incluir alunos inativos");
                Span contador = new Span();
                Span nota = new Span();
                nota.getStyle().set("font-size", "0.8em").set("color", "var(--lumo-secondary-text-color)");
                Div graficoHolder = new Div();
                graficoHolder.setWidthFull();
                graficoHolder.setHeight("340px");

                long[] totalAtual = { 1 };
                Grid<Map.Entry<String, Long>> grid = new Grid<>();
                grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES);
                com.vaadin.flow.component.grid.Grid.Column<Map.Entry<String, Long>> colCategoria = grid
                                .addColumn(Map.Entry::getKey).setHeader("Categoria").setFlexGrow(1);
                grid.addColumn(Map.Entry::getValue).setHeader("Alunos").setAutoWidth(true);
                grid.addColumn(e -> String.format("%.1f %%", 100.0 * e.getValue() / totalAtual[0]))
                                .setHeader("% dos alunos").setAutoWidth(true);
                Div downloads = new Div();
                downloads.getStyle().set("display", "flex").set("gap", "10px");

                Runnable render = () -> {
                        Distribuicao dist = seletor.getValue();
                        List<Aluno> lista = incluirInativos.getValue() ? base
                                        : base.stream().filter(Aluno::isAtivo).collect(Collectors.toList());
                        contador.setText(lista.size() + " alunos");
                        totalAtual[0] = Math.max(1, lista.size());
                        colCategoria.setHeader(dist.nome());
                        nota.setText(dist.multipla()
                                        ? "Um aluno em várias modalidades conta em cada uma delas; as percentagens podem somar mais de 100 %."
                                        : "");
                        List<Map.Entry<String, Long>> contagem = contarPorCategoria(lista, dist);
                        grid.setItems(contagem);
                        graficoHolder.removeAll();
                        graficoHolder.add(criarGraficoCircular(contagem, dist.ordemFixa() == null));

                        long total = Math.max(1, lista.size());
                        List<String[]> rows = contagem.stream().map(e -> new String[] { e.getKey(),
                                        String.valueOf(e.getValue()),
                                        String.format("%.1f %%", 100.0 * e.getValue() / total) })
                                        .collect(Collectors.toList());
                        rows.add(new String[] { "TOTAL DE ALUNOS", String.valueOf(lista.size()), "" });
                        String[] headers = { dist.nome(), "Alunos", "% dos alunos" };
                        String titulo = "Alunos por " + dist.nome();
                        downloads.removeAll();
                        Anchor aPdf = new Anchor(gerarPDFGenerico(titulo, LARANJA_DANCE, headers, rows), "");
                        aPdf.getElement().setAttribute("download", true);
                        Button bPdf = new Button("Download PDF", VaadinIcon.DOWNLOAD.create());
                        bPdf.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                        aPdf.add(bPdf);
                        Anchor aXls = new Anchor(gerarExcelGenerico(titulo, LARANJA_DANCE, headers, rows), "");
                        aXls.getElement().setAttribute("download", true);
                        Button bXls = new Button("Download Excel", VaadinIcon.DOWNLOAD.create());
                        bXls.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                        aXls.add(bXls);
                        downloads.add(aPdf, aXls);
                };
                seletor.addValueChangeListener(e -> {
                        if (e.getValue() != null)
                                render.run();
                });
                incluirInativos.addValueChangeListener(e -> render.run());
                render.run();

                HorizontalLayout topo = new HorizontalLayout(seletor, incluirInativos, contador);
                topo.setAlignItems(com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment.BASELINE);
                topo.getStyle().set("flex-wrap", "wrap");

                Dialog dlg = new Dialog();
                dlg.setHeaderTitle("Estatísticas de Alunos");
                dialogRedimensionavel(dlg, "950px", "820px");
                grid.setMinHeight("200px");
                VerticalLayout v = new VerticalLayout(topo, graficoHolder, nota, grid, downloads);
                v.setSizeFull();
                v.setPadding(false);
                v.expand(grid);
                dlg.add(v);
                dlg.getFooter().add(new Button("Fechar", e -> dlg.close()));
                dlg.open();
        }

        /**
         * Gráfico circular; com {@code agruparResto} as fatias além das {@value #MAX_FATIAS} maiores
         * juntam-se em "Outras".
         */
        private Component criarGraficoCircular(List<Map.Entry<String, Long>> contagem, boolean agruparResto) {
                List<String> labels = new ArrayList<>();
                List<Long> valores = new ArrayList<>();
                long outras = 0;
                for (int i = 0; i < contagem.size(); i++) {
                        if (!agruparResto || i < MAX_FATIAS) {
                                labels.add(contagem.get(i).getKey());
                                valores.add(contagem.get(i).getValue());
                        } else {
                                outras += contagem.get(i).getValue();
                        }
                }
                if (outras > 0) {
                        labels.add("Outras");
                        valores.add(outras);
                }
                List<String> cores = new ArrayList<>();
                for (int i = 0; i < labels.size(); i++)
                        cores.add(CORES_ESTATISTICA[i % CORES_ESTATISTICA.length]);

                Map<String, Object> dataset = new LinkedHashMap<>();
                dataset.put("data", valores);
                dataset.put("backgroundColor", cores);
                dataset.put("borderColor", "#ffffff");
                dataset.put("borderWidth", 2);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("labels", labels);
                data.put("datasets", List.of(dataset));
                Map<String, Object> legend = new LinkedHashMap<>();
                legend.put("position", "right");
                Map<String, Object> plugins = new LinkedHashMap<>();
                plugins.put("legend", legend);
                Map<String, Object> options = new LinkedHashMap<>();
                options.put("responsive", true);
                options.put("maintainAspectRatio", false);
                options.put("plugins", plugins);
                Map<String, Object> config = new LinkedHashMap<>();
                config.put("type", "pie");
                config.put("data", data);
                config.put("options", options);
                String json;
                try {
                        json = new ObjectMapper().writeValueAsString(config);
                } catch (Exception ex) {
                        json = "{}";
                }
                ChartContainer container = new ChartContainer() {
                };
                container.setWidthFull();
                container.setHeight("340px");
                container.showChart(json);
                return container;
        }

        private String faixaEtaria(LocalDate nasc) {
                if (nasc == null)
                        return "Sem data de nascimento";
                long idade = ChronoUnit.YEARS.between(nasc, LocalDate.now());
                if (idade <= 5)
                        return "Até 5 anos";
                if (idade <= 9)
                        return "6 a 9 anos";
                if (idade <= 12)
                        return "10 a 12 anos";
                if (idade <= 17)
                        return "13 a 17 anos";
                if (idade <= 29)
                        return "18 a 29 anos";
                if (idade <= 44)
                        return "30 a 44 anos";
                return "45 ou mais anos";
        }

        /**
         * Conta alunos por categoria, agrupando grafias diferentes do mesmo valor
         * (maiúsculas, acentos, espaços) e mostrando a grafia mais usada. Valores vazios
         * ficam em "Não indicado". Sem ordem fixa, ordena por número de alunos.
         */
        private List<Map.Entry<String, Long>> contarPorCategoria(List<Aluno> alunos, Distribuicao dist) {
                Map<String, Map<String, Long>> grafiasPorChave = new HashMap<>();
                for (Aluno a : alunos) {
                        List<String> cats = dist.classificador().apply(a);
                        if (cats.isEmpty())
                                cats = List.of("");
                        for (String c : cats) {
                                String v = c != null ? c.trim().replaceAll("\\s+", " ") : "";
                                String chave = v.isEmpty() ? ""
                                                : java.text.Normalizer.normalize(v, java.text.Normalizer.Form.NFD)
                                                                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
                                grafiasPorChave.computeIfAbsent(chave, k -> new HashMap<>()).merge(v, 1L, Long::sum);
                        }
                }
                List<Map.Entry<String, Long>> res = new ArrayList<>();
                for (Map.Entry<String, Map<String, Long>> e : grafiasPorChave.entrySet()) {
                        long n = e.getValue().values().stream().mapToLong(Long::longValue).sum();
                        String nome = e.getKey().isEmpty() ? "Não indicado"
                                        : e.getValue().entrySet().stream().max(Map.Entry.comparingByValue())
                                                        .map(Map.Entry::getKey).orElse(e.getKey());
                        res.add(new AbstractMap.SimpleEntry<>(nome, n));
                }
                if (dist.ordemFixa() != null) {
                        res.sort(Comparator.comparingInt((Map.Entry<String, Long> e) -> {
                                int i = dist.ordemFixa().indexOf(e.getKey());
                                return i < 0 ? Integer.MAX_VALUE : i;
                        }));
                } else {
                        // "Não indicado" vai sempre para o fim
                        res.sort(Comparator.comparing((Map.Entry<String, Long> e) -> "Não indicado".equals(e.getKey()))
                                        .thenComparing(Map.Entry.<String, Long>comparingByValue().reversed())
                                        .thenComparing(Map.Entry::getKey));
                }
                return res;
        }

        private List<Map<String, Object>> obterDadosDevedores() {
                pt.studioflow.model.Studio _sDev = pt.studioflow.config.TenantContext.getCurrentStudio();
                return (_sDev != null ? alunoRepository.findAllByStudio(_sDev) : alunoRepository.findAll()).stream().map(a -> {
                        List<Mensalidade> div = new ArrayList<>();
                        div.addAll(mensalidadeRepository.findByAlunoAndEstado(a, EstadoMensalidade.FATURADO));
                        div.addAll(mensalidadeRepository.findByAlunoAndEstado(a, EstadoMensalidade.EM_DIVIDA));
                        if (div.isEmpty())
                                return null;
                        Map<String, Object> map = new HashMap<>();
                        map.put("nome", a.getNomeCompleto());
                        map.put("telemovel", a.getTelemovel() != null ? a.getTelemovel() : "-");
                        map.put("email", a.getEmail() != null ? a.getEmail() : "-");
                        map.put("total", div.stream().mapToDouble(Mensalidade::getValor).sum());
                        return map;
                }).filter(Objects::nonNull)
                                .sorted(Comparator.comparingDouble((Map<String, Object> m) -> (Double) m.get("total"))
                                                .reversed())
                                .collect(Collectors.toList());
        }

        private String formatarNome(String nome) {
                if (nome == null || nome.isBlank()) return "";
                String[] partes = nome.trim().split("\\s+");
                return partes.length <= 1 ? partes[0] : partes[0] + " " + partes[partes.length - 1];
        }

        private String calcularIdade(java.time.LocalDate nascimento) {
                if (nascimento == null) return "-";
                return String.valueOf(java.time.Period.between(nascimento, java.time.LocalDate.now()).getYears());
        }
}
