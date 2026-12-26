package resourcesync.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(
    name = "forecast_points",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_forecast_run_horizon",
        columnNames = {"forecast_run_id", "horizon_day"}
    )
)
public class ForecastPoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "forecast_run_id", nullable = false)
    private ForecastRun forecastRun;

    @Column(name = "horizon_day", nullable = false)
    private Integer horizonDay;

    @Column(name = "target_date", nullable = false)
    private LocalDate targetDate;

    @Column(name = "predicted_value", nullable = false)
    private Double predictedValue;

    @Column(name = "lower_bound")
    private Double lowerBound;

    @Column(name = "upper_bound")
    private Double upperBound;

    @Column(name = "interval_coverage_level")
    private Double intervalCoverageLevel;

    @Column(name = "projected_availability")
    private Double projectedAvailability;

    @Column(name = "shortage_risk_level", length = 20)
    private String shortageRiskLevel;

    @Column(name = "shortage_risk_basis", length = 255)
    private String shortageRiskBasis;

    @Column(name = "method_used", nullable = false, length = 60)
    private String methodUsed;

    @Column(name = "per_horizon_mae")
    private Double perHorizonMae;

    public Long getId() { return id; }
    public ForecastRun getForecastRun() { return forecastRun; }
    public Integer getHorizonDay() { return horizonDay; }
    public LocalDate getTargetDate() { return targetDate; }
    public Double getPredictedValue() { return predictedValue; }
    public Double getLowerBound() { return lowerBound; }
    public Double getUpperBound() { return upperBound; }
    public Double getIntervalCoverageLevel() { return intervalCoverageLevel; }
    public Double getProjectedAvailability() { return projectedAvailability; }
    public String getShortageRiskLevel() { return shortageRiskLevel; }
    public String getShortageRiskBasis() { return shortageRiskBasis; }
    public String getMethodUsed() { return methodUsed; }
    public Double getPerHorizonMae() { return perHorizonMae; }
}
