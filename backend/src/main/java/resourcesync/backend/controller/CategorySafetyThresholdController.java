package resourcesync.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.service.CategorySafetyThresholdService;

import java.util.List;

@RestController
@RequestMapping("/api/category-thresholds")
@CrossOrigin(origins = "http://localhost:5173")
public class CategorySafetyThresholdController {

    public record CategoryThresholdUpdateRequest(
            Double thresholdValue,
            Boolean enabled
    ) {
    }

    private final CategorySafetyThresholdService service;

    public CategorySafetyThresholdController(CategorySafetyThresholdService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<CategorySafetyThresholdService.CategoryThresholdResponse>> getAll(
            @RequestParam(defaultValue = "SYNTHETIC_EXPERIMENT") String scope
    ) {
        return ResponseEntity.ok(service.getCategoryThresholds(scope));
    }

    @PutMapping("/{assetClass}")
    public ResponseEntity<CategorySafetyThresholdService.CategoryThresholdResponse> update(
            @PathVariable AssetClass assetClass,
            @RequestParam(defaultValue = "SYNTHETIC_EXPERIMENT") String scope,
            @RequestBody CategoryThresholdUpdateRequest request
    ) {
        return ResponseEntity.ok(service.updateCategoryThreshold(
                assetClass,
                scope,
                request == null ? null : request.thresholdValue(),
                request == null ? null : request.enabled()
        ));
    }
}
