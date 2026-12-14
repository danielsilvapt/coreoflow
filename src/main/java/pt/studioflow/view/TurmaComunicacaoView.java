package pt.studioflow.view;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Hr;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.receivers.MultiFileMemoryBuffer;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import jakarta.annotation.security.RolesAllowed;
import pt.studioflow.model.Aluno;
import pt.studioflow.model.Professor;
import pt.studioflow.model.RegistoEmail;
import pt.studioflow.model.Turma;
import pt.studioflow.model.User;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.ProfessorRepository;
import pt.studioflow.repository.RegistoEmailRepository;
import pt.studioflow.repository.TurmaRepository;
import pt.studioflow.repository.UserRepository;
import pt.studioflow.service.EmailService;
import pt.studioflow.service.HistoricoComunicacaoService;
import pt.studioflow.service.R2StorageService;
import pt.studioflow.service.TurmaService;

import java.time.Duration;
import java.time.LocalDateTime;

@PageTitle("Comunicação | CoreoFlow")
@Route(value = "comunicacao", layout = MainLayout.class)
@RolesAllowed({ "ADMIN", "PROF", "DELEG" })
public class TurmaComunicacaoView extends VerticalLayout {

    private final TurmaRepository turmaRepository;
    private final TurmaService turmaService;
    private final EmailService emailService;
    private final ProfessorRepository professorRepository;
    private final UserRepository userRepository;
    private final AlunoRepository alunoRepository;
    private final R2StorageService storageService;
    private final RegistoEmailRepository registoEmailRepository;
    private final HistoricoComunicacaoService historicoService;
    private final pt.studioflow.service.ProfessorTurmasService professorTurmasService;

    // Limites dos anexos: os servidores SMTP recusam mensagens acima de ~25 MB
    // (alguns relays menos), e a codificação base64 aumenta o tamanho em ~33%.
    private static final int MAX_ANEXOS = 10;
    private static final int MAX_TAMANHO_ANEXOS_BYTES = 15 * 1024 * 1024;

    private final Div containerCards = new Div();
    private final VerticalLayout painelEnviar = new VerticalLayout();
    private HistoricoComunicacaoPanel painelHistorico;

    private final Set<Aluno> selecionados = new HashSet<>();
    private final List<Checkbox> listaCheckboxes = new ArrayList<>();

    private ComboBox<Turma> turmaCombo;
    private ComboBox<String> filtroEstado;

    // Sentinela "Todos os alunos" (opção por defeito da combo de turmas).
    private final Turma TODOS = criarSentinelaTodos();
    // Professor associado ao utilizador logado (null para ADMIN/DELEG).
    private Professor professorLogado;

    private static Turma criarSentinelaTodos() {
        Turma t = new Turma();
        t.setDescricao("👥 Todos os alunos");
        return t;
    }

    public TurmaComunicacaoView(TurmaRepository turmaRepository,
            TurmaService turmaService,
            EmailService emailService,
            ProfessorRepository professorRepository,
            UserRepository userRepository,
            AlunoRepository alunoRepository,
            R2StorageService storageService,
            RegistoEmailRepository registoEmailRepository,
            HistoricoComunicacaoService historicoService,
            pt.studioflow.service.ProfessorTurmasService professorTurmasService) {
        this.professorTurmasService = professorTurmasService;
        this.turmaRepository = turmaRepository;
        this.turmaService = turmaService;
        this.emailService = emailService;
        this.professorRepository = professorRepository;
        this.userRepository = userRepository;
        this.alunoRepository = alunoRepository;
        this.storageService = storageService;
        this.registoEmailRepository = registoEmailRepository;
        this.historicoService = historicoService;

        setSizeFull();
        setPadding(false);
        addClassName("cf-page");
        setSpacing(false);

        H2 titulo = new H2("Centro de Comunicação");
        titulo.getStyle().set("margin-top", "0");
        add(titulo);

        painelEnviar.setPadding(false);
        painelEnviar.setSpacing(false);
        painelEnviar.setWidthFull();
        configurarCabecalho();

        containerCards.getStyle()
                .set("display", "grid")
                .set("grid-template-columns", "repeat(auto-fill, minmax(180px, 1fr))")
                .set("gap", "20px")
                .set("width", "100%");

        painelEnviar.add(containerCards);

        // ADMIN e DELEG veem todas as comunicações do estúdio; um professor só as que ele enviou.
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean veTudo = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_DELEG"));
        pt.studioflow.model.Studio studio = pt.studioflow.config.TenantContext.getCurrentStudio();
        painelHistorico = new HistoricoComunicacaoPanel(registoEmailRepository, historicoService,
                studio != null ? studio.getId() : null, veTudo ? null : usernameSemEstudio(auth.getName()));
        painelHistorico.setVisible(false);

        Tab tabEnviar = new Tab(VaadinIcon.PAPERPLANE.create(), new Span("Enviar"));
        Tab tabHistorico = new Tab(VaadinIcon.CLOCK.create(), new Span("Histórico"));
        Tabs tabs = new Tabs(tabEnviar, tabHistorico);
        tabs.addSelectedChangeListener(e -> {
            boolean historico = e.getSelectedTab() == tabHistorico;
            painelEnviar.setVisible(!historico);
            painelHistorico.setVisible(historico);
            if (historico) {
                painelHistorico.recarregar();
            }
        });

        add(tabs, painelEnviar, painelHistorico);
        expand(painelHistorico);
    }

    private static String usernameSemEstudio(String principal) {
        return principal != null && principal.contains(":") ? principal.split(":", 2)[1] : principal;
    }


    private void configurarCabecalho() {
        turmaCombo = new ComboBox<>("Selecione a Turma");

        // --- LÓGICA DE FILTRAGEM ---
        carregarTurmasPorPermissao();
        // ---------------------------

        turmaCombo.setItemLabelGenerator(Turma::getDescricao);
        turmaCombo.setWidth("300px");
        turmaCombo.addValueChangeListener(e -> atualizarGaleria(e.getValue()));

        filtroEstado = new ComboBox<>("Estado");
        filtroEstado.setItems("Ativos", "Inativos");
        filtroEstado.setValue("Ativos");
        filtroEstado.setWidth("140px");
        filtroEstado.setAllowCustomValue(false);
        filtroEstado.addValueChangeListener(e -> atualizarGaleria(turmaCombo.getValue()));

        Button btnSelecionarTodos = new Button("Selecionar Todos", new Icon(VaadinIcon.CHECK_SQUARE_O),
                e -> setTodos(true));
        btnSelecionarTodos.addThemeVariants(ButtonVariant.LUMO_TERTIARY);

        Button btnLimpar = new Button("Limpar", new Icon(VaadinIcon.ERASER), e -> setTodos(false));
        btnLimpar.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);

        Button btnEmail = new Button("E-mail Selecionados", new Icon(VaadinIcon.PAPERPLANE),
                e -> abrirModalEmail());
        btnEmail.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button btnZapGrupo = new Button("Abrir Grupo WhatsApp", new Icon(VaadinIcon.CHAT), e -> entrarNoGrupo());
        btnZapGrupo.addThemeVariants(ButtonVariant.LUMO_SUCCESS);

        HorizontalLayout toolbar = new HorizontalLayout(turmaCombo, filtroEstado, btnSelecionarTodos, btnLimpar,
                btnEmail, btnZapGrupo);
        toolbar.setAlignItems(Alignment.BASELINE);
        toolbar.setFlexGrow(1, turmaCombo);

        painelEnviar.add(toolbar, new Hr());
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        // Render inicial: por defeito a combo está em "Todos os alunos".
        atualizarGaleria(turmaCombo.getValue());
    }

    private void carregarTurmasPorPermissao() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        boolean isDelegado = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_DELEG"));

        pt.studioflow.model.Studio studio = pt.studioflow.config.TenantContext.getCurrentStudio();
        List<Turma> turmas;
        if (isAdmin || isDelegado) {
            turmas = studio != null ? turmaRepository.findAllByStudio(studio) : turmaRepository.findAllComplete();
        } else {
            // Ligação explícita professor↔utilizador (professores.user_id)
            professorLogado = professorTurmasService.professorDoUtilizador(studio).orElse(null);

            if (professorLogado != null) {
                turmas = turmaRepository.findByProfessorOrCoProfessor(professorLogado);
            } else {
                turmas = new ArrayList<>();
                Notification.show("Professor não vinculado ao utilizador logado.", 3000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        }

        List<Turma> comTodos = new ArrayList<>();
        comTodos.add(TODOS);
        comTodos.addAll(turmas);
        turmaCombo.setItems(comTodos);
        turmaCombo.setValue(TODOS);
    }

    private void setTodos(boolean valor) {
        if (listaCheckboxes.isEmpty()) {
            Notification.show("Não existem alunos para selecionar.");
            return;
        }
        listaCheckboxes.forEach(cb -> cb.setValue(valor));
    }

    private boolean isTodos(Turma turma) {
        return turma == null || turma == TODOS;
    }

    /**
     * Lista de alunos a mostrar na galeria. Em modo "Todos" devolve todos os
     * alunos do estúdio (ou das turmas do professor), filtrados por Ativos /
     * Inativos. Para uma turma específica devolve os alunos dessa turma.
     */
    private List<Aluno> alunosParaGaleria(Turma turma) {
        if (!isTodos(turma)) {
            return turmaService.getAlunosDaTurma(turma);
        }

        pt.studioflow.model.Studio studio = pt.studioflow.config.TenantContext.getCurrentStudio();
        List<Aluno> base;
        if (professorLogado != null) {
            base = turmaRepository.findByProfessor(professorLogado).stream()
                    .flatMap(t -> turmaService.getAlunosDaTurma(t).stream())
                    .collect(Collectors.toMap(Aluno::getId, a -> a, (a, b) -> a))
                    .values().stream().collect(Collectors.toList());
        } else {
            base = studio != null ? alunoRepository.findAllByStudioOrderByNomeCompletoAsc(studio)
                    : alunoRepository.findAllByOrderByNomeCompletoAsc();
        }

        boolean querAtivos = !"Inativos".equals(filtroEstado.getValue());
        return base.stream()
                .filter(a -> a.isAtivo() == querAtivos)
                .sorted(java.util.Comparator.comparing(Aluno::getNomeCompleto, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());
    }

    private void atualizarGaleria(Turma turma) {
        containerCards.removeAll();
        selecionados.clear();
        listaCheckboxes.clear();

        filtroEstado.setVisible(isTodos(turma));

        List<Aluno> alunos = alunosParaGaleria(turma);
        for (Aluno aluno : alunos) {
            VerticalLayout card = new VerticalLayout();
            card.addClassName("cf-aluno-card");

            Div avatar = new Div();

            if (aluno.getFotoChave() != null && !aluno.getFotoChave().isBlank()) {
                String url = storageService.gerarUrlTemporario(aluno.getFotoChave(), Duration.ofHours(2));
                Image image = new Image(url, "Foto de " + aluno.getNomeCompleto());

                // Ajusta a imagem para cobrir o espaço do avatar perfeitamente
                image.getStyle()
                        .set("width", "100%")
                        .set("height", "100%")
                        .set("object-fit", "cover") // Recorta a imagem proporcionalmente se não for quadrada
                        .set("width", "80px")
                        .set("height", "80px")
                        .set("border-radius", "50%")
                        .set("object-fit", "cover");

                avatar.add(image);
            } else {
                // Se não houver foto, usa o ícone padrão que você já tinha configurado
                Icon defaultIcon = new Icon(VaadinIcon.USER);
                defaultIcon.addClassName("cf-aluno-card-sem-foto");

                avatar.add(defaultIcon);
            }

            Span nome = new Span(aluno.getNomeCompleto());
            nome.addClassName("cf-aluno-card-nome");
            nome.getStyle().set("height", "40px");

            Checkbox check = new Checkbox("Selecionar");
            listaCheckboxes.add(check);

            check.addValueChangeListener(v -> {
                if (v.getValue()) {
                    selecionados.add(aluno);
                    card.addClassName("cf-aluno-card--selecionado");
                } else {
                    selecionados.remove(aluno);
                    card.removeClassName("cf-aluno-card--selecionado");
                }
            });

            card.add(avatar, nome, check);
            card.setAlignItems(Alignment.CENTER);
            containerCards.add(card);
        }
    }

    private void entrarNoGrupo() {
        Turma t = turmaCombo.getValue();
        if (t != null && t.getWhatsappGroupLink() != null && !t.getWhatsappGroupLink().isBlank()) {
            UI.getCurrent().getPage().open(t.getWhatsappGroupLink(), "_blank");
        } else {
            Notification.show("Esta turma não tem um link de grupo configurado.", 3000, Notification.Position.MIDDLE)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    // O professor da modalidade é o professor da turma selecionada; se a turma
    // não tiver professor associado, tenta-se o professor cujo primeiro nome
    // coincide com o utilizador com sessão iniciada.
    private Professor resolverProfessorParaCc(Professor professorDoLogin) {
        Turma turmaSelecionada = turmaCombo.getValue();
        if (turmaSelecionada != null && turmaSelecionada.getProfessor() != null) {
            return turmaSelecionada.getProfessor();
        }
        return professorDoLogin;
    }

    private void abrirModalEmail() {
        if (selecionados.isEmpty()) {
            Notification.show("Selecione os alunos nos cards primeiro!");
            return;
        }

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Compor Mensagem");
        dialog.setWidth("500px");

        VerticalLayout content = new VerticalLayout();
        TextField assunto = new TextField("Assunto");
        assunto.setWidthFull();
        TextArea mensagem = new TextArea("Corpo do E-mail");
        mensagem.setPlaceholder("Escreva aqui a sua mensagem para " + selecionados.size() + " alunos...");
        mensagem.setWidthFull();
        mensagem.setHeight("250px");

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        String login = auth.getName();
        String firstNameLogado = userRepository.findByPrincipalName(login).map(User::getFirstName).orElse("");

        // Professor a colocar em Cc: primeiro o professor da turma selecionada
        // (professor da modalidade); só se a turma não tiver professor é que
        // recorremos ao professor cujo primeiro nome coincide com o login.
        final Professor professorDoLogin = professorTurmasService
                .professorDoUtilizador(pt.studioflow.config.TenantContext.getCurrentStudio()).orElse(null);
        final Professor professorCorrespondente = resolverProfessorParaCc(professorDoLogin);

        // Assinatura: o nome do professor só assina quando é o próprio professor
        // da modalidade que está a compor o email. Para qualquer outro utilizador
        // (direção, secretaria, ...) a mensagem é assinada com o nome do estúdio.
        pt.studioflow.model.Studio studioAtual = pt.studioflow.config.TenantContext.getCurrentStudio();
        String nomeEstudio = studioAtual != null && studioAtual.getNome() != null ? studioAtual.getNome() : "";
        boolean logadoEProfessor = professorCorrespondente != null && professorDoLogin != null
                && professorCorrespondente.getId() != null
                && professorCorrespondente.getId().equals(professorDoLogin.getId());
        String assinatura = logadoEProfessor ? professorCorrespondente.getNome() : nomeEstudio;

        mensagem.setValue("\n\n\n\n\nCumprimentos, \n\n" + assinatura);

        Checkbox ccProfessor = new Checkbox(
                professorCorrespondente != null && professorCorrespondente.getNome() != null
                        ? "Colocar o professor \"" + professorCorrespondente.getNome() + "\" em cópia (Cc)"
                        : "Colocar o professor da turma em cópia (Cc)");
        ccProfessor.setValue(true);
        ccProfessor.setEnabled(professorCorrespondente != null);

        // Anexos: um ou mais documentos, guardados em memória até ao envio.
        // O nome do ficheiro é a chave (o componente Upload também identifica os
        // ficheiros pelo nome quando o utilizador os remove da lista).
        Map<String, EmailService.AnexoEmail> anexos = new LinkedHashMap<>();
        MultiFileMemoryBuffer bufferAnexos = new MultiFileMemoryBuffer();
        Upload uploadAnexos = new Upload(bufferAnexos);
        uploadAnexos.setMaxFiles(MAX_ANEXOS);
        uploadAnexos.setMaxFileSize(MAX_TAMANHO_ANEXOS_BYTES);
        uploadAnexos.setUploadButton(new Button("Anexar documentos", new Icon(VaadinIcon.PAPERCLIP)));
        uploadAnexos.setDropLabel(new Span("ou arraste os ficheiros para aqui"));
        uploadAnexos.setWidthFull();
        uploadAnexos.addSucceededListener(ev -> {
            String nome = ev.getFileName();
            try (InputStream is = bufferAnexos.getInputStream(nome)) {
                anexos.put(nome, new EmailService.AnexoEmail(nome, ev.getMIMEType(), is.readAllBytes()));
            } catch (IOException ex) {
                Notification.show("Não foi possível ler o ficheiro \"" + nome + "\".")
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        uploadAnexos.addFileRejectedListener(ev -> Notification
                .show(ev.getErrorMessage(), 4000, Notification.Position.MIDDLE)
                .addThemeVariants(NotificationVariant.LUMO_ERROR));
        uploadAnexos.getElement().addEventListener("file-remove",
                ev -> anexos.remove(ev.getEventData().getString("event.detail.file.name")))
                .addEventData("event.detail.file.name");

        Span infoAnexos = new Span("Opcional. Até " + MAX_ANEXOS + " ficheiros, máx. "
                + (MAX_TAMANHO_ANEXOS_BYTES / (1024 * 1024)) + " MB no total.");
        infoAnexos.getStyle().set("color", "var(--lumo-secondary-text-color)").set("font-size", "0.8em");

        Button enviar = new Button("Enviar Agora", ev -> {
            List<String> emails = selecionados.stream()
                    .map(Aluno::getEmail)
                    .filter(e -> e != null && !e.isBlank())
                    .collect(Collectors.toList());

            if (emails.isEmpty()) {
                Notification.show("Nenhum dos alunos selecionados tem e-mail registado.");
                return;
            }

            long tamanhoTotal = anexos.values().stream().mapToLong(a -> a.dados().length).sum();
            if (tamanhoTotal > MAX_TAMANHO_ANEXOS_BYTES) {
                Notification.show("Os anexos ultrapassam o limite de "
                        + (MAX_TAMANHO_ANEXOS_BYTES / (1024 * 1024)) + " MB no total. Remova algum ficheiro.",
                        4000, Notification.Position.MIDDLE)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                return;
            }

            Professor profCc = ccProfessor.getValue() ? professorCorrespondente : null;
            List<HistoricoComunicacaoService.Destinatario> destinatarios = new ArrayList<>();
            RegistoEmail registo = novoRegisto(studioAtual, auth, firstNameLogado, assunto.getValue(),
                    mensagem.getValue(), profCc, anexos.keySet(), destinatarios);
            List<String> recusados = new ArrayList<>();
            try {
                EmailService.ResultadoEnvio res = emailService.enviarEmailParaLista(studioAtual, profCc, emails,
                        assunto.getValue(), mensagem.getValue(), new ArrayList<>(anexos.values()));
                boolean enviado = res.enviado();
                registo.setEstado(enviado ? RegistoEmail.Estado.ENVIADO : RegistoEmail.Estado.BLOQUEADO);
                registo.setMessageId(RegistoEmail.normalizarMessageId(res.messageId()));
                recusados.addAll(res.falhados());
                dialog.close();
                if (enviado && !recusados.isEmpty()) {
                    Notification.show("E-mail enviado, mas " + recusados.size()
                            + " endereço(s) foram recusados: " + String.join(", ", recusados)
                            + ". Vê o detalhe no histórico.", 8000, Notification.Position.MIDDLE)
                            .addThemeVariants(NotificationVariant.LUMO_WARNING);
                } else if (enviado) {
                    Notification.show("E-mail enviado com sucesso para " + emails.size() + " alunos!")
                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                } else {
                    Notification.show("O envio de e-mails está desativado para este estúdio — a mensagem não foi enviada.",
                            5000, Notification.Position.MIDDLE)
                            .addThemeVariants(NotificationVariant.LUMO_WARNING);
                }
            } catch (Exception ex) {
                registo.setEstado(RegistoEmail.Estado.FALHOU);
                registo.setErro(truncar(mensagemErro(ex), 1990));
                Notification.show("Erro ao enviar e-mail: " + ex.getMessage())
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            } finally {
                historicoService.gravar(registo, destinatarios, recusados);
            }
        });
        enviar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        content.add(assunto, mensagem, uploadAnexos, infoAnexos, ccProfessor);
        dialog.add(content);
        dialog.getFooter().add(new Button("Cancelar", e -> dialog.close()), enviar);
        dialog.open();
    }

    /** Prepara o registo de histórico de um envio (o estado é preenchido depois de enviar). */
    private RegistoEmail novoRegisto(pt.studioflow.model.Studio studio, Authentication auth, String nomeLogado,
            String assunto, String mensagem, Professor profCc, Set<String> nomesAnexos,
            List<HistoricoComunicacaoService.Destinatario> destinatarios) {
        RegistoEmail r = new RegistoEmail();
        r.setData(LocalDateTime.now());
        r.setStudioId(studio != null ? studio.getId() : null);
        r.setUtilizador(truncar(usernameSemEstudio(auth.getName()), 150));
        r.setUtilizadorNome(truncar(nomeLogado, 150));
        r.setAssunto(truncar(assunto, 500));
        r.setMensagem(mensagem);
        Turma turma = turmaCombo.getValue();
        r.setTurma(truncar(isTodos(turma) ? "Todos os alunos" : turma.getDescricao(), 200));
        r.setProfessorCopia(profCc != null ? truncar(profCc.getNome(), 150) : null);
        r.setAnexos(nomesAnexos.isEmpty() ? null : truncar(String.join(", ", nomesAnexos), 1000));

        List<Aluno> ordenados = selecionados.stream()
                .sorted(java.util.Comparator.comparing((Aluno a) -> a.getNomeCompleto() != null ? a.getNomeCompleto() : "",
                        String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<String> sem = new ArrayList<>();
        for (Aluno a : ordenados) {
            if (a.getEmail() != null && !a.getEmail().isBlank()) {
                destinatarios.add(new HistoricoComunicacaoService.Destinatario(a.getNomeCompleto(), a.getEmail()));
            } else {
                sem.add(a.getNomeCompleto());
            }
        }
        r.setSemEmail(sem.isEmpty() ? null : String.join("\n", sem));
        return r;
    }

    /** Mensagens da cadeia de causas (ex.: a resposta do servidor SMTP). */
    private static String mensagemErro(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        Set<Throwable> vistos = new HashSet<>();
        Throwable t = ex;
        while (t != null && vistos.add(t)) {
            String m = t.getMessage();
            if (m != null && !m.isBlank() && sb.indexOf(m) < 0) {
                if (sb.length() > 0) {
                    sb.append(" → ");
                }
                sb.append(m);
            }
            t = t.getCause();
        }
        return sb.length() > 0 ? sb.toString() : ex.getClass().getSimpleName();
    }

    private static String truncar(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
