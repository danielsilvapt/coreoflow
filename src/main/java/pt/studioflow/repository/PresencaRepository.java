package pt.studioflow.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.transaction.Transactional;
import pt.studioflow.model.Aluno;
import pt.studioflow.model.Presenca;
import pt.studioflow.model.Studio;
import pt.studioflow.model.Turma;

public interface PresencaRepository extends JpaRepository<Presenca, Long> {
    long countByTurmaStudio(pt.studioflow.model.Studio studio);


    Optional<Presenca> findByAlunoAndTurmaAndData(
            Aluno aluno, Turma turma, LocalDate data);

    List<Presenca> findByAlunoId(Long alunoId);

    List<Presenca> findByTurmaAndDataBetween(
            Turma turma,
            LocalDate dataInicio,
            LocalDate dataFim);

    /**
     * Verifica se existe pelo menos um registo de presença (presente=true)
     * para um aluno específico num intervalo de datas.
     */
    boolean existsByAlunoAndPresenteAndDataBetween(
            Aluno aluno, boolean presente, LocalDate dataInicio, LocalDate dataFim);

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @jakarta.transaction.Transactional
    @org.springframework.data.jpa.repository.Query("DELETE FROM Presenca p WHERE p.aluno = :aluno")
    void deleteByAluno(@Param("aluno") Aluno aluno);

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @jakarta.transaction.Transactional
    @org.springframework.data.jpa.repository.Query("DELETE FROM Presenca p WHERE p.turma = :turma")
    void deleteByTurma(@Param("turma") Turma turma);

    @org.springframework.data.jpa.repository.Query("SELECT p FROM Presenca p WHERE p.aluno.studio = :studio")
    List<Presenca> findAllByAlunoStudio(@Param("studio") Studio studio);

    default boolean existsByAlunoAndDataBetweenAndPresenteTrue(Aluno aluno, LocalDate inicio, LocalDate fim) {
        return existsByAlunoAndPresenteAndDataBetween(aluno, true, inicio, fim);
    }

    /** Aulas avulsas/pack utilizadas (presenças que consumiram crédito), com tudo carregado para a UI. */
    @Query("SELECT p FROM Presenca p JOIN FETCH p.aluno JOIN FETCH p.turma JOIN FETCH p.compraCredito c " +
           "WHERE c.studio = :studio AND p.presente = true AND (:desde IS NULL OR p.data >= :desde) " +
           "ORDER BY p.data DESC, p.horaRegisto DESC")
    List<Presenca> avulsasUtilizadas(@Param("studio") Studio studio, @Param("desde") java.time.LocalDate desde);
}
