
package resourcesync.backend.util;

import resourcesync.backend.dto.response.ImportBatchResponse;
import resourcesync.backend.entity.ImportBatch;

public final class ImportBatchMapper {

    private ImportBatchMapper() {
    }

    public static ImportBatchResponse toResponse(ImportBatch batch) {

        return new ImportBatchResponse(
                batch.getId(),
                batch.getOriginalFileName(),
                batch.getFileSizeBytes(),
                batch.getContentType(),
                batch.getStatus(),
                batch.getTotalRows(),
                batch.getValidRows(),
                batch.getInvalidRows(),
                batch.getDuplicateRows(),
                batch.getValidationSummary(),
                batch.getUploadedAt(),
                batch.getCompletedAt(),
                batch.getTemplateType(),
                batch.getUploadedBy()
        );
    }
}
