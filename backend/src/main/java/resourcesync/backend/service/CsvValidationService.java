
package resourcesync.backend.service;

import resourcesync.backend.dto.response.CsvRowValidationError;
import resourcesync.backend.dto.response.CsvValidationResponse;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

@Service
public class CsvValidationService {

    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private static final String GENUINE_HOSPITAL =
            "GENUINE_HOSPITAL";

    private static final Set<String> REQUIRED_HEADERS = Set.of(
            "departmentCode",
            "resourceCode",
            "totalQuantity",
            "availableQuantity",
            "inUseQuantity",
            "unavailableQuantity",
            "availabilityStatus",
            "dataReliability"
    );

    private final ImportBatchRepository importBatchRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository snapshotRepository;

    public CsvValidationService(
            ImportBatchRepository importBatchRepository,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository snapshotRepository
    ) {
        this.importBatchRepository = importBatchRepository;
        this.departmentRepository = departmentRepository;
        this.resourceRepository = resourceRepository;
        this.snapshotRepository = snapshotRepository;
    }

    @Transactional
    public CsvValidationResponse validateCsv(Long batchId) {

        ImportBatch batch = importBatchRepository.findById(batchId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Import batch not found"
                ));

        if (batch.getStatus() == ImportStatus.IMPORTED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This batch has already been imported"
            );
        }

        if (batch.getStatus() == ImportStatus.VALIDATING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This batch is already being validated"
            );
        }

        if (batch.getStatus() == ImportStatus.VALIDATED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This batch has already been validated"
            );
        }

        String datasetMode = normalizeDatasetMode(batch.getDatasetMode());
        LocalDate selectedDate = batch.getSnapshotDate();

        if (selectedDate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "This import batch has no observation date. Upload the CSV again with a selected date."
            );
        }

        if (selectedDate.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Future observation dates are not allowed"
            );
        }

        batch.setStatus(ImportStatus.VALIDATING);

        List<CsvRowValidationError> errors = new ArrayList<>();
        Set<String> seenRecords = new HashSet<>();

        int totalRows = 0;
        int validRows = 0;
        int invalidRows = 0;
        int duplicateRows = 0;

        try {
            Path csvPath = Path.of(batch.getStoragePath());

            if (!Files.exists(csvPath) || !Files.isRegularFile(csvPath)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Uploaded CSV file could not be found"
                );
            }

            try (
                    BufferedReader reader = Files.newBufferedReader(
                            csvPath,
                            StandardCharsets.UTF_8
                    )
            ) {

                reader.mark(1);

                int firstCharacter = reader.read();

                if (firstCharacter != '\uFEFF') {
                    reader.reset();
                }

                try (
                        CSVParser parser = CSVFormat.DEFAULT.builder()
                                .setHeader()
                                .setSkipHeaderRecord(true)
                                .setTrim(true)
                                .build()
                                .parse(reader)
                ) {

                    Set<String> actualHeaders =
                            new HashSet<>(parser.getHeaderMap().keySet());

                    if (!actualHeaders.containsAll(REQUIRED_HEADERS)) {

                        Set<String> missingHeaders =
                                new HashSet<>(REQUIRED_HEADERS);

                        missingHeaders.removeAll(actualHeaders);

                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "CSV is missing required headers: "
                                        + missingHeaders
                        );
                    }

                    Map<String, Department> departments = new HashMap<>();

                    for (Department department :
                            departmentRepository.findByActiveTrue()) {

                        departments.put(
                                normalize(department.getDepartmentCode()),
                                department
                        );
                    }

                    Map<String, Resource> resources = new HashMap<>();

                    for (Resource resource :
                            resourceRepository.findByActiveTrue()) {

                        if (resource.getDepartment() == null) {
                            continue;
                        }

                        String key = normalize(
                                resource.getDepartment().getDepartmentCode()
                        ) + "|" + normalize(resource.getResourceCode());

                        resources.put(key, resource);
                    }

                    List<CSVRecord> records = parser.getRecords();
                    totalRows = records.size();

                    if (records.isEmpty()) {

                        batch.setStatus(ImportStatus.REJECTED);
                        batch.setTotalRows(0);
                        batch.setValidRows(0);
                        batch.setInvalidRows(0);
                        batch.setDuplicateRows(0);
                        batch.setValidationSummary(
                                "CSV contains no data rows"
                        );

                        importBatchRepository.saveAndFlush(batch);

                        return new CsvValidationResponse(
                                batch.getId(),
                                batch.getOriginalFileName(),
                                batch.getStatus().name(),
                                0, 0, 0, 0,
                                batch.getValidationSummary(),
                                errors
                        );
                    }

                    // Load existing observations for the selected date only.
                    Set<String> existingSnapshotKeys = new HashSet<>();

                    List<ResourceDailySnapshot> existingSnapshots =
                            snapshotRepository
                                    .findBySnapshotDateBetweenAndDatasetMode(
                                            selectedDate,
                                            selectedDate,
                                            datasetMode
                                    );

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

                        String departmentCode = "";
                        String resourceCode = "";

                        List<String> rowErrors = new ArrayList<>();

                        try {
                            departmentCode =
                                    record.get("departmentCode").trim();

                            resourceCode =
                                    record.get("resourceCode").trim();

                            if (departmentCode.isBlank()) {
                                rowErrors.add(
                                        "Department code is required"
                                );
                            }

                            if (resourceCode.isBlank()) {
                                rowErrors.add(
                                        "Resource code is required"
                                );
                            }

                            Department department = departments.get(
                                    normalize(departmentCode)
                            );

                            if (!departmentCode.isBlank()
                                    && department == null) {

                                rowErrors.add(
                                        "Active department not found: "
                                                + departmentCode
                                );
                            }

                            Resource resource = null;

                            if (department != null
                                    && !resourceCode.isBlank()) {

                                resource = resources.get(
                                        normalize(departmentCode)
                                                + "|"
                                                + normalize(resourceCode)
                                );

                                if (resource == null) {
                                    rowErrors.add(
                                            "Active resource not found: "
                                                    + resourceCode
                                    );
                                }
                            }

                            Double total = parseQuantity(
                                    record.get("totalQuantity"),
                                    "Total quantity",
                                    rowErrors
                            );

                            Double available = parseQuantity(
                                    record.get("availableQuantity"),
                                    "Available quantity",
                                    rowErrors
                            );

                            Double inUse = parseQuantity(
                                    record.get("inUseQuantity"),
                                    "In-use quantity",
                                    rowErrors
                            );

                            Double unavailable = parseQuantity(
                                    record.get("unavailableQuantity"),
                                    "Unavailable quantity",
                                    rowErrors
                            );

                            if (total != null
                                    && available != null
                                    && inUse != null
                                    && unavailable != null) {

                                double calculated =
                                        available + inUse + unavailable;

                                if (Math.abs(total - calculated) > 0.000001) {
                                    rowErrors.add(
                                            "Total quantity must equal "
                                                    + "available + in-use "
                                                    + "+ unavailable"
                                    );
                                }
                            }

                            String availabilityStatus =
                                    record.get("availabilityStatus")
                                            .trim()
                                            .toUpperCase(Locale.ROOT);

                            if (!Set.of(
                                    "AVAILABLE",
                                    "PARTIALLY_AVAILABLE",
                                    "UNAVAILABLE",
                                    "UNKNOWN"
                            ).contains(availabilityStatus)) {

                                rowErrors.add(
                                        "Invalid availability status"
                                );
                            }

                            String reliability =
                                    record.get("dataReliability")
                                            .trim()
                                            .toUpperCase(Locale.ROOT);

                            if (!Set.of(
                                    "CONFIRMED",
                                    "ESTIMATED",
                                    "UNKNOWN"
                            ).contains(reliability)) {

                                rowErrors.add(
                                        "Invalid data reliability"
                                );
                            }

                            String dataSource =
                                    optionalValue(record, "dataSource");

                            String remarks =
                                    optionalValue(record, "remarks");

                            if (dataSource != null
                                    && dataSource.length() > 150) {

                                rowErrors.add(
                                        "Data source cannot exceed 150 characters"
                                );
                            }

                            if (remarks != null
                                    && remarks.length() > 500) {

                                rowErrors.add(
                                        "Remarks cannot exceed 500 characters"
                                );
                            }

                            // Duplicate check within this CSV batch.
                            if (resource != null) {

                                String key =
                                        resource.getId()
                                                + "|" + selectedDate
                                                + "|" + datasetMode;

                                if (!seenRecords.add(key)) {
                                    duplicateRows++;

                                    rowErrors.add(
                                            "Duplicate resource and selected date "
                                                    + "within CSV"
                                    );
                                }

                                // Duplicate check against existing snapshots.
                                if (existingSnapshotKeys.contains(key)) {
                                    rowErrors.add(
                                            "Snapshot already exists for "
                                                    + "this resource on "
                                                    + selectedDate
                                                    + " in " + datasetMode
                                    );
                                }
                            }

                        } catch (Exception exception) {

                            rowErrors.add(
                                    "Unable to read this CSV row correctly"
                            );
                        }

                        if (rowErrors.isEmpty()) {
                            validRows++;

                        } else {
                            invalidRows++;

                            errors.add(new CsvRowValidationError(
                                    rowNumber,
                                    resourceCode,
                                    String.join("; ", rowErrors)
                            ));
                        }
                    }
                }
            }

            String summary;

            if (invalidRows == 0) {
                summary = "CSV validation successful for observation date "
                        + selectedDate + ".";
                batch.setStatus(ImportStatus.VALIDATED);

            } else {
                summary = "CSV validation completed with "
                        + invalidRows + " invalid row(s) for observation date "
                        + selectedDate;

                batch.setStatus(ImportStatus.REJECTED);
            }

            batch.setTotalRows(totalRows);
            batch.setValidRows(validRows);
            batch.setInvalidRows(invalidRows);
            batch.setDuplicateRows(duplicateRows);
            batch.setValidationSummary(summary);

            importBatchRepository.saveAndFlush(batch);

            return new CsvValidationResponse(
                    batch.getId(),
                    batch.getOriginalFileName(),
                    batch.getStatus().name(),
                    totalRows,
                    validRows,
                    invalidRows,
                    duplicateRows,
                    summary,
                    errors
            );

        } catch (ResponseStatusException exception) {

            batch.setStatus(ImportStatus.FAILED);
            batch.setValidationSummary(
                    "CSV validation failed: " + exception.getReason()
            );

            importBatchRepository.saveAndFlush(batch);

            throw exception;

        } catch (Exception exception) {

            batch.setStatus(ImportStatus.FAILED);
            batch.setValidationSummary(
                    "CSV validation failed: " + exception.getMessage()
            );

            importBatchRepository.saveAndFlush(batch);

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not validate the uploaded CSV",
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

    private Double parseQuantity(
            String value,
            String fieldName,
            List<String> errors
    ) {

        try {
            double quantity = Double.parseDouble(value.trim());

            if (!Double.isFinite(quantity)) {
                errors.add(fieldName + " must be a finite number");
                return null;
            }

            if (quantity < 0) {
                errors.add(fieldName + " cannot be negative");
                return null;
            }

            return quantity;

        } catch (Exception exception) {

            errors.add(fieldName + " must be a valid number");
            return null;
        }
    }
}
