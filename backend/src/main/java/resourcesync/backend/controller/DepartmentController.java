
package resourcesync.backend.controller;

import resourcesync.backend.dto.request.DepartmentRequest;
import resourcesync.backend.dto.response.DepartmentResponse;
import resourcesync.backend.entity.Department;
import resourcesync.backend.service.DepartmentService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "http://localhost:5173")
public class DepartmentController {

    private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    // Register department
    @PostMapping("/hospitals/{hospitalId}/departments")
    public ResponseEntity<DepartmentResponse> registerDepartment(
            @PathVariable Long hospitalId,
            @Valid @RequestBody DepartmentRequest request) {

        Department department = new Department();

        department.setDepartmentName(request.getDepartmentName());
        department.setDepartmentCode(request.getDepartmentCode());
        department.setDescription(request.getDescription());

        Department savedDepartment =
                departmentService.registerDepartment(hospitalId, department);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(convertToResponse(savedDepartment));
    }

    // Get all departments
    @GetMapping("/departments")
    public ResponseEntity<List<DepartmentResponse>> getAllDepartments() {

        List<DepartmentResponse> departments =
                departmentService.getAllDepartments()
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(departments);
    }

    // Get department by ID
    @GetMapping("/departments/{id}")
    public ResponseEntity<DepartmentResponse> getDepartmentById(
            @PathVariable Long id) {

        Department department =
                departmentService.getDepartmentById(id);

        return ResponseEntity.ok(convertToResponse(department));
    }

    // Get departments by hospital
    @GetMapping("/hospitals/{hospitalId}/departments")
    public ResponseEntity<List<DepartmentResponse>> getDepartmentsByHospital(
            @PathVariable Long hospitalId) {

        List<DepartmentResponse> departments =
                departmentService.getDepartmentsByHospital(hospitalId)
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(departments);
    }

    // Get active departments
    @GetMapping("/departments/active")
    public ResponseEntity<List<DepartmentResponse>> getActiveDepartments() {

        List<DepartmentResponse> departments =
                departmentService.getActiveDepartments()
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(departments);
    }

    // Get active departments by hospital
    @GetMapping("/hospitals/{hospitalId}/departments/active")
    public ResponseEntity<List<DepartmentResponse>>
            getActiveDepartmentsByHospital(
                    @PathVariable Long hospitalId) {

        List<DepartmentResponse> departments =
                departmentService.getActiveDepartmentsByHospital(hospitalId)
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(departments);
    }

    // Update department
    @PutMapping("/departments/{id}")
    public ResponseEntity<DepartmentResponse> updateDepartment(
            @PathVariable Long id,
            @Valid @RequestBody DepartmentRequest request) {

        Department updatedDepartment = new Department();

        updatedDepartment.setDepartmentName(request.getDepartmentName());
        updatedDepartment.setDepartmentCode(request.getDepartmentCode());
        updatedDepartment.setDescription(request.getDescription());

        Department savedDepartment =
                departmentService.updateDepartment(id, updatedDepartment);

        return ResponseEntity.ok(convertToResponse(savedDepartment));
    }

    // Deactivate department
    @PatchMapping("/departments/{id}/deactivate")
    public ResponseEntity<DepartmentResponse> deactivateDepartment(
            @PathVariable Long id) {

        Department department =
                departmentService.deactivateDepartment(id);

        return ResponseEntity.ok(convertToResponse(department));
    }

    // Convert Entity into Response DTO
    private DepartmentResponse convertToResponse(Department department) {

        return new DepartmentResponse(
                department.getId(),
                department.getDepartmentName(),
                department.getDepartmentCode(),
                department.getDescription(),
                department.isActive(),
                department.getHospital().getId(),
                department.getCreatedAt(),
                department.getUpdatedAt()
        );
    }
}
