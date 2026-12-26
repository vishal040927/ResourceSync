
package resourcesync.backend.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import resourcesync.backend.service.MlModelManagementService;

@RestController
@RequestMapping("/api/ml-integration/models")
public class MlModelManagementController {

    private final MlModelManagementService modelManagementService;

    public MlModelManagementController(
            MlModelManagementService modelManagementService) {

        this.modelManagementService = modelManagementService;
    }

    @GetMapping
    public ResponseEntity<List<?>> listModels(
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode) {

        return ResponseEntity.ok(
                modelManagementService.listModels(datasetMode));
    }

    @GetMapping("/{resourceId}")
    public ResponseEntity<Map<String, Object>> getResourceModel(
            @PathVariable Long resourceId,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode) {

        return ResponseEntity.ok(
                modelManagementService.getResourceModel(
                        resourceId, datasetMode));
    }

    @GetMapping("/{resourceId}/versions")
    public ResponseEntity<Map<String, Object>> getResourceModelVersions(
            @PathVariable Long resourceId,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode) {

        return ResponseEntity.ok(
                modelManagementService.getResourceModelVersions(
                        resourceId, datasetMode));
    }

    @GetMapping("/{resourceId}/status")
    public ResponseEntity<Map<String, Object>> getResourceModelStatus(
            @PathVariable Long resourceId,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode) {

        return ResponseEntity.ok(
                modelManagementService.getResourceModelStatus(
                        resourceId, datasetMode));
    }
}
