package resourcesync.backend.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.dto.response.CsvRowValidationError;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Shared CSV parsing, validation, duplicate-detection, and coverage logic
 * used identically by validation and import services.
 */
final class CsvPipelineSupport {

    static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";
    static final String SYNTHETIC_EXPERIMENT = "SYNTHETIC_EXPERIMENT";
    static final int INITIAL_MINIMUM_DAYS = 90;
    static final double QUANTITY_TOLERANCE = 0.000001;
    static final long INITIAL_GENUINE_IMPORT_LOCK_KEY = 9020261225L;
    static final String AUTO_VALIDATED_SYNTHETIC_ACTOR = "AUTO_BACKEND_VALIDATION_SYNTHETIC";

    private static final Pattern ISO_DATE_PATTERN =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private static final Set<String> REQUIRED_HEADERS = Set.of(
            "snapshotDate",
            "departmentCode",
            "resourceCode",
            "unitOfMeasurement",
            "totalQuantity",
            "availableQuantity",
            "inUseQuantity",
            "unavailableQuantity",
            "availabilityStatus",
            "dataReliability",
            "dataSource"
    );

    private static final Set<String> VALID_AVAILABILITY_STATUSES = Set.of(
            "AVAILABLE",
            "PARTIALLY_AVAILABLE",
            "UNAVAILABLE",
            "UNKNOWN"
    );

    private static final Set<String> VALID_RELIABILITY_VALUES = Set.of(
            "CONFIRMED",
            "ESTIMATED",
            "UNKNOWN"
    );

    private CsvPipelineSupport() {
    }

    static String normalizeGenuineDatasetMode(
            String datasetMode,
            String errorMessage
    ) {
        String normalized = normalize(datasetMode);
        if (!GENUINE_HOSPITAL.equals(normalized)
                && !SYNTHETIC_EXPERIMENT.equals(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    errorMessage
            );
        }
        return normalized;
    }

    static CsvEvaluation parseAndEvaluate(
            Path csvPath,
            String datasetMode,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository snapshotRepository
    ) throws IOException {

        try (Reader reader = openUtf8CsvReader(csvPath);
             CSVParser parser = CSVFormat.DEFAULT.builder()
                     .setHeader()
                     .setSkipHeaderRecord(true)
                     .setTrim(true)
                     .build()
                     .parse(reader)) {

            Set<String> actualHeaders =
                    new HashSet<>(parser.getHeaderMap().keySet());

            if (!actualHeaders.containsAll(REQUIRED_HEADERS)) {
                Set<String> missingHeaders =
                        new HashSet<>(REQUIRED_HEADERS);
                missingHeaders.removeAll(actualHeaders);
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "CSV is missing required headers: " + missingHeaders
                );
            }

            List<CSVRecord> records = parser.getRecords();
            if (records.isEmpty()) {
                return CsvEvaluation.empty();
            }

            Map<String, Department> departments =
                    loadActiveDepartments(departmentRepository);
            Map<String, Resource> resources =
                    loadActiveResources(resourceRepository);

            List<ParsedRow> parsedRows = new ArrayList<>(records.size());
            Set<String> seenInCsvKeys = new HashSet<>();
            LocalDate dbQueryMinDate = null;
            LocalDate dbQueryMaxDate = null;

            for (CSVRecord record : records) {
                ParsedRow parsed = parseRow(
                        record,
                        datasetMode,
                        departments,
                        resources,
                        seenInCsvKeys
                );
                parsedRows.add(parsed);

                if (parsed.resource() != null && parsed.snapshotDate() != null) {
                    dbQueryMinDate = dbQueryMinDate == null
                            || parsed.snapshotDate().isBefore(dbQueryMinDate)
                            ? parsed.snapshotDate()
                            : dbQueryMinDate;
                    dbQueryMaxDate = dbQueryMaxDate == null
                            || parsed.snapshotDate().isAfter(dbQueryMaxDate)
                            ? parsed.snapshotDate()
                            : dbQueryMaxDate;
                }
            }

            Set<String> existingDbKeys = loadExistingSnapshotKeys(
                    snapshotRepository,
                    dbQueryMinDate,
                    dbQueryMaxDate,
                    datasetMode
            );

            return finalizeEvaluation(
                    parsedRows,
                    existingDbKeys
            );
        }
    }

    static final String AUTO_VALIDATED_ACTOR = "AUTO_BACKEND_VALIDATION";

    static ResourceDailySnapshot toAcceptedSnapshot(
            ParsedRow row,
            String datasetMode
    ) {
        ResourceDailySnapshot snapshot = new ResourceDailySnapshot();
        snapshot.setResource(row.resource());
        snapshot.setSnapshotDate(row.snapshotDate());
        snapshot.setDatasetMode(datasetMode);
        snapshot.setVerificationStatus(ResourceDailySnapshot.APPROVED);
        if (SYNTHETIC_EXPERIMENT.equals(datasetMode)) {
            snapshot.setVerifiedBy(AUTO_VALIDATED_SYNTHETIC_ACTOR);
            snapshot.setVerificationRemarks("Accepted automatically in isolated SYNTHETIC_EXPERIMENT mode");
            snapshot.setProvenanceStatus(ProvenanceStatus.CONFIRMED_SYNTHETIC);
            snapshot.setQuarantined(true);
            snapshot.setProvenanceNotes("Synthetic experiment observation — excluded from genuine hospital operations");
        } else {
            snapshot.setVerifiedBy(AUTO_VALIDATED_ACTOR);
            snapshot.setVerificationRemarks("Accepted automatically by backend CSV validation");
        }
        snapshot.setVerifiedAt(LocalDateTime.now());
        snapshot.setTotalQuantity(row.totalQuantity());
        snapshot.setAvailableQuantity(row.availableQuantity());
        snapshot.setInUseQuantity(row.inUseQuantity());
        snapshot.setUnavailableQuantity(row.unavailableQuantity());
        snapshot.setAvailabilityStatus(row.availabilityStatus());
        snapshot.setDataReliability(row.dataReliability());
        snapshot.setDataSource(row.dataSource());
        snapshot.setRemarks(row.remarks());
        return snapshot;
    }

    static String buildRejectionSummary(
            String prefix,
            List<String> errorMessages
    ) {
        String summary = prefix
                + errorMessages.size()
                + " error(s): "
                + String.join(" | ", errorMessages);
        if (summary.length() > 250) {
            return summary.substring(0, 247) + "...";
        }
        return summary;
    }

    static String sanitizeFailureSummary(
            String prefix,
            ResponseStatusException exception
    ) {
        String reason = exception.getReason();
        if (reason == null || reason.isBlank()) {
            return prefix + "HTTP " + exception.getStatusCode().value();
        }
        String summary = prefix + reason;
        return summary.length() > 250
                ? summary.substring(0, 247) + "..."
                : summary;
    }

    private static CsvEvaluation finalizeEvaluation(
            List<ParsedRow> parsedRows,
            Set<String> existingDbKeys
    ) {
        List<ParsedRow> validRows = new ArrayList<>();
        List<CsvRowValidationError> rowErrors = new ArrayList<>();
        List<String> importErrorMessages = new ArrayList<>();

        int validCount = 0;
        int invalidCount = 0;
        int duplicateCount = 0;

        LocalDate earliestValidDate = null;
        LocalDate latestValidDate = null;

        Map<Long, LocalDate> resourceMinDates = new TreeMap<>();
        Map<Long, LocalDate> resourceMaxDates = new TreeMap<>();
        Map<Long, Set<LocalDate>> observedDatesByResource = new HashMap<>();

        for (ParsedRow row : parsedRows) {
            List<String> errors = new ArrayList<>(row.errors());
            boolean isDuplicate = row.inCsvDuplicate();

            if (!row.inCsvDuplicate()
                    && row.duplicateKey() != null
                    && existingDbKeys.contains(row.duplicateKey())) {
                errors.add(
                        "Snapshot already exists for this resource "
                                + "and observation date"
                );
                isDuplicate = true;
            }

            if (errors.isEmpty()) {
                validCount++;
                validRows.add(row);

                LocalDate date = row.snapshotDate();
                earliestValidDate = earliestValidDate == null
                        || date.isBefore(earliestValidDate)
                        ? date
                        : earliestValidDate;
                latestValidDate = latestValidDate == null
                        || date.isAfter(latestValidDate)
                        ? date
                        : latestValidDate;

                Long resourceId = row.resource().getId();
                observedDatesByResource
                        .computeIfAbsent(resourceId, ignored -> new HashSet<>())
                        .add(date);
                resourceMinDates.merge(
                        resourceId,
                        date,
                        (existing, incoming) ->
                                existing.isBefore(incoming) ? existing : incoming
                );
                resourceMaxDates.merge(
                        resourceId,
                        date,
                        (existing, incoming) ->
                                existing.isAfter(incoming) ? existing : incoming
                );
            } else {
                invalidCount++;
                if (isDuplicate) {
                    duplicateCount++;
                }
                String joined = String.join("; ", errors);
                rowErrors.add(new CsvRowValidationError(
                        row.rowNumber(),
                        row.resourceCode(),
                        joined
                ));
                importErrorMessages.add(
                        "Row " + row.rowNumber() + ": " + joined
                );
            }
        }

        long validCoveredDays =
                (earliestValidDate != null && latestValidDate != null)
                        ? ChronoUnit.DAYS.between(
                                earliestValidDate,
                                latestValidDate
                        ) + 1
                        : 0;

        List<String> warnings = buildMissingDateWarnings(
                resourceMinDates,
                resourceMaxDates,
                observedDatesByResource
        );

        return new CsvEvaluation(
                parsedRows.size(),
                validCount,
                invalidCount,
                duplicateCount,
                earliestValidDate,
                latestValidDate,
                validCoveredDays,
                validRows,
                rowErrors,
                importErrorMessages,
                warnings
        );
    }

    private static List<String> buildMissingDateWarnings(
            Map<Long, LocalDate> resourceMinDates,
            Map<Long, LocalDate> resourceMaxDates,
            Map<Long, Set<LocalDate>> observedDatesByResource
    ) {
        List<String> warnings = new ArrayList<>();
        for (Map.Entry<Long, LocalDate> entry : resourceMinDates.entrySet()) {
            Long resourceId = entry.getKey();
            LocalDate start = entry.getValue();
            LocalDate end = resourceMaxDates.get(resourceId);

            long expectedDays = ChronoUnit.DAYS.between(start, end) + 1;
            long observedDays = observedDatesByResource
                    .getOrDefault(resourceId, Set.of())
                    .size();

            if (observedDays < expectedDays) {
                warnings.add(
                        "Resource ID " + resourceId
                                + " has "
                                + (expectedDays - observedDays)
                                + " missing observation date(s) between "
                                + start + " and " + end + "."
                );
            }
        }
        return warnings;
    }

    private static ParsedRow parseRow(
            CSVRecord record,
            String datasetMode,
            Map<String, Department> departments,
            Map<String, Resource> resources,
            Set<String> seenInCsvKeys
    ) {
        int rowNumber = (int) record.getRecordNumber() + 1;
        List<String> errors = new ArrayList<>();

        String departmentCode = "";
        String resourceCode = "";
        LocalDate snapshotDate = null;
        Resource resource = null;
        Double total = null;
        Double available = null;
        Double inUse = null;
        Double unavailable = null;
        String availabilityStatus = null;
        String reliability = null;
        String dataSource = null;
        String remarks = null;
        String duplicateKey = null;
        boolean inCsvDuplicate = false;

        try {
            departmentCode = safeRequiredValue(record, "departmentCode");
            resourceCode = safeRequiredValue(record, "resourceCode");
            snapshotDate = parseSnapshotDate(
                    safeRequiredValue(record, "snapshotDate"),
                    errors
            );

            if (snapshotDate != null && snapshotDate.isAfter(LocalDate.now())) {
                errors.add("Future observation dates are not allowed");
            }

            if (departmentCode.isBlank()) {
                errors.add("Department code is required");
            }
            if (resourceCode.isBlank()) {
                errors.add("Resource code is required");
            }

            Department department = departmentCode.isBlank()
                    ? null
                    : departments.get(normalize(departmentCode));

            if (!departmentCode.isBlank() && department == null) {
                errors.add("Active department not found: " + departmentCode);
            }

            if (department != null && !resourceCode.isBlank()) {
                resource = resources.get(
                        normalize(departmentCode) + "|" + normalize(resourceCode)
                );
                if (resource == null) {
                    errors.add("Active resource not found: " + resourceCode);
                } else if (SYNTHETIC_EXPERIMENT.equals(datasetMode)) {
                    if (resource.getProvenanceStatus() != ProvenanceStatus.CONFIRMED_SYNTHETIC) {
                        errors.add("SYNTHETIC_EXPERIMENT requires a resource with CONFIRMED_SYNTHETIC provenance: " + resourceCode);
                    }
                } else if (Boolean.TRUE.equals(resource.getQuarantined())
                        || resource.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC
                        || resource.getProvenanceStatus() == ProvenanceStatus.UNKNOWN_PROVENANCE) {
                    errors.add("Resource is quarantined / ineligible for genuine operational CSV import: " + resourceCode);
                }
            }

            String unit = safeRequiredValue(record, "unitOfMeasurement");
            if (unit.isBlank()) {
                errors.add("Unit of measurement is required");
            } else if (resource != null
                    && !normalize(unit).equals(
                            normalize(resource.getUnitOfMeasurement())
                    )) {
                errors.add(
                        "Unit does not match configured resource unit: "
                                + resource.getUnitOfMeasurement()
                );
            }

            total = parseQuantity(
                    safeRequiredValue(record, "totalQuantity"),
                    "Total quantity",
                    errors
            );
            available = parseQuantity(
                    safeRequiredValue(record, "availableQuantity"),
                    "Available quantity",
                    errors
            );
            inUse = parseQuantity(
                    safeRequiredValue(record, "inUseQuantity"),
                    "In-use quantity",
                    errors
            );
            unavailable = parseQuantity(
                    safeRequiredValue(record, "unavailableQuantity"),
                    "Unavailable quantity",
                    errors
            );

            if (total != null && available != null
                    && inUse != null && unavailable != null) {
                double calculated = available + inUse + unavailable;
                if (Math.abs(total - calculated) > QUANTITY_TOLERANCE) {
                    errors.add(
                            "Total quantity must equal "
                                    + "available + in-use + unavailable"
                    );
                }
            }

            availabilityStatus = normalize(
                    safeRequiredValue(record, "availabilityStatus")
            );
            if (!VALID_AVAILABILITY_STATUSES.contains(availabilityStatus)) {
                errors.add("Invalid availability status");
            }

            reliability = normalize(
                    safeRequiredValue(record, "dataReliability")
            );
            if (!VALID_RELIABILITY_VALUES.contains(reliability)) {
                errors.add("Invalid data reliability");
            }

            dataSource = optionalValue(record, "dataSource");
            remarks = optionalValue(record, "remarks");

            if (dataSource == null) {
                errors.add("Data source is required");
            } else if (dataSource.length() > 150) {
                errors.add("Data source cannot exceed 150 characters");
            }

            if (remarks != null && remarks.length() > 500) {
                errors.add("Remarks cannot exceed 500 characters");
            }

            if (resource != null && snapshotDate != null) {
                duplicateKey = resource.getId()
                        + "|" + snapshotDate
                        + "|" + datasetMode;
                if (!seenInCsvKeys.add(duplicateKey)) {
                    inCsvDuplicate = true;
                    errors.add(
                            "Duplicate resource and observation date within CSV"
                    );
                }
            }
        } catch (Exception exception) {
            errors.add("Unable to read this CSV row correctly");
        }

        return new ParsedRow(
                rowNumber,
                resourceCode,
                resource,
                snapshotDate,
                total,
                available,
                inUse,
                unavailable,
                availabilityStatus,
                reliability,
                dataSource,
                remarks,
                errors,
                duplicateKey,
                inCsvDuplicate
        );
    }

    private static Map<String, Department> loadActiveDepartments(
            DepartmentRepository departmentRepository
    ) {
        Map<String, Department> departments = new HashMap<>();
        for (Department department : departmentRepository.findByActiveTrue()) {
            departments.put(normalize(department.getDepartmentCode()), department);
        }
        return departments;
    }

    private static Map<String, Resource> loadActiveResources(
            ResourceRepository resourceRepository
    ) {
        Map<String, Resource> resources = new HashMap<>();
        for (Resource resource : resourceRepository.findByActiveTrue()) {
            if (resource.getDepartment() == null) {
                continue;
            }
            String key = normalize(resource.getDepartment().getDepartmentCode())
                    + "|" + normalize(resource.getResourceCode());
            resources.put(key, resource);
        }
        return resources;
    }

    private static Set<String> loadExistingSnapshotKeys(
            ResourceDailySnapshotRepository snapshotRepository,
            LocalDate minDate,
            LocalDate maxDate,
            String datasetMode
    ) {
        Set<String> existingKeys = new HashSet<>();
        if (minDate == null || maxDate == null) {
            return existingKeys;
        }
        List<ResourceDailySnapshot> existing =
                snapshotRepository.findBySnapshotDateBetweenAndDatasetMode(
                        minDate,
                        maxDate,
                        datasetMode
                );
        for (ResourceDailySnapshot snapshot : existing) {
            if (snapshot.getResource() == null
                    || snapshot.getResource().getId() == null
                    || snapshot.getSnapshotDate() == null) {
                continue;
            }
            existingKeys.add(
                    snapshot.getResource().getId()
                            + "|" + snapshot.getSnapshotDate()
                            + "|" + datasetMode
            );
        }
        return existingKeys;
    }

    private static Reader openUtf8CsvReader(Path csvPath) throws IOException {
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

    private static LocalDate parseSnapshotDate(
            String value,
            List<String> errors
    ) {
        if (value == null || value.isBlank()) {
            errors.add("Snapshot date is required");
            return null;
        }
        String trimmed = value.trim();
        if (!ISO_DATE_PATTERN.matcher(trimmed).matches()) {
            errors.add("Snapshot date must use yyyy-MM-dd format");
            return null;
        }
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeParseException exception) {
            errors.add("Snapshot date must use yyyy-MM-dd format");
            return null;
        }
    }

    private static Double parseQuantity(
            String value,
            String fieldName,
            List<String> errors
    ) {
        if (value == null || value.isBlank()) {
            errors.add(fieldName + " must be a valid number");
            return null;
        }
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

    private static String safeRequiredValue(CSVRecord record, String column) {
        if (!record.isMapped(column) || !record.isSet(column)) {
            return "";
        }
        String value = record.get(column);
        return value == null ? "" : value.trim();
    }

    private static String optionalValue(CSVRecord record, String column) {
        if (!record.isMapped(column) || !record.isSet(column)) {
            return null;
        }
        String value = record.get(column);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    record ParsedRow(
            int rowNumber,
            String resourceCode,
            Resource resource,
            LocalDate snapshotDate,
            Double totalQuantity,
            Double availableQuantity,
            Double inUseQuantity,
            Double unavailableQuantity,
            String availabilityStatus,
            String dataReliability,
            String dataSource,
            String remarks,
            List<String> errors,
            String duplicateKey,
            boolean inCsvDuplicate
    ) {
    }

    record CsvEvaluation(
            int totalRows,
            int validRows,
            int invalidRows,
            int duplicateRows,
            LocalDate earliestValidDate,
            LocalDate latestValidDate,
            long validCoveredDays,
            List<ParsedRow> validParsedRows,
            List<CsvRowValidationError> rowErrors,
            List<String> importErrorMessages,
            List<String> warnings
    ) {
        static CsvEvaluation empty() {
            return new CsvEvaluation(
                    0, 0, 0, 0,
                    null, null, 0,
                    List.of(), List.of(), List.of(), List.of()
            );
        }
    }
}
