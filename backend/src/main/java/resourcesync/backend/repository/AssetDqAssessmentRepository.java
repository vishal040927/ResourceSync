package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.enums.AssetClass;

import java.util.List;
import java.util.Optional;

public interface AssetDqAssessmentRepository extends JpaRepository<AssetDqAssessment, Long> {

    Optional<AssetDqAssessment> findByObservationTypeAndObservationId(
            AssetClass observationType, Long observationId);

    List<AssetDqAssessment> findByResourceIdOrderByAssessedAtDesc(Long resourceId);
}
