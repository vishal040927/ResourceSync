package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "resource_medicine_profiles")
public class ResourceMedicineProfile {

    @Id
    @Column(name = "resource_id")
    private Long resourceId;

    @Column(name = "medicine_code", nullable = false, length = 60)
    private String medicineCode;

    @Column(name = "external_standard_code", length = 60)
    private String externalStandardCode;

    @Column(name = "external_code_system", length = 40)
    private String externalCodeSystem;

    @Column(name = "generic_name", nullable = false, length = 150)
    private String genericName;

    @Column(name = "brand_name", length = 150)
    private String brandName;

    @Column(name = "strength", nullable = false, length = 60)
    private String strength;

    @Column(name = "formulation", nullable = false, length = 60)
    private String formulation;

    @Column(name = "route_of_administration", length = 40)
    private String routeOfAdministration;

    @Column(name = "canonical_unit", nullable = false, length = 30)
    private String canonicalUnit;

    @Column(name = "pack_size")
    private Integer packSize;

    @Column(name = "storage_requirement", length = 40)
    private String storageRequirement;

    @Column(name = "nominal_lead_time_days")
    private Double nominalLeadTimeDays;

    @Column(name = "criticality_tier", length = 30)
    private String criticalityTier;

    @Column(name = "max_storage_capacity")
    private Double maxStorageCapacity;

    @Column(name = "capacity_verified_by", length = 100)
    private String capacityVerifiedBy;

    @Column(name = "capacity_verified_at")
    private LocalDateTime capacityVerifiedAt;

    @Column(name = "capacity_verification_remarks", length = 500)
    private String capacityVerificationRemarks;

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
    public String getMedicineCode() { return medicineCode; }
    public void setMedicineCode(String medicineCode) { this.medicineCode = medicineCode; }
    public String getExternalStandardCode() { return externalStandardCode; }
    public void setExternalStandardCode(String externalStandardCode) { this.externalStandardCode = externalStandardCode; }
    public String getExternalCodeSystem() { return externalCodeSystem; }
    public void setExternalCodeSystem(String externalCodeSystem) { this.externalCodeSystem = externalCodeSystem; }
    public String getGenericName() { return genericName; }
    public void setGenericName(String genericName) { this.genericName = genericName; }
    public String getBrandName() { return brandName; }
    public void setBrandName(String brandName) { this.brandName = brandName; }
    public String getStrength() { return strength; }
    public void setStrength(String strength) { this.strength = strength; }
    public String getFormulation() { return formulation; }
    public void setFormulation(String formulation) { this.formulation = formulation; }
    public String getRouteOfAdministration() { return routeOfAdministration; }
    public void setRouteOfAdministration(String routeOfAdministration) { this.routeOfAdministration = routeOfAdministration; }
    public String getCanonicalUnit() { return canonicalUnit; }
    public void setCanonicalUnit(String canonicalUnit) { this.canonicalUnit = canonicalUnit; }
    public Integer getPackSize() { return packSize; }
    public void setPackSize(Integer packSize) { this.packSize = packSize; }
    public String getStorageRequirement() { return storageRequirement; }
    public void setStorageRequirement(String storageRequirement) { this.storageRequirement = storageRequirement; }
    public Double getNominalLeadTimeDays() { return nominalLeadTimeDays; }
    public void setNominalLeadTimeDays(Double nominalLeadTimeDays) { this.nominalLeadTimeDays = nominalLeadTimeDays; }
    public String getCriticalityTier() { return criticalityTier; }
    public void setCriticalityTier(String criticalityTier) { this.criticalityTier = criticalityTier; }
    public Double getMaxStorageCapacity() { return maxStorageCapacity; }
    public void setMaxStorageCapacity(Double maxStorageCapacity) { this.maxStorageCapacity = maxStorageCapacity; }
    public String getCapacityVerifiedBy() { return capacityVerifiedBy; }
    public void setCapacityVerifiedBy(String capacityVerifiedBy) { this.capacityVerifiedBy = capacityVerifiedBy; }
    public LocalDateTime getCapacityVerifiedAt() { return capacityVerifiedAt; }
    public void setCapacityVerifiedAt(LocalDateTime capacityVerifiedAt) { this.capacityVerifiedAt = capacityVerifiedAt; }
    public String getCapacityVerificationRemarks() { return capacityVerificationRemarks; }
    public void setCapacityVerificationRemarks(String capacityVerificationRemarks) { this.capacityVerificationRemarks = capacityVerificationRemarks; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
