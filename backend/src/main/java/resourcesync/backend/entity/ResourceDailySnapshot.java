
package resourcesync.backend.entity;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@Table(
    name = "resource_daily_snapshots",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_resource_snapshot_date_mode",
            columnNames = {"resource_id", "snapshot_date", "dataset_mode"}
        )
    },
    indexes = {
        @Index(name = "idx_snapshot_date", columnList = "snapshot_date"),
        @Index(name = "idx_snapshot_resource", columnList = "resource_id"),
        @Index(name = "idx_snapshot_dataset_mode", columnList = "dataset_mode"),
        @Index(name = "idx_snapshot_verification", columnList = "verification_status")
    }
)
public class ResourceDailySnapshot {

    public static final String SYNTHETIC_EXPERIMENT = "SYNTHETIC_EXPERIMENT";
    public static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";

    // Retained for historical records and backward compatibility.
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String NOT_REQUIRED = "NOT_REQUIRED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "snapshot_date", nullable = false)
    private LocalDate snapshotDate;

    @Column(name = "dataset_mode", nullable = false, length = 30)
    private String datasetMode;

    @Column(name = "total_quantity")
    private Double totalQuantity;

    @Column(name = "available_quantity")
    private Double availableQuantity;

    @Column(name = "in_use_quantity")
    private Double inUseQuantity;

    @Column(name = "unavailable_quantity")
    private Double unavailableQuantity;

    @Column(name = "availability_status", nullable = false, length = 30)
    private String availabilityStatus;

    @Column(name = "data_reliability", nullable = false, length = 30)
    private String dataReliability;

    @Column(name = "data_source", length = 150)
    private String dataSource;

    @Column(name = "remarks", length = 500)
    private String remarks;

    // Historical verification fields retained for compatibility.

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus;

    @Column(name = "verified_by", length = 100)
    private String verifiedBy;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "verification_remarks", length = 500)
    private String verificationRemarks;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private LocalDateTime recordedAt;

    @PrePersist
    protected void onCreate() {

        recordedAt = LocalDateTime.now();

        if (datasetMode == null || datasetMode.isBlank()) {
            datasetMode = GENUINE_HOSPITAL;
        }

        datasetMode = datasetMode.trim().toUpperCase(Locale.ROOT);

        // New observations do not require manual approval.
        if (verificationStatus == null || verificationStatus.isBlank()) {
            verificationStatus = NOT_REQUIRED;
        }

        verificationStatus = verificationStatus.trim()
                .toUpperCase(Locale.ROOT);
    }

    public Long getId() {
        return id;
    }

    public Resource getResource() {
        return resource;
    }

    public void setResource(Resource resource) {
        this.resource = resource;
    }

    public LocalDate getSnapshotDate() {
        return snapshotDate;
    }

    public void setSnapshotDate(LocalDate snapshotDate) {
        this.snapshotDate = snapshotDate;
    }

    public String getDatasetMode() {
        return datasetMode;
    }

    public void setDatasetMode(String datasetMode) {
        this.datasetMode = datasetMode;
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

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(String verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public String getVerifiedBy() {
        return verifiedBy;
    }

    public void setVerifiedBy(String verifiedBy) {
        this.verifiedBy = verifiedBy;
    }

    public LocalDateTime getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(LocalDateTime verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public String getVerificationRemarks() {
        return verificationRemarks;
    }

    public void setVerificationRemarks(String verificationRemarks) {
        this.verificationRemarks = verificationRemarks;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }
}
