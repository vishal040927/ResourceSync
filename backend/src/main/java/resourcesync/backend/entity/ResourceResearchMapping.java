package resourcesync.backend.entity;

import resourcesync.backend.enums.ResearchMappingStatus;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "resource_research_mappings")
public class ResourceResearchMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "research_category_code", nullable = false, length = 40)
    private String researchCategoryCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 30)
    private ResearchMappingStatus approvalStatus = ResearchMappingStatus.PENDING_APPROVAL;

    @Column(name = "equivalence_rationale", nullable = false, length = 1000)
    private String equivalenceRationale;

    @Column(name = "clinical_attested_by", length = 100)
    private String clinicalAttestedBy;

    @Column(name = "clinical_attested_role", length = 40)
    private String clinicalAttestedRole;

    @Column(name = "clinical_attested_at")
    private LocalDateTime clinicalAttestedAt;

    @Column(name = "clinical_attestation_notes", length = 1000)
    private String clinicalAttestationNotes;

    @Column(name = "admin_approved_by", length = 100)
    private String adminApprovedBy;

    @Column(name = "admin_approved_at")
    private LocalDateTime adminApprovedAt;

    @Column(name = "admin_remarks", length = 500)
    private String adminRemarks;

    @Column(name = "expires_at", nullable = false)
    private LocalDate expiresAt;

    @Column(name = "active", nullable = false)
    private Boolean active = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
        if (approvalStatus == null) {
            approvalStatus = ResearchMappingStatus.PENDING_APPROVAL;
        }
        if (active == null) {
            active = false;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Resource getResource() { return resource; }
    public void setResource(Resource resource) { this.resource = resource; }
    public String getResearchCategoryCode() { return researchCategoryCode; }
    public void setResearchCategoryCode(String researchCategoryCode) { this.researchCategoryCode = researchCategoryCode; }
    public ResearchMappingStatus getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(ResearchMappingStatus approvalStatus) { this.approvalStatus = approvalStatus; }
    public String getEquivalenceRationale() { return equivalenceRationale; }
    public void setEquivalenceRationale(String equivalenceRationale) { this.equivalenceRationale = equivalenceRationale; }
    public String getClinicalAttestedBy() { return clinicalAttestedBy; }
    public void setClinicalAttestedBy(String clinicalAttestedBy) { this.clinicalAttestedBy = clinicalAttestedBy; }
    public String getClinicalAttestedRole() { return clinicalAttestedRole; }
    public void setClinicalAttestedRole(String clinicalAttestedRole) { this.clinicalAttestedRole = clinicalAttestedRole; }
    public LocalDateTime getClinicalAttestedAt() { return clinicalAttestedAt; }
    public void setClinicalAttestedAt(LocalDateTime clinicalAttestedAt) { this.clinicalAttestedAt = clinicalAttestedAt; }
    public String getClinicalAttestationNotes() { return clinicalAttestationNotes; }
    public void setClinicalAttestationNotes(String clinicalAttestationNotes) { this.clinicalAttestationNotes = clinicalAttestationNotes; }
    public String getAdminApprovedBy() { return adminApprovedBy; }
    public void setAdminApprovedBy(String adminApprovedBy) { this.adminApprovedBy = adminApprovedBy; }
    public LocalDateTime getAdminApprovedAt() { return adminApprovedAt; }
    public void setAdminApprovedAt(LocalDateTime adminApprovedAt) { this.adminApprovedAt = adminApprovedAt; }
    public String getAdminRemarks() { return adminRemarks; }
    public void setAdminRemarks(String adminRemarks) { this.adminRemarks = adminRemarks; }
    public LocalDate getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDate expiresAt) { this.expiresAt = expiresAt; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
