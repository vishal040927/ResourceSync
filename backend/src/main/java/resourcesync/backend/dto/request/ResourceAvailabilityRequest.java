package resourcesync.backend.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public class ResourceAvailabilityRequest {

    @NotNull(message = "Resource ID is required")
    private Long resourceId;

    @NotNull(message = "Observation date is required")
    private LocalDate snapshotDate;

    @NotNull(message = "Total quantity is required")
    @DecimalMin(value = "0.0", message = "Total quantity cannot be negative")
    private Double totalQuantity;

    @NotNull(message = "Available quantity is required")
    @DecimalMin(value = "0.0", message = "Available quantity cannot be negative")
    private Double availableQuantity;

    @NotNull(message = "In-use quantity is required")
    @DecimalMin(value = "0.0", message = "In-use quantity cannot be negative")
    private Double inUseQuantity;

    @NotNull(message = "Unavailable quantity is required")
    @DecimalMin(value = "0.0", message = "Unavailable quantity cannot be negative")
    private Double unavailableQuantity;

    @NotBlank(message = "Availability status is required")
    private String availabilityStatus;

    @NotBlank(message = "Data reliability is required")
    private String dataReliability;

    @Size(max = 150, message = "Data source cannot exceed 150 characters")
    private String dataSource;

    @Size(max = 500, message = "Remarks cannot exceed 500 characters")
    private String remarks;

    public Long getResourceId() {
        return resourceId;
    }

    public void setResourceId(Long resourceId) {
        this.resourceId = resourceId;
    }

    public LocalDate getSnapshotDate() {
        return snapshotDate;
    }

    public void setSnapshotDate(LocalDate snapshotDate) {
        this.snapshotDate = snapshotDate;
    }

    public Double getTotalQuantity() {
        return totalQuantity;
    }

    public void setTotalQuantity(Double totalQuantity) {
        this.totalQuantity = totalQuantity;
    }

    public Double getAvailableQuantity() {
        return availableQuantity;
    }

    public void setAvailableQuantity(Double availableQuantity) {
        this.availableQuantity = availableQuantity;
    }

    public Double getInUseQuantity() {
        return inUseQuantity;
    }

    public void setInUseQuantity(Double inUseQuantity) {
        this.inUseQuantity = inUseQuantity;
    }

    public Double getUnavailableQuantity() {
        return unavailableQuantity;
    }

    public void setUnavailableQuantity(Double unavailableQuantity) {
        this.unavailableQuantity = unavailableQuantity;
    }

    public String getAvailabilityStatus() {
        return availabilityStatus;
    }

    public void setAvailabilityStatus(String availabilityStatus) {
        this.availabilityStatus = availabilityStatus;
    }

    public String getDataReliability() {
        return dataReliability;
    }

    public void setDataReliability(String dataReliability) {
        this.dataReliability = dataReliability;
    }

    public String getDataSource() {
        return dataSource;
    }

    public void setDataSource(String dataSource) {
        this.dataSource = dataSource;
    }

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }
}