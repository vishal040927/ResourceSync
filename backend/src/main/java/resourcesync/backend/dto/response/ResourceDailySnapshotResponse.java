
package resourcesync.backend.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import resourcesync.backend.enums.ProvenanceStatus;

public class ResourceDailySnapshotResponse {

    private Long id;

    private Long resourceId;
    private String resourceName;
    private String resourceCode;
    private String unitOfMeasurement;

    private LocalDate snapshotDate;

    private Double totalQuantity;
    private Double availableQuantity;
    private Double inUseQuantity;
    private Double unavailableQuantity;

    private String availabilityStatus;
    private String dataReliability;
    private String dataSource;
    private String remarks;
    private String datasetMode;

    // Verification details
    private String verificationStatus;
    private String verifiedBy;
    private LocalDateTime verifiedAt;
    private String verificationRemarks;

    private LocalDateTime recordedAt;
    private ProvenanceStatus provenanceStatus;
    private Boolean quarantined;
    private String provenanceNotes;

    // Backward-compatible constructor
    public ResourceDailySnapshotResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String unitOfMeasurement,
            LocalDate snapshotDate,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            String datasetMode,
            LocalDateTime recordedAt
    ) {
        this(
                id,
                resourceId,
                resourceName,
                resourceCode,
                unitOfMeasurement,
                snapshotDate,
                totalQuantity,
                availableQuantity,
                inUseQuantity,
                unavailableQuantity,
                availabilityStatus,
                dataReliability,
                dataSource,
                remarks,
                datasetMode,
                null,
                null,
                null,
                null,
                recordedAt
        );
    }

    // Extended constructor with verification details
    public ResourceDailySnapshotResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String unitOfMeasurement,
            LocalDate snapshotDate,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            String datasetMode,
            String verificationStatus,
            String verifiedBy,
            LocalDateTime verifiedAt,
            String verificationRemarks,
            LocalDateTime recordedAt
    ) {
        this(id, resourceId, resourceName, resourceCode, unitOfMeasurement, snapshotDate,
                totalQuantity, availableQuantity, inUseQuantity, unavailableQuantity,
                availabilityStatus, dataReliability, dataSource, remarks, datasetMode,
                verificationStatus, verifiedBy, verifiedAt, verificationRemarks, recordedAt,
                null, false, null);
    }

    public ResourceDailySnapshotResponse(
            Long id,
            Long resourceId,
            String resourceName,
            String resourceCode,
            String unitOfMeasurement,
            LocalDate snapshotDate,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            String datasetMode,
            String verificationStatus,
            String verifiedBy,
            LocalDateTime verifiedAt,
            String verificationRemarks,
            LocalDateTime recordedAt,
            ProvenanceStatus provenanceStatus,
            Boolean quarantined,
            String provenanceNotes
    ) {
        this.id = id;
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.resourceCode = resourceCode;
        this.unitOfMeasurement = unitOfMeasurement;
        this.snapshotDate = snapshotDate;
        this.totalQuantity = totalQuantity;
        this.availableQuantity = availableQuantity;
        this.inUseQuantity = inUseQuantity;
        this.unavailableQuantity = unavailableQuantity;
        this.availabilityStatus = availabilityStatus;
        this.dataReliability = dataReliability;
        this.dataSource = dataSource;
        this.remarks = remarks;
        this.datasetMode = datasetMode;
        this.verificationStatus = verificationStatus;
        this.verifiedBy = verifiedBy;
        this.verifiedAt = verifiedAt;
        this.verificationRemarks = verificationRemarks;
        this.recordedAt = recordedAt;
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

    public String getRemarks() {
        return remarks;
    }

    public String getDatasetMode() {
        return datasetMode;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public String getVerifiedBy() {
        return verifiedBy;
    }

    public LocalDateTime getVerifiedAt() {
        return verifiedAt;
    }

    public String getVerificationRemarks() {
        return verificationRemarks;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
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
