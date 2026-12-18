package pt.studioflow.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.mail.internet.MimeMessage;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Lead;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.LeadRepository;
import pt.studioflow.repository.LogEntryRepository;
import pt.studioflow.repository.PedidoSuporteRepository;
import pt.studioflow.repository.RegistoEmailRepository;

/**
 * Resumo semanal para o superadmin (segunda-feira, 8h30 de Lisboa): faturação,
 * clientes em risco ou parados, suporte, leads e falhas. Só leitura; um email.
 */
@Service
public class ResumoSemanalService {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");
    private static final Locale PT = Locale.forLanguageTag("pt-PT");

    private final FaturaStudioRepository faturaRepo;
    private final ClientesService clientesService;
    private final PedidoSuporteRepository suporteRepo;
    private final LeadRepository leadRepo;
    private final LogEntryRepository logRepo;
    private final RegistoEmailRepository registoEmailRepo;
    private final JavaMailSender mailSender;

    @Value("${app.mail.from:${spring.mail.username:noreply@coreoflow.me}}")
    private String mailFrom;

    @Value("${app.billing.admin-email:dfc.daniel@gmail.com}")
    private String adminEmail;

    @Value("${app.base-url:https://app.coreoflow.me}")
    private String baseUrl;

    public ResumoSemanalService(FaturaStudioRepository faturaRepo, ClientesService clientesService,
                                PedidoSuporteRepository suporteRepo, LeadRepository leadRepo, LogEntryRepository logRepo,
                                RegistoEmailRepository registoEmailRepo, JavaMailSender mailSender) {
        this.faturaRepo = faturaRepo;
        this.clientesService = clientesService;
        this.suporteRepo = suporteRepo;
        this.leadRepo = leadRepo;
        this.logRepo = logRepo;
        this.registoEmailRepo = registoEmailRepo;
        this.mailSender = mailSender;
    }

    public String getAdminEmail() { return adminEmail; }

    @Scheduled(cron = "0 30 8 * * MON", zone = "Europe/Lisbon")
    public void tarefaSemanal() {
        try {
            enviar(adminEmail);
            System.out.println("Resumo semanal do superadmin enviado.");
        } catch (Exception e) {
            System.err.println("Resumo semanal do superadmin: falha ao enviar: " + e.getMessage());
        }
    }

    public void enviar(String para) throws Exception {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setFrom(mailFrom, "CoreoFlow");
        h.setTo(para);
        h.setSubject("CoreoFlow — Resumo da semana (" + fmt(LocalDate.now(LISBOA)) + ")");
        h.setText(html(), true);
        mailSender.send(msg);
    }

    /** Corpo do resumo (público para testes e pré-visualização). */
    public String html() {
        LocalDate hoje = LocalDate.now(LISBOA);
        LocalDate semanaPassada = hoje.minusDays(7);
        List<FaturaStudio> faturas = faturaRepo.findAllByOrderByAnoDescMesDesc();

        double recebidoSemana = faturas.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA
                && f.getDataPagamento() != null && !f.getDataPagamento().isBefore(semanaPassada))
                .mapToDouble(FaturaStudio::getValor).sum();
        double recebidoMes = faturas.stream().filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA
                && f.getDataPagamento() != null && f.getDataPagamento().getYear() == hoje.getYear()
                && f.getDataPagamento().getMonthValue() == hoje.getMonthValue())
                .mapToDouble(FaturaStudio::getValor).sum();
        List<FaturaStudio> porPagar = faturas.stream().filter(f -> f.getEstado() != FaturaStudio.Estado.PAGA).toList();
        List<FaturaStudio> atrasadas = porPagar.stream().filter(f -> !f.aguardaConfirmacao()
                && f.getDataVencimento() != null && f.getDataVencimento().isBefore(hoje)).toList();
        long comprovativos = porPagar.stream().filter(FaturaStudio::aguardaConfirmacao).count();

        List<ClientesService.Cliente> clientes = clientesService.clientes();
        List<String> risco = clientes.stream().filter(c -> c.nivel() == ClientesService.Nivel.RISCO)
                .map(c -> c.studio().getNome() + " (" + c.score() + ")").toList();
        List<String> parados = clientes.stream().filter(c -> c.diasSemAtividade() == null || c.diasSemAtividade() >= 7)
                .map(c -> c.studio().getNome() + (c.diasSemAtividade() == null ? " (nunca entrou)"
                        : " (há " + c.diasSemAtividade() + " dias)")).toList();
        List<String> arranque = clientes.stream().filter(c -> !c.onboardingCompleto())
                .map(c -> c.studio().getNome() + " (" + c.passosFeitos() + "/" + c.onboarding().size() + ")").toList();

        List<Lead> leads = leadRepo.findAllByOrderByCreatedAtDesc();
        long leadsNovas = leads.stream().filter(l -> l.getCreatedAt() != null
                && !l.getCreatedAt().toLocalDate().isBefore(semanaPassada)).count();
        long leadsAbertas = leads.stream().filter(l -> l.getEstado() != Lead.EstadoLead.GANHO
                && l.getEstado() != Lead.EstadoLead.PERDIDO).count();
        long ganhas = leads.stream().filter(l -> l.getEstado() == Lead.EstadoLead.GANHO && l.getUpdatedAt() != null
                && !l.getUpdatedAt().toLocalDate().isBefore(semanaPassada)).count();

        LocalDateTime desde = semanaPassada.atStartOfDay();
        long suporte = suporteRepo.countByResolvidoFalse();
        long erros = logRepo.countByNivelAndDataAfter("ERROR", desde);
        long falhasEmail = registoEmailRepo.contarComFalhasDesde(desde);

        StringBuilder b = new StringBuilder();
        b.append("<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:600px;margin:0 auto;color:#1f2937\">")
                .append("<div style=\"background:linear-gradient(135deg,#2B3A6B,#1aa9b8);color:#fff;padding:20px 24px;border-radius:12px 12px 0 0\">")
                .append("<div style=\"font-size:13px;opacity:.85\">CoreoFlow · Resumo da semana</div>")
                .append("<div style=\"font-size:20px;font-weight:700;margin-top:4px\">Bom dia! Eis o estado da plataforma</div></div>")
                .append("<div style=\"border:1px solid #e5e7eb;border-top:none;padding:20px 24px;border-radius:0 0 12px 12px;font-size:14px\">");

        secao(b, "💶 Faturação");
        linha(b, "Recebido nos últimos 7 dias", euros(recebidoSemana));
        linha(b, "Recebido este mês", euros(recebidoMes));
        linha(b, "Por receber", euros(porPagar.stream().mapToDouble(FaturaStudio::getValor).sum())
                + " (" + porPagar.size() + " faturas)");
        linha(b, "Em atraso", atrasadas.isEmpty() ? "nada ✓" : euros(atrasadas.stream().mapToDouble(FaturaStudio::getValor).sum())
                + " — " + String.join(", ", atrasadas.stream().map(f -> f.getStudio().getNome()).distinct().toList()));
        if (comprovativos > 0) linha(b, "Comprovativos por confirmar", String.valueOf(comprovativos));

        secao(b, "❤️ Clientes");
        linha(b, "Em risco", risco.isEmpty() ? "nenhum ✓" : String.join(", ", risco));
        linha(b, "Sem entrar há 7+ dias", parados.isEmpty() ? "nenhum ✓" : String.join(", ", parados));
        linha(b, "Arranque por concluir", arranque.isEmpty() ? "nenhum ✓" : String.join(", ", arranque));

        secao(b, "📈 Comercial");
        linha(b, "Leads novas (7 dias)", String.valueOf(leadsNovas));
        linha(b, "Leads em aberto", String.valueOf(leadsAbertas));
        if (ganhas > 0) linha(b, "Ganhas esta semana", ganhas + " 🎉");

        secao(b, "🛠️ Operação");
        linha(b, "Pedidos de suporte por resolver", String.valueOf(suporte));
        linha(b, "Erros na app (7 dias)", String.valueOf(erros));
        linha(b, "Envios de email com falhas (7 dias)", String.valueOf(falhasEmail));

        b.append("<p style=\"margin-top:24px\"><a href=\"").append(esc(baseUrl)).append("/admin/dashboard\" ")
                .append("style=\"background:#2B3A6B;color:#fff;padding:10px 18px;border-radius:8px;text-decoration:none;font-weight:700\">")
                .append("Abrir o dashboard</a></p></div></div>");
        return b.toString();
    }

    private static void secao(StringBuilder b, String titulo) {
        b.append("<div style=\"font-weight:700;font-size:15px;margin:18px 0 6px;color:#2B3A6B\">").append(titulo).append("</div>");
    }

    private static void linha(StringBuilder b, String rotulo, String valor) {
        b.append("<div style=\"display:flex;justify-content:space-between;gap:12px;padding:6px 0;border-top:1px solid #f0f0f0\">")
                .append("<span style=\"color:#6b7280\">").append(esc(rotulo)).append("</span>")
                .append("<span style=\"text-align:right;font-weight:600\">").append(esc(valor)).append("</span></div>");
    }

    private static String euros(double v) {
        return String.format(PT, "%.2f €", v);
    }

    private static String fmt(LocalDate d) {
        return String.format("%02d/%02d/%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
