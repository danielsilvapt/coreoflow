package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.FaturaStudioRepository;

class RelatorioBillingServiceTest {

    private static FaturaStudio paga(String estudio, int mes, double valor, LocalDate pagamento) {
        Studio s = new Studio();
        s.setNome(estudio);
        FaturaStudio f = new FaturaStudio();
        f.setStudio(s);
        f.setAno(pagamento.getYear());
        f.setMes(mes);
        f.setValor(valor);
        f.setPeriodicidade("MENSAL");
        f.setEstado(FaturaStudio.Estado.PAGA);
        f.setDataPagamento(pagamento);
        return f;
    }

    @Test
    void excelTemRecebimentosDoAnoETotais() throws Exception {
        FaturaStudioRepository repo = mock(FaturaStudioRepository.class);
        FaturaStudio porPagar = paga("C", 3, 99, LocalDate.of(2026, 3, 5));
        porPagar.setEstado(FaturaStudio.Estado.PENDENTE);
        when(repo.findAllByOrderByAnoDescMesDesc()).thenReturn(List.of(
                paga("B", 2, 39, LocalDate.of(2026, 2, 8)),
                paga("A", 1, 25, LocalDate.of(2026, 1, 9)),
                paga("A", 12, 25, LocalDate.of(2025, 12, 9)),
                porPagar));
        RelatorioBillingService svc = new RelatorioBillingService(repo);

        assertThat(svc.pagasNoAno(2026)).hasSize(2);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(svc.excelAno(2026)))) {
            var s = wb.getSheetAt(0);
            assertThat(s.getRow(1).getCell(1).getStringCellValue()).isEqualTo("A");
            assertThat(s.getRow(2).getCell(1).getStringCellValue()).isEqualTo("B");
            assertThat(s.getRow(4).getCell(5).getNumericCellValue()).isEqualTo(64.0);
            var m = wb.getSheetAt(1);
            assertThat(m.getRow(3).getCell(13).getNumericCellValue()).isEqualTo(64.0);
        }
    }
}
