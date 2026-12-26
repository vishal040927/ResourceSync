
package resourcesync.backend.dto.response;

import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;

import java.time.LocalDateTime;

public class ResourceResponse {

    private Long id;
    private String resourceName;
    private String resourceCode;
    private String description;
    private String unitOfMeasurement;
    private Long departmentId;
    private String departmentName;
    private Long categoryId;
    private String categoryName;
    private Double safetyThresholdPercentage;
    private Boolean active;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private AssetClass assetClass;
    private ProvenanceStatus provenanceStatus;
    private Boolean quarantined;
    private String provenanceNotes;

    public ResourceResponse(
            Long id,
            String resourceName,
            String resourceCode,
            String description,
            String unitOfMeasurement,
            Long departmentId,
            String departmentName,
            Long categoryId,
            String categoryName,
            Double safetyThresholdPercentage,
            Boolean active,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
        this(id, resourceName, resourceCode, description, unitOfMeasurement,
                departmentId, departmentName, categoryId, categoryName,
                safetyThresholdPercentage, active, createdAt, updatedAt, null);
    }

    public ResourceResponse(
            Long id,
            String resourceName,
            String resourceCode,
            String description,
            String unitOfMeasurement,
            Long departmentId,
            String departmentName,
            Long categoryId,
            String categoryName,
            Double safetyThresholdPercentage,
            Boolean active,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            AssetClass assetClass
    ) {
        this(id, resourceName, resourceCode, description, unitOfMeasurement,
                departmentId, departmentName, categoryId, categoryName,
                safetyThresholdPercentage, active, createdAt, updatedAt, assetClass,
                null, false, null);
    }

    public ResourceResponse(
            Long id,
            String resourceName,
            String resourceCode,
            String description,
            String unitOfMeasurement,
            Long departmentId,
            String departmentName,
            Long categoryId,
            String categoryName,
            Double safetyThresholdPercentage,
            Boolean active,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            AssetClass assetClass,
            ProvenanceStatus provenanceStatus,
            Boolean quarantined,
            String provenanceNotes
    ) {
        this.id = id;
        this.resourceName = resourceName;
        this.resourceCode = resourceCode;
        this.description = description;
        this.unitOfMeasurement = unitOfMeasurement;
        this.departmentId = departmentId;
        this.departmentName = departmentName;
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.safetyThresholdPercentage = safetyThresholdPercentage;
        this.active = active;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.assetClass = assetClass;
        this.provenanceStatus = provenanceStatus;
        this.quarantined = quarantined;
        this.provenanceNotes = provenanceNotes;
    }

    public Long getId() {
        return id;
    }

    public String getResourceName() {
        return resourceName;
    }

    public String getResourceCode() {
        return resourceCode;
    }

    public String getDescription() {
        return description;
    }

    public String getUnitOfMeasurement() {
        return unitOfMeasurement;
    }

    public Long getDepartmentId() {
        return departmentId;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public Double getSafetyThresholdPercentage() {
        return safetyThresholdPercentage;
    }

    public Boolean getActive() {
        return active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public AssetClass getAssetClass() {
        return assetClass;
    }

    public ProvenanceStatus getProvenanceStatus() {
        return provenanceStatus;
    }

    public Boolean getQuarantined() {
        return quarantined;
    }

    public String getProvenanceNotes() {
        return provenanceNotes;
    }
}
