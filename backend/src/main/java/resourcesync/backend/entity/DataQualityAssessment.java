
package resourcesync.backend.entity;

import resourcesync.backend.enums.DataQualityLevel;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "data_quality_assessments",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_quality_snapshot",
            columnNames = {"snapshot_id"}
        )
    },
    indexes = {
        @Index(name = "idx_quality_score", columnList = "quality_score"),
        @Index(name = "idx_quality_level", columnList = "quality_level"),
        @Index(name = "idx_quality_assessed_at", columnList = "assessed_at")
    }
)
public class DataQualityAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "snapshot_id", nullable = false)
    private ResourceDailySnapshot snapshot;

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

    @Column(name = "missing_fields", length = 1000)
    private String missingFields;

    @Column(name = "quality_issues", length = 2000)
    private String qualityIssues;

    @Column(name = "assessment_version", nullable = false, length = 30)
    private String assessmentVersion;

    @Column(name = "assessed_at", nullable = false)
    private LocalDateTime assessedAt;

    @PrePersist
    protected void onCreate() {
        assessedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public ResourceDailySnapshot getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(ResourceDailySnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public Double getQualityScore() {
        return qualityScore;
    }

    public void setQualityScore(Double qualityScore) {
        this.qualityScore = qualityScore;
    }

    public DataQualityLevel getQualityLevel() {
        return qualityLevel;
    }

    public void setQualityLevel(DataQualityLevel qualityLevel) {
        this.qualityLevel = qualityLevel;
    }

    public Double getCompletenessScore() {
        return completenessScore;
    }

    public void setCompletenessScore(Double completenessScore) {
        this.completenessScore = completenessScore;
    }

    public Double getConsistencyScore() {
        return consistencyScore;
    }

    public void setConsistencyScore(Double consistencyScore) {
        this.consistencyScore = consistencyScore;
    }

    public Double getReliabilityScore() {
        return reliabilityScore;
    }

    public void setReliabilityScore(Double reliabilityScore) {
        this.reliabilityScore = reliabilityScore;
    }

    public Double getFreshnessScore() {
        return freshnessScore;
    }

    public void setFreshnessScore(Double freshnessScore) {
        this.freshnessScore = freshnessScore;
    }

    public String getMissingFields() {
        return missingFields;
    }

    public void setMissingFields(String missingFields) {
        this.missingFields = missingFields;
    }

    public String getQualityIssues() {
        return qualityIssues;
    }

    public void setQualityIssues(String qualityIssues) {
        this.qualityIssues = qualityIssues;
    }

    public String getAssessmentVersion() {
        return assessmentVersion;
    }

    public void setAssessmentVersion(String assessmentVersion) {
        this.assessmentVersion = assessmentVersion;
    }

    public LocalDateTime getAssessedAt() {
        return assessedAt;
    }
}
