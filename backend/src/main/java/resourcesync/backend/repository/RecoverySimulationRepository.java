package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.RecoverySimulation;

import java.util.List;

public interface RecoverySimulationRepository extends JpaRepository<RecoverySimulation, Long> {

    @EntityGraph(attributePaths = {"resource", "resource.department"})
    List<RecoverySimulation> findTop50ByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"resource", "resource.department"})
    List<RecoverySimulation> findByResourceIdOrderByCreatedAtDesc(Long resourceId);
}
