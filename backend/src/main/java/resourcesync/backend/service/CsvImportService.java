
package resourcesync.backend.service;

import resourcesync.backend.dto.response.CsvImportResponse;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class CsvImportService {

    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private static final String GENUINE_HOSPITAL =
            "GENUINE_HOSPITAL";

    private final ImportBatchRepository importBatchRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository snapshotRepository;
    private final DataQualityAssessmentService dataQualityAssessmentService;

    public CsvImportService(
            ImportBatchRepository importBatchRepository,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository snapshotRepository,
            DataQualityAssessmentService dataQualityAssessmentService
    ) {
        this.importBatchRepository = importBatchRepository;
        this.departmentRepository = departmentRepository;
        this.resourceRepository = resourceRepository;
        this.snapshotRepository = snapshotRepository;
        this.dataQualityAssessmentService = dataQualityAssessmentService;
    }

    @Transactional
    public CsvImportResponse importCsv(Long batchId) {

        ImportBatch batch = importBatchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Import batch not found"
                ));

        if (batch.getStatus() != ImportStatus.VALIDATED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only validated CSV batches can be imported. Current status: "
                            + batch.getStatus()
            );
        }

        String datasetMode = normalizeDatasetMode(batch.getDatasetMode());
        LocalDate selectedDate = batch.getSnapshotDate();

        if (selectedDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Import batch has no selected observation date"
            );
        }

        if (selectedDate.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Future observation dates are not allowed"
            );
        }

        List<String> errors = new ArrayList<>();
        List<ResourceDailySnapshot> snapshots = new ArrayList<>();

        try {
            Path csvPath = Path.of(batch.getStoragePath());

            if (!Files.exists(csvPath) || !Files.isRegularFile(csvPath)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Uploaded CSV file could not be found"
                );
            }

            try (
                    Reader reader = openUtf8CsvReader(csvPath);

                    CSVParser parser = CSVFormat.DEFAULT.builder()
                            .setHeader()
                            .setSkipHeaderRecord(true)
                            .setTrim(true)
                            .build()
                            .parse(reader)
            ) {

                Map<String, Department> departments = new HashMap<>();

                for (Department department :
                        departmentRepository.findByActiveTrue()) {

                    departments.put(
                            normalize(department.getDepartmentCode()),
                            department
                    );
                }

                Map<String, Resource> resources = new HashMap<>();

                for (Resource resource : resourceRepository.findByActiveTrue()) {

                    if (resource.getDepartment() == null) {
                        continue;
                    }

                    String key = normalize(
                            resource.getDepartment().getDepartmentCode()
                    ) + "|" + normalize(resource.getResourceCode());

                    resources.put(key, resource);
                }

                List<CSVRecord> records = parser.getRecords();

                Set<String> incomingKeys = new HashSet<>();

                // Check the selected observation date only.
                List<ResourceDailySnapshot> existingSnapshots =
                        snapshotRepository
                                .findBySnapshotDateBetweenAndDatasetMode(
                                        selectedDate,
                                        selectedDate,
                                        datasetMode
                                );

                Set<String> existingSnapshotKeys = new HashSet<>();

                for (ResourceDailySnapshot snapshot : existingSnapshots) {

                    existingSnapshotKeys.add(
                            snapshot.getResource().getId()
                                    + "|" + snapshot.getSnapshotDate()
                                    + "|" + datasetMode
                    );
                }

                for (CSVRecord record : records) {

                    int rowNumber =
                            (int) record.getRecordNumber() + 1;

                    try {
                        String departmentCode =
                                record.get("departmentCode").trim();

                        String resourceCode =
                                record.get("resourceCode").trim();

                        Department department = departments.get(
                                normalize(departmentCode)
                        );

                        if (department == null) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Active department not found: "
                                            + departmentCode
                            );
                            continue;
                        }

                        Resource resource = resources.get(
                                normalize(departmentCode)
                                        + "|" + normalize(resourceCode)
                        );

                        if (resource == null) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Active resource not found: "
                                            + resourceCode
                            );
                            continue;
                        }

                        String key = resource.getId()
                                + "|" + selectedDate
                                + "|" + datasetMode;

                        if (!incomingKeys.add(key)) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Duplicate resource and selected date within CSV"
                            );
                            continue;
                        }

                        if (existingSnapshotKeys.contains(key)) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Snapshot already exists for "
                                            + resourceCode + " on "
                                            + selectedDate + " in "
                                            + datasetMode
                            );
                            continue;
                        }

                        double total = parseQuantity(
                                record.get("totalQuantity")
                        );

                        double available = parseQuantity(
                                record.get("availableQuantity")
                        );

                        double inUse = parseQuantity(
                                record.get("inUseQuantity")
                        );

                        double unavailable = parseQuantity(
                                record.get("unavailableQuantity")
                        );

                        if (Math.abs(
                                total - (available + inUse + unavailable)
                        ) > 0.000001) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Total quantity must equal "
                                            + "available + in-use + unavailable"
                            );
                            continue;
                        }

                        String availabilityStatus =
                                record.get("availabilityStatus")
                                        .trim().toUpperCase(Locale.ROOT);

                        if (!Set.of(
                                "AVAILABLE",
                                "PARTIALLY_AVAILABLE",
                                "UNAVAILABLE",
                                "UNKNOWN"
                        ).contains(availabilityStatus)) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Invalid availability status"
                            );
                            continue;
                        }

                        String reliability =
                                record.get("dataReliability")
                                        .trim().toUpperCase(Locale.ROOT);

                        if (!Set.of(
                                "CONFIRMED",
                                "ESTIMATED",
                                "UNKNOWN"
                        ).contains(reliability)) {
                            errors.add(
                                    "Row " + rowNumber
                                            + ": Invalid data reliability"
                            );
                            continue;
                        }

                        ResourceDailySnapshot snapshot =
                                new ResourceDailySnapshot();

                        snapshot.setResource(resource);

                        // Every row receives the date selected at upload.
                        snapshot.setSnapshotDate(selectedDate);

                        snapshot.setDatasetMode(datasetMode);
                        snapshot.setTotalQuantity(total);
                        snapshot.setAvailableQuantity(available);
                        snapshot.setInUseQuantity(inUse);
                        snapshot.setUnavailableQuantity(unavailable);
                        snapshot.setAvailabilityStatus(availabilityStatus);
                        snapshot.setDataReliability(reliability);
                        snapshot.setDataSource(
                                optionalValue(record, "dataSource")
                        );
                        snapshot.setRemarks(
                                optionalValue(record, "remarks")
                        );

                        snapshots.add(snapshot);

                    } catch (Exception exception) {

                        String reason = exception.getMessage() == null
                                ? "Invalid row data"
                                : exception.getMessage();

                        errors.add(
                                "Row " + rowNumber + ": " + reason
                        );
                    }
                }
            }

            // All-or-nothing import: never save a partial batch.
            if (!errors.isEmpty()) {

                batch.setStatus(ImportStatus.REJECTED);
                batch.setCompletedAt(LocalDateTime.now());
                batch.setValidRows(0);
                batch.setInvalidRows(errors.size());
                batch.setValidationSummary(
                        buildRejectionSummary(errors)
                );

                importBatchRepository.saveAndFlush(batch);

                return new CsvImportResponse(
                        batch.getId(),
                        batch.getOriginalFileName(),
                        "REJECTED",
                        batch.getTotalRows(),
                        0,
                        errors.size(),
                        "Import rejected. No snapshots were saved.",
                        errors
                );
            }

            // Save all snapshots together.
            snapshotRepository.saveAll(snapshots);
            snapshotRepository.flush();

            // Automatically assess every successfully imported snapshot.
            // Each assessment uses that snapshot's own dataset mode.
            for (ResourceDailySnapshot snapshot : snapshots) {
                dataQualityAssessmentService.assessSnapshot(
                        snapshot.getId()
                );
            }

            // Mark the batch imported only after all assessments succeed.
            batch.setStatus(ImportStatus.IMPORTED);
            batch.setCompletedAt(LocalDateTime.now());
            batch.setValidRows(snapshots.size());
            batch.setInvalidRows(0);
            batch.setValidationSummary(
                    "CSV imported successfully for observation date "
                            + selectedDate
            );

            importBatchRepository.saveAndFlush(batch);

            return new CsvImportResponse(
                    batch.getId(),
                    batch.getOriginalFileName(),
                    batch.getStatus().name(),
                    batch.getTotalRows(),
                    snapshots.size(),
                    0,
                    "CSV data imported successfully for observation date "
                            + selectedDate,
                    errors
            );

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "CSV import failed. The database transaction was rolled back.",
                    exception
            );
        }
    }

    private String normalizeDatasetMode(String datasetMode) {

        String normalized = datasetMode == null
                ? ""
                : datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!SYNTHETIC_EXPERIMENT.equals(normalized)
                && !GENUINE_HOSPITAL.equals(normalized)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid dataset mode in import batch"
            );
        }

        return normalized;
    }

    private Reader openUtf8CsvReader(Path csvPath) throws IOException {

        BufferedReader reader = Files.newBufferedReader(
                csvPath,
                StandardCharsets.UTF_8
        );

        reader.mark(1);

        int firstCharacter = reader.read();

        if (firstCharacter != '\uFEFF') {
            reader.reset();
        }

        return reader;
    }

    private String normalize(String value) {
        return value == null
                ? ""
                : value.trim().toUpperCase(Locale.ROOT);
    }

    private String optionalValue(CSVRecord record, String column) {

        if (!record.isMapped(column)) {
            return null;
        }

        String value = record.get(column);

        return value == null || value.isBlank()
                ? null
                : value.trim();
    }

    private double parseQuantity(String value) {

        double quantity = Double.parseDouble(value.trim());

        if (!Double.isFinite(quantity) || quantity < 0) {
            throw new IllegalArgumentException(
                    "Quantity must be a finite non-negative number"
            );
        }

        return quantity;
    }

    private String buildRejectionSummary(List<String> errors) {

        String summary = "Import rejected. " + errors.size()
                + " row error(s): " + String.join(" | ", errors);

        if (summary.length() > 250) {
            return summary.substring(0, 247) + "...";
        }

        return summary;
    }
}
