package resourcesync.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.service.ResourceReadinessService;

import java.util.List;

@RestController
@RequestMapping("/api/resources")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceReadinessController {

    private final ResourceReadinessService readinessService;

    public ResourceReadinessController(ResourceReadinessService readinessService) {
        this.readinessService = readinessService;
    }

    @GetMapping("/readiness")
    public ResponseEntity<List<ResourceReadinessService.ResourceReadinessSummary>> getAllReadiness() {
        return ResponseEntity.ok(readinessService.computeAllActiveReadiness());
    }

    @GetMapping("/{id}/readiness")
    public ResponseEntity<ResourceReadinessService.ResourceReadinessSummary> getReadiness(@PathVariable Long id) {
        return ResponseEntity.ok(readinessService.computeReadiness(id));
    }
}
