package resourcesync.backend.entity;

import jakarta.persistence.*;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.RecoveryScenarioType;
import resourcesync.backend.enums.RecoveryStatus;

import java.time.LocalDateTime;

@Entity
@Table(name = "recovery_simulations")
public class RecoverySimulation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 20)
    private AssetClass assetClass;

    @Enumerated(EnumType.STRING)
    @Column(name = "scenario_type", nullable = false, length = 40)
    private RecoveryScenarioType scenarioType;

    @Column(name = "scenario_label", nullable = false, length = 150)
    private String scenarioLabel;

    @Column(name = "unit_of_measurement", nullable = false, length = 30)
    private String unitOfMeasurement;

    @Column(name = "horizon_days", nullable = false)
    private Integer horizonDays;

    @Column(name = "opening_quantity")
    private Double openingQuantity;

    @Column(name = "daily_consumption")
    private Double dailyConsumption;

    @Column(name = "daily_replenishment")
    private Double dailyReplenishment;

    @Column(name = "replenishment_delay_days")
    private Integer replenishmentDelayDays;

    @Column(name = "safety_target_quantity")
    private Double safetyTargetQuantity;

    @Column(name = "total_capacity")
    private Double totalCapacity;

    @Column(name = "daily_admissions")
    private Double dailyAdmissions;

    @Column(name = "daily_discharges")
    private Double dailyDischarges;

    @Enumerated(EnumType.STRING)
    @Column(name = "recovery_status", nullable = false, length = 40)
    private RecoveryStatus recoveryStatus;

    @Column(name = "recovery_day")
    private Integer recoveryDay;

    @Column(name = "threshold_breach_day")
    private Integer thresholdBreachDay;

    @Column(name = "projected_closing_quantity")
    private Double projectedClosingQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_status", nullable = false, length = 30)
    private AnalyticsDataStatus dataStatus;

    @Column(name = "data_basis", nullable = false, length = 60)
    private String dataBasis;

    @Column(name = "assumptions_json", columnDefinition = "TEXT")
    private String assumptionsJson;

    @Column(name = "series_json", columnDefinition = "TEXT")
    private String seriesJson;

    @Column(name = "explanation", nullable = false, length = 1000)
    private String explanation;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Resource getResource() { return resource; }
    public void setResource(Resource resource) { this.resource = resource; }
    public AssetClass getAssetClass() { return assetClass; }
    public void setAssetClass(AssetClass assetClass) { this.assetClass = assetClass; }
    public RecoveryScenarioType getScenarioType() { return scenarioType; }
    public void setScenarioType(RecoveryScenarioType scenarioType) { this.scenarioType = scenarioType; }
    public String getScenarioLabel() { return scenarioLabel; }
    public void setScenarioLabel(String scenarioLabel) { this.scenarioLabel = scenarioLabel; }
    public String getUnitOfMeasurement() { return unitOfMeasurement; }
    public void setUnitOfMeasurement(String unitOfMeasurement) { this.unitOfMeasurement = unitOfMeasurement; }
    public Integer getHorizonDays() { return horizonDays; }
    public void setHorizonDays(Integer horizonDays) { this.horizonDays = horizonDays; }
    public Double getOpeningQuantity() { return openingQuantity; }
    public void setOpeningQuantity(Double openingQuantity) { this.openingQuantity = openingQuantity; }
    public Double getDailyConsumption() { return dailyConsumption; }
    public void setDailyConsumption(Double dailyConsumption) { this.dailyConsumption = dailyConsumption; }
    public Double getDailyReplenishment() { return dailyReplenishment; }
    public void setDailyReplenishment(Double dailyReplenishment) { this.dailyReplenishment = dailyReplenishment; }
    public Integer getReplenishmentDelayDays() { return replenishmentDelayDays; }
    public void setReplenishmentDelayDays(Integer replenishmentDelayDays) { this.replenishmentDelayDays = replenishmentDelayDays; }
    public Double getSafetyTargetQuantity() { return safetyTargetQuantity; }
    public void setSafetyTargetQuantity(Double safetyTargetQuantity) { this.safetyTargetQuantity = safetyTargetQuantity; }
    public Double getTotalCapacity() { return totalCapacity; }
    public void setTotalCapacity(Double totalCapacity) { this.totalCapacity = totalCapacity; }
    public Double getDailyAdmissions() { return dailyAdmissions; }
    public void setDailyAdmissions(Double dailyAdmissions) { this.dailyAdmissions = dailyAdmissions; }
    public Double getDailyDischarges() { return dailyDischarges; }
    public void setDailyDischarges(Double dailyDischarges) { this.dailyDischarges = dailyDischarges; }
    public RecoveryStatus getRecoveryStatus() { return recoveryStatus; }
    public void setRecoveryStatus(RecoveryStatus recoveryStatus) { this.recoveryStatus = recoveryStatus; }
    public Integer getRecoveryDay() { return recoveryDay; }
    public void setRecoveryDay(Integer recoveryDay) { this.recoveryDay = recoveryDay; }
    public Integer getThresholdBreachDay() { return thresholdBreachDay; }
    public void setThresholdBreachDay(Integer thresholdBreachDay) { this.thresholdBreachDay = thresholdBreachDay; }
    public Double getProjectedClosingQuantity() { return projectedClosingQuantity; }
    public void setProjectedClosingQuantity(Double projectedClosingQuantity) { this.projectedClosingQuantity = projectedClosingQuantity; }
    public AnalyticsDataStatus getDataStatus() { return dataStatus; }
    public void setDataStatus(AnalyticsDataStatus dataStatus) { this.dataStatus = dataStatus; }
    public String getDataBasis() { return dataBasis; }
    public void setDataBasis(String dataBasis) { this.dataBasis = dataBasis; }
    public String getAssumptionsJson() { return assumptionsJson; }
    public void setAssumptionsJson(String assumptionsJson) { this.assumptionsJson = assumptionsJson; }
    public String getSeriesJson() { return seriesJson; }
    public void setSeriesJson(String seriesJson) { this.seriesJson = seriesJson; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
