package resourcesync.backend.repository;

import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.enums.ImportStatus;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ImportBatchRepository extends JpaRepository<ImportBatch, Long> {

    List<ImportBatch> findByStatus(ImportStatus status);

    List<ImportBatch> findAllByOrderByUploadedAtDesc();

    List<ImportBatch> findByDatasetModeOrderByUploadedAtDesc(
            String datasetMode
    );

    List<ImportBatch> findByDatasetModeAndStatusOrderByUploadedAtDesc(
            String datasetMode,
            ImportStatus status
    );

    List<ImportBatch> findAllByDatasetMode(String datasetMode);

    Optional<ImportBatch> findByIdAndDatasetMode(
            Long id,
            String datasetMode
    );

    Optional<ImportBatch> findByStoredFileName(String storedFileName);

    boolean existsBySha256Checksum(String sha256Checksum);

    boolean existsByDatasetModeAndStatus(
            String datasetMode,
            ImportStatus status
    );

    List<ImportBatch> findByOriginalFileNameContainingIgnoreCase(String fileName);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT batch FROM ImportBatch batch WHERE batch.id = :batchId")
    Optional<ImportBatch> findByIdForUpdate(
            @Param("batchId") Long batchId
    );

    @Query(
            value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:lockKey)) AS lock_guard",
            nativeQuery = true
    )
    Integer acquireAdvisoryTransactionLock(@Param("lockKey") long lockKey);
}
