package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import pt.studioflow.model.Novidade;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.NovidadeRepository;

class NovidadeServiceTest {

    private final NovidadeRepository repo = mock(NovidadeRepository.class);
    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final NovidadeService service = new NovidadeService(repo, mailSender);

    NovidadeServiceTest() {
        ReflectionTestUtils.setField(service, "mailFrom", "noreply@coreoflow.me");
        ReflectionTestUtils.setField(service, "replyTo", "eu@exemplo.pt");
        ReflectionTestUtils.setField(service, "baseUrl", "https://app.coreoflow.me");
        when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    private static Novidade novidade() {
        Novidade n = new Novidade();
        n.setTitulo("Melhorias");
        n.setTexto("Intro <script>.\n\n- **Um**: primeiro\n- Dois\n\nFim.");
        return n;
    }

    private static long proximoId = 1;

    private static Studio studio(String nome, String email) {
        Studio s = new Studio();
        s.setId(proximoId++);
        s.setNome(nome);
        s.setEmailContacto(email);
        return s;
    }

    @Test
    void htmlTemListaNegritoSaudacaoEEscapa() {
        String html = service.html(novidade(), "Estúdio X");
        assertThat(html).contains("Olá <b>Estúdio X</b>").contains("<ul").contains("<li style=\"margin:0 0 8px\"><b>Um</b>: primeiro</li>")
                .contains("&lt;script&gt;").doesNotContain("<script>").contains("Equipa CoreoFlow");
    }

    @Test
    void enviaUmaMensagemPorEstudioERegistaOEnvio() throws Exception {
        Novidade n = novidade();
        NovidadeService.Resultado r = service.enviarAEstudios(n,
                List.of(studio("A", "a@x.pt"), studio("B", "b@x.pt"), studio("Sem", " ")));
        assertThat(r.enviados()).isEqualTo(2);
        assertThat(r.falhas()).containsExactly("Sem (sem email)");
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(2)).send(c.capture());
        MimeMessage m = c.getAllValues().get(0);
        m.saveChanges();
        assertThat(m.getAllRecipients()).hasSize(1);
        assertThat(m.getSubject()).isEqualTo("Novidades CoreoFlow — Melhorias");
        assertThat(n.getEnviadaEm()).isNotNull();
        assertThat(n.getEnviadaPara()).isEqualTo(2);
        assertThat(n.getEstudiosIds()).matches("\\d+,\\d+");
        verify(repo).save(n);
    }

    @Test
    void testeNaoMarcaComoEnviada() throws Exception {
        Novidade n = novidade();
        n.setTipo(Novidade.Tipo.COMUNICADO);
        service.enviarTeste(n, "eu@exemplo.pt", "Nome");
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        assertThat(c.getValue().getSubject()).isEqualTo("[TESTE] Melhorias");
        assertThat(n.getEnviadaEm()).isNull();
        verify(repo, times(0)).save(any());
    }
}
