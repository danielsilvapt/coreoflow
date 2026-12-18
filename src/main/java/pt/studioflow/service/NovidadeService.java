package pt.studioflow.service;

import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import pt.studioflow.model.Novidade;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.NovidadeRepository;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Envio das novidades/comunicados da plataforma aos estúdios: uma mensagem por estúdio
 * (para o email de contacto), com "Olá {estúdio}". É comunicação da plataforma, por isso
 * não depende do interruptor "Enviar emails" do estúdio (esse é para os alunos).
 */
@Service
public class NovidadeService {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");

    private final NovidadeRepository repo;
    private final JavaMailSender mailSender;

    @Value("${app.mail.from:${spring.mail.username}}")
    private String mailFrom;

    /** Responder-a dos comunicados. */
    @Value("${app.billing.bcc:dfc.daniel@gmail.com}")
    private String replyTo;

    @Value("${app.base-url:https://app.coreoflow.me}")
    private String baseUrl;

    public NovidadeService(NovidadeRepository repo, JavaMailSender mailSender) {
        this.repo = repo;
        this.mailSender = mailSender;
    }

    public record Resultado(int enviados, List<String> falhas) {
    }

    /** Envia ao email indicado, com "[TESTE]" no assunto. Não marca como enviada. */
    public void enviarTeste(Novidade n, String para, String nomeExemplo) throws Exception {
        enviar(n, para, nomeExemplo, true);
    }

    /** Envia a cada estúdio (email de contacto) e regista o envio. */
    public Resultado enviarAEstudios(Novidade n, Collection<Studio> estudios) {
        int ok = 0;
        List<String> falhas = new ArrayList<>();
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        if (n.getEstudiosIds() != null && !n.getEstudiosIds().isBlank()) {
            for (String id : n.getEstudiosIds().split(",")) ids.add(id.trim());
        }
        for (Studio st : estudios) {
            String email = st.getEmailContacto();
            if (email == null || email.isBlank()) {
                falhas.add(st.getNome() + " (sem email)");
                continue;
            }
            try {
                enviar(n, email.trim(), st.getNome(), false);
                ok++;
                if (st.getId() != null) ids.add(String.valueOf(st.getId()));
            } catch (Exception e) {
                falhas.add(st.getNome() + " (" + e.getMessage() + ")");
            }
        }
        if (ok > 0) {
            n.setEnviadaEm(LocalDateTime.now(LISBOA));
            n.setEnviadaPara(ok);
            n.setEstudiosIds(String.join(",", ids));
            repo.save(n);
        }
        return new Resultado(ok, falhas);
    }

    private void enviar(Novidade n, String para, String nomeEstudio, boolean teste) throws Exception {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(para);
        if (replyTo != null && !replyTo.isBlank()) h.setReplyTo(replyTo.trim());
        h.setSubject((teste ? "[TESTE] " : "") + assunto(n));
        h.setText(textoSimples(n, nomeEstudio), html(n, nomeEstudio));
        mailSender.send(msg);
    }

    public static String assunto(Novidade n) {
        return n.getTipo() == Novidade.Tipo.NOVIDADE ? "Novidades CoreoFlow — " + n.getTitulo() : n.getTitulo();
    }

    public String textoSimples(Novidade n, String nomeEstudio) {
        String t = n.getTexto() == null ? "" : n.getTexto().replace("**", "");
        return "Olá " + (nomeEstudio != null ? nomeEstudio : "") + ",\n\n" + t + "\n\nEquipa CoreoFlow\n" + baseUrl + "\n";
    }

    /** HTML do email (também usado na pré-visualização). */
    public String html(Novidade n, String nomeEstudio) {
        String corpo = corpoHtml(n);
        String etiqueta = n.getTipo() == Novidade.Tipo.NOVIDADE ? "Novidades" : "Comunicado";
        return htmlEmail(n, nomeEstudio, corpo, etiqueta);
    }

    /** Só o texto (parágrafos, listas e negrito), sem cabeçalho nem rodapé: para mostrar na app. */
    public static String corpoHtml(Novidade n) {
        StringBuilder corpo = new StringBuilder();
        String texto = n.getTexto() == null ? "" : n.getTexto().replace("\r", "");
        for (String bloco : texto.split("\n\\s*\n")) {
            String[] linhas = bloco.strip().split("\n");
            if (linhas.length == 0 || linhas[0].isBlank()) continue;
            boolean lista = true;
            for (String l : linhas) if (!l.strip().startsWith("- ")) { lista = false; break; }
            if (lista) {
                corpo.append("<ul style=\"padding-left:20px;margin:0 0 16px\">");
                for (String l : linhas) {
                    corpo.append("<li style=\"margin:0 0 8px\">").append(inline(l.strip().substring(2))).append("</li>");
                }
                corpo.append("</ul>");
            } else {
                corpo.append("<p style=\"margin:0 0 16px\">");
                for (int i = 0; i < linhas.length; i++) {
                    if (i > 0) corpo.append("<br>");
                    corpo.append(inline(linhas[i].strip()));
                }
                corpo.append("</p>");
            }
        }
        return corpo.toString();
    }

    private String htmlEmail(Novidade n, String nomeEstudio, String corpo, String etiqueta) {
        return "<div style=\"background:#f3f5fa;padding:24px 12px\">"
                + "<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:600px;margin:0 auto;color:#1f2937;"
                + "background:#ffffff;border-radius:14px;overflow:hidden;border:1px solid #e5e7eb\">"
                + "<div style=\"background:linear-gradient(135deg,#2B3A6B,#1aa9b8);color:#fff;padding:24px 28px\">"
                + "<div style=\"font-size:13px;letter-spacing:.08em;text-transform:uppercase;opacity:.85\">CoreoFlow · "
                + etiqueta + "</div>"
                + "<div style=\"font-size:22px;font-weight:700;margin-top:6px\">" + esc(n.getTitulo()) + "</div></div>"
                + "<div style=\"padding:24px 28px;font-size:15px;line-height:1.55\">"
                + "<p style=\"margin:0 0 16px\">Olá <b>" + esc(nomeEstudio != null ? nomeEstudio : "") + "</b>,</p>"
                + corpo
                + "<p style=\"margin:24px 0 0\">Equipa CoreoFlow</p></div>"
                + "<div style=\"padding:14px 28px;background:#f8fafc;font-size:12px;color:#6b7280;border-top:1px solid #eef0f4\">"
                + "<a href=\"" + esc(baseUrl) + "\" style=\"color:#1aa9b8;text-decoration:none\">"
                + esc(baseUrl.replaceFirst("^https?://", "")) + "</a> · Dúvidas? Basta responder a este email.</div>"
                + "</div></div>";
    }

    private static String inline(String s) {
        String e = esc(s);
        return e.replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>");
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
