package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ResourceDependency;

import java.util.List;

public interface ResourceDependencyRepository extends JpaRepository<ResourceDependency, Long> {

    @EntityGraph(attributePaths = {"sourceResource", "requiredResource", "sourceResource.department", "requiredResource.department"})
    List<ResourceDependency> findAllByOrderByIdAsc();

    @EntityGraph(attributePaths = {"sourceResource", "requiredResource", "sourceResource.department", "requiredResource.department"})
    List<ResourceDependency> findByActiveTrueOrderByIdAsc();

    @EntityGraph(attributePaths = {"sourceResource", "requiredResource", "sourceResource.department", "requiredResource.department"})
    List<ResourceDependency> findBySourceResourceIdAndActiveTrueOrderByIdAsc(Long sourceResourceId);

    boolean existsBySourceResourceIdAndRequiredResourceIdAndDependencyType(
            Long sourceResourceId, Long requiredResourceId, String dependencyType);
}
