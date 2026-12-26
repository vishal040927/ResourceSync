package resourcesync.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.service.DataQualityIntelligenceService;

import java.util.List;

@RestController
@RequestMapping("/api/asset-dq")
@CrossOrigin(origins = "http://localhost:5173")
public class AssetDqController {

    private final DataQualityIntelligenceService dqIntelligenceService;

    public AssetDqController(DataQualityIntelligenceService dqIntelligenceService) {
        this.dqIntelligenceService = dqIntelligenceService;
    }

    @GetMapping
    public ResponseEntity<List<DataQualityIntelligenceService.ResourceDqIntelligence>> getAll() {
        return ResponseEntity.ok(dqIntelligenceService.getAllResourceDqIntelligence());
    }

    @GetMapping("/resource/{resourceId}")
    public ResponseEntity<DataQualityIntelligenceService.ResourceDqIntelligence> getForResource(
            @PathVariable Long resourceId
    ) {
        return ResponseEntity.ok(dqIntelligenceService.getResourceDqIntelligence(resourceId));
    }
}
