package resourcesync.backend.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import resourcesync.backend.enums.ProvenanceStatus;

public class ResourceShortageAlertResponse {

    private Long id;
    private Long resourceId;
    private String resourceName;
    private String resourceCode;

    private String departmentName;
    private String departmentCode;

    private String alertKey;
    private String datasetMode;
    private String alertType;
    private String severity;
    private String message;

    private LocalDate predictedShortageDate;
    private Double predictedAvailableQuantity;
    private Double availabilityPercentage;
    private Double safetyThresholdPercentage;

    private String alertStatus;

    private String viewedBy;
    private LocalDateTime viewedAt;

    private String actionTakenBy;
    private LocalDateTime actionTakenAt;
    private String actionRemarks;

    private String resolvedBy;
    private LocalDateTime resolvedAt;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private ProvenanceStatus provenanceStatus;
    private Boolean quarantined;
    private String provenanceNotes;

    public ResourceShortageAlertResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String departmentName,
            String departmentCode,
            String alertKey,
            String datasetMode,
            String alertType,
            String severity,
            String message,
            LocalDate predictedShortageDate,
            Double predictedAvailableQuantity,
            Double availabilityPercentage,
            Double safetyThresholdPercentage,
            String alertStatus,
            String viewedBy,
            LocalDateTime viewedAt,
            String actionTakenBy,
            LocalDateTime actionTakenAt,
            String actionRemarks,
            String resolvedBy,
            LocalDateTime resolvedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
        this(id, resourceId, resourceName, resourceCode, departmentName, departmentCode,
                alertKey, datasetMode, alertType, severity, message, predictedShortageDate,
                predictedAvailableQuantity, availabilityPercentage, safetyThresholdPercentage,
                alertStatus, viewedBy, viewedAt, actionTakenBy, actionTakenAt, actionRemarks,
                resolvedBy, resolvedAt, createdAt, updatedAt, null, false, null);
    }

    public ResourceShortageAlertResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String departmentName,
            String departmentCode,
            String alertKey,
            String datasetMode,
            String alertType,
            String severity,
            String message,
            LocalDate predictedShortageDate,
            Double predictedAvailableQuantity,
            Double availabilityPercentage,
            Double safetyThresholdPercentage,
            String alertStatus,
            String viewedBy,
            LocalDateTime viewedAt,
            String actionTakenBy,
            LocalDateTime actionTakenAt,
            String actionRemarks,
            String resolvedBy,
            LocalDateTime resolvedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            ProvenanceStatus provenanceStatus,
            Boolean quarantined,
            String provenanceNotes) {

        this.id = id;
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.resourceCode = resourceCode;
        this.departmentName = departmentName;
        this.departmentCode = departmentCode;
        this.alertKey = alertKey;
        this.datasetMode = datasetMode;
        this.alertType = alertType;
        this.severity = severity;
        this.message = message;
        this.predictedShortageDate = predictedShortageDate;
        this.predictedAvailableQuantity = predictedAvailableQuantity;
        this.availabilityPercentage = availabilityPercentage;
        this.safetyThresholdPercentage = safetyThresholdPercentage;
        this.alertStatus = alertStatus;
        this.viewedBy = viewedBy;
        this.viewedAt = viewedAt;
        this.actionTakenBy = actionTakenBy;
        this.actionTakenAt = actionTakenAt;
        this.actionRemarks = actionRemarks;
        this.resolvedBy = resolvedBy;
        this.resolvedAt = resolvedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.provenanceStatus = provenanceStatus;
        this.quarantined = quarantined;
        this.provenanceNotes = provenanceNotes;
    }

    public Long getId() { return id; }
    public Long getResourceId() { return resourceId; }
    public String getResourceName() { return resourceName; }
    public String getResourceCode() { return resourceCode; }
    public String getDepartmentName() { return departmentName; }
    public String getDepartmentCode() { return departmentCode; }
    public String getAlertKey() { return alertKey; }
    public String getDatasetMode() { return datasetMode; }
    public String getAlertType() { return alertType; }
    public String getSeverity() { return severity; }
    public String getMessage() { return message; }
    public LocalDate getPredictedShortageDate() { return predictedShortageDate; }
    public Double getPredictedAvailableQuantity() { return predictedAvailableQuantity; }
    public Double getAvailabilityPercentage() { return availabilityPercentage; }
    public Double getSafetyThresholdPercentage() { return safetyThresholdPercentage; }
    public String getAlertStatus() { return alertStatus; }
    public String getViewedBy() { return viewedBy; }
    public LocalDateTime getViewedAt() { return viewedAt; }
    public String getActionTakenBy() { return actionTakenBy; }
    public LocalDateTime getActionTakenAt() { return actionTakenAt; }
    public String getActionRemarks() { return actionRemarks; }
    public String getResolvedBy() { return resolvedBy; }
    public LocalDateTime getResolvedAt() { return resolvedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public ProvenanceStatus getProvenanceStatus() { return provenanceStatus; }
    public Boolean getQuarantined() { return quarantined; }
    public String getProvenanceNotes() { return provenanceNotes; }
}