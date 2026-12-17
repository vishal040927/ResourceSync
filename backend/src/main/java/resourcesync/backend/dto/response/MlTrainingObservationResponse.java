
package resourcesync.backend.dto.response;

import java.time.LocalDate;

public class MlTrainingObservationResponse {

    private Long snapshotId;
    private Long resourceId;

    private String resourceName;
    private String resourceCode;
    private String departmentCode;

    private LocalDate snapshotDate;

    private Double totalQuantity;
    private Double availableQuantity;
    private Double inUseQuantity;
    private Double unavailableQuantity;

    private String availabilityStatus;
    private String dataReliability;
    private String dataSource;

    private Double qualityScore;
    private String qualityLevel;

    public MlTrainingObservationResponse(
            Long snapshotId,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String departmentCode,
            LocalDate snapshotDate,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            Double qualityScore,
            String qualityLevel
    ) {
        this.snapshotId = snapshotId;
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.resourceCode = resourceCode;
        this.departmentCode = departmentCode;
        this.snapshotDate = snapshotDate;
        this.totalQuantity = totalQuantity;
        this.availableQuantity = availableQuantity;
        this.inUseQuantity = inUseQuantity;
        this.unavailableQuantity = unavailableQuantity;
        this.availabilityStatus = availabilityStatus;
        this.dataReliability = dataReliability;
        this.dataSource = dataSource;
        this.qualityScore = qualityScore;
        this.qualityLevel = qualityLevel;
    }

    public Long getSnapshotId() {
        return snapshotId;
    }

    public Long getResourceId() {
        return resourceId;
    }

    public String getResourceName() {
        return resourceName;
    }

    public String getResourceCode() {
        return resourceCode;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }

    public LocalDate getSnapshotDate() {
        return snapshotDate;
    }

    public Double getTotalQuantity() {
        return totalQuantity;
    }

    public Double getAvailableQuantity() {
        return availableQuantity;
    }

    public Double getInUseQuantity() {
        return inUseQuantity;
    }

    public Double getUnavailableQuantity() {
        return unavailableQuantity;
    }

    public String getAvailabilityStatus() {
        return availabilityStatus;
    }

    public String getDataReliability() {
        return dataReliability;
    }

    public String getDataSource() {
        return dataSource;
    }

    public Double getQualityScore() {
        return qualityScore;
    }

    public String getQualityLevel() {
        return qualityLevel;
    }
}
