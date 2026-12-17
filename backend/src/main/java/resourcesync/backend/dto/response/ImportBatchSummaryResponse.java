
package resourcesync.backend.dto.response;

public class ImportBatchSummaryResponse {

    private long totalBatches;
    private long uploaded;
    private long validating;
    private long validated;
    private long imported;
    private long rejected;
    private long failed;

    public ImportBatchSummaryResponse(
            long totalBatches,
            long uploaded,
            long validating,
            long validated,
            long imported,
            long rejected,
            long failed
    ) {
        this.totalBatches = totalBatches;
        this.uploaded = uploaded;
        this.validating = validating;
        this.validated = validated;
        this.imported = imported;
        this.rejected = rejected;
        this.failed = failed;
    }

    public long getTotalBatches() {
        return totalBatches;
    }

    public long getUploaded() {
        return uploaded;
    }

    public long getValidating() {
        return validating;
    }

    public long getValidated() {
        return validated;
    }

    public long getImported() {
        return imported;
    }

    public long getRejected() {
        return rejected;
    }

    public long getFailed() {
        return failed;
    }
}
