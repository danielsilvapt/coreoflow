package pt.studioflow.service;

import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.studioflow.model.Aluno;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.StudioRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Optional;

/**
 * Cobrança da subscrição CoreoFlow aos estúdios: no dia 5 de cada mês gera a
 * fatura do mês (vencimento a dia 10) de cada estúdio ativo com plano e envia-lhe
 * um aviso de pagamento por email com o valor, o prazo e o IBAN.
 *
 * <p>É uma cobrança da plataforma ao estúdio, por isso não respeita o interruptor
 * "Enviar emails" do estúdio (esse controla os emails aos alunos).
 */
@Service
public class AvisoPagamentoEstudioService {

    public static final int DIA_VENCIMENTO = 10;
    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = Locale.forLanguageTag("pt-PT");

    private final StudioRepository studioRepo;
    private final FaturaStudioRepository faturaRepo;
    private final AlunoRepository alunoRepo;
    private final JavaMailSender mailSender;

    @Value("${app.mail.from:${spring.mail.username}}")
    private String mailFrom;

    @Value("${app.billing.iban:PT50 0010 0000 4942 6840 0014 1}")
    private String iban;

    @Value("${app.billing.titular:Jessica Ribeiro da Silva}")
    private String titular;

    /** Recebe em Bcc todos os avisos, para registo. Vazio = sem cópia. */
    @Value("${app.billing.bcc:dfc.daniel@gmail.com}")
    private String bcc;

    public AvisoPagamentoEstudioService(StudioRepository studioRepo, FaturaStudioRepository faturaRepo,
                                        AlunoRepository alunoRepo, JavaMailSender mailSender) {
        this.studioRepo = studioRepo;
        this.faturaRepo = faturaRepo;
        this.alunoRepo = alunoRepo;
        this.mailSender = mailSender;
    }

    public record Resultado(int faturasCriadas, int avisosEnviados, int falhas) {
    }

    /** Dia 5 de cada mês, 9h de Lisboa. */
    @Scheduled(cron = "0 0 9 5 * *", zone = "Europe/Lisbon")
    public void tarefaMensal() {
        Resultado r = gerarEEnviar(YearMonth.now(LISBOA));
        System.out.println("Avisos de pagamento aos estúdios: " + r.faturasCriadas() + " faturas criadas, "
                + r.avisosEnviados() + " avisos enviados, " + r.falhas() + " falhas.");
    }

    /**
     * Gera as faturas do mês que faltem e envia o aviso a cada estúdio cuja fatura
     * esteja por pagar e ainda não tenha sido avisada.
     */
    public Resultado gerarEEnviar(YearMonth periodo) {
        int criadas = 0, enviados = 0, falhas = 0;
        for (Studio studio : studioRepo.findAll()) {
            if (!studio.isAtivo() || studio.getPlano() == null) continue;
            Optional<FaturaStudio> existente = faturaRepo.findByStudioAndAnoAndMes(
                    studio, periodo.getYear(), periodo.getMonthValue());
            FaturaStudio fatura = existente.orElseGet(() -> novaFatura(studio, periodo));
            if (existente.isEmpty()) {
                fatura = faturaRepo.save(fatura);
                criadas++;
            }
            if (fatura.getEstado() == FaturaStudio.Estado.PAGA || fatura.getAvisoEnviadoEm() != null) continue;
            String email = studio.getEmailContacto();
            if (email == null || email.isBlank()) {
                System.err.println("Aviso de pagamento: estúdio " + studio.getNome() + " sem email de contacto.");
                falhas++;
                continue;
            }
            try {
                enviar(fatura, email.trim(), true);
                fatura.setAvisoEnviadoEm(LocalDateTime.now(LISBOA));
                faturaRepo.save(fatura);
                enviados++;
            } catch (Exception e) {
                System.err.println("Aviso de pagamento: falha ao enviar para " + studio.getNome() + ": " + e.getMessage());
                falhas++;
            }
        }
        return new Resultado(criadas, enviados, falhas);
    }

    /** Cria (sem gravar) a fatura do mês de um estúdio, com vencimento a dia 10. */
    public FaturaStudio novaFatura(Studio studio, YearMonth periodo) {
        FaturaStudio f = new FaturaStudio();
        f.setStudio(studio);
        f.setPlano(studio.getPlano());
        f.setAno(periodo.getYear());
        f.setMes(periodo.getMonthValue());
        f.setValor(studio.getPlano().getPrecoMensal());
        f.setAlunosAtivos((int) alunoRepo.findAllByStudio(studio).stream()
                .filter(a -> a.getStatus() == Aluno.AlunoStatus.ATIVO).count());
        f.setDataEmissao(LocalDate.now(LISBOA));
        f.setDataVencimento(periodo.atDay(DIA_VENCIMENTO));
        return f;
    }

    /**
     * Envia (ou reenvia) o aviso de uma fatura gravada ao email de contacto do seu
     * estúdio e regista a data de envio. Lança exceção se o estúdio não tiver email
     * ou o envio falhar.
     */
    public FaturaStudio enviarAviso(FaturaStudio fatura) throws Exception {
        String email = fatura.getStudio().getEmailContacto();
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("O estúdio " + fatura.getStudio().getNome() + " não tem email de contacto.");
        }
        enviar(fatura, email.trim(), true);
        fatura.setAvisoEnviadoEm(LocalDateTime.now(LISBOA));
        return faturaRepo.save(fatura);
    }

    /**
     * Envia o aviso de uma fatura como exemplo: o assunto leva "[EXEMPLO]", não há
     * Bcc e a fatura não é alterada (nem precisa de estar gravada).
     */
    public void enviarExemplo(FaturaStudio fatura, String para) throws Exception {
        enviar(fatura, para, false);
    }

    private void enviar(FaturaStudio f, String para, boolean real) throws Exception {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(para);
        if (real && bcc != null && !bcc.isBlank() && !bcc.equalsIgnoreCase(para)) h.setBcc(bcc);
        if (bcc != null && !bcc.isBlank()) h.setReplyTo(bcc);
        String periodo = nomeMes(f.getMes()) + " de " + f.getAno();
        h.setSubject((real ? "" : "[EXEMPLO] ") + "CoreoFlow — Aviso de pagamento de " + periodo);
        h.setText(textoSimples(f), html(f));
        mailSender.send(msg);
    }

    private static String nomeMes(int mes) {
        return Month.of(mes).getDisplayName(TextStyle.FULL, PT).toLowerCase(PT);
    }

    private static String euros(double v) {
        return String.format(PT, "%.2f €", v);
    }

    private String prazo(FaturaStudio f) {
        LocalDate d = f.getDataVencimento() != null ? f.getDataVencimento()
                : LocalDate.of(f.getAno(), f.getMes(), DIA_VENCIMENTO);
        return d.getDayOfMonth() + " de " + nomeMes(d.getMonthValue()) + " de " + d.getYear();
    }

    private String referencia(FaturaStudio f) {
        return "CoreoFlow " + f.getStudio().getNome() + " " + String.format("%02d/%d", f.getMes(), f.getAno());
    }

    private String textoSimples(FaturaStudio f) {
        return "Olá " + f.getStudio().getNome() + ",\n\n"
                + "A mensalidade da subscrição CoreoFlow referente a " + nomeMes(f.getMes()) + " de " + f.getAno()
                + " já está disponível para pagamento.\n\n"
                + "Plano: " + (f.getPlano() != null ? f.getPlano().getNome() : "—") + "\n"
                + "Valor: " + euros(f.getValor()) + "\n"
                + "Prazo de pagamento: até " + prazo(f) + "\n\n"
                + "Pagamento por transferência bancária\n"
                + "IBAN: " + iban + "\n"
                + "Titular: " + titular + "\n"
                + "Descrição: " + referencia(f) + "\n\n"
                + "Se já efetuou o pagamento, por favor ignore este aviso.\n\n"
                + "Obrigado,\nEquipa CoreoFlow\n";
    }

    private String html(FaturaStudio f) {
        String plano = f.getPlano() != null ? esc(capitalizar(f.getPlano().getNome())) : "—";
        String linha = "padding:8px 0;border-top:1px solid #f0f0f0;";
        return "<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:560px;margin:0 auto;color:#1f2937\">"
                + "<div style=\"background:#2B3A6B;color:#fff;padding:20px 24px;border-radius:12px 12px 0 0\">"
                + "<div style=\"font-size:20px;font-weight:700\">CoreoFlow</div>"
                + "<div style=\"font-size:13px;opacity:.85\">Aviso de pagamento</div></div>"
                + "<div style=\"border:1px solid #e5e7eb;border-top:none;padding:24px;border-radius:0 0 12px 12px\">"
                + "<p>Olá <b>" + esc(f.getStudio().getNome()) + "</b>,</p>"
                + "<p>A mensalidade da subscrição CoreoFlow referente a <b>" + nomeMes(f.getMes()) + " de "
                + f.getAno() + "</b> já está disponível para pagamento.</p>"
                + "<table style=\"width:100%;border-collapse:collapse;margin:16px 0;font-size:14px\">"
                + "<tr><td style=\"padding:8px 0;color:#6b7280\">Plano</td>"
                + "<td style=\"padding:8px 0;text-align:right\"><b>" + plano + "</b></td></tr>"
                + "<tr><td style=\"" + linha + "color:#6b7280\">Valor</td>"
                + "<td style=\"" + linha + "text-align:right;font-size:18px;color:#2B3A6B\"><b>"
                + euros(f.getValor()) + "</b></td></tr>"
                + "<tr><td style=\"" + linha + "color:#6b7280\">Prazo de pagamento</td>"
                + "<td style=\"" + linha + "text-align:right;color:#C62828\"><b>até " + prazo(f) + "</b></td></tr>"
                + "</table>"
                + "<div style=\"background:#f5f7fb;border-radius:8px;padding:14px 16px;font-size:14px\">"
                + "<div style=\"font-weight:700;margin-bottom:6px\">Pagamento por transferência bancária</div>"
                + "<div>IBAN: <b>" + esc(iban) + "</b></div>"
                + "<div>Titular: " + esc(titular) + "</div>"
                + "<div style=\"margin-top:6px;color:#6b7280\">Na descrição da transferência indique: <b>"
                + esc(referencia(f)) + "</b></div></div>"
                + "<p style=\"margin-top:20px\">Se já efetuou o pagamento, por favor ignore este aviso.</p>"
                + "<p>Obrigado,<br>Equipa CoreoFlow</p></div></div>";
    }

    private static String capitalizar(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
