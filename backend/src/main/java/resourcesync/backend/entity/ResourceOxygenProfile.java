package resourcesync.backend.entity;

import resourcesync.backend.enums.OxygenAssetType;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "resource_oxygen_profiles")
public class ResourceOxygenProfile {

    @Id
    @Column(name = "resource_id")
    private Long resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "oxygen_asset_type", nullable = false, length = 40)
    private OxygenAssetType oxygenAssetType;

    @Column(name = "cylinder_size_code", length = 40)
    private String cylinderSizeCode;

    @Column(name = "gas_volume_per_cylinder_m3")
    private Double gasVolumePerCylinderM3;

    @Column(name = "storage_capacity")
    private Double storageCapacity;

    @Column(name = "rated_flow_capacity")
    private Double ratedFlowCapacity;

    @Column(name = "capacity_verified_by", length = 100)
    private String capacityVerifiedBy;

    @Column(name = "capacity_verified_at")
    private LocalDateTime capacityVerifiedAt;

    @Column(name = "capacity_verification_remarks", length = 500)
    private String capacityVerificationRemarks;

    @Column(name = "canonical_unit", nullable = false, length = 30)
    private String canonicalUnit;

    @Column(name = "flow_unit", length = 30)
    private String flowUnit;

    @Column(name = "supplier_name", length = 150)
    private String supplierName;

    @Column(name = "nominal_lead_time_days")
    private Double nominalLeadTimeDays;

    @Column(name = "safety_reserve_quantity")
    private Double safetyReserveQuantity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getResourceId() { return resourceId; }
    public void setResourceId(Long resourceId) { this.resourceId = resourceId; }
    public OxygenAssetType getOxygenAssetType() { return oxygenAssetType; }
    public void setOxygenAssetType(OxygenAssetType oxygenAssetType) { this.oxygenAssetType = oxygenAssetType; }
    public String getCylinderSizeCode() { return cylinderSizeCode; }
    public void setCylinderSizeCode(String cylinderSizeCode) { this.cylinderSizeCode = cylinderSizeCode; }
    public Double getGasVolumePerCylinderM3() { return gasVolumePerCylinderM3; }
    public void setGasVolumePerCylinderM3(Double gasVolumePerCylinderM3) { this.gasVolumePerCylinderM3 = gasVolumePerCylinderM3; }
    public Double getStorageCapacity() { return storageCapacity; }
    public void setStorageCapacity(Double storageCapacity) { this.storageCapacity = storageCapacity; }
    public Double getRatedFlowCapacity() { return ratedFlowCapacity; }
    public void setRatedFlowCapacity(Double ratedFlowCapacity) { this.ratedFlowCapacity = ratedFlowCapacity; }
    public String getCapacityVerifiedBy() { return capacityVerifiedBy; }
    public void setCapacityVerifiedBy(String capacityVerifiedBy) { this.capacityVerifiedBy = capacityVerifiedBy; }
    public LocalDateTime getCapacityVerifiedAt() { return capacityVerifiedAt; }
    public void setCapacityVerifiedAt(LocalDateTime capacityVerifiedAt) { this.capacityVerifiedAt = capacityVerifiedAt; }
    public String getCapacityVerificationRemarks() { return capacityVerificationRemarks; }
    public void setCapacityVerificationRemarks(String capacityVerificationRemarks) { this.capacityVerificationRemarks = capacityVerificationRemarks; }
    public String getCanonicalUnit() { return canonicalUnit; }
    public void setCanonicalUnit(String canonicalUnit) { this.canonicalUnit = canonicalUnit; }
    public String getFlowUnit() { return flowUnit; }
    public void setFlowUnit(String flowUnit) { this.flowUnit = flowUnit; }
    public String getSupplierName() { return supplierName; }
    public void setSupplierName(String supplierName) { this.supplierName = supplierName; }
    public Double getNominalLeadTimeDays() { return nominalLeadTimeDays; }
    public void setNominalLeadTimeDays(Double nominalLeadTimeDays) { this.nominalLeadTimeDays = nominalLeadTimeDays; }
    public Double getSafetyReserveQuantity() { return safetyReserveQuantity; }
    public void setSafetyReserveQuantity(Double safetyReserveQuantity) { this.safetyReserveQuantity = safetyReserveQuantity; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
