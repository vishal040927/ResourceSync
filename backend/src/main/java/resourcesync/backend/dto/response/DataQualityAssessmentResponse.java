
package resourcesync.backend.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class DataQualityAssessmentResponse {

    private Long assessmentId;
    private Long snapshotId;
    private Long resourceId;
    private String resourceName;
    private String resourceCode;
    private LocalDate snapshotDate;

    private Double qualityScore;
    private String qualityLevel;

    private Double completenessScore;
    private Double consistencyScore;
    private Double reliabilityScore;
    private Double freshnessScore;

    private String missingFields;
    private String qualityIssues;
    private String assessmentVersion;
    private LocalDateTime assessedAt;

    public DataQualityAssessmentResponse(
            Long assessmentId,
            Long snapshotId,
            Long resourceId,
            String resourceName,
            String resourceCode,
            LocalDate snapshotDate,
            Double qualityScore,
            String qualityLevel,
            Double completenessScore,
            Double consistencyScore,
            Double reliabilityScore,
            Double freshnessScore,
            String missingFields,
            String qualityIssues,
            String assessmentVersion,
            LocalDateTime assessedAt
    ) {
        this.assessmentId = assessmentId;
        this.snapshotId = snapshotId;
        this.resourceId = resourceId;
        this.resourceName = resourceName;
        this.resourceCode = resourceCode;
        this.snapshotDate = snapshotDate;
        this.qualityScore = qualityScore;
        this.qualityLevel = qualityLevel;
        this.completenessScore = completenessScore;
        this.consistencyScore = consistencyScore;
        this.reliabilityScore = reliabilityScore;
        this.freshnessScore = freshnessScore;
        this.missingFields = missingFields;
        this.qualityIssues = qualityIssues;
        this.assessmentVersion = assessmentVersion;
        this.assessedAt = assessedAt;
    }

    public Long getAssessmentId() {
        return assessmentId;
    }

    public Long getSnapshotId() {
        return snapshotId;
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

    public LocalDate getSnapshotDate() {
        return snapshotDate;
    }

    public Double getQualityScore() {
        return qualityScore;
    }

    public String getQualityLevel() {
        return qualityLevel;
    }

    public Double getCompletenessScore() {
        return completenessScore;
    }

    public Double getConsistencyScore() {
        return consistencyScore;
    }

    public Double getReliabilityScore() {
        return reliabilityScore;
    }

    public Double getFreshnessScore() {
        return freshnessScore;
    }

    public String getMissingFields() {
        return missingFields;
    }

    public String getQualityIssues() {
        return qualityIssues;
    }

    public String getAssessmentVersion() {
        return assessmentVersion;
    }

    public LocalDateTime getAssessedAt() {
        return assessedAt;
    }
}
