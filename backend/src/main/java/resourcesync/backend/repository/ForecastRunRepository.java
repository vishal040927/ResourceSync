package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ForecastRun;

import java.util.List;

public interface ForecastRunRepository extends JpaRepository<ForecastRun, Long> {

    List<ForecastRun> findByResourceIdOrderByGeneratedAtDesc(Long resourceId);
}
