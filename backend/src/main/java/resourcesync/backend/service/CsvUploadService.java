
package resourcesync.backend.service;

import resourcesync.backend.config.FileStorageProperties;
import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.ImportBatchRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class CsvUploadService {

    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private static final String GENUINE_HOSPITAL =
            "GENUINE_HOSPITAL";

    private final ImportBatchRepository importBatchRepository;
    private final CsvFileStorageService csvFileStorageService;
    private final FileStorageProperties storageProperties;

    public CsvUploadService(
            ImportBatchRepository importBatchRepository,
            CsvFileStorageService csvFileStorageService,
            FileStorageProperties storageProperties
    ) {
        this.importBatchRepository = importBatchRepository;
        this.csvFileStorageService = csvFileStorageService;
        this.storageProperties = storageProperties;
    }

    @Transactional
    public CsvUploadResponse uploadCsv(
            MultipartFile file,
            String datasetMode,
            LocalDate snapshotDate
    ) {

        validateFile(file);

        String normalizedMode = validateDatasetMode(datasetMode);
        validateSnapshotDate(snapshotDate);

        String checksum = calculateChecksum(file);

        if (importBatchRepository.existsBySha256Checksum(checksum)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An identical CSV file has already been uploaded"
            );
        }

        Path storedPath = csvFileStorageService.store(file);

        try {
            ImportBatch batch = new ImportBatch();

            String originalName = file.getOriginalFilename()
                    .replace("\\", "/");

            batch.setOriginalFileName(
                    Path.of(originalName).getFileName().toString()
            );

            batch.setStoredFileName(storedPath.getFileName().toString());
            batch.setStoragePath(storedPath.toString());
            batch.setFileSizeBytes(file.getSize());
            batch.setContentType("text/csv");
            batch.setSha256Checksum(checksum);
            batch.setDatasetMode(normalizedMode);
            batch.setSnapshotDate(snapshotDate);
            batch.setStatus(ImportStatus.UPLOADED);

            batch.setTotalRows(0);
            batch.setValidRows(0);
            batch.setInvalidRows(0);
            batch.setDuplicateRows(0);

            ImportBatch savedBatch =
                    importBatchRepository.saveAndFlush(batch);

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

    private String validateDatasetMode(String datasetMode) {

        String normalized = datasetMode == null
                ? ""
                : datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!SYNTHETIC_EXPERIMENT.equals(normalized)
                && !GENUINE_HOSPITAL.equals(normalized)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid dataset mode"
            );
        }

        return normalized;
    }

    private void validateSnapshotDate(LocalDate snapshotDate) {

        if (snapshotDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Select an observation date before uploading the CSV"
            );
        }

        if (snapshotDate.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Future observation dates are not allowed"
            );
        }
    }

    private void validateFile(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please select a CSV file"
            );
        }

        if (file.getOriginalFilename() == null
                || file.getOriginalFilename().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Original filename is missing"
            );
        }

        String fileName = file.getOriginalFilename()
                .toLowerCase(Locale.ROOT);

        if (!fileName.endsWith(".csv")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only CSV files are allowed"
            );
        }

        if (file.getSize() > storageProperties.getMaxFileSizeBytes()) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "CSV file exceeds the maximum allowed size of 10 MB"
            );
        }
    }

    private String calculateChecksum(MultipartFile file) {

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(file.getBytes());

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException | IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to calculate CSV file checksum",
                    exception
            );
        }
    }
}
