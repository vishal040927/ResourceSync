package resourcesync.backend.entity;

import resourcesync.backend.enums.AssetClass;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "asset_current_summaries")
public class AssetCurrentSummary {

    @Id
    @Column(name = "resource_id")
    private Long resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 20)
    private AssetClass assetClass;

    @Column(name = "unit_of_measurement", nullable = false, length = 30)
    private String unitOfMeasurement;

    @Column(name = "as_of_date", nullable = false)
    private LocalDate asOfDate;

    @Column(name = "source_observation_id", nullable = false)
    private Long sourceObservationId;

    @Column(name = "verified_by", nullable = false, length = 100)
    private String verifiedBy;

    @Column(name = "closing_stock")
    private Double closingStock;

    @Column(name = "latest_flow_rate")
    private Double latestFlowRate;

    @Column(name = "flow_unit", length = 30)
    private String flowUnit;

    @Column(name = "uptime_hours")
    private Double uptimeHours;

    @Column(name = "stockout_flag")
    private Boolean stockoutFlag;

    @Column(name = "data_reliability", nullable = false, length = 30)
    private String dataReliability;

    @Column(name = "data_source", nullable = false, length = 150)
    private String dataSource;

    @Column(name = "last_updated_at", nullable = false)
    private LocalDateTime lastUpdatedAt;

    @PrePersist
    @PreUpdate
    protected void touch() {
        lastUpdatedAt = LocalDateTime.now();
    }

    public Long getResourceId() { return resourceId; }
    public void setResourceId(Long resourceId) { this.resourceId = resourceId; }
    public AssetClass getAssetClass() { return assetClass; }
    public void setAssetClass(AssetClass assetClass) { this.assetClass = assetClass; }
    public String getUnitOfMeasurement() { return unitOfMeasurement; }
    public void setUnitOfMeasurement(String unitOfMeasurement) { this.unitOfMeasurement = unitOfMeasurement; }
    public LocalDate getAsOfDate() { return asOfDate; }
    public void setAsOfDate(LocalDate asOfDate) { this.asOfDate = asOfDate; }
    public Long getSourceObservationId() { return sourceObservationId; }
    public void setSourceObservationId(Long sourceObservationId) { this.sourceObservationId = sourceObservationId; }
    public String getVerifiedBy() { return verifiedBy; }
    public void setVerifiedBy(String verifiedBy) { this.verifiedBy = verifiedBy; }
    public Double getClosingStock() { return closingStock; }
    public void setClosingStock(Double closingStock) { this.closingStock = closingStock; }
    public Double getLatestFlowRate() { return latestFlowRate; }
    public void setLatestFlowRate(Double latestFlowRate) { this.latestFlowRate = latestFlowRate; }
    public String getFlowUnit() { return flowUnit; }
    public void setFlowUnit(String flowUnit) { this.flowUnit = flowUnit; }
    public Double getUptimeHours() { return uptimeHours; }
    public void setUptimeHours(Double uptimeHours) { this.uptimeHours = uptimeHours; }
    public Boolean getStockoutFlag() { return stockoutFlag; }
    public void setStockoutFlag(Boolean stockoutFlag) { this.stockoutFlag = stockoutFlag; }
    public String getDataReliability() { return dataReliability; }
    public void setDataReliability(String dataReliability) { this.dataReliability = dataReliability; }
    public String getDataSource() { return dataSource; }
    public void setDataSource(String dataSource) { this.dataSource = dataSource; }
    public LocalDateTime getLastUpdatedAt() { return lastUpdatedAt; }
}
