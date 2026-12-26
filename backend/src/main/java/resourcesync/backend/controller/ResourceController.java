package resourcesync.backend.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.dto.request.ResourceRequest;
import resourcesync.backend.dto.request.SafetyThresholdUpdateRequest;
import resourcesync.backend.dto.response.ResourceResponse;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.service.ResourceService;

import java.util.List;

@RestController
@RequestMapping("/api/resources")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceController {

    private final ResourceService resourceService;

    public ResourceController(ResourceService resourceService) {
        this.resourceService = resourceService;
    }

    @PostMapping
    public ResponseEntity<ResourceResponse> registerResource(
            @Valid @RequestBody ResourceRequest request) {
        Resource resource = new Resource();
        resource.setResourceName(request.getResourceName());
        resource.setResourceCode(request.getResourceCode());
        resource.setDescription(request.getDescription());
        resource.setUnitOfMeasurement(request.getUnitOfMeasurement());
        resource.setSafetyThresholdPercentage(request.getSafetyThresholdPercentage());
        resource.setAssetClass(request.getAssetClass());
        if (request.getProvenanceStatus() != null) {
            resource.setProvenanceStatus(request.getProvenanceStatus());
        }

        Resource savedResource = resourceService.registerResource(
                resource, request.getDepartmentId(), request.getCategoryId());
        return ResponseEntity.status(HttpStatus.CREATED).body(convertToResponse(savedResource));
    }

    @GetMapping
    public ResponseEntity<List<ResourceResponse>> getAllResources() {
        return ResponseEntity.ok(resourceService.getAllResources().stream().map(this::convertToResponse).toList());
    }

    @GetMapping("/active")
    public ResponseEntity<List<ResourceResponse>> getActiveResources() {
        return ResponseEntity.ok(resourceService.getActiveResources().stream().map(this::convertToResponse).toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResourceResponse> getResourceById(@PathVariable Long id) {
        return ResponseEntity.ok(convertToResponse(resourceService.getResourceById(id)));
    }

    @GetMapping("/department/{departmentId}")
    public ResponseEntity<List<ResourceResponse>> getResourcesByDepartment(@PathVariable Long departmentId) {
        return ResponseEntity.ok(resourceService.getResourcesByDepartment(departmentId).stream().map(this::convertToResponse).toList());
    }

    @GetMapping("/department/{departmentId}/active")
    public ResponseEntity<List<ResourceResponse>> getActiveResourcesByDepartment(@PathVariable Long departmentId) {
        return ResponseEntity.ok(resourceService.getActiveResourcesByDepartment(departmentId).stream().map(this::convertToResponse).toList());
    }

    @GetMapping("/category/{categoryId}")
    public ResponseEntity<List<ResourceResponse>> getResourcesByCategory(@PathVariable Long categoryId) {
        return ResponseEntity.ok(resourceService.getResourcesByCategory(categoryId).stream().map(this::convertToResponse).toList());
    }

    @PutMapping("/{id}")
    public ResponseEntity<ResourceResponse> updateResource(
            @PathVariable Long id,
            @Valid @RequestBody ResourceRequest request) {
        Resource updatedResource = new Resource();
        updatedResource.setResourceName(request.getResourceName());
        updatedResource.setResourceCode(request.getResourceCode());
        updatedResource.setDescription(request.getDescription());
        updatedResource.setUnitOfMeasurement(request.getUnitOfMeasurement());
        updatedResource.setSafetyThresholdPercentage(request.getSafetyThresholdPercentage());
        updatedResource.setAssetClass(request.getAssetClass());

        Resource savedResource = resourceService.updateResource(
                id, updatedResource, request.getDepartmentId(), request.getCategoryId());
        return ResponseEntity.ok(convertToResponse(savedResource));
    }

    @PatchMapping("/{id}/safety-threshold")
    public ResponseEntity<ResourceResponse> updateSafetyThreshold(
            @PathVariable Long id,
            @Valid @RequestBody SafetyThresholdUpdateRequest request) {
        return ResponseEntity.ok(convertToResponse(
                resourceService.updateSafetyThreshold(id, request.getSafetyThresholdPercentage())));
    }

    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<ResourceResponse> deactivateResource(@PathVariable Long id) {
        return ResponseEntity.ok(convertToResponse(resourceService.deactivateResource(id)));
    }

    private ResourceResponse convertToResponse(Resource resource) {
        return new ResourceResponse(
                resource.getId(),
                resource.getResourceName(),
                resource.getResourceCode(),
                resource.getDescription(),
                resource.getUnitOfMeasurement(),
                resource.getDepartment().getId(),
                resource.getDepartment().getDepartmentName(),
                resource.getCategory().getId(),
                resource.getCategory().getCategoryName(),
                resource.getSafetyThresholdPercentage(),
                resource.getActive(),
                resource.getCreatedAt(),
                resource.getUpdatedAt(),
                resource.getAssetClass(),
                resource.getProvenanceStatus(),
                resource.getQuarantined(),
                resource.getProvenanceNotes()
        );
    }
}
