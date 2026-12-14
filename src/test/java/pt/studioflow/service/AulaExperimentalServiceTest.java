package pt.studioflow.service;

import org.junit.jupiter.api.Test;
import pt.studioflow.model.Aula;
import pt.studioflow.model.InterrupcaoLetiva;
import pt.studioflow.model.Studio;
import pt.studioflow.model.Turma;
import pt.studioflow.repository.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AulaExperimentalServiceTest {

    private final AulaRepository aulaRepository = mock(AulaRepository.class);
    private final InterrupcaoLetivaRepository interrupcaoRepository = mock(InterrupcaoLetivaRepository.class);
    private final AulaExperimentalRepository aeRepository = mock(AulaExperimentalRepository.class);
    private final AlunoRemocaoService alunoRemocaoService = mock(AlunoRemocaoService.class);
    private final AulaExperimentalService service = new AulaExperimentalService(
            aeRepository, aulaRepository, mock(TurmaRepository.class),
            mock(AlunoRepository.class), mock(AlunoTurmaRepository.class), interrupcaoRepository,
            mock(EmailService.class), alunoRemocaoService);

    private pt.studioflow.model.AulaExperimental marcacaoDeExperimental() {
        pt.studioflow.model.Aluno aluno = new pt.studioflow.model.Aluno();
        aluno.setId(7L);
        aluno.setStatus(pt.studioflow.model.Aluno.AlunoStatus.EXPERIMENTAL);
        pt.studioflow.model.AulaExperimental ae = new pt.studioflow.model.AulaExperimental();
        ae.setId(3L);
        ae.setAluno(aluno);
        when(aeRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        return ae;
    }

    @Test
    void faltouApagaOAlunoExperimental() {
        var ae = marcacaoDeExperimental();
        var r = service.mudarEstado(ae, pt.studioflow.model.AulaExperimental.Estado.FALTOU);
        org.mockito.Mockito.verify(alunoRemocaoService).eliminarExperimental(7L);
        org.junit.jupiter.api.Assertions.assertNull(r.getAluno());
    }

    @Test
    void faltouNaoApagaSeHaOutraMarcacaoAtiva() {
        var ae = marcacaoDeExperimental();
        when(aeRepository.existsByAlunoIdAndIdNotAndEstadoIn(org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq(3L), any())).thenReturn(true);
        service.mudarEstado(ae, pt.studioflow.model.AulaExperimental.Estado.FALTOU);
        org.mockito.Mockito.verify(alunoRemocaoService, org.mockito.Mockito.never()).eliminarExperimental(any());
    }

    private Aula aula(Turma t, java.time.DayOfWeek dia, String tipo) {
        Aula a = new Aula();
        a.setTurma(t);
        a.setDia(dia);
        a.setHoraInicio(LocalTime.of(23, 59));
        a.setTipo(tipo);
        return a;
    }

    @Test
    void sessoesSemanaisSemEnsaiosNemInterrupcoes() {
        Studio studio = new Studio();
        Turma turma = new Turma();
        turma.setStudio(studio);
        LocalDate amanha = LocalDate.now().plusDays(1);
        when(aulaRepository.findByTurma(turma)).thenReturn(List.of(
                aula(turma, amanha.getDayOfWeek(), "NORMAL"),
                aula(turma, amanha.plusDays(1).getDayOfWeek(), "ENSAIO")));
        // a primeira semana fica em interrupção letiva
        when(interrupcaoRepository.findByStudioOrderByDataInicioAsc(any())).thenReturn(List.of(
                new InterrupcaoLetiva(studio, "Férias", amanha, amanha)));

        List<AulaExperimentalService.Sessao> sessoes = service.sessoesDisponiveis(turma);

        assertThat(sessoes).isNotEmpty();
        assertThat(sessoes).allSatisfy(s -> assertThat(s.data().getDayOfWeek()).isEqualTo(amanha.getDayOfWeek()));
        assertThat(sessoes).noneSatisfy(s -> assertThat(s.data()).isEqualTo(amanha));
        assertThat(sessoes.get(0).data()).isEqualTo(amanha.plusWeeks(1));
        assertThat(sessoes).hasSizeLessThanOrEqualTo(AulaExperimentalService.DIAS_A_FRENTE / 7 + 1);
    }

    @Test
    void mesmoNomeIgnoraAcentosMaiusculasENomesDoMeio() {
        assertThat(AulaExperimentalService.mesmoNome("Maria  Conceição Silva", "maria conceicao silva")).isTrue();
        assertThat(AulaExperimentalService.mesmoNome("Maria Silva", "Maria João Silva")).isTrue();
        assertThat(AulaExperimentalService.mesmoNome("Ana Ferreira", "Rita Ferreira")).isFalse();
        assertThat(AulaExperimentalService.mesmoNome("Maria", "Maria Silva")).isFalse();
        assertThat(AulaExperimentalService.mesmoNome(null, "Maria")).isFalse();
    }

    @Test
    void mesmoContactoPorTelemovelOuEmail() {
        assertThat(AulaExperimentalService.mesmoContacto("+351 912 345 678", null, "912345678", null)).isTrue();
        assertThat(AulaExperimentalService.mesmoContacto(null, "A@B.pt ", null, "a@b.pt")).isTrue();
        assertThat(AulaExperimentalService.mesmoContacto("912345678", "a@b.pt", "913000000", "c@d.pt")).isFalse();
        assertThat(AulaExperimentalService.mesmoContacto(null, null, null, null)).isFalse();
    }

    @Test
    void maeEFilhaComOMesmoEmailNaoSaoOMesmoAluno() {
        AlunoRepository alunos = mock(AlunoRepository.class);
        AulaExperimentalService s = new AulaExperimentalService(mock(AulaExperimentalRepository.class),
                aulaRepository, mock(TurmaRepository.class), alunos, mock(AlunoTurmaRepository.class),
                interrupcaoRepository, mock(EmailService.class), mock(AlunoRemocaoService.class));
        Studio studio = new Studio();
        pt.studioflow.model.Aluno mae = new pt.studioflow.model.Aluno();
        mae.setNomeCompleto("Ana Ferreira");
        mae.setEmail("mae@exemplo.pt");
        when(alunos.findAllByStudio(studio)).thenReturn(List.of(mae));

        assertThat(s.procurarAluno(studio, "Rita Ferreira", null, "mae@exemplo.pt")).isEmpty();
        assertThat(s.procurarAluno(studio, "ana ferreira", null, "mae@exemplo.pt")).containsSame(mae);
    }

    @Test
    void turmaSemHorarioNaoTemSessoes() {
        Turma turma = new Turma();
        when(aulaRepository.findByTurma(turma)).thenReturn(List.of());
        assertThat(service.sessoesDisponiveis(turma)).isEmpty();
    }
}
