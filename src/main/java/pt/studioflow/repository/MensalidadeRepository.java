package pt.studioflow.repository;

import java.time.Month;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.transaction.Transactional;
import pt.studioflow.model.Aluno;
import pt.studioflow.model.EstadoMensalidade;
import pt.studioflow.model.Studio;
import pt.studioflow.model.Mensalidade;
import pt.studioflow.model.Turma;

@Repository
public interface MensalidadeRepository extends JpaRepository<Mensalidade, Long> {
    long countByStudio(pt.studioflow.model.Studio studio);

    boolean existsByAlunoAndTurmaAndAnoAndMes(Aluno aluno, Turma turma, int ano, Month mes);

    // Busca todas as mensalidades de um aluno
    List<Mensalidade> findByAluno(Aluno aluno);

    // Busca todas as mensalidades de um estado específico
    List<Mensalidade> findByEstado(EstadoMensalidade estado);

    List<Mensalidade> findByAlunoAndEstado(Aluno aluno, EstadoMensalidade estado);

    List<Mensalidade> findByAlunoAndTurmaAndEstado(Aluno aluno, Turma turma, EstadoMensalidade estado);

    List<Mensalidade> findByAlunoAndAnoAndMes(Aluno aluno, int ano, Month mes);

    @Transactional
    void deleteByAlunoAndTurmaAndEstado(Aluno aluno, Turma turma, EstadoMensalidade estado);

        @Query("SELECT m FROM Mensalidade m WHERE m.aluno = :aluno AND m.turma = :turma " + 
           "AND m.ano = :ano AND m.mes > :mesAtual")
    List<Mensalidade> findMensalidadesFuturas(
        @Param("aluno") Aluno aluno, 
        @Param("turma") Turma turma, 
        @Param("ano") int ano, 
        @Param("mesAtual") java.time.Month mesAtual 
    );

    @Transactional
    void deleteByAluno(Aluno aluno);

    @Transactional
    void deleteByTurma(Turma turma);

    // ===================== MULTI-TENANT =====================
    java.util.List<Mensalidade> findAllByStudio(Studio studio);
    java.util.List<Mensalidade> findByAlunoAndStudio(pt.studioflow.model.Aluno aluno, Studio studio);

    /** Mensalidades com documento Vendus (ecrã Recibos). */
    @Query("SELECT m FROM Mensalidade m JOIN FETCH m.aluno JOIN FETCH m.turma "
            + "WHERE m.studio = :studio AND (m.vendusFatura IS NOT NULL OR m.vendusRecibo IS NOT NULL)")
    List<Mensalidade> comDocumentoVendus(@Param("studio") Studio studio);

    /** Mensalidades de um documento Vendus (o mesmo número pode estar em várias partes do pacote). */
    @Query("SELECT m FROM Mensalidade m WHERE m.studio = :studio "
            + "AND (m.vendusFatura = :numero OR m.vendusRecibo = :numero)")
    List<Mensalidade> doDocumentoVendus(@Param("studio") Studio studio, @Param("numero") String numero);

}
