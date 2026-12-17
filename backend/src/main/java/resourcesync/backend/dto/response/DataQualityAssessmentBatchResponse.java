
package resourcesync.backend.dto.response;

public class DataQualityAssessmentBatchResponse {

    private final long totalSnapshots;
    private final long processedSnapshots;
    private final long createdAssessments;
    private final long updatedAssessments;
    private final int batchSize;
    private final String status;
    private final String message;

    public DataQualityAssessmentBatchResponse(
            long totalSnapshots,
            long processedSnapshots,
            long createdAssessments,
            long updatedAssessments,
            int batchSize,
            String status,
            String message
    ) {
        this.totalSnapshots = totalSnapshots;
        this.processedSnapshots = processedSnapshots;
        this.createdAssessments = createdAssessments;
        this.updatedAssessments = updatedAssessments;
        this.batchSize = batchSize;
        this.status = status;
        this.message = message;
    }

    public long getTotalSnapshots() {
        return totalSnapshots;
    }

    public long getProcessedSnapshots() {
        return processedSnapshots;
    }

    public long getCreatedAssessments() {
        return createdAssessments;
    }

    public long getUpdatedAssessments() {
        return updatedAssessments;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public String getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}
