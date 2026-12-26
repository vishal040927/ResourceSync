package resourcesync.backend.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import resourcesync.backend.entity.MedicineDailyObservation;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MedicineDailyObservationRepository extends JpaRepository<MedicineDailyObservation, Long> {

    boolean existsByResourceId(Long resourceId);

    boolean existsByResourceIdAndObservationDateAndDatasetMode(
            Long resourceId, LocalDate observationDate, String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    Optional<MedicineDailyObservation> findByResourceIdAndObservationDateAndDatasetMode(
            Long resourceId, LocalDate observationDate, String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<MedicineDailyObservation> findByDatasetModeOrderByObservationDateDesc(String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<MedicineDailyObservation> findByResourceIdAndDatasetModeOrderByObservationDateDesc(
            Long resourceId, String datasetMode);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<MedicineDailyObservation> findByResourceIdAndDatasetModeAndObservationDateBetweenOrderByObservationDateAsc(
            Long resourceId, String datasetMode, LocalDate startDate, LocalDate endDate);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<MedicineDailyObservation> findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(
            String datasetMode, String verificationStatus);

    @EntityGraph(attributePaths = {"resource"})
    List<MedicineDailyObservation> findByObservationDateBetweenAndDatasetMode(
            LocalDate startDate, LocalDate endDate, String datasetMode);

    @EntityGraph(attributePaths = {"resource"})
    List<MedicineDailyObservation> findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
            Long resourceId, String datasetMode, String verificationStatus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM MedicineDailyObservation m WHERE m.id = :id AND m.datasetMode = :mode")
    @EntityGraph(attributePaths = {"resource", "importBatch"})
    Optional<MedicineDailyObservation> findForVerification(@Param("id") Long id, @Param("mode") String mode);
}
