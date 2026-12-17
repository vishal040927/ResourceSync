
package resourcesync.backend.repository;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DepartmentRepository
        extends JpaRepository<Department, Long> {

    Optional<Department> findByDepartmentName(String departmentName);

    List<Department> findByHospital(Hospital hospital);

    List<Department> findByHospitalId(Long hospitalId);

    List<Department> findByActiveTrue();

    List<Department> findByHospitalIdAndActiveTrue(Long hospitalId);

    boolean existsByHospitalIdAndDepartmentNameIgnoreCase(
            Long hospitalId,
            String departmentName
    );

    Optional<Department> findByDepartmentCodeIgnoreCase(
            String departmentCode
    );
}
