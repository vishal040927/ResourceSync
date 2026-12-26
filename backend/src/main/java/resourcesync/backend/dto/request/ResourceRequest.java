
package resourcesync.backend.dto.request;

import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class ResourceRequest {

    @NotBlank(message = "Resource name is required")
    @Size(max = 150, message = "Resource name cannot exceed 150 characters")
    private String resourceName;

    @NotBlank(message = "Resource code is required")
    @Size(max = 50, message = "Resource code cannot exceed 50 characters")
    private String resourceCode;

    @Size(max = 500, message = "Description cannot exceed 500 characters")
    private String description;

    @NotBlank(message = "Unit of measurement is required")
    @Size(max = 30, message = "Unit of measurement cannot exceed 30 characters")
    private String unitOfMeasurement;

    @NotNull(message = "Department ID is required")
    private Long departmentId;

    @NotNull(message = "Resource category ID is required")
    private Long categoryId;

    @DecimalMin(value = "0.0", message = "Safety threshold cannot be below 0")
    @DecimalMax(value = "100.0", message = "Safety threshold cannot exceed 100")
    private Double safetyThresholdPercentage;

    private AssetClass assetClass;

    private ProvenanceStatus provenanceStatus;

    public ProvenanceStatus getProvenanceStatus() {
        return provenanceStatus;
    }

    public void setProvenanceStatus(ProvenanceStatus provenanceStatus) {
        this.provenanceStatus = provenanceStatus;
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

    public Long getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(Long departmentId) {
        this.departmentId = departmentId;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public Double getSafetyThresholdPercentage() {
        return safetyThresholdPercentage;
    }

    public void setSafetyThresholdPercentage(
            Double safetyThresholdPercentage) {
        this.safetyThresholdPercentage = safetyThresholdPercentage;
    }

    public AssetClass getAssetClass() {
        return assetClass;
    }

    public void setAssetClass(AssetClass assetClass) {
        this.assetClass = assetClass;
    }
}
