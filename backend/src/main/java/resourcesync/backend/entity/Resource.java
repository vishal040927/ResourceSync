
package resourcesync.backend.entity;

import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "resources",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_department_resource_code",
            columnNames = {"department_id", "resource_code"}
        )
    },
    indexes = {
        @Index(name = "idx_resource_department", columnList = "department_id"),
        @Index(name = "idx_resource_category", columnList = "category_id")
    }
)
public class Resource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resource_name", nullable = false, length = 150)
    private String resourceName;

    @Column(name = "resource_code", nullable = false, length = 50)
    private String resourceCode;

    @Column(length = 500)
    private String description;

    @Column(name = "unit_of_measurement", nullable = false, length = 30)
    private String unitOfMeasurement;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 20)
    private AssetClass assetClass;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private ResourceCategory category;

    @Column(name = "safety_threshold_percentage", nullable = false)
    private Double safetyThresholdPercentage = 20.0;

    @Column(nullable = false)
    private Boolean active = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "provenance_status", nullable = false, length = 30)
    private ProvenanceStatus provenanceStatus = ProvenanceStatus.UNVERIFIED_PENDING_REVIEW;

    @Column(name = "quarantined", nullable = false)
    private Boolean quarantined = false;

    @Column(name = "provenance_notes", length = 1000)
    private String provenanceNotes;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;

        if (safetyThresholdPercentage == null) {
            safetyThresholdPercentage = 20.0;
        }

        if (assetClass == null) {
            throw new IllegalStateException("Resource assetClass is required");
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

    public void setId(Long id) {
        this.id = id;
    }

    public String getResourceName() {
        return resourceName;
    }

    public void setResourceName(String resourceName) {
        this.resourceName = resourceName;
    }

    public String getResourceCode() {
        return resourceCode;
    }

    public void setResourceCode(String resourceCode) {
        this.resourceCode = resourceCode;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getUnitOfMeasurement() {
        return unitOfMeasurement;
    }

    public void setUnitOfMeasurement(String unitOfMeasurement) {
        this.unitOfMeasurement = unitOfMeasurement;
    }

    public AssetClass getAssetClass() {
        return assetClass;
    }

    public void setAssetClass(AssetClass assetClass) {
        this.assetClass = assetClass;
    }

    public Department getDepartment() {
        return department;
    }

    public void setDepartment(Department department) {
        this.department = department;
    }

    public ResourceCategory getCategory() {
        return category;
    }

    public void setCategory(ResourceCategory category) {
        this.category = category;
    }

    public Double getSafetyThresholdPercentage() {
        return safetyThresholdPercentage;
    }

    public void setSafetyThresholdPercentage(
            Double safetyThresholdPercentage) {
        this.safetyThresholdPercentage = safetyThresholdPercentage;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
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
