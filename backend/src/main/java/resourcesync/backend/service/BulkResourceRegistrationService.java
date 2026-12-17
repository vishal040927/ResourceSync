
package resourcesync.backend.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import resourcesync.backend.dto.request.BulkResourceRow;
import resourcesync.backend.dto.response.BulkResourceRegistrationResponse;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class BulkResourceRegistrationService {

    private static final String REQUIRED_CLASSIFICATION =
            "SYNTHETIC_SIMULATION";

    private static final List<String> REQUIRED_HEADERS = List.of(
            "departmentCode",
            "departmentName",
            "resourceCode",
            "resourceName",
            "categoryCode",
            "unitOfMeasurement",
            "dataClassification"
    );

    private final DepartmentRepository departmentRepository;
    private final ResourceCategoryRepository resourceCategoryRepository;
    private final ResourceRepository resourceRepository;

    public BulkResourceRegistrationService(
            DepartmentRepository departmentRepository,
            ResourceCategoryRepository resourceCategoryRepository,
            ResourceRepository resourceRepository
    ) {
        this.departmentRepository = departmentRepository;
        this.resourceCategoryRepository = resourceCategoryRepository;
        this.resourceRepository = resourceRepository;
    }

    @Transactional
    public BulkResourceRegistrationResponse registerResources(
            MultipartFile file
    ) throws IOException {

        validateFile(file);

        List<BulkResourceRow> rows = parseCsv(file);

        if (rows.isEmpty()) {
            throw new IllegalArgumentException(
                    "The uploaded manifest contains no resource rows."
            );
        }

        Map<String, Department> departmentMap = new HashMap<>();

        for (Department department : departmentRepository.findAll()) {
            if (department.getDepartmentCode() != null) {
                departmentMap.put(
                        normalize(department.getDepartmentCode()),
                        department
                );
            }
        }

        Map<String, ResourceCategory> categoryMap = new HashMap<>();

        for (ResourceCategory category : resourceCategoryRepository.findAll()) {
            if (category.getCategoryCode() != null) {
                categoryMap.put(
                        normalize(category.getCategoryCode()),
                        category
                );
            }
        }

        Set<String> existingResourceKeys = new HashSet<>();

        for (Resource existing : resourceRepository.findAll()) {
            if (existing.getDepartment() != null
                    && existing.getDepartment().getId() != null
                    && existing.getResourceCode() != null) {

                existingResourceKeys.add(
                        existing.getDepartment().getId()
                                + "|"
                                + normalize(existing.getResourceCode())
                );
            }
        }

        Set<String> manifestKeys = new HashSet<>();

        List<Resource> resourcesToSave = new ArrayList<>();

        List<BulkResourceRegistrationResponse.RowResult> results =
                new ArrayList<>();

        int registeredCount = 0;
        int skippedCount = 0;
        int failedCount = 0;

        for (BulkResourceRow row : rows) {

            String resourceCode = row.resourceCode();

            try {
                validateRow(row);

                String departmentKey = normalize(row.departmentCode());
                String categoryKey = normalize(row.categoryCode());

                Department department = departmentMap.get(departmentKey);

                if (department == null
                        || !Boolean.TRUE.equals(department.getActive())) {
                    throw new IllegalArgumentException(
                            "Department code does not exist or is inactive: "
                                    + row.departmentCode()
                    );
                }

                ResourceCategory category = categoryMap.get(categoryKey);

                if (category == null
                        || !Boolean.TRUE.equals(category.getActive())) {
                    throw new IllegalArgumentException(
                            "Category code does not exist or is inactive: "
                                    + row.categoryCode()
                    );
                }

                String resourceKey = department.getId()
                        + "|" + normalize(resourceCode);

                if (!manifestKeys.add(resourceKey)) {
                    skippedCount++;

                    results.add(new BulkResourceRegistrationResponse.RowResult(
                            row.rowNumber(),
                            resourceCode,
                            row.resourceName(),
                            "SKIPPED",
                            "Duplicate resource code within the uploaded manifest."
                    ));

                    continue;
                }

                if (existingResourceKeys.contains(resourceKey)) {
                    skippedCount++;

                    results.add(new BulkResourceRegistrationResponse.RowResult(
                            row.rowNumber(),
                            resourceCode,
                            row.resourceName(),
                            "SKIPPED",
                            "Resource already exists in this department."
                    ));

                    continue;
                }

                Resource resource = new Resource();

                resource.setResourceName(row.resourceName().trim());
                resource.setResourceCode(
                        resourceCode.trim().toUpperCase(Locale.ROOT)
                );
                resource.setDescription(
                        "Synthetic resource master definition. "
                                + "Not evidence of actual hospital inventory."
                );
                resource.setUnitOfMeasurement(
                        row.unitOfMeasurement().trim()
                );
                resource.setDepartment(department);
                resource.setCategory(category);
                resource.setActive(true);

                resourcesToSave.add(resource);
                existingResourceKeys.add(resourceKey);

                registeredCount++;

                results.add(new BulkResourceRegistrationResponse.RowResult(
                        row.rowNumber(),
                        resourceCode,
                        row.resourceName(),
                        "READY",
                        "Resource passed validation and is ready for registration."
                ));

            } catch (IllegalArgumentException exception) {
                failedCount++;

                results.add(new BulkResourceRegistrationResponse.RowResult(
                        row.rowNumber(),
                        resourceCode,
                        row.resourceName(),
                        "FAILED",
                        exception.getMessage()
                ));
            }
        }

        if (!resourcesToSave.isEmpty()) {
            resourceRepository.saveAll(resourcesToSave);

            results.replaceAll(result -> {
                if ("READY".equals(result.status())) {
                    return new BulkResourceRegistrationResponse.RowResult(
                            result.rowNumber(),
                            result.resourceCode(),
                            result.resourceName(),
                            "REGISTERED",
                            "Resource successfully registered."
                    );
                }

                return result;
            });
        }

        return new BulkResourceRegistrationResponse(
                rows.size(),
                registeredCount,
                skippedCount,
                failedCount,
                LocalDateTime.now(),
                results
        );
    }

    private List<BulkResourceRow> parseCsv(
            MultipartFile file
    ) throws IOException {

        List<BulkResourceRow> rows = new ArrayList<>();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreHeaderCase(true)
                .setTrim(true)
                .build();

        try (
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(
                                file.getInputStream(),
                                StandardCharsets.UTF_8
                        )
                );
                CSVParser parser = format.parse(reader)
        ) {

            Map<String, String> headerMapping = new HashMap<>();

            for (String actualHeader : parser.getHeaderMap().keySet()) {

                String normalizedHeader = normalizeHeader(actualHeader);

                if (headerMapping.containsKey(normalizedHeader)) {
                    throw new IllegalArgumentException(
                            "Duplicate CSV header detected: " + actualHeader
                    );
                }

                headerMapping.put(normalizedHeader, actualHeader);
            }

            for (String requiredHeader : REQUIRED_HEADERS) {

                if (!headerMapping.containsKey(
                        normalizeHeader(requiredHeader)
                )) {
                    throw new IllegalArgumentException(
                            "Missing required CSV header: "
                                    + requiredHeader
                                    + ". Headers detected: "
                                    + parser.getHeaderMap().keySet()
                    );
                }
            }

            for (CSVRecord record : parser) {

                long rowNumber = record.getRecordNumber() + 1;

                rows.add(new BulkResourceRow(
                        rowNumber,
                        getValue(record, headerMapping, "departmentCode"),
                        getValue(record, headerMapping, "departmentName"),
                        getValue(record, headerMapping, "resourceCode"),
                        getValue(record, headerMapping, "resourceName"),
                        getValue(record, headerMapping, "categoryCode"),
                        getValue(record, headerMapping, "unitOfMeasurement"),
                        getValue(record, headerMapping, "dataClassification")
                ));
            }
        }

        return rows;
    }

    private String getValue(
            CSVRecord record,
            Map<String, String> headerMapping,
            String requiredHeader
    ) {

        String actualHeader = headerMapping.get(
                normalizeHeader(requiredHeader)
        );

        return record.get(actualHeader);
    }

    private String normalizeHeader(String value) {

        if (value == null) {
            return "";
        }

        String cleaned = value
                .replace("\uFEFF", "")
                .replace("\uFFFD", "")
                .trim();

        return cleaned.replaceAll("[^a-zA-Z0-9]", "")
                .toLowerCase(Locale.ROOT);
    }

    private void validateFile(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please upload a non-empty CSV manifest."
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null
                || !filename.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new IllegalArgumentException(
                    "Only CSV files are accepted."
            );
        }
    }

    private void validateRow(BulkResourceRow row) {

        requireValue(row.departmentCode(), "departmentCode");
        requireValue(row.resourceCode(), "resourceCode");
        requireValue(row.resourceName(), "resourceName");
        requireValue(row.categoryCode(), "categoryCode");
        requireValue(row.unitOfMeasurement(), "unitOfMeasurement");
        requireValue(row.dataClassification(), "dataClassification");

        if (!REQUIRED_CLASSIFICATION.equalsIgnoreCase(
                row.dataClassification().trim()
        )) {
            throw new IllegalArgumentException(
                    "Only rows labelled SYNTHETIC_SIMULATION are accepted."
            );
        }

        if (row.resourceCode().trim().length() > 50) {
            throw new IllegalArgumentException(
                    "resourceCode exceeds the 50-character limit."
            );
        }

        if (row.resourceName().trim().length() > 150) {
            throw new IllegalArgumentException(
                    "resourceName exceeds the 150-character limit."
            );
        }

        if (row.unitOfMeasurement().trim().length() > 30) {
            throw new IllegalArgumentException(
                    "unitOfMeasurement exceeds the 30-character limit."
            );
        }
    }

    private void requireValue(String value, String fieldName) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing required value: " + fieldName
            );
        }
    }

    private String normalize(String value) {

        if (value == null) {
            return "";
        }

        return value.trim().toUpperCase(Locale.ROOT);
    }
}
