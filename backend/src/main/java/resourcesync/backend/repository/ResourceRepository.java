
package resourcesync.backend.repository;

import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.ResourceCategory;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ResourceRepository extends JpaRepository<Resource, Long> {

    @Override
    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findAll();

    @Override
    @EntityGraph(attributePaths = {"department", "category"})
    Optional<Resource> findById(Long id);

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByActiveTrue();

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByDepartment(Department department);

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByDepartmentId(Long departmentId);

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByCategory(ResourceCategory category);

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByCategoryId(Long categoryId);

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByDepartmentIdAndActiveTrue(Long departmentId);

    @EntityGraph(attributePaths = {"department", "category"})
    List<Resource> findByCategoryIdAndActiveTrue(Long categoryId);

    @EntityGraph(attributePaths = {"department", "category"})
    Optional<Resource> findByDepartmentIdAndResourceCode(
            Long departmentId,
            String resourceCode
    );

    boolean existsByDepartmentIdAndResourceCodeIgnoreCase(
            Long departmentId,
            String resourceCode
    );

    boolean existsByDepartmentIdAndResourceNameIgnoreCase(
            Long departmentId,
            String resourceName
    );
}
