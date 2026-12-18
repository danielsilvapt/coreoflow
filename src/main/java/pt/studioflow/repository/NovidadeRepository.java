package pt.studioflow.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.studioflow.model.Novidade;

import java.util.List;

public interface NovidadeRepository extends JpaRepository<Novidade, Long> {
    List<Novidade> findAllByOrderByCriadaEmDesc();
}
