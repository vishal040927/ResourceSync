package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "resource_bed_profiles")
public class ResourceBedProfile {

    public static final String UNSPECIFIED_SUBTYPE = "UNSPECIFIED_PENDING_VERIFICATION";

    @Id
    @Column(name = "resource_id")
    private Long resourceId;

    @Column(name = "bed_subtype", nullable = false, length = 60)
    private String bedSubtype = UNSPECIFIED_SUBTYPE;

    @Column(name = "care_level", length = 40)
    private String careLevel;

    @Column(name = "oxygen_piped_capable")
    private Boolean oxygenPipedCapable;

    @Column(name = "ventilator_equipped_count")
    private Integer ventilatorEquippedCount;

    @Column(name = "verified_physical_capacity")
    private Integer verifiedPhysicalCapacity;

    @Column(name = "capacity_verified_by", length = 100)
    private String capacityVerifiedBy;

    @Column(name = "capacity_verified_at")
    private LocalDateTime capacityVerifiedAt;

    @Column(name = "capacity_verification_remarks", length = 500)
    private String capacityVerificationRemarks;

    @Column(name = "canonical_unit", nullable = false, length = 30)
    private String canonicalUnit = "beds";

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
        if (bedSubtype == null || bedSubtype.isBlank()) {
            bedSubtype = UNSPECIFIED_SUBTYPE;
        }
        if (canonicalUnit == null || canonicalUnit.isBlank()) {
            canonicalUnit = "beds";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getResourceId() { return resourceId; }
    public void setResourceId(Long resourceId) { this.resourceId = resourceId; }
    public String getBedSubtype() { return bedSubtype; }
    public void setBedSubtype(String bedSubtype) { this.bedSubtype = bedSubtype; }
    public String getCareLevel() { return careLevel; }
    public void setCareLevel(String careLevel) { this.careLevel = careLevel; }
    public Boolean getOxygenPipedCapable() { return oxygenPipedCapable; }
    public void setOxygenPipedCapable(Boolean oxygenPipedCapable) { this.oxygenPipedCapable = oxygenPipedCapable; }
    public Integer getVentilatorEquippedCount() { return ventilatorEquippedCount; }
    public void setVentilatorEquippedCount(Integer ventilatorEquippedCount) { this.ventilatorEquippedCount = ventilatorEquippedCount; }
    public Integer getVerifiedPhysicalCapacity() { return verifiedPhysicalCapacity; }
    public void setVerifiedPhysicalCapacity(Integer verifiedPhysicalCapacity) { this.verifiedPhysicalCapacity = verifiedPhysicalCapacity; }
    public String getCapacityVerifiedBy() { return capacityVerifiedBy; }
    public void setCapacityVerifiedBy(String capacityVerifiedBy) { this.capacityVerifiedBy = capacityVerifiedBy; }
    public LocalDateTime getCapacityVerifiedAt() { return capacityVerifiedAt; }
    public void setCapacityVerifiedAt(LocalDateTime capacityVerifiedAt) { this.capacityVerifiedAt = capacityVerifiedAt; }
    public String getCapacityVerificationRemarks() { return capacityVerificationRemarks; }
    public void setCapacityVerificationRemarks(String capacityVerificationRemarks) { this.capacityVerificationRemarks = capacityVerificationRemarks; }
    public String getCanonicalUnit() { return canonicalUnit; }
    public void setCanonicalUnit(String canonicalUnit) { this.canonicalUnit = canonicalUnit; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
