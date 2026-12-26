package resourcesync.backend.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import resourcesync.backend.enums.ProvenanceStatus;

public class ResourceCurrentStatusResponse {

    private Long id;

    private Long resourceId;
    private String resourceName;
    private String resourceCode;
    private String unitOfMeasurement;

    private Double totalQuantity;
    private Double availableQuantity;
    private Double inUseQuantity;
    private Double unavailableQuantity;

    private String availabilityStatus;
    private String dataReliability;
    private String dataSource;
    private String remarks;

    private LocalDateTime lastUpdatedAt;
    private LocalDateTime createdAt;
    private Long sourceSnapshotId;
    private LocalDate asOfDate;
    private String verifiedBy;
    private ProvenanceStatus provenanceStatus;
    private Boolean quarantined;
    private String provenanceNotes;

    public ResourceCurrentStatusResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String unitOfMeasurement,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            LocalDateTime lastUpdatedAt,
            LocalDateTime createdAt
    ) {
        this(id, resourceId, resourceName, resourceCode, unitOfMeasurement,
                totalQuantity, availableQuantity, inUseQuantity, unavailableQuantity,
                availabilityStatus, dataReliability, dataSource, remarks,
                lastUpdatedAt, createdAt, null, null, null);
    }

    public ResourceCurrentStatusResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String unitOfMeasurement,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            LocalDateTime lastUpdatedAt,
            LocalDateTime createdAt,
            Long sourceSnapshotId,
            LocalDate asOfDate,
            String verifiedBy
    ) {
        this(id, resourceId, resourceName, resourceCode, unitOfMeasurement,
                totalQuantity, availableQuantity, inUseQuantity, unavailableQuantity,
                availabilityStatus, dataReliability, dataSource, remarks,
                lastUpdatedAt, createdAt, sourceSnapshotId, asOfDate, verifiedBy,
                null, false, null);
    }

    public ResourceCurrentStatusResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String unitOfMeasurement,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            LocalDateTime lastUpdatedAt,
            LocalDateTime createdAt,
            Long sourceSnapshotId,
            LocalDate asOfDate,
            String verifiedBy,
            ProvenanceStatus provenanceStatus,
            Boolean quarantined,
            String provenanceNotes
    ) {
        this.id = id;
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.resourceCode = resourceCode;
        this.unitOfMeasurement = unitOfMeasurement;
        this.totalQuantity = totalQuantity;
        this.availableQuantity = availableQuantity;
        this.inUseQuantity = inUseQuantity;
        this.unavailableQuantity = unavailableQuantity;
        this.availabilityStatus = availabilityStatus;
        this.dataReliability = dataReliability;
        this.dataSource = dataSource;
        this.remarks = remarks;
        this.lastUpdatedAt = lastUpdatedAt;
        this.createdAt = createdAt;
        this.sourceSnapshotId = sourceSnapshotId;
        this.asOfDate = asOfDate;
        this.verifiedBy = verifiedBy;
        this.provenanceStatus = provenanceStatus;
        this.quarantined = quarantined;
        this.provenanceNotes = provenanceNotes;
    }

    public Long getId() {
        return id;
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

    public String getUnitOfMeasurement() {
        return unitOfMeasurement;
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

    public String getRemarks() {
        return remarks;
    }

    public LocalDateTime getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public Long getSourceSnapshotId() {
        return sourceSnapshotId;
    }

    public LocalDate getAsOfDate() {
        return asOfDate;
    }

    public String getVerifiedBy() {
        return verifiedBy;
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