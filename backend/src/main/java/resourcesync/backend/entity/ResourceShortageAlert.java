package resourcesync.backend.entity;

import jakarta.persistence.*;
import resourcesync.backend.enums.ProvenanceStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "resource_shortage_alerts",
    indexes = {
        @Index(name = "idx_alert_resource", columnList = "resource_id"),
        @Index(name = "idx_alert_status", columnList = "alert_status"),
        @Index(name = "idx_alert_created_at", columnList = "created_at"),
        @Index(name = "idx_alert_dataset_mode", columnList = "dataset_mode")
    },
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_alert_key",
            columnNames = "alert_key"
        )
    }
)
public class ResourceShortageAlert {

    public static final String NEW = "NEW";
    public static final String VIEWED = "VIEWED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String RESOLVED = "RESOLVED";

    public static final String SYNTHETIC_EXPERIMENT = "SYNTHETIC_EXPERIMENT";
    public static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "alert_key", nullable = false, unique = true, length = 150)
    private String alertKey;

    @Column(name = "dataset_mode", nullable = false, length = 30)
    private String datasetMode;

    @Column(name = "alert_type", nullable = false, length = 50)
    private String alertType;

    @Column(name = "severity", nullable = false, length = 20)
    private String severity;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "predicted_shortage_date")
    private LocalDate predictedShortageDate;

    @Column(name = "predicted_available_quantity")
    private Double predictedAvailableQuantity;

    @Column(name = "availability_percentage")
    private Double availabilityPercentage;

    @Column(name = "safety_threshold_percentage")
    private Double safetyThresholdPercentage;

    @Column(name = "alert_status", nullable = false, length = 20)
    private String alertStatus = NEW;

    @Column(name = "viewed_by", length = 100)
    private String viewedBy;

    @Column(name = "viewed_at")
    private LocalDateTime viewedAt;

    @Column(name = "action_taken_by", length = 100)
    private String actionTakenBy;

    @Column(name = "action_taken_at")
    private LocalDateTime actionTakenAt;

    @Column(name = "action_remarks", length = 1000)
    private String actionRemarks;

    @Column(name = "resolved_by", length = 100)
    private String resolvedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "provenance_status", nullable = false, length = 30)
    private ProvenanceStatus provenanceStatus = ProvenanceStatus.UNVERIFIED_PENDING_REVIEW;

    @Column(name = "quarantined", nullable = false)
    private Boolean quarantined = false;

    @Column(name = "provenance_notes", length = 1000)
    private String provenanceNotes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        if (createdAt == null) {
            createdAt = now;
        }

        updatedAt = now;

        if (alertStatus == null || alertStatus.isBlank()) {
            alertStatus = NEW;
        }

        if (datasetMode != null) {
            datasetMode = datasetMode.trim().toUpperCase();
        }

        if (provenanceStatus == null) {
            provenanceStatus = ProvenanceStatus.UNVERIFIED_PENDING_REVIEW;
        }

        if (quarantined == null) {
            quarantined = false;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Resource getResource() {
        return resource;
    }

    public void setResource(Resource resource) {
        this.resource = resource;
    }

    public String getAlertKey() {
        return alertKey;
    }

    public void setAlertKey(String alertKey) {
        this.alertKey = alertKey;
    }

    public String getDatasetMode() {
        return datasetMode;
    }

    public void setDatasetMode(String datasetMode) {
        this.datasetMode = datasetMode;
    }

    public String getAlertType() {
        return alertType;
    }

    public void setAlertType(String alertType) {
        this.alertType = alertType;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public LocalDate getPredictedShortageDate() {
        return predictedShortageDate;
    }

    public void setPredictedShortageDate(LocalDate predictedShortageDate) {
        this.predictedShortageDate = predictedShortageDate;
    }

    public Double getPredictedAvailableQuantity() {
        return predictedAvailableQuantity;
    }

    public void setPredictedAvailableQuantity(Double predictedAvailableQuantity) {
        this.predictedAvailableQuantity = predictedAvailableQuantity;
    }

    public Double getAvailabilityPercentage() {
        return availabilityPercentage;
    }

    public void setAvailabilityPercentage(Double availabilityPercentage) {
        this.availabilityPercentage = availabilityPercentage;
    }

    public Double getSafetyThresholdPercentage() {
        return safetyThresholdPercentage;
    }

    public void setSafetyThresholdPercentage(Double safetyThresholdPercentage) {
        this.safetyThresholdPercentage = safetyThresholdPercentage;
    }

    public String getAlertStatus() {
        return alertStatus;
    }

    public void setAlertStatus(String alertStatus) {
        this.alertStatus = alertStatus;
    }

    public String getViewedBy() {
        return viewedBy;
    }

    public void setViewedBy(String viewedBy) {
        this.viewedBy = viewedBy;
    }

    public LocalDateTime getViewedAt() {
        return viewedAt;
    }

    public void setViewedAt(LocalDateTime viewedAt) {
        this.viewedAt = viewedAt;
    }

    public String getActionTakenBy() {
        return actionTakenBy;
    }

    public void setActionTakenBy(String actionTakenBy) {
        this.actionTakenBy = actionTakenBy;
    }

    public LocalDateTime getActionTakenAt() {
        return actionTakenAt;
    }

    public void setActionTakenAt(LocalDateTime actionTakenAt) {
        this.actionTakenAt = actionTakenAt;
    }

    public String getActionRemarks() {
        return actionRemarks;
    }

    public void setActionRemarks(String actionRemarks) {
        this.actionRemarks = actionRemarks;
    }

    public String getResolvedBy() {
        return resolvedBy;
    }

    public void setResolvedBy(String resolvedBy) {
        this.resolvedBy = resolvedBy;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public ProvenanceStatus getProvenanceStatus() {
        return provenanceStatus;
    }

    public void setProvenanceStatus(ProvenanceStatus provenanceStatus) {
        this.provenanceStatus = provenanceStatus;
    }

    public Boolean getQuarantined() {
        return quarantined;
    }

    public void setQuarantined(Boolean quarantined) {
        this.quarantined = quarantined;
    }

    public String getProvenanceNotes() {
        return provenanceNotes;
    }

    public void setProvenanceNotes(String provenanceNotes) {
        this.provenanceNotes = provenanceNotes;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}