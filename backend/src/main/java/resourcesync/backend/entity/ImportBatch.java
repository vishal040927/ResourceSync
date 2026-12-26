
package resourcesync.backend.entity;

import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.ImportStatus;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@Table(
    name = "import_batches",
    indexes = {
        @Index(name = "idx_import_batch_status", columnList = "status"),
        @Index(name = "idx_import_batch_uploaded_at", columnList = "uploaded_at"),
        @Index(name = "idx_import_batch_dataset_mode", columnList = "dataset_mode"),
        @Index(name = "idx_import_batch_snapshot_date", columnList = "snapshot_date")
    }
)
public class ImportBatch {

    public static final String SYNTHETIC_EXPERIMENT = "SYNTHETIC_EXPERIMENT";
    public static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "original_file_name", nullable = false, length = 255)
    private String originalFileName;

    @Column(name = "stored_file_name", nullable = false, unique = true, length = 255)
    private String storedFileName;

    @Column(name = "storage_path", nullable = false, length = 1000)
    private String storagePath;

    @Column(name = "file_size_bytes", nullable = false)
    private Long fileSizeBytes;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "sha256_checksum", length = 64)
    private String sha256Checksum;

    @Column(name = "dataset_mode", nullable = false, length = 30)
    private String datasetMode = GENUINE_HOSPITAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "template_type", nullable = false, length = 40)
    private CsvTemplateType templateType = CsvTemplateType.BED_SNAPSHOT_V1;

    @Column(name = "uploaded_by", length = 100)
    private String uploadedBy;

    // Nullable only to preserve batches created before this field existed.
    @Column(name = "snapshot_date")
    private LocalDate snapshotDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ImportStatus status = ImportStatus.UPLOADED;

    @Column(name = "total_rows")
    private Integer totalRows = 0;

    @Column(name = "valid_rows")
    private Integer validRows = 0;

    @Column(name = "invalid_rows")
    private Integer invalidRows = 0;

    @Column(name = "duplicate_rows")
    private Integer duplicateRows = 0;

    @Column(name = "validation_summary", columnDefinition = "TEXT")
    private String validationSummary;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @PrePersist
    protected void onCreate() {
        uploadedAt = LocalDateTime.now();
        if (templateType == null) {
            templateType = CsvTemplateType.BED_SNAPSHOT_V1;
        }
        normalizeDatasetMode();
    }

    @PreUpdate
    protected void onUpdate() {
        normalizeDatasetMode();
    }

    private void normalizeDatasetMode() {
        if (datasetMode == null || datasetMode.isBlank()) {
            datasetMode = GENUINE_HOSPITAL;
        }

        datasetMode = datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!GENUINE_HOSPITAL.equals(datasetMode)
                && !SYNTHETIC_EXPERIMENT.equals(datasetMode)) {
            throw new IllegalArgumentException(
                    "datasetMode must be GENUINE_HOSPITAL or SYNTHETIC_EXPERIMENT"
            );
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public void setOriginalFileName(String originalFileName) {
        this.originalFileName = originalFileName;
    }

    public String getStoredFileName() {
        return storedFileName;
    }

    public void setStoredFileName(String storedFileName) {
        this.storedFileName = storedFileName;
    }

    public String getStoragePath() {
        return storagePath;
    }

    public void setStoragePath(String storagePath) {
        this.storagePath = storagePath;
    }

    public Long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public void setFileSizeBytes(Long fileSizeBytes) {
        this.fileSizeBytes = fileSizeBytes;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getSha256Checksum() {
        return sha256Checksum;
    }

    public void setSha256Checksum(String sha256Checksum) {
        this.sha256Checksum = sha256Checksum;
    }

    public String getDatasetMode() {
        return datasetMode;
    }

    public void setDatasetMode(String datasetMode) {
        this.datasetMode = datasetMode;
        normalizeDatasetMode();
    }

    public CsvTemplateType getTemplateType() {
        return templateType;
    }

    public void setTemplateType(CsvTemplateType templateType) {
        this.templateType = templateType == null
                ? CsvTemplateType.BED_SNAPSHOT_V1
                : templateType;
    }

    public String getUploadedBy() {
        return uploadedBy;
    }

    public void setUploadedBy(String uploadedBy) {
        this.uploadedBy = uploadedBy;
    }

    public LocalDate getSnapshotDate() {
        return snapshotDate;
    }

    public void setSnapshotDate(LocalDate snapshotDate) {
        this.snapshotDate = snapshotDate;
    }

    public ImportStatus getStatus() {
        return status;
    }

    public void setStatus(ImportStatus status) {
        this.status = status;
    }

    public Integer getTotalRows() {
        return totalRows;
    }

    public void setTotalRows(Integer totalRows) {
        this.totalRows = totalRows;
    }

    public Integer getValidRows() {
        return validRows;
    }

    public void setValidRows(Integer validRows) {
        this.validRows = validRows;
    }

    public Integer getInvalidRows() {
        return invalidRows;
    }

    public void setInvalidRows(Integer invalidRows) {
        this.invalidRows = invalidRows;
    }

    public Integer getDuplicateRows() {
        return duplicateRows;
    }

    public void setDuplicateRows(Integer duplicateRows) {
        this.duplicateRows = duplicateRows;
    }

    public String getValidationSummary() {
        return validationSummary;
    }

    public void setValidationSummary(String validationSummary) {
        this.validationSummary = validationSummary;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(LocalDateTime uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(LocalDateTime completedAt) {
        this.completedAt = completedAt;
    }
}
