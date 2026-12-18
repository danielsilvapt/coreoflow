package pt.studioflow.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.ReciboStudio;

import java.util.Optional;

public interface ReciboStudioRepository extends JpaRepository<ReciboStudio, Long> {
    Optional<ReciboStudio> findByFatura(FaturaStudio fatura);
}
