package resourcesync.backend.entity;

import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.DataQualityLevel;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "asset_dq_assessments",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_asset_dq_obs",
        columnNames = {"observation_type", "observation_id"}
    )
)
public class AssetDqAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "observation_type", nullable = false, length = 20)
    private AssetClass observationType;

    @Column(name = "observation_id", nullable = false)
    private Long observationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "quality_score", nullable = false)
    private Double qualityScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality_level", nullable = false, length = 30)
    private DataQualityLevel qualityLevel;

    @Column(name = "completeness_score", nullable = false)
    private Double completenessScore;

    @Column(name = "consistency_score", nullable = false)
    private Double consistencyScore;

    @Column(name = "reliability_score", nullable = false)
    private Double reliabilityScore;

    @Column(name = "freshness_score", nullable = false)
    private Double freshnessScore;

    @Column(name = "wall_clock_freshness_score", nullable = false)
    private Double wallClockFreshnessScore;

    @Column(name = "series_gap_days")
    private Integer seriesGapDays;

    @Column(name = "missing_fields", length = 1000)
    private String missingFields;

    @Column(name = "quality_issues", length = 2000)
    private String qualityIssues;

    @Column(name = "assessment_version", nullable = false, length = 30)
    private String assessmentVersion = "DQ-V2";

    @Column(name = "assessed_at", nullable = false)
    private LocalDateTime assessedAt;

    @PrePersist
    protected void onCreate() {
        assessedAt = LocalDateTime.now();
        if (assessmentVersion == null || assessmentVersion.isBlank()) {
            assessmentVersion = "DQ-V2";
        }
    }

    public Long getId() { return id; }
    public AssetClass getObservationType() { return observationType; }
    public void setObservationType(AssetClass observationType) { this.observationType = observationType; }
    public Long getObservationId() { return observationId; }
    public void setObservationId(Long observationId) { this.observationId = observationId; }
    public Resource getResource() { return resource; }
    public void setResource(Resource resource) { this.resource = resource; }
    public Double getQualityScore() { return qualityScore; }
    public void setQualityScore(Double qualityScore) { this.qualityScore = qualityScore; }
    public DataQualityLevel getQualityLevel() { return qualityLevel; }
    public void setQualityLevel(DataQualityLevel qualityLevel) { this.qualityLevel = qualityLevel; }
    public Double getCompletenessScore() { return completenessScore; }
    public void setCompletenessScore(Double completenessScore) { this.completenessScore = completenessScore; }
    public Double getConsistencyScore() { return consistencyScore; }
    public void setConsistencyScore(Double consistencyScore) { this.consistencyScore = consistencyScore; }
    public Double getReliabilityScore() { return reliabilityScore; }
    public void setReliabilityScore(Double reliabilityScore) { this.reliabilityScore = reliabilityScore; }
    public Double getFreshnessScore() { return freshnessScore; }
    public void setFreshnessScore(Double freshnessScore) { this.freshnessScore = freshnessScore; }
    public Double getWallClockFreshnessScore() { return wallClockFreshnessScore; }
    public void setWallClockFreshnessScore(Double wallClockFreshnessScore) { this.wallClockFreshnessScore = wallClockFreshnessScore; }
    public Integer getSeriesGapDays() { return seriesGapDays; }
    public void setSeriesGapDays(Integer seriesGapDays) { this.seriesGapDays = seriesGapDays; }
    public String getMissingFields() { return missingFields; }
    public void setMissingFields(String missingFields) { this.missingFields = missingFields; }
    public String getQualityIssues() { return qualityIssues; }
    public void setQualityIssues(String qualityIssues) { this.qualityIssues = qualityIssues; }
    public String getAssessmentVersion() { return assessmentVersion; }
    public void setAssessmentVersion(String assessmentVersion) { this.assessmentVersion = assessmentVersion; }
    public LocalDateTime getAssessedAt() { return assessedAt; }
    public void setAssessedAt(LocalDateTime assessedAt) { this.assessedAt = assessedAt; }
}
