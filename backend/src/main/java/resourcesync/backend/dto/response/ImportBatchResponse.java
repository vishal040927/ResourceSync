
package resourcesync.backend.dto.response;

import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.ImportStatus;

import java.time.LocalDateTime;

public class ImportBatchResponse {

    private Long id;
    private String originalFileName;
    private Long fileSizeBytes;
    private String contentType;
    private ImportStatus status;

    private Integer totalRows;
    private Integer validRows;
    private Integer invalidRows;
    private Integer duplicateRows;

    private String validationSummary;

    private LocalDateTime uploadedAt;
    private LocalDateTime completedAt;
    private CsvTemplateType templateType;
    private String uploadedBy;

    public ImportBatchResponse(
            Long id,
            String originalFileName,
            Long fileSizeBytes,
            String contentType,
            ImportStatus status,
            Integer totalRows,
            Integer validRows,
            Integer invalidRows,
            Integer duplicateRows,
            String validationSummary,
            LocalDateTime uploadedAt,
            LocalDateTime completedAt
    ) {
        this(id, originalFileName, fileSizeBytes, contentType, status,
                totalRows, validRows, invalidRows, duplicateRows,
                validationSummary, uploadedAt, completedAt,
                CsvTemplateType.BED_SNAPSHOT_V1, null);
    }

    public ImportBatchResponse(
            Long id,
            String originalFileName,
            Long fileSizeBytes,
            String contentType,
            ImportStatus status,
            Integer totalRows,
            Integer validRows,
            Integer invalidRows,
            Integer duplicateRows,
            String validationSummary,
            LocalDateTime uploadedAt,
            LocalDateTime completedAt,
            CsvTemplateType templateType,
            String uploadedBy
    ) {
        this.id = id;
        this.originalFileName = originalFileName;
        this.fileSizeBytes = fileSizeBytes;
        this.contentType = contentType;
        this.status = status;
        this.totalRows = totalRows;
        this.validRows = validRows;
        this.invalidRows = invalidRows;
        this.duplicateRows = duplicateRows;
        this.validationSummary = validationSummary;
        this.uploadedAt = uploadedAt;
        this.completedAt = completedAt;
        this.templateType = templateType;
        this.uploadedBy = uploadedBy;
    }

    public Long getId() {
        return id;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public Long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public String getContentType() {
        return contentType;
    }

    public ImportStatus getStatus() {
        return status;
    }

    public Integer getTotalRows() {
        return totalRows;
    }

    public Integer getValidRows() {
        return validRows;
    }

    public Integer getInvalidRows() {
        return invalidRows;
    }

    public Integer getDuplicateRows() {
        return duplicateRows;
    }

    public String getValidationSummary() {
        return validationSummary;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public CsvTemplateType getTemplateType() {
        return templateType;
    }

    public String getUploadedBy() {
        return uploadedBy;
    }
}
