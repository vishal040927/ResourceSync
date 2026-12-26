package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "redistribution_recommendations")
public class RedistributionRecommendation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_resource_id", nullable = false)
    private Resource sourceResource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_resource_id", nullable = false)
    private Resource destinationResource;

    @Column(name = "source_department_code", nullable = false, length = 50)
    private String sourceDepartmentCode;

    @Column(name = "destination_department_code", nullable = false, length = 50)
    private String destinationDepartmentCode;

    @Column(name = "unit_of_measurement", nullable = false, length = 30)
    private String unitOfMeasurement;

    @Column(name = "proposed_quantity", nullable = false)
    private Double proposedQuantity;

    @Column(name = "source_available_before", nullable = false)
    private Double sourceAvailableBefore;

    @Column(name = "source_safety_reserve", nullable = false)
    private Double sourceSafetyReserve;

    @Column(name = "source_available_after", nullable = false)
    private Double sourceAvailableAfter;

    @Column(name = "destination_available_before", nullable = false)
    private Double destinationAvailableBefore;

    @Column(name = "destination_available_after", nullable = false)
    private Double destinationAvailableAfter;

    @Column(name = "destination_shortage_gap", nullable = false)
    private Double destinationShortageGap;

    @Column(name = "compatibility_verified", nullable = false)
    private Boolean compatibilityVerified = false;

    @Column(name = "staffing_constraint_status", nullable = false, length = 40)
    private String staffingConstraintStatus;

    @Column(name = "equipment_constraint_status", nullable = false, length = 40)
    private String equipmentConstraintStatus;

    @Column(name = "evidence_json", nullable = false, columnDefinition = "TEXT")
    private String evidenceJson;

    @Column(name = "assumptions_text", nullable = false, length = 1000)
    private String assumptionsText;

    @Column(name = "explanation", nullable = false, length = 1000)
    private String explanation;

    @Column(name = "approval_status", nullable = false, length = 30)
    private String approvalStatus = "PENDING_APPROVAL";

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "reviewed_by", length = 100)
    private String reviewedBy;

    @Column(name = "reviewed_role", length = 40)
    private String reviewedRole;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_remarks", length = 500)
    private String reviewRemarks;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        if (approvalStatus == null || approvalStatus.isBlank()) {
            approvalStatus = "PENDING_APPROVAL";
        }
        if (compatibilityVerified == null) compatibilityVerified = false;
    }

    public Long getId() { return id; }
    public Resource getSourceResource() { return sourceResource; }
    public void setSourceResource(Resource sourceResource) { this.sourceResource = sourceResource; }
    public Resource getDestinationResource() { return destinationResource; }
    public void setDestinationResource(Resource destinationResource) { this.destinationResource = destinationResource; }
    public String getSourceDepartmentCode() { return sourceDepartmentCode; }
    public void setSourceDepartmentCode(String sourceDepartmentCode) { this.sourceDepartmentCode = sourceDepartmentCode; }
    public String getDestinationDepartmentCode() { return destinationDepartmentCode; }
    public void setDestinationDepartmentCode(String destinationDepartmentCode) { this.destinationDepartmentCode = destinationDepartmentCode; }
    public String getUnitOfMeasurement() { return unitOfMeasurement; }
    public void setUnitOfMeasurement(String unitOfMeasurement) { this.unitOfMeasurement = unitOfMeasurement; }
    public Double getProposedQuantity() { return proposedQuantity; }
    public void setProposedQuantity(Double proposedQuantity) { this.proposedQuantity = proposedQuantity; }
    public Double getSourceAvailableBefore() { return sourceAvailableBefore; }
    public void setSourceAvailableBefore(Double sourceAvailableBefore) { this.sourceAvailableBefore = sourceAvailableBefore; }
    public Double getSourceSafetyReserve() { return sourceSafetyReserve; }
    public void setSourceSafetyReserve(Double sourceSafetyReserve) { this.sourceSafetyReserve = sourceSafetyReserve; }
    public Double getSourceAvailableAfter() { return sourceAvailableAfter; }
    public void setSourceAvailableAfter(Double sourceAvailableAfter) { this.sourceAvailableAfter = sourceAvailableAfter; }
    public Double getDestinationAvailableBefore() { return destinationAvailableBefore; }
    public void setDestinationAvailableBefore(Double destinationAvailableBefore) { this.destinationAvailableBefore = destinationAvailableBefore; }
    public Double getDestinationAvailableAfter() { return destinationAvailableAfter; }
    public void setDestinationAvailableAfter(Double destinationAvailableAfter) { this.destinationAvailableAfter = destinationAvailableAfter; }
    public Double getDestinationShortageGap() { return destinationShortageGap; }
    public void setDestinationShortageGap(Double destinationShortageGap) { this.destinationShortageGap = destinationShortageGap; }
    public Boolean getCompatibilityVerified() { return compatibilityVerified; }
    public void setCompatibilityVerified(Boolean compatibilityVerified) { this.compatibilityVerified = compatibilityVerified; }
    public String getStaffingConstraintStatus() { return staffingConstraintStatus; }
    public void setStaffingConstraintStatus(String staffingConstraintStatus) { this.staffingConstraintStatus = staffingConstraintStatus; }
    public String getEquipmentConstraintStatus() { return equipmentConstraintStatus; }
    public void setEquipmentConstraintStatus(String equipmentConstraintStatus) { this.equipmentConstraintStatus = equipmentConstraintStatus; }
    public String getEvidenceJson() { return evidenceJson; }
    public void setEvidenceJson(String evidenceJson) { this.evidenceJson = evidenceJson; }
    public String getAssumptionsText() { return assumptionsText; }
    public void setAssumptionsText(String assumptionsText) { this.assumptionsText = assumptionsText; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public String getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(String approvalStatus) { this.approvalStatus = approvalStatus; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public String getReviewedRole() { return reviewedRole; }
    public void setReviewedRole(String reviewedRole) { this.reviewedRole = reviewedRole; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getReviewRemarks() { return reviewRemarks; }
    public void setReviewRemarks(String reviewRemarks) { this.reviewRemarks = reviewRemarks; }
}
