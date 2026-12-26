
package resourcesync.backend.service;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final HospitalRepository hospitalRepository;
    private final SingleHospitalGuard singleHospitalGuard;

    public DepartmentService(
            DepartmentRepository departmentRepository,
            HospitalRepository hospitalRepository,
            SingleHospitalGuard singleHospitalGuard) {

        this.departmentRepository = departmentRepository;
        this.hospitalRepository = hospitalRepository;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    // Register a new department
    public Department registerDepartment(
            Long hospitalId,
            Department department) {

        Hospital hospital = hospitalRepository.findById(hospitalId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Hospital not found with ID: " + hospitalId
                ));
        singleHospitalGuard.verifyHospitalMatchesActive(hospital);

        if (!hospital.isActive()) {
            throw new IllegalArgumentException(
                    "Cannot add departments to an inactive hospital"
            );
        }

        if (department.getDepartmentName() == null ||
                department.getDepartmentName().isBlank()) {

            throw new IllegalArgumentException(
                    "Department name is required"
            );
        }

        String departmentName =
                department.getDepartmentName().trim();

        if (departmentRepository
                .existsByHospitalIdAndDepartmentNameIgnoreCase(
                        hospitalId,
                        departmentName)) {

            throw new IllegalArgumentException(
                    "Department already exists in this hospital"
            );
        }

        if (department.getDepartmentCode() == null ||
                department.getDepartmentCode().isBlank()) {
            throw new IllegalArgumentException("Department code is required");
        }
        String deptCode = department.getDepartmentCode().trim().toUpperCase(java.util.Locale.ROOT);
        Department newDepartment = new Department();

        newDepartment.setDepartmentName(departmentName);
        newDepartment.setDepartmentCode(deptCode);
        newDepartment.setDescription(
                department.getDescription()
        );
        newDepartment.setHospital(hospital);
        newDepartment.setActive(true);

        return departmentRepository.save(newDepartment);
    }

    // Get all departments
    @Transactional(readOnly = true)
    public List<Department> getAllDepartments() {

        return departmentRepository.findAll();
    }

    // Get department by ID
    @Transactional(readOnly = true)
    public Department getDepartmentById(Long id) {

        return departmentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Department not found with ID: " + id
                ));
    }

    // Get departments belonging to a hospital
    @Transactional(readOnly = true)
    public List<Department> getDepartmentsByHospital(Long hospitalId) {

        if (!hospitalRepository.existsById(hospitalId)) {
            throw new IllegalArgumentException(
                    "Hospital not found with ID: " + hospitalId
            );
        }

        return departmentRepository.findByHospitalId(hospitalId);
    }

    // Get active departments
    @Transactional(readOnly = true)
    public List<Department> getActiveDepartments() {

        return departmentRepository.findByActiveTrue();
    }

    // Get active departments of a hospital
    @Transactional(readOnly = true)
    public List<Department> getActiveDepartmentsByHospital(
            Long hospitalId) {

        if (!hospitalRepository.existsById(hospitalId)) {
            throw new IllegalArgumentException(
                    "Hospital not found with ID: " + hospitalId
            );
        }

        return departmentRepository
                .findByHospitalIdAndActiveTrue(hospitalId);
    }

    // Update department details
    public Department updateDepartment(
            Long id,
            Department updatedDepartment) {

        Department existingDepartment =
                getDepartmentById(id);

        if (updatedDepartment.getDepartmentName() == null ||
                updatedDepartment.getDepartmentName().isBlank()) {

            throw new IllegalArgumentException(
                    "Department name is required"
            );
        }

        String newName =
                updatedDepartment.getDepartmentName().trim();

        Long hospitalId =
                existingDepartment.getHospital().getId();

        boolean nameChanged =
                !existingDepartment.getDepartmentName()
                        .equalsIgnoreCase(newName);

        if (nameChanged &&
                departmentRepository
                        .existsByHospitalIdAndDepartmentNameIgnoreCase(
                                hospitalId,
                                newName)) {

            throw new IllegalArgumentException(
                    "Another department already uses this name"
            );
        }

        existingDepartment.setDepartmentName(newName);

        existingDepartment.setDepartmentCode(
                updatedDepartment.getDepartmentCode()
        );

        existingDepartment.setDescription(
                updatedDepartment.getDescription()
        );

        return departmentRepository.save(existingDepartment);
    }

    // Deactivate department
    public Department deactivateDepartment(Long id) {

        Department department = getDepartmentById(id);

        if (!department.isActive()) {
            throw new IllegalArgumentException(
                    "Department is already inactive"
            );
        }

        department.setActive(false);

        return departmentRepository.save(department);
    }

    // Reactivate department
    public Department activateDepartment(Long id) {

        Department department = getDepartmentById(id);

        if (!department.getHospital().isActive()) {
            throw new IllegalArgumentException(
                    "Cannot activate a department in an inactive hospital"
            );
        }

        department.setActive(true);

        return departmentRepository.save(department);
    }
}
