package resourcesync.backend.entity;

import jakarta.persistence.*;
import resourcesync.backend.enums.AssetClass;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "category_safety_thresholds",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_category_threshold_hospital_class_scope",
            columnNames = {"hospital_id", "asset_class", "configuration_scope"}
        )
    }
)
public class CategorySafetyThreshold {

    public static final String SCOPE_SYNTHETIC = "SYNTHETIC_EXPERIMENT";
    public static final String SCOPE_GENUINE = "GENUINE_HOSPITAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hospital_id", nullable = false)
    private Hospital hospital;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_class", nullable = false, length = 30)
    private AssetClass assetClass;

    @Column(name = "configuration_scope", nullable = false, length = 30)
    private String configurationScope;

    @Column(name = "rule_type", nullable = false, length = 50)
    private String ruleType;

    @Column(name = "comparison_operator", nullable = false, length = 20)
    private String comparisonOperator;

    @Column(name = "threshold_value")
    private Double thresholdValue;

    @Column(name = "measurement_unit", nullable = false, length = 50)
    private String measurementUnit;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = true;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
        if (enabled == null) enabled = true;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Hospital getHospital() { return hospital; }
    public void setHospital(Hospital hospital) { this.hospital = hospital; }
    public AssetClass getAssetClass() { return assetClass; }
    public void setAssetClass(AssetClass assetClass) { this.assetClass = assetClass; }
    public String getConfigurationScope() { return configurationScope; }
    public void setConfigurationScope(String configurationScope) { this.configurationScope = configurationScope; }
    public String getRuleType() { return ruleType; }
    public void setRuleType(String ruleType) { this.ruleType = ruleType; }
    public String getComparisonOperator() { return comparisonOperator; }
    public void setComparisonOperator(String comparisonOperator) { this.comparisonOperator = comparisonOperator; }
    public Double getThresholdValue() { return thresholdValue; }
    public void setThresholdValue(Double thresholdValue) { this.thresholdValue = thresholdValue; }
    public String getMeasurementUnit() { return measurementUnit; }
    public void setMeasurementUnit(String measurementUnit) { this.measurementUnit = measurementUnit; }
    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
