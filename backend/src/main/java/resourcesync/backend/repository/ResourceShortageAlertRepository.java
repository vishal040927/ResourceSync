
package resourcesync.backend.repository;

import resourcesync.backend.entity.ResourceShortageAlert;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ResourceShortageAlertRepository
        extends JpaRepository<ResourceShortageAlert, Long> {

    Optional<ResourceShortageAlert> findByAlertKey(String alertKey);

    boolean existsByAlertKey(String alertKey);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceShortageAlert>
    findByDatasetModeOrderByCreatedAtDesc(String datasetMode);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceShortageAlert>
    findByDatasetModeAndAlertStatusOrderByCreatedAtDesc(
        String datasetMode,
        String alertStatus
    );

    @EntityGraph(attributePaths = {"resource"})
    Optional<ResourceShortageAlert>
    findByIdAndDatasetMode(Long id, String datasetMode);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceShortageAlert>
    findByAlertStatusOrderByCreatedAtDesc(String alertStatus);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceShortageAlert>
    findByResourceIdAndDatasetModeAndAlertStatusNot(
        Long resourceId,
        String datasetMode,
        String alertStatus
    );
}
