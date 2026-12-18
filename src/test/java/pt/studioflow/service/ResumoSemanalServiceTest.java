package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.LeadRepository;
import pt.studioflow.repository.LogEntryRepository;
import pt.studioflow.repository.PedidoSuporteRepository;
import pt.studioflow.repository.RegistoEmailRepository;

class ResumoSemanalServiceTest {

    @Test
    void resumoMostraAtrasosEClientesEmRisco() {
        FaturaStudioRepository faturas = mock(FaturaStudioRepository.class);
        ClientesService clientes = mock(ClientesService.class);
        PedidoSuporteRepository suporte = mock(PedidoSuporteRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        LogEntryRepository logs = mock(LogEntryRepository.class);
        RegistoEmailRepository emails = mock(RegistoEmailRepository.class);

        Studio s = new Studio();
        s.setNome("Estúdio <X>");
        FaturaStudio f = new FaturaStudio();
        f.setStudio(s);
        f.setValor(39);
        f.setEstado(FaturaStudio.Estado.PENDENTE);
        f.setDataVencimento(LocalDate.now(ZoneId.of("Europe/Lisbon")).minusDays(20));
        when(faturas.findAllByOrderByAnoDescMesDesc()).thenReturn(List.of(f));
        when(clientes.clientes()).thenReturn(List.of(new ClientesService.Cliente(s, 10, ClientesService.Nivel.RISCO,
                null, 0, 0, 0, 0, List.of(new ClientesService.Passo("Turmas", false)))));
        when(suporte.countByResolvidoFalse()).thenReturn(2L);
        when(leads.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        when(logs.countByNivelAndDataAfter(anyString(), any())).thenReturn(0L);
        when(emails.contarComFalhasDesde(any())).thenReturn(1L);

        ResumoSemanalService svc = new ResumoSemanalService(faturas, clientes, suporte, leads, logs, emails,
                mock(JavaMailSender.class));
        ReflectionTestUtils.setField(svc, "baseUrl", "https://app.coreoflow.me");
        String html = svc.html();

        assertThat(html).contains("Em atraso").contains("39,00 €").contains("Estúdio &lt;X&gt; (10)")
                .contains("(nunca entrou)").contains("Arranque por concluir").contains("/admin/dashboard")
                .doesNotContain("<X>");
    }
}
