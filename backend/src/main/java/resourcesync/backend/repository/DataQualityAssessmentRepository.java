
package resourcesync.backend.repository;

import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.enums.DataQualityLevel;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DataQualityAssessmentRepository
        extends JpaRepository<DataQualityAssessment, Long> {

    @EntityGraph(attributePaths = {"snapshot", "snapshot.resource"})
    Optional<DataQualityAssessment> findBySnapshotId(Long snapshotId);

    boolean existsBySnapshotId(Long snapshotId);

    @EntityGraph(attributePaths = {"snapshot", "snapshot.resource"})
    List<DataQualityAssessment> findAllBySnapshotIdIn(
            Collection<Long> snapshotIds
    );

    List<DataQualityAssessment> findByQualityLevel(
            DataQualityLevel qualityLevel
    );

    List<DataQualityAssessment> findByQualityScoreLessThan(Double score);

    @EntityGraph(attributePaths = {"snapshot", "snapshot.resource"})
    List<DataQualityAssessment> findAllByOrderByAssessedAtDesc();

    long countByQualityLevel(DataQualityLevel qualityLevel);

    /*
     * Returns the latest observation date separately for each
     * resource and dataset mode.
     *
     * This prevents SYNTHETIC_EXPERIMENT observations from
     * affecting GENUINE_HOSPITAL freshness scores, and vice versa.
     *
     * Result columns:
     * [0] Resource ID
     * [1] Dataset mode
     * [2] Latest snapshot date
     */
    @Query("""
            SELECT s.resource.id, s.datasetMode, MAX(s.snapshotDate)
            FROM ResourceDailySnapshot s
            GROUP BY s.resource.id, s.datasetMode
            """)
    List<Object[]> findLatestSnapshotDatesByResourceAndDatasetMode();

    /*
     * Retained temporarily for compatibility.
     * The assessment service will stop using this method.
     */
    @Query("""
            SELECT s.resource.id, MAX(s.snapshotDate)
            FROM ResourceDailySnapshot s
            GROUP BY s.resource.id
            """)
    List<Object[]> findLatestSnapshotDatesByResource();
}
