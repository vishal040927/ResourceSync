package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.dto.request.AlertActionRequest;
import resourcesync.backend.dto.response.ResourceShortageAlertResponse;
import resourcesync.backend.entity.AppUser;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceShortageAlert;
import resourcesync.backend.repository.AppUserRepository;
import resourcesync.backend.repository.ResourceShortageAlertRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ResourceShortageAlertService {

    private static final String OPERATIONAL_MODE =
            ResourceShortageAlert.GENUINE_HOSPITAL;

    private final ResourceShortageAlertRepository alertRepository;
    private final AppUserRepository appUserRepository;
    private final AuditEventService auditEventService;

    public ResourceShortageAlertService(
            ResourceShortageAlertRepository alertRepository,
            AppUserRepository appUserRepository,
            AuditEventService auditEventService) {

        this.alertRepository = alertRepository;
        this.appUserRepository = appUserRepository;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public List<ResourceShortageAlertResponse> getAllAlerts() {

        return alertRepository
                .findByDatasetModeOrderByCreatedAtDesc(OPERATIONAL_MODE)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ResourceShortageAlertResponse> getAlertsByStatus(
            String alertStatus) {

        String status = normalizeStatus(alertStatus);

        return alertRepository
                .findByDatasetModeAndAlertStatusOrderByCreatedAtDesc(
                        OPERATIONAL_MODE,
                        status)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResourceShortageAlertResponse getAlertById(Long alertId) {

        return mapToResponse(getOperationalAlertEntity(alertId));
    }

    public ResourceShortageAlertResponse markAlertAsViewed(
            Long alertId,
            String authenticatedUsername) {

        String auditName =
                getAuthenticatedUserName(authenticatedUsername);

        ResourceShortageAlert alert =
                getOperationalAlertEntity(alertId);

        if (ResourceShortageAlert.RESOLVED.equals(
                alert.getAlertStatus())) {

            throw new IllegalArgumentException(
                    "Resolved alerts cannot be marked as newly viewed");
        }

        boolean statusChanged = false;
        String previousStatus = alert.getAlertStatus();
        if (alert.getViewedAt() == null) {

            alert.setViewedBy(auditName);
            alert.setViewedAt(LocalDateTime.now());

            if (ResourceShortageAlert.NEW.equals(
                    alert.getAlertStatus())) {

                alert.setAlertStatus(ResourceShortageAlert.VIEWED);
                statusChanged = true;
            }
        }

        ResourceShortageAlert saved = alertRepository.save(alert);
        if (statusChanged || saved.getViewedBy() != null) {
            AppUser actorUser = appUserRepository.findByUsernameIgnoreCase(authenticatedUsername).orElse(null);
            String actorRole = actorUser != null && actorUser.getRole() != null ? actorUser.getRole().name() : "USER";
            auditEventService.recordEvent("SHORTAGE_ALERT", saved.getId(), "ALERT_VIEWED",
                    previousStatus, saved.getAlertStatus(), auditName, actorRole, null,
                    "Alert acknowledged/viewed by " + auditName, null);
        }
        return mapToResponse(saved);
    }

    public ResourceShortageAlertResponse recordAction(
            Long alertId,
            AlertActionRequest request,
            String authenticatedUsername) {

        validateActionRequest(request);

        String auditName =
                getAuthenticatedUserName(authenticatedUsername);

        ResourceShortageAlert alert =
                getOperationalAlertEntity(alertId);

        if (ResourceShortageAlert.RESOLVED.equals(
                alert.getAlertStatus())) {

            throw new IllegalArgumentException(
                    "Cannot record an action on a resolved alert");
        }

        if (alert.getViewedAt() == null) {
            throw new IllegalArgumentException(
                    "Administrator must view the alert before recording an action");
        }

        String previousStatus = alert.getAlertStatus();
        alert.setActionTakenBy(auditName);
        alert.setActionTakenAt(LocalDateTime.now());
        alert.setActionRemarks(request.getRemarks().trim());
        alert.setAlertStatus(ResourceShortageAlert.IN_PROGRESS);

        ResourceShortageAlert saved = alertRepository.save(alert);
        AppUser actorUser = appUserRepository.findByUsernameIgnoreCase(authenticatedUsername).orElse(null);
        String actorRole = actorUser != null && actorUser.getRole() != null ? actorUser.getRole().name() : "USER";
        auditEventService.recordEvent("SHORTAGE_ALERT", saved.getId(), "ALERT_ACTION_RECORDED",
                previousStatus, saved.getAlertStatus(), auditName, actorRole, null,
                request.getRemarks().trim(), null);
        return mapToResponse(saved);
    }

    public ResourceShortageAlertResponse resolveAlert(
            Long alertId,
            AlertActionRequest request,
            String authenticatedUsername) {

        validateActionRequest(request);

        String auditName =
                getAuthenticatedUserName(authenticatedUsername);

        ResourceShortageAlert alert =
                getOperationalAlertEntity(alertId);

        if (ResourceShortageAlert.RESOLVED.equals(
                alert.getAlertStatus())) {

            throw new IllegalArgumentException(
                    "Alert is already resolved");
        }

        if (alert.getActionTakenAt() == null) {
            throw new IllegalArgumentException(
                    "Record a corrective action before resolving the alert");
        }

        String previousStatus = alert.getAlertStatus();
        alert.setResolvedBy(auditName);
        alert.setResolvedAt(LocalDateTime.now());
        alert.setActionRemarks(request.getRemarks().trim());
        alert.setAlertStatus(ResourceShortageAlert.RESOLVED);

        ResourceShortageAlert saved = alertRepository.save(alert);
        AppUser actorUser = appUserRepository.findByUsernameIgnoreCase(authenticatedUsername).orElse(null);
        String actorRole = actorUser != null && actorUser.getRole() != null ? actorUser.getRole().name() : "USER";
        auditEventService.recordEvent("SHORTAGE_ALERT", saved.getId(), "ALERT_RESOLVED",
                previousStatus, saved.getAlertStatus(), auditName, actorRole, null,
                request.getRemarks().trim(), null);
        return mapToResponse(saved);
    }

    private ResourceShortageAlert getOperationalAlertEntity(
            Long alertId) {

        if (alertId == null || alertId <= 0) {
            throw new IllegalArgumentException(
                    "A valid alert ID is required");
        }

        return alertRepository
                .findByIdAndDatasetMode(alertId, OPERATIONAL_MODE)
                .orElseThrow(() ->
                        new IllegalArgumentException("Alert not found"));
    }

    private String getAuthenticatedUserName(String username) {

        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException(
                    "Authenticated user identity is missing");
        }

        AppUser user = appUserRepository
                .findByUsernameIgnoreCase(username)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Authenticated user was not found"));

        if (!user.isEnabled()) {
            throw new IllegalArgumentException(
                    "This user account is disabled");
        }

        if (user.getFullName() == null
                || user.getFullName().isBlank()) {

            return user.getUsername();
        }

        return user.getFullName().trim();
    }

    private void validateActionRequest(AlertActionRequest request) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "Action request is required");
        }

        if (request.getRemarks() == null
                || request.getRemarks().isBlank()) {

            throw new IllegalArgumentException(
                    "Action remarks are required");
        }

        if (request.getRemarks().trim().length() > 1000) {
            throw new IllegalArgumentException(
                    "Action remarks cannot exceed 1000 characters");
        }
    }

    private String normalizeStatus(String status) {

        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException(
                    "Alert status is required");
        }

        String normalized =
                status.trim().toUpperCase(Locale.ROOT);

        if (!List.of(
                ResourceShortageAlert.NEW,
                ResourceShortageAlert.VIEWED,
                ResourceShortageAlert.IN_PROGRESS,
                ResourceShortageAlert.RESOLVED
        ).contains(normalized)) {

            throw new IllegalArgumentException(
                    "Invalid alert status");
        }

        return normalized;
    }

    private ResourceShortageAlertResponse mapToResponse(
            ResourceShortageAlert alert) {

        Resource resource = alert.getResource();

        String departmentName = null;
        String departmentCode = null;

        if (resource != null && resource.getDepartment() != null) {
            departmentName =
                    resource.getDepartment().getDepartmentName();

            departmentCode =
                    resource.getDepartment().getDepartmentCode();
        }

        return new ResourceShortageAlertResponse(
                alert.getId(),
                resource == null ? null : resource.getId(),
                resource == null ? null : resource.getResourceName(),
                resource == null ? null : resource.getResourceCode(),
                departmentName,
                departmentCode,
                alert.getAlertKey(),
                alert.getDatasetMode(),
                alert.getAlertType(),
                alert.getSeverity(),
                alert.getMessage(),
                alert.getPredictedShortageDate(),
                alert.getPredictedAvailableQuantity(),
                alert.getAvailabilityPercentage(),
                alert.getSafetyThresholdPercentage(),
                alert.getAlertStatus(),
                alert.getViewedBy(),
                alert.getViewedAt(),
                alert.getActionTakenBy(),
                alert.getActionTakenAt(),
                alert.getActionRemarks(),
                alert.getResolvedBy(),
                alert.getResolvedAt(),
                alert.getCreatedAt(),
                alert.getUpdatedAt(),
                alert.getProvenanceStatus(),
                alert.getQuarantined(),
                alert.getProvenanceNotes()
        );
    }
}