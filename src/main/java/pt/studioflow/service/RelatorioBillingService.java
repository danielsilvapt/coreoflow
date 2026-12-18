package pt.studioflow.service;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import pt.studioflow.model.FaturaStudio;
import pt.studioflow.repository.FaturaStudioRepository;

/** Excel anual dos recebimentos das subscrições, para o contabilista. */
@Service
public class RelatorioBillingService {

    private static final Locale PT = Locale.forLanguageTag("pt-PT");
    private final FaturaStudioRepository faturaRepo;

    public RelatorioBillingService(FaturaStudioRepository faturaRepo) {
        this.faturaRepo = faturaRepo;
    }

    /** Faturas pagas com data de pagamento no ano, por ordem de pagamento. */
    public List<FaturaStudio> pagasNoAno(int ano) {
        return faturaRepo.findAllByOrderByAnoDescMesDesc().stream()
                .filter(f -> f.getEstado() == FaturaStudio.Estado.PAGA && f.getDataPagamento() != null
                        && f.getDataPagamento().getYear() == ano)
                .sorted(Comparator.comparing(FaturaStudio::getDataPagamento)
                        .thenComparing(f -> f.getStudio().getNome(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public byte[] excelAno(int ano) throws Exception {
        List<FaturaStudio> pagas = pagasNoAno(ano);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle cab = wb.createCellStyle();
            Font negrito = wb.createFont();
            negrito.setBold(true);
            cab.setFont(negrito);
            cab.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            cab.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            cab.setBorderBottom(BorderStyle.THIN);
            CellStyle euro = wb.createCellStyle();
            euro.setDataFormat(wb.createDataFormat().getFormat("#,##0.00 \"€\""));
            CellStyle euroTotal = wb.createCellStyle();
            euroTotal.cloneStyleFrom(euro);
            euroTotal.setFont(negrito);
            CellStyle data = wb.createCellStyle();
            data.setDataFormat(wb.createDataFormat().getFormat("dd/mm/yyyy"));

            // Folha 1: cada recebimento
            Sheet s = wb.createSheet("Recebimentos " + ano);
            String[] cols = {"Data de pagamento", "Estúdio", "NIF", "Período", "Periodicidade", "Valor",
                    "Recibo emitido em", "Recibo (ficheiro)", "Comprovativo (ficheiro)"};
            Row h = s.createRow(0);
            for (int i = 0; i < cols.length; i++) {
                Cell c = h.createCell(i);
                c.setCellValue(cols[i]);
                c.setCellStyle(cab);
            }
            int r = 1;
            double total = 0;
            for (FaturaStudio f : pagas) {
                Row row = s.createRow(r++);
                Cell d = row.createCell(0);
                d.setCellValue(f.getDataPagamento());
                d.setCellStyle(data);
                row.createCell(1).setCellValue(f.getStudio().getNome());
                row.createCell(2).setCellValue(f.getStudio().getBillingNif() != null ? f.getStudio().getBillingNif() : "");
                row.createCell(3).setCellValue(AvisoPagamentoEstudioService.descricaoPeriodo(f));
                row.createCell(4).setCellValue(f.isAnual() ? "Anual" : "Mensal");
                Cell v = row.createCell(5);
                v.setCellValue(f.getValor());
                v.setCellStyle(euro);
                LocalDate emitido = f.getReciboEmitidoEm();
                Cell e = row.createCell(6);
                if (emitido != null) {
                    e.setCellValue(emitido);
                    e.setCellStyle(data);
                }
                row.createCell(7).setCellValue(f.getReciboNome() != null ? f.getReciboNome() : "");
                row.createCell(8).setCellValue(f.getComprovativoNome() != null ? f.getComprovativoNome() : "");
                total += f.getValor();
            }
            Row t = s.createRow(r + 1);
            Cell tl = t.createCell(4);
            tl.setCellValue("Total");
            tl.setCellStyle(cab);
            Cell tv = t.createCell(5);
            tv.setCellValue(total);
            tv.setCellStyle(euroTotal);
            for (int i = 0; i < cols.length; i++) s.autoSizeColumn(i);

            // Folha 2: estúdio × mês de pagamento
            Sheet m = wb.createSheet("Por estúdio e mês");
            Row hm = m.createRow(0);
            Cell c0 = hm.createCell(0);
            c0.setCellValue("Estúdio");
            c0.setCellStyle(cab);
            for (int i = 1; i <= 12; i++) {
                Cell c = hm.createCell(i);
                c.setCellValue(Month.of(i).getDisplayName(TextStyle.SHORT, PT));
                c.setCellStyle(cab);
            }
            Cell ct = hm.createCell(13);
            ct.setCellValue("Total");
            ct.setCellStyle(cab);
            Map<String, double[]> porEstudio = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (FaturaStudio f : pagas) {
                porEstudio.computeIfAbsent(f.getStudio().getNome(), k -> new double[13])
                        [f.getDataPagamento().getMonthValue()] += f.getValor();
            }
            int rm = 1;
            double[] totais = new double[13];
            for (var en : porEstudio.entrySet()) {
                Row row = m.createRow(rm++);
                row.createCell(0).setCellValue(en.getKey());
                double soma = 0;
                for (int i = 1; i <= 12; i++) {
                    Cell c = row.createCell(i);
                    c.setCellValue(en.getValue()[i]);
                    c.setCellStyle(euro);
                    soma += en.getValue()[i];
                    totais[i] += en.getValue()[i];
                }
                Cell c = row.createCell(13);
                c.setCellValue(soma);
                c.setCellStyle(euroTotal);
            }
            Row tr = m.createRow(rm);
            Cell trl = tr.createCell(0);
            trl.setCellValue("Total");
            trl.setCellStyle(cab);
            double tudo = 0;
            for (int i = 1; i <= 12; i++) {
                Cell c = tr.createCell(i);
                c.setCellValue(totais[i]);
                c.setCellStyle(euroTotal);
                tudo += totais[i];
            }
            Cell c = tr.createCell(13);
            c.setCellValue(tudo);
            c.setCellStyle(euroTotal);
            for (int i = 0; i <= 13; i++) m.autoSizeColumn(i);

            wb.write(out);
            return out.toByteArray();
        }
    }
}
