package resourcesync.backend.controller;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.dto.request.AlertActionRequest;
import resourcesync.backend.dto.response.ResourceShortageAlertResponse;
import resourcesync.backend.service.OperationalThresholdAlertService;
import resourcesync.backend.service.ResourceShortageAlertService;

import java.util.List;

@RestController
@RequestMapping("/api/shortage-alerts")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceShortageAlertController {

    private final ResourceShortageAlertService alertService;
    private final OperationalThresholdAlertService operationalThresholdAlertService;

    public ResourceShortageAlertController(
            ResourceShortageAlertService alertService,
            OperationalThresholdAlertService operationalThresholdAlertService) {

        this.alertService = alertService;
        this.operationalThresholdAlertService = operationalThresholdAlertService;
    }

    @GetMapping
    public ResponseEntity<List<ResourceShortageAlertResponse>>
            getAllAlerts() {

        return ResponseEntity.ok(alertService.getAllAlerts());
    }

    @GetMapping("/status/{status}")
    public ResponseEntity<List<ResourceShortageAlertResponse>>
            getAlertsByStatus(@PathVariable String status) {

        return ResponseEntity.ok(
                alertService.getAlertsByStatus(status));
    }

    @GetMapping("/{alertId}")
    public ResponseEntity<ResourceShortageAlertResponse>
            getAlertById(@PathVariable Long alertId) {

        return ResponseEntity.ok(
                alertService.getAlertById(alertId));
    }

    @PostMapping("/{alertId}/view")
    public ResponseEntity<ResourceShortageAlertResponse>
            markAlertAsViewed(
                    @PathVariable Long alertId,
                    @AuthenticationPrincipal Jwt jwt) {

        return ResponseEntity.ok(
                alertService.markAlertAsViewed(
                        alertId,
                        jwt.getSubject()));
    }

    @PostMapping("/{alertId}/action")
    public ResponseEntity<ResourceShortageAlertResponse>
            recordAction(
                    @PathVariable Long alertId,
                    @Valid @RequestBody AlertActionRequest request,
                    @AuthenticationPrincipal Jwt jwt) {

        return ResponseEntity.ok(
                alertService.recordAction(
                        alertId,
                        request,
                        jwt.getSubject()));
    }

    @PostMapping("/{alertId}/resolve")
    public ResponseEntity<ResourceShortageAlertResponse>
            resolveAlert(
                    @PathVariable Long alertId,
                    @Valid @RequestBody AlertActionRequest request,
                    @AuthenticationPrincipal Jwt jwt) {

        return ResponseEntity.ok(
                alertService.resolveAlert(
                        alertId,
                        request,
                        jwt.getSubject()));
    }

    @PostMapping("/evaluate-operational")
    public ResponseEntity<OperationalThresholdAlertService.OperationalEvaluationResult>
            evaluateOperationalThresholds() {

        return ResponseEntity.ok(
                operationalThresholdAlertService.evaluateOperationalThresholds());
    }
}