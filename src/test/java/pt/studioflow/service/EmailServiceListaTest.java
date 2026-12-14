package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import pt.studioflow.model.Studio;

class EmailServiceListaTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final EmailGate gate = mock(EmailGate.class);
    private final EmailAssinatura assinatura = mock(EmailAssinatura.class);
    private final AlertaFalhaEmailService alerta = mock(AlertaFalhaEmailService.class);
    private final EmailService service = new EmailService();

    private Studio studio() {
        Studio s = new Studio();
        s.setNome("Estúdio Teste");
        s.setEmailContacto("geral@estudio.pt");
        return s;
    }

    EmailServiceListaTest() {
        ReflectionTestUtils.setField(service, "mailSender", mailSender);
        ReflectionTestUtils.setField(service, "emailGate", gate);
        ReflectionTestUtils.setField(service, "assinatura", assinatura);
        ReflectionTestUtils.setField(service, "alertaFalha", alerta);
        ReflectionTestUtils.setField(service, "mailFrom", "noreply@coreoflow.me");
        when(assinatura.html(any())).thenReturn("<p>assinatura</p>");
        when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    private MimeMessage[] enviadas() {
        ArgumentCaptor<MimeMessage[]> c = ArgumentCaptor.forClass(MimeMessage[].class);
        verify(mailSender).send(c.capture());
        return c.getValue();
    }

    @Test
    void umaMensagemPorDestinatarioComNomeDoEstudioETextoSimples() throws Exception {
        EmailService.ResultadoEnvio r = service.enviarEmailParaLista(studio(), null,
                List.of("mae1@mail.com", "MAE1@mail.com ", "mae2@mail.com"), "Ensaio", "Olá\nAté sábado");

        MimeMessage[] msgs = enviadas();
        // 2 mães (duplicado removido) + cópia ao estúdio
        assertThat(msgs).hasSize(3);
        MimeMessage m = msgs[0];
        assertThat(m.getRecipients(Message.RecipientType.TO)).extracting(Object::toString)
                .containsExactly("mae1@mail.com");
        assertThat(m.getRecipients(Message.RecipientType.BCC)).isNull();
        InternetAddress from = (InternetAddress) m.getFrom()[0];
        assertThat(from.getPersonal()).isEqualTo("Estúdio Teste");
        assertThat(from.getAddress()).isEqualTo("noreply@coreoflow.me");
        assertThat(m.getReplyTo()[0].toString()).isEqualTo("geral@estudio.pt");
        assertThat(m.getHeader("List-Unsubscribe")[0]).contains("mailto:geral@estudio.pt");
        assertThat(m.getHeader("Message-ID")[0]).endsWith(".1@coreoflow.me>");
        assertThat(msgs[2].getRecipients(Message.RecipientType.TO)[0].toString()).isEqualTo("geral@estudio.pt");

        // multipart/mixed → multipart/related → multipart/alternative (texto + html)
        java.io.ByteArrayOutputStream bruto = new java.io.ByteArrayOutputStream();
        m.writeTo(bruto);
        String conteudo = bruto.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(conteudo).contains("multipart/alternative").contains("text/plain").contains("text/html");

        assertThat(r.enviado()).isTrue();
        assertThat(r.falhados()).isEmpty();
        assertThat(r.messageId()).doesNotContain(".1@");
    }

    @Test
    void recusasParciaisNaoFalhamOEnvio() throws Exception {
        doAnswer(i -> {
            Object[] msgs = i.getArguments();
            throw new MailSendException(Map.of(msgs[1], new RuntimeException("550 recusado")));
        }).when(mailSender).send(any(MimeMessage[].class));

        EmailService.ResultadoEnvio r = service.enviarEmailParaLista(studio(), null,
                List.of("mae1@hotmail.com", "mae2@hotmail.com"), "Aviso", "Olá");

        assertThat(r.enviado()).isTrue();
        assertThat(r.falhados()).containsExactly("mae2@hotmail.com");
        verify(alerta).alertarFalhaEnvio(any(), org.mockito.ArgumentMatchers.eq(List.of("mae2@hotmail.com")),
                org.mockito.ArgumentMatchers.eq("Aviso"), any());
    }

    @Test
    void falhaTotalLancaExcecao() {
        doThrow(new MailSendException("ligação recusada")).when(mailSender).send(any(MimeMessage[].class));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.enviarEmailParaLista(studio(), null,
                List.of("mae1@hotmail.com"), "Aviso", "Olá")).isInstanceOf(MailSendException.class);
    }
}
