package resourcesync.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.ObservationAuditEvent;
import resourcesync.backend.service.AuditEventService;

import java.util.List;

@RestController
@RequestMapping("/api/observation-audit")
@CrossOrigin(origins = "http://localhost:5173")
public class AuditEventController {

    private final AuditEventService auditEventService;

    public AuditEventController(AuditEventService auditEventService) {
        this.auditEventService = auditEventService;
    }

    @GetMapping("/recent")
    public ResponseEntity<List<ObservationAuditEvent>> getRecent() {
        return ResponseEntity.ok(auditEventService.getRecentEvents());
    }

    @GetMapping("/{entityType}/{entityId}")
    public ResponseEntity<List<ObservationAuditEvent>> getForEntity(
            @PathVariable String entityType,
            @PathVariable Long entityId
    ) {
        return ResponseEntity.ok(auditEventService.getEventsForEntity(entityType, entityId));
    }
}
