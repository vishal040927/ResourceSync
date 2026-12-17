
package resourcesync.backend.dto.response;

import java.time.LocalDateTime;

public class MlDatasetSummaryResponse {

    private long totalAssessments;
    private long includedObservations;

    private long excludedTestRecords;
    private long excludedSyntheticRecords;
    private long excludedOtherSourceRecords;
    private long excludedLowQualityRecords;
    private long excludedEstimatedRecords;

    private Double minimumQualityScore;
    private String datasetMode;
    private LocalDateTime generatedAt;

    public MlDatasetSummaryResponse(
            long totalAssessments,
            long includedObservations,
            long excludedTestRecords,
            long excludedSyntheticRecords,
            long excludedOtherSourceRecords,
            long excludedLowQualityRecords,
            long excludedEstimatedRecords,
            Double minimumQualityScore,
            String datasetMode,
            LocalDateTime generatedAt
    ) {
        this.totalAssessments = totalAssessments;
        this.includedObservations = includedObservations;
        this.excludedTestRecords = excludedTestRecords;
        this.excludedSyntheticRecords = excludedSyntheticRecords;
        this.excludedOtherSourceRecords = excludedOtherSourceRecords;
        this.excludedLowQualityRecords = excludedLowQualityRecords;
        this.excludedEstimatedRecords = excludedEstimatedRecords;
        this.minimumQualityScore = minimumQualityScore;
        this.datasetMode = datasetMode;
        this.generatedAt = generatedAt;
    }

    public long getTotalAssessments() {
        return totalAssessments;
    }

    public long getIncludedObservations() {
        return includedObservations;
    }

    public long getExcludedTestRecords() {
        return excludedTestRecords;
    }

    public long getExcludedSyntheticRecords() {
        return excludedSyntheticRecords;
    }

    public long getExcludedOtherSourceRecords() {
        return excludedOtherSourceRecords;
    }

    public long getExcludedLowQualityRecords() {
        return excludedLowQualityRecords;
    }

    public long getExcludedEstimatedRecords() {
        return excludedEstimatedRecords;
    }

    public Double getMinimumQualityScore() {
        return minimumQualityScore;
    }

    public String getDatasetMode() {
        return datasetMode;
    }

    public LocalDateTime getGeneratedAt() {
        return generatedAt;
    }
}
