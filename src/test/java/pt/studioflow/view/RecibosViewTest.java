package pt.studioflow.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.vaadin.flow.server.VaadinSession;

import pt.studioflow.model.Studio;
import pt.studioflow.service.ReciboVendusService;
import pt.studioflow.service.ReciboVendusService.DocumentoLinha;
import pt.studioflow.service.ReciboVendusService.OrigemDocumento;

/** O ecrã Recibos abre (já falhou com "Cannot set a value for a ComboBox without items"). */
class RecibosViewTest {

    @AfterEach
    void limpar() {
        VaadinSession.setCurrent(null);
    }

    @Test
    void abreComDocumentosDoEstudio() {
        Studio studio = new Studio();
        VaadinSession sessao = mock(VaadinSession.class);
        when(sessao.getAttribute(anyString())).thenReturn(studio);
        VaadinSession.setCurrent(sessao);

        ReciboVendusService service = mock(ReciboVendusService.class);
        when(service.documentos(any())).thenReturn(List.of(
                new DocumentoLinha(LocalDateTime.now(), "FR 01P2026/6", "FR", "Maria", "Ana",
                        "Mensalidade", new BigDecimal("40"), OrigemDocumento.MENSALIDADE, null, "CF-MR-1", 1L),
                new DocumentoLinha(LocalDateTime.now().minusYears(1), null, "FR", "Rui", "Rui",
                        "Inscrição", new BigDecimal("25"), OrigemDocumento.PAGAMENTO_ONLINE, "erro", "CF-PO-2", 2L)));

        RecibosView view = new RecibosView(service);

        assertThat(view.getChildren().count()).isGreaterThan(0);
    }
}
