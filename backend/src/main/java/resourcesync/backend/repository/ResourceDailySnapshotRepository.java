
package resourcesync.backend.repository;

import resourcesync.backend.entity.ResourceDailySnapshot;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ResourceDailySnapshotRepository
        extends JpaRepository<ResourceDailySnapshot, Long> {

    @Override
    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findAll();

    @EntityGraph(attributePaths = {"resource"})
    Page<ResourceDailySnapshot> findAll(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"resource"})
    Optional<ResourceDailySnapshot> findById(Long id);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findByResourceId(Long resourceId);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findBySnapshotDate(LocalDate snapshotDate);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findByResourceIdAndSnapshotDateBetween(
            Long resourceId,
            LocalDate startDate,
            LocalDate endDate
    );

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findBySnapshotDateBetween(
            LocalDate startDate,
            LocalDate endDate
    );

    @EntityGraph(attributePaths = {"resource"})
    Optional<ResourceDailySnapshot> findByResourceIdAndSnapshotDate(
            Long resourceId,
            LocalDate snapshotDate
    );

    boolean existsByResourceIdAndSnapshotDate(
            Long resourceId,
            LocalDate snapshotDate
    );

    // ---------------------------------------------------------
    // DATASET-SPECIFIC METHODS
    // ---------------------------------------------------------

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findByDatasetMode(String datasetMode);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findByResourceIdAndDatasetMode(
            Long resourceId,
            String datasetMode
    );

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findBySnapshotDateAndDatasetMode(
            LocalDate snapshotDate,
            String datasetMode
    );

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot> findBySnapshotDateBetweenAndDatasetMode(
            LocalDate startDate,
            LocalDate endDate,
            String datasetMode
    );

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot>
    findByResourceIdAndSnapshotDateBetweenAndDatasetMode(
            Long resourceId,
            LocalDate startDate,
            LocalDate endDate,
            String datasetMode
    );

    @EntityGraph(attributePaths = {"resource"})
    Optional<ResourceDailySnapshot>
    findByResourceIdAndSnapshotDateAndDatasetMode(
            Long resourceId,
            LocalDate snapshotDate,
            String datasetMode
    );

    boolean existsByResourceIdAndSnapshotDateAndDatasetMode(
            Long resourceId,
            LocalDate snapshotDate,
            String datasetMode
    );

    // ---------------------------------------------------------
    // VERIFICATION WORKFLOW QUERIES
    // ---------------------------------------------------------

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot>
    findByDatasetModeAndVerificationStatusOrderBySnapshotDateAsc(
            String datasetMode,
            String verificationStatus
    );

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot>
    findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(
            String datasetMode,
            String verificationStatus
    );

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceDailySnapshot>
    findByVerificationStatusAndDatasetMode(
            String verificationStatus,
            String datasetMode
    );

    boolean existsByIdAndDatasetModeAndVerificationStatus(
            Long id,
            String datasetMode,
            String verificationStatus
    );

    // Lock the selected genuine snapshot while it is being verified.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT snapshot
            FROM ResourceDailySnapshot snapshot
            WHERE snapshot.id = :id
              AND snapshot.datasetMode = :datasetMode
            """)
    @EntityGraph(attributePaths = {"resource"})
    Optional<ResourceDailySnapshot> findForVerification(
            @Param("id") Long id,
            @Param("datasetMode") String datasetMode
    );
}
