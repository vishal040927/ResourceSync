
package resourcesync.backend.service;

import resourcesync.backend.config.FileStorageProperties;
import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.util.SecurityActorUtil;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;

@Service
public class CsvUploadService {

    private static final String GENUINE_HOSPITAL =
            "GENUINE_HOSPITAL";
    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private final ImportBatchRepository importBatchRepository;
    private final CsvFileStorageService csvFileStorageService;
    private final FileStorageProperties storageProperties;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public CsvUploadService(
            ImportBatchRepository importBatchRepository,
            CsvFileStorageService csvFileStorageService,
            FileStorageProperties storageProperties,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.importBatchRepository = importBatchRepository;
        this.csvFileStorageService = csvFileStorageService;
        this.storageProperties = storageProperties;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public CsvUploadResponse uploadCsv(
            MultipartFile file,
            String datasetMode
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        return uploadCsv(file, datasetMode, CsvTemplateType.BED_SNAPSHOT_V1, actor.username(), actor.role());
    }

    @Transactional
    public CsvUploadResponse uploadCsv(
            MultipartFile file,
            String datasetMode,
            CsvTemplateType templateType,
            String uploadedBy,
            String actorRole
    ) {
        singleHospitalGuard.requireSingleActiveHospital();

        validateFile(file);

        String safeOriginalFileName =
                extractSafeOriginalFileName(file.getOriginalFilename());

        String normalizedMode = validateDatasetMode(datasetMode, actorRole);
        CsvTemplateType resolvedTemplate = templateType == null
                ? CsvTemplateType.BED_SNAPSHOT_V1
                : templateType;

        String checksum = csvFileStorageService.calculateSha256(file);

        if (importBatchRepository.existsBySha256Checksum(checksum)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An identical CSV file has already been uploaded"
            );
        }

        Path storedPath = csvFileStorageService.store(file);

        try {
            ImportBatch batch = new ImportBatch();

            batch.setOriginalFileName(safeOriginalFileName);

            batch.setStoredFileName(storedPath.getFileName().toString());
            batch.setStoragePath(storedPath.toString());
            batch.setFileSizeBytes(file.getSize());
            batch.setContentType("text/csv");
            batch.setSha256Checksum(checksum);
            batch.setDatasetMode(normalizedMode);
            batch.setTemplateType(resolvedTemplate);
            batch.setUploadedBy(uploadedBy == null || uploadedBy.isBlank() ? "system" : uploadedBy.trim());
            batch.setStatus(ImportStatus.UPLOADED);

            batch.setTotalRows(0);
            batch.setValidRows(0);
            batch.setInvalidRows(0);
            batch.setDuplicateRows(0);

            ImportBatch savedBatch =
                    importBatchRepository.saveAndFlush(batch);

            auditEventService.recordEvent(
                    "IMPORT_BATCH", savedBatch.getId(), "UPLOADED",
                    null, ImportStatus.UPLOADED.name(),
                    savedBatch.getUploadedBy(), actorRole, null,
                    "Uploaded " + safeOriginalFileName + " (" + resolvedTemplate + ")",
                    "{\"sha256\":\"" + checksum + "\",\"templateType\":\"" + resolvedTemplate + "\"}"
            );

            return new CsvUploadResponse(
                    savedBatch.getId(),
                    savedBatch.getOriginalFileName(),
                    savedBatch.getFileSizeBytes(),
                    savedBatch.getStatus(),
                    savedBatch.getSha256Checksum(),
                    savedBatch.getUploadedAt()
            );

        } catch (RuntimeException exception) {
            csvFileStorageService.delete(storedPath);
            throw exception;
        }
    }

    private String validateDatasetMode(String datasetMode, String actorRole) {

        String normalized = datasetMode == null
                ? ""
                : datasetMode.trim().toUpperCase(Locale.ROOT);

        if (GENUINE_HOSPITAL.equals(normalized)) {
            return normalized;
        }
        if (SYNTHETIC_EXPERIMENT.equals(normalized)) {
            String role = actorRole == null ? "" : actorRole.trim().toUpperCase(Locale.ROOT);
            if (!"ADMIN".equals(role) && !"MANAGER".equals(role)) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Only ADMIN or MANAGER may upload SYNTHETIC_EXPERIMENT datasets"
                );
            }
            return normalized;
        }

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid dataset mode"
        );
    }

    private void validateFile(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please select a CSV file"
            );
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || originalName.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Original filename is missing"
            );
        }

        if (originalName.endsWith("/") || originalName.endsWith("\\")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid original filename"
            );
        }

        String fileName = originalName.toLowerCase(Locale.ROOT);

        if (!fileName.endsWith(".csv")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only CSV files are allowed"
            );
        }

        if (file.getSize() > storageProperties.getMaxFileSizeBytes()) {
            throw new ResponseStatusException(
                    HttpStatus.CONTENT_TOO_LARGE,
                    "CSV file exceeds the maximum allowed size of 10 MB"
            );
        }
    }

    private String extractSafeOriginalFileName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Original filename is missing"
            );
        }

        if (rawName.endsWith("/") || rawName.endsWith("\\")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid original filename"
            );
        }

        String normalized = rawName.replace("\\", "/");
        Path fileNamePath;
        try {
            fileNamePath = Path.of(normalized).getFileName();
        } catch (InvalidPathException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid original filename"
            );
        }

        if (fileNamePath == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid original filename"
            );
        }

        String baseName = fileNamePath.toString().trim();
        if (baseName.isEmpty() || ".".equals(baseName) || "..".equals(baseName)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid original filename"
            );
        }

        return baseName;
    }
}
