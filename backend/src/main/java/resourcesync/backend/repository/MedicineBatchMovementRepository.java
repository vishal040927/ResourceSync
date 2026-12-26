package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.MedicineBatchMovement;
import resourcesync.backend.enums.MedicineMovementType;

import java.time.LocalDate;
import java.util.List;

public interface MedicineBatchMovementRepository extends JpaRepository<MedicineBatchMovement, Long> {

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<MedicineBatchMovement> findByMedicineObservationIdOrderByRecordedAtAsc(Long medicineObservationId);

    @EntityGraph(attributePaths = {"resource", "importBatch"})
    List<MedicineBatchMovement> findByResourceIdOrderByObservationDateDesc(Long resourceId);

    boolean existsByResourceIdAndObservationDateAndBatchNumberAndMovementType(
            Long resourceId, LocalDate observationDate, String batchNumber, MedicineMovementType movementType);
}
