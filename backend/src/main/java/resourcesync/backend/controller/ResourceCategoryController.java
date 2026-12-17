
package resourcesync.backend.controller;

import resourcesync.backend.dto.request.ResourceCategoryRequest;
import resourcesync.backend.dto.response.ResourceCategoryResponse;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.service.ResourceCategoryService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/resource-categories")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceCategoryController {

    private final ResourceCategoryService resourceCategoryService;

    public ResourceCategoryController(
            ResourceCategoryService resourceCategoryService) {
        this.resourceCategoryService = resourceCategoryService;
    }

    // Register a new resource category
    @PostMapping
    public ResponseEntity<ResourceCategoryResponse> registerCategory(
            @Valid @RequestBody ResourceCategoryRequest request) {

        ResourceCategory category = new ResourceCategory();

        category.setCategoryName(request.getCategoryName());
        category.setCategoryCode(request.getCategoryCode());
        category.setDescription(request.getDescription());

        ResourceCategory savedCategory =
                resourceCategoryService.registerCategory(category);

        return new ResponseEntity<>(
                convertToResponse(savedCategory),
                HttpStatus.CREATED
        );
    }

    // Get all resource categories
    @GetMapping
    public ResponseEntity<List<ResourceCategoryResponse>> getAllCategories() {

        List<ResourceCategoryResponse> categories =
                resourceCategoryService.getAllCategories()
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(categories);
    }

    // Get active resource categories
    @GetMapping("/active")
    public ResponseEntity<List<ResourceCategoryResponse>> getActiveCategories() {

        List<ResourceCategoryResponse> categories =
                resourceCategoryService.getActiveCategories()
                        .stream()
                        .map(this::convertToResponse)
                        .toList();

        return ResponseEntity.ok(categories);
    }

    // Get resource category by ID
    @GetMapping("/{id}")
    public ResponseEntity<ResourceCategoryResponse> getCategoryById(
            @PathVariable Long id) {

        ResourceCategory category =
                resourceCategoryService.getCategoryById(id);

        return ResponseEntity.ok(convertToResponse(category));
    }

    // Update resource category
    @PutMapping("/{id}")
    public ResponseEntity<ResourceCategoryResponse> updateCategory(
            @PathVariable Long id,
            @Valid @RequestBody ResourceCategoryRequest request) {

        ResourceCategory updatedCategory = new ResourceCategory();

        updatedCategory.setCategoryName(request.getCategoryName());
        updatedCategory.setCategoryCode(request.getCategoryCode());
        updatedCategory.setDescription(request.getDescription());

        ResourceCategory savedCategory =
                resourceCategoryService.updateCategory(id, updatedCategory);

        return ResponseEntity.ok(convertToResponse(savedCategory));
    }

    // Deactivate resource category
    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<ResourceCategoryResponse> deactivateCategory(
            @PathVariable Long id) {

        ResourceCategory category =
                resourceCategoryService.deactivateCategory(id);

        return ResponseEntity.ok(convertToResponse(category));
    }

    // Convert entity into response DTO
    private ResourceCategoryResponse convertToResponse(
            ResourceCategory category) {

        return new ResourceCategoryResponse(
                category.getId(),
                category.getCategoryName(),
                category.getCategoryCode(),
                category.getDescription(),
                category.getActive(),
                category.getCreatedAt(),
                category.getUpdatedAt()
        );
    }
}
