package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "forecast_runs")
public class ForecastRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id", nullable = false)
    private MlModelRegistryEntry model;

    @Column(name = "target_metric", nullable = false, length = 60)
    private String targetMetric;

    @Column(name = "unit", nullable = false, length = 30)
    private String unit;

    @Column(name = "origin_date", nullable = false)
    private LocalDate originDate;

    @Column(name = "generated_at", nullable = false)
    private LocalDateTime generatedAt;

    @Column(name = "input_start_date", nullable = false)
    private LocalDate inputStartDate;

    @Column(name = "input_end_date", nullable = false)
    private LocalDate inputEndDate;

    @Column(name = "input_obs_count", nullable = false)
    private Integer inputObsCount;

    @Column(name = "missing_days", nullable = false)
    private Integer missingDays;

    @Column(name = "mean_dq_score")
    private Double meanDqScore;

    @Column(name = "freshness_status", nullable = false, length = 30)
    private String freshnessStatus;

    @Column(name = "evaluation_ref", length = 255)
    private String evaluationRef;

    @Column(name = "warnings_json", columnDefinition = "TEXT")
    private String warningsJson;

    public Long getId() { return id; }
    public Resource getResource() { return resource; }
    public MlModelRegistryEntry getModel() { return model; }
    public String getTargetMetric() { return targetMetric; }
    public String getUnit() { return unit; }
    public LocalDate getOriginDate() { return originDate; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public LocalDate getInputStartDate() { return inputStartDate; }
    public LocalDate getInputEndDate() { return inputEndDate; }
    public Integer getInputObsCount() { return inputObsCount; }
    public Integer getMissingDays() { return missingDays; }
    public Double getMeanDqScore() { return meanDqScore; }
    public String getFreshnessStatus() { return freshnessStatus; }
    public String getEvaluationRef() { return evaluationRef; }
    public String getWarningsJson() { return warningsJson; }
}
