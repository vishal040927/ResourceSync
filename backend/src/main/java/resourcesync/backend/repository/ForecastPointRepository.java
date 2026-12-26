package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ForecastPoint;

import java.util.List;

public interface ForecastPointRepository extends JpaRepository<ForecastPoint, Long> {

    List<ForecastPoint> findByForecastRunIdOrderByHorizonDayAsc(Long forecastRunId);
}
