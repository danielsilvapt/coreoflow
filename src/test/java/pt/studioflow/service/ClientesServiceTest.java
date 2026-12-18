package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import pt.studioflow.model.Novidade;
import pt.studioflow.model.PlanoSubscricao;
import pt.studioflow.model.Studio;

class ClientesServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2027, 1, 15);

    @Test
    void scoreMaximoComAtividadeRecenteEUsoIntenso() {
        assertThat(ClientesService.score(HOJE.atTime(9, 0), 40, 300, 3, HOJE)).isEqualTo(100);
        assertThat(ClientesService.nivel(100)).isEqualTo(ClientesService.Nivel.SAUDAVEL);
    }

    @Test
    void semAtividadeHaMaisDeUmMesFicaEmRisco() {
        int s = ClientesService.score(HOJE.minusDays(40).atStartOfDay(), 0, 0, 0, HOJE);
        assertThat(s).isZero();
        assertThat(ClientesService.nivel(s)).isEqualTo(ClientesService.Nivel.RISCO);
        assertThat(ClientesService.score(null, 0, 0, 0, HOJE)).isZero();
    }

    @Test
    void usoModeradoFicaEmAtencao() {
        // há 5 dias (30) + 4 logins (5) + 20 registos (5) = 40
        int s = ClientesService.score(LocalDateTime.of(2027, 1, 10, 10, 0), 4, 20, 0, HOJE);
        assertThat(s).isEqualTo(40);
        assertThat(ClientesService.nivel(s)).isEqualTo(ClientesService.Nivel.ATENCAO);
    }

    @Test
    void aplicarModulosDoPlanoSoQuandoOPlanoOsDefine() {
        Studio st = new Studio();
        st.setModulosAtivos("MENSALIDADES,PRESENCAS,LOJA");
        PlanoSubscricao p = new PlanoSubscricao();
        st.setPlano(p);
        assertThat(st.aplicarModulosDoPlano()).isFalse();
        assertThat(st.getModulosAtivos()).isEqualTo("MENSALIDADES,PRESENCAS,LOJA");
        p.setModulosIncluidos("MENSALIDADES,PRESENCAS");
        assertThat(st.aplicarModulosDoPlano()).isTrue();
        assertThat(st.getModulosAtivos()).isEqualTo("MENSALIDADES,PRESENCAS");
        assertThat(st.aplicarModulosDoPlano()).isFalse();
    }

    @Test
    void novidadeSabeAQueEstudiosFoiEnviada() {
        Novidade n = new Novidade();
        assertThat(n.enviadaAo(3L)).isFalse();
        n.setEstudiosIds("1, 3,12");
        assertThat(n.enviadaAo(3L)).isTrue();
        assertThat(n.enviadaAo(12L)).isTrue();
        assertThat(n.enviadaAo(2L)).isFalse();
    }
}
