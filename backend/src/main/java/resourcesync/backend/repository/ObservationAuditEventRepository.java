package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ObservationAuditEvent;

import java.util.List;

public interface ObservationAuditEventRepository extends JpaRepository<ObservationAuditEvent, Long> {

    List<ObservationAuditEvent> findByEntityTypeAndEntityIdOrderByOccurredAtDesc(
            String entityType, Long entityId);

    List<ObservationAuditEvent> findTop100ByOrderByOccurredAtDesc();
}
