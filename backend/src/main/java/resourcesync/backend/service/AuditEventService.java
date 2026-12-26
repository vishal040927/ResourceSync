package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.ObservationAuditEvent;
import resourcesync.backend.repository.ObservationAuditEventRepository;

import java.util.List;

/**
 * Append-only audit service. Intentionally exposes zero update or delete operations.
 */
@Service
public class AuditEventService {

    private final ObservationAuditEventRepository auditRepository;

    public AuditEventService(ObservationAuditEventRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    @Transactional
    public ObservationAuditEvent recordEvent(
            String entityType,
            Long entityId,
            String action,
            String previousStatus,
            String newStatus,
            String actorUsername,
            String actorRole,
            String reasonCode,
            String remarks,
            String detailsJson
    ) {
        ObservationAuditEvent event = new ObservationAuditEvent();
        event.setEntityType(truncate(entityType, 50));
        event.setEntityId(entityId == null ? 0L : entityId);
        event.setAction(truncate(action, 60));
        event.setPreviousStatus(truncate(previousStatus, 60));
        event.setNewStatus(truncate(newStatus, 60));
        event.setActorUsername(
                actorUsername == null || actorUsername.isBlank()
                        ? "system"
                        : truncate(actorUsername.trim(), 100)
        );
        event.setActorRole(
                actorRole == null || actorRole.isBlank()
                        ? "SYSTEM"
                        : truncate(actorRole.trim().toUpperCase(), 40)
        );
        event.setReasonCode(truncate(reasonCode, 60));
        event.setRemarks(truncate(remarks, 1000));
        event.setDetailsJson(detailsJson);
        return auditRepository.saveAndFlush(event);
    }

    @Transactional(readOnly = true)
    public List<ObservationAuditEvent> getEventsForEntity(String entityType, Long entityId) {
        return auditRepository.findByEntityTypeAndEntityIdOrderByOccurredAtDesc(entityType, entityId);
    }

    @Transactional(readOnly = true)
    public List<ObservationAuditEvent> getRecentEvents() {
        return auditRepository.findTop100ByOrderByOccurredAtDesc();
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
