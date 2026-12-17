package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "resource_current_status",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_resource_current_status",
            columnNames = {"resource_id"}
        )
    },
    indexes = {
        @Index(
            name = "idx_resource_status_resource",
            columnList = "resource_id"
        ),
        @Index(
            name = "idx_resource_status_updated",
            columnList = "last_updated_at"
        )
    }
)
public class ResourceCurrentStatus {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false, unique = true)
    private Resource resource;

    @Column(name = "total_quantity")
    private Double totalQuantity;

    @Column(name = "available_quantity")
    private Double availableQuantity;

    @Column(name = "in_use_quantity")
    private Double inUseQuantity;

    @Column(name = "unavailable_quantity")
    private Double unavailableQuantity;

    @Column(name = "availability_status", nullable = false, length = 30)
    private String availabilityStatus = "UNKNOWN";

    @Column(name = "data_reliability", nullable = false, length = 30)
    private String dataReliability = "UNKNOWN";

    @Column(name = "data_source", length = 150)
    private String dataSource;

    @Column(name = "remarks", length = 500)
    private String remarks;

    @Column(name = "last_updated_at")
    private LocalDateTime lastUpdatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        lastUpdatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        lastUpdatedAt = LocalDateTime.now();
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

    public LocalDateTime getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}