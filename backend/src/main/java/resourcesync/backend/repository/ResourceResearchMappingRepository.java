package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ResourceResearchMapping;

import java.util.List;
import java.util.Optional;

public interface ResourceResearchMappingRepository extends JpaRepository<ResourceResearchMapping, Long> {

    @Override
    @EntityGraph(attributePaths = {"resource"})
    List<ResourceResearchMapping> findAll();

    @Override
    @EntityGraph(attributePaths = {"resource"})
    Optional<ResourceResearchMapping> findById(Long id);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceResearchMapping> findByResourceIdOrderByCreatedAtDesc(Long resourceId);

    @EntityGraph(attributePaths = {"resource"})
    List<ResourceResearchMapping> findByResourceIdAndActiveTrue(Long resourceId);
}
