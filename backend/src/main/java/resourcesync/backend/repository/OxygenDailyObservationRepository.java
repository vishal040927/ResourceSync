package resourcesync.backend.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import resourcesync.backend.entity.OxygenDailyObservation;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface OxygenDailyObservationRepository extends JpaRepository<OxygenDailyObservation, Long> {

    boolean existsByResourceId(Long resourceId);

    boolean existsByResourceIdAndObservationDateAndDatasetMode(
            Long resourceId, LocalDate observationDate, String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<OxygenDailyObservation> findByDatasetModeOrderByObservationDateDesc(String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<OxygenDailyObservation> findByResourceIdAndDatasetModeOrderByObservationDateDesc(
            Long resourceId, String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<OxygenDailyObservation> findByResourceIdAndDatasetModeAndObservationDateBetweenOrderByObservationDateAsc(
            Long resourceId, String datasetMode, LocalDate startDate, LocalDate endDate);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<OxygenDailyObservation> findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(
            String datasetMode, String verificationStatus);

    @EntityGraph(attributePaths = {"resource"})
    List<OxygenDailyObservation> findByObservationDateBetweenAndDatasetMode(
            LocalDate startDate, LocalDate endDate, String datasetMode);

    @EntityGraph(attributePaths = {"resource"})
    List<OxygenDailyObservation> findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
            Long resourceId, String datasetMode, String verificationStatus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OxygenDailyObservation o WHERE o.id = :id AND o.datasetMode = :mode")
    @EntityGraph(attributePaths = {"resource", "importBatch"})
    Optional<OxygenDailyObservation> findForVerification(@Param("id") Long id, @Param("mode") String mode);
}
