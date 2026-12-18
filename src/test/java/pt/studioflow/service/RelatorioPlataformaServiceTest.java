package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import pt.studioflow.service.RelatorioPlataformaService.GrupoErro;
import pt.studioflow.service.RelatorioPlataformaService.LinhaEstudio;
import pt.studioflow.service.RelatorioPlataformaService.LoginFalhado;
import pt.studioflow.service.RelatorioPlataformaService.Pessoa;
import pt.studioflow.service.RelatorioPlataformaService.Relatorio;

class RelatorioPlataformaServiceTest {

    @Test
    void ruidoDoLoginEDoArranqueNaoConta() {
        assertThat(RelatorioPlataformaService.eRuido("com.vaadin.flow.component.login.LoginForm",
                "Using the action attribute together with login listeners is discouraged")).isTrue();
        assertThat(RelatorioPlataformaService.eRuido("org.springframework.boot.autoconfigure.orm.jpa.JpaBaseConfiguration$JpaWebConfiguration",
                "spring.jpa.open-in-view is enabled by default")).isTrue();
        assertThat(RelatorioPlataformaService.eRuido("pt.studioflow.service.MensalidadeService", "NullPointerException")).isFalse();
    }

    @Test
    void periodoLegivel() {
        LocalDateTime d = LocalDateTime.of(2026, 12, 17, 0, 0);
        assertThat(RelatorioPlataformaService.periodo(d, d.plusDays(1))).isEqualTo("de quinta-feira, 17/12/2026");
        assertThat(RelatorioPlataformaService.periodo(d, d.plusDays(7))).isEqualTo("de 17/12/2026 a 23/12/2026");
        assertThat(RelatorioPlataformaService.periodo(d.plusHours(9), d.plusDays(1).plusHours(9))).isEqualTo("de 17/12 09:00 a 18/12 09:00");
    }

    @Test
    void htmlMostraEstudiosErrosESegurancaEscapado() {
        Map<String, long[]> ent = new LinkedHashMap<>();
        ent.put("Alunos", new long[] { 2, 3, 0 });
        ent.put("Presenças", new long[] { 12, 0, 1 });
        LinhaEstudio ativo = new LinhaEstudio(1L, "Estúdio <A>", "Pro", 4, List.of(new Pessoa("admin", 30), new Pessoa("ana", 5)),
                22, 14, 3, 1, ent, 2, 12, 80, 2, 10, 1);
        LinhaEstudio parado = new LinhaEstudio(2L, "Parado", "Pro", 0, List.of(), 0, 0, 0, 0, Map.of(), 0, 0, 0, 0, 0, 0);
        LocalDateTime de = LocalDateTime.of(2026, 12, 17, 0, 0);
        Relatorio r = new Relatorio(de, de.plusDays(1), List.of(ativo, parado),
                List.of(new GrupoErro("ERROR", "MensalidadeService", "Falhou <x>", 3, de.plusHours(10), "obidos")),
                List.of(), 31, List.of(new LoginFalhado("obidos:admin", "1.2.3.4", 6, de.plusHours(3))),
                List.of(), List.of(), List.of(), List.of("🐞 3 erros"),
                Map.of("Em atraso", "nada ✓"), Map.of(), Map.of(), Map.of("Disco", "40% ocupado"));

        RelatorioPlataformaService svc = new RelatorioPlataformaService(null, null, null, null, null, null, null, null);
        ReflectionTestUtils.setField(svc, "baseUrl", "https://app.coreoflow.me");
        ReflectionTestUtils.setField(svc, "adminEmail", "boss@exemplo.pt");
        String html = svc.html(r);

        assertThat(html).contains("Estúdio &lt;A&gt;").doesNotContain("<A>").doesNotContain("Falhou <x>")
                .contains("admin (30), ana (5)").contains("Alunos +2 ~3").contains("Presenças +12 −1")
                .contains("Ninguém entrou neste período").contains("3×").contains("31 avisos normais ignorados")
                .contains("obidos:admin · IP 1.2.3.4").contains("/admin/relatorios").contains("Quinta-feira, 17/12/2026");
        assertThat(RelatorioPlataformaService.assunto(r)).isEqualTo("Relatório de quinta-feira, 17/12/2026 (4 acessos · 18 alterações · 3 erros)");
    }
}
