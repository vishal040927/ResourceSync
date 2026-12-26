
package resourcesync.backend.repository;

import resourcesync.backend.entity.ResourceCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ResourceCategoryRepository
        extends JpaRepository<ResourceCategory, Long> {

    Optional<ResourceCategory> findByCategoryNameIgnoreCase(
        String categoryName
    );

    Optional<ResourceCategory> findByCategoryCodeIgnoreCase(
        String categoryCode
    );

    List<ResourceCategory> findByActiveTrue();

    boolean existsByCategoryNameIgnoreCase(String categoryName);

    boolean existsByCategoryCodeIgnoreCase(String categoryCode);
}
