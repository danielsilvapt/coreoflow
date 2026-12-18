package pt.studioflow.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.ComprovativoStudio;

import java.util.Optional;

public interface ComprovativoStudioRepository extends JpaRepository<ComprovativoStudio, Long> {
    Optional<ComprovativoStudio> findByFatura(FaturaStudio fatura);
}
