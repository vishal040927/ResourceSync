package resourcesync.backend.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record BulkResourceRegistrationResponse(
        int totalRows,
        int registeredCount,
        int skippedCount,
        int failedCount,
        LocalDateTime processedAt,
        List<RowResult> results
) {
    public record RowResult(
            long rowNumber,
            String resourceCode,
            String resourceName,
            String status,
            String message
    ) {
    }
}