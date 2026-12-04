package pt.studioflow.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import pt.studioflow.model.Aluno;
import pt.studioflow.model.EstadoPagamentoCredito;
import pt.studioflow.model.PagamentoOnline;

@Repository
public interface PagamentoOnlineRepository extends JpaRepository<PagamentoOnline, Long> {

    Optional<PagamentoOnline> findByMolliePaymentId(String molliePaymentId);

    List<PagamentoOnline> findByAlunoOrderByDataCriacaoDesc(Aluno aluno);

    List<PagamentoOnline> findByAlunoAndTipoInOrderByDataCriacaoDesc(Aluno aluno, List<PagamentoOnline.Tipo> tipos);

    List<PagamentoOnline> findByEstadoAndMolliePaymentIdIsNotNullAndDataCriacaoAfter(
            EstadoPagamentoCredito estado, LocalDateTime desde);

    /** Pagos ainda sem recibo Vendus (ReciboVendusService). */
    List<PagamentoOnline> findByEstadoAndVendusDocumentoIsNullAndDataPagamentoAfter(
            EstadoPagamentoCredito estado, LocalDateTime desde);

    /** Pagamentos com recibo Vendus emitido ou falhado (ecrã Recibos). */
    @org.springframework.data.jpa.repository.Query("SELECT p FROM PagamentoOnline p JOIN FETCH p.aluno "
            + "WHERE p.studio = :studio AND (p.vendusDocumento IS NOT NULL OR p.vendusErro IS NOT NULL)")
    List<PagamentoOnline> comDocumentoVendus(
            @org.springframework.data.repository.query.Param("studio") pt.studioflow.model.Studio studio);

    @Transactional
    void deleteByAluno(Aluno aluno);
}
