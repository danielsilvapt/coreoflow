package pt.studioflow.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import pt.studioflow.model.Aluno;
import pt.studioflow.model.CompraCredito;
import pt.studioflow.model.Studio;

@Repository
public interface CompraCreditoRepository extends JpaRepository<CompraCredito, Long> {

    List<CompraCredito> findByAluno(Aluno aluno);

    List<CompraCredito> findByAlunoOrderByDataCompraDesc(Aluno aluno);

    java.util.Optional<CompraCredito> findByMolliePaymentId(String molliePaymentId);

    @Query("SELECT c FROM CompraCredito c WHERE c.aluno = :aluno AND c.creditosRestantes > 0 " +
            "AND (c.validadeAte IS NULL OR c.validadeAte >= CURRENT_DATE)")
    List<CompraCredito> findCreditosValidosDoAluno(@Param("aluno") Aluno aluno);

    // Carrega o aluno: é lido fora de sessão (NotificacoesView) — evita LazyInitializationException.
    @EntityGraph(attributePaths = "aluno")
    List<CompraCredito> findByStudioAndDataCompraAfterOrderByDataCompraDesc(Studio studio, LocalDateTime desde);

    List<CompraCredito> findByStudio(Studio studio);

    /** Compras pagas no Mollie ainda sem recibo Vendus (ReciboVendusService). */
    List<CompraCredito> findByEstadoPagamentoAndMolliePaymentIdIsNotNullAndVendusDocumentoIsNullAndDataCompraAfter(
            pt.studioflow.model.EstadoPagamentoCredito estado, java.time.LocalDateTime desde);

    /** Compras com recibo Vendus emitido ou falhado (ecrã Recibos). */
    @Query("SELECT c FROM CompraCredito c JOIN FETCH c.aluno "
            + "WHERE c.studio = :studio AND (c.vendusDocumento IS NOT NULL OR c.vendusErro IS NOT NULL)")
    List<CompraCredito> comDocumentoVendus(@Param("studio") Studio studio);

    @Transactional
    void deleteByAluno(Aluno aluno);

    /** Histórico de compras do estúdio (com aluno/pack/modalidade já carregados, para a UI). */
    @Query("SELECT c FROM CompraCredito c JOIN FETCH c.aluno LEFT JOIN FETCH c.packAula LEFT JOIN FETCH c.modalidade " +
           "WHERE c.studio = :studio AND (:desde IS NULL OR c.dataCompra >= :desde) ORDER BY c.dataCompra DESC")
    List<CompraCredito> historicoDoStudio(@Param("studio") Studio studio, @Param("desde") LocalDateTime desde);
}
