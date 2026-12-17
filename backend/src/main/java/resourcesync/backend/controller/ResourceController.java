
package resourcesync.backend.controller;

import jakarta.validation.Valid;

import resourcesync.backend.dto.request.ResourceRequest;
import resourcesync.backend.dto.response.ResourceResponse;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.service.ResourceService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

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
        resource.setSafetyThresholdPercentage(
                request.getSafetyThresholdPercentage());

        Resource savedResource = resourceService.registerResource(
                resource,
                request.getDepartmentId(),
                request.getCategoryId()
        );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(convertToResponse(savedResource));
    }

    @GetMapping
    public ResponseEntity<List<ResourceResponse>> getAllResources() {

        List<ResourceResponse> resources = resourceService.getAllResources()
                .stream()
                .map(this::convertToResponse)
                .toList();

        return ResponseEntity.ok(resources);
    }

    @GetMapping("/active")
    public ResponseEntity<List<ResourceResponse>> getActiveResources() {

        List<ResourceResponse> resources = resourceService.getActiveResources()
                .stream()
                .map(this::convertToResponse)
                .toList();

        return ResponseEntity.ok(resources);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResourceResponse> getResourceById(
            @PathVariable Long id) {

        Resource resource = resourceService.getResourceById(id);

        return ResponseEntity.ok(convertToResponse(resource));
    }

    @GetMapping("/department/{departmentId}")
    public ResponseEntity<List<ResourceResponse>> getResourcesByDepartment(
            @PathVariable Long departmentId) {

        List<ResourceResponse> resources =
                resourceService.getResourcesByDepartment(departmentId)
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(resources);
    }

    @GetMapping("/department/{departmentId}/active")
    public ResponseEntity<List<ResourceResponse>> getActiveResourcesByDepartment(
            @PathVariable Long departmentId) {

        List<ResourceResponse> resources =
                resourceService.getActiveResourcesByDepartment(departmentId)
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(resources);
    }

    @GetMapping("/category/{categoryId}")
    public ResponseEntity<List<ResourceResponse>> getResourcesByCategory(
            @PathVariable Long categoryId) {

        List<ResourceResponse> resources =
                resourceService.getResourcesByCategory(categoryId)
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(resources);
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
        updatedResource.setSafetyThresholdPercentage(
                request.getSafetyThresholdPercentage());

        Resource savedResource = resourceService.updateResource(
                id,
                updatedResource,
                request.getDepartmentId(),
                request.getCategoryId()
        );

        return ResponseEntity.ok(convertToResponse(savedResource));
    }

    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<ResourceResponse> deactivateResource(
            @PathVariable Long id) {

        Resource resource = resourceService.deactivateResource(id);

        return ResponseEntity.ok(convertToResponse(resource));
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
                resource.getUpdatedAt()
        );
    }
}
