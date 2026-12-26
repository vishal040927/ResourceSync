
package resourcesync.backend.dto.response;

import resourcesync.backend.enums.ImportStatus;

import java.time.LocalDateTime;

public class CsvUploadResponse {

    private Long importBatchId;
    private String originalFileName;
    private Long fileSizeBytes;
    private ImportStatus status;
    private String sha256Checksum;
    private LocalDateTime uploadedAt;

    public CsvUploadResponse(
            Long importBatchId,
            String originalFileName,
            Long fileSizeBytes,
            ImportStatus status,
            String sha256Checksum,
            LocalDateTime uploadedAt
    ) {
        this.importBatchId = importBatchId;
        this.originalFileName = originalFileName;
        this.fileSizeBytes = fileSizeBytes;
        this.status = status;
        this.sha256Checksum = sha256Checksum;
        this.uploadedAt = uploadedAt;
    }

    public Long getImportBatchId() {
        return importBatchId;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public Long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public ImportStatus getStatus() {
        return status;
    }

    public String getSha256Checksum() {
        return sha256Checksum;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }
}
