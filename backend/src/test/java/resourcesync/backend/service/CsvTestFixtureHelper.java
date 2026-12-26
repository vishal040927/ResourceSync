package resourcesync.backend.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

final class CsvTestFixtureHelper {

    static final String HEADER =
            "snapshotDate,departmentCode,resourceCode,unitOfMeasurement,"
                    + "totalQuantity,availableQuantity,inUseQuantity,"
                    + "unavailableQuantity,availabilityStatus,"
                    + "dataReliability,dataSource,remarks";

    private final HospitalRepository hospitalRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceCategoryRepository categoryRepository;
    private final ResourceRepository resourceRepository;
    private final ImportBatchRepository importBatchRepository;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    private final List<Long> hospitalIds =
            Collections.synchronizedList(new ArrayList<>());
    private final List<Long> departmentIds =
            Collections.synchronizedList(new ArrayList<>());
    private final List<Long> categoryIds =
            Collections.synchronizedList(new ArrayList<>());
    private final List<Long> resourceIds =
            Collections.synchronizedList(new ArrayList<>());
    private final List<Long> batchIds =
            Collections.synchronizedList(new ArrayList<>());
    private final List<Path> uploadedFiles =
            Collections.synchronizedList(new ArrayList<>());

    CsvTestFixtureHelper(
            HospitalRepository hospitalRepository,
            DepartmentRepository departmentRepository,
            ResourceCategoryRepository categoryRepository,
            ResourceRepository resourceRepository,
            ImportBatchRepository importBatchRepository,
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate
    ) {
        this.hospitalRepository = hospitalRepository;
        this.departmentRepository = departmentRepository;
        this.categoryRepository = categoryRepository;
        this.resourceRepository = resourceRepository;
        this.importBatchRepository = importBatchRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    TestResources createIsolatedFixtures() {
        String token = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return transactionTemplate.execute(status -> {
            // Reuse the single active partner hospital so the DB singleton constraint stays enforced.
            Hospital hospital = hospitalRepository.findByActiveTrue().stream()
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No active hospital found for test fixtures"));

            Department deptA = new Department();
            deptA.setDepartmentName("Test General Ward " + token);
            deptA.setDepartmentCode("T_GEN_" + token);
            deptA.setHospital(hospital);
            deptA.setActive(true);
            deptA = departmentRepository.saveAndFlush(deptA);
            departmentIds.add(deptA.getId());

            Department deptB = new Department();
            deptB.setDepartmentName("Test ICU Ward " + token);
            deptB.setDepartmentCode("T_ICU_" + token);
            deptB.setHospital(hospital);
            deptB.setActive(true);
            deptB = departmentRepository.saveAndFlush(deptB);
            departmentIds.add(deptB.getId());

            ResourceCategory category = new ResourceCategory();
            category.setCategoryName("Test Bed Category " + token);
            category.setCategoryCode("T_CAT_" + token);
            category.setActive(true);
            category = categoryRepository.saveAndFlush(category);
            categoryIds.add(category.getId());

            Resource resourceA = new Resource();
            resourceA.setResourceName("Test General Beds " + token);
            resourceA.setResourceCode("T_BED_" + token);
            resourceA.setUnitOfMeasurement("beds");
            resourceA.setAssetClass(AssetClass.BED);
            resourceA.setDepartment(deptA);
            resourceA.setCategory(category);
            resourceA.setSafetyThresholdPercentage(20.0);
            resourceA.setActive(true);
            resourceA = resourceRepository.saveAndFlush(resourceA);
            resourceIds.add(resourceA.getId());

            Resource resourceB = new Resource();
            resourceB.setResourceName("Test ICU Beds " + token);
            resourceB.setResourceCode("T_ICUBED_" + token);
            resourceB.setUnitOfMeasurement("beds");
            resourceB.setAssetClass(AssetClass.BED);
            resourceB.setDepartment(deptB);
            resourceB.setCategory(category);
            resourceB.setSafetyThresholdPercentage(20.0);
            resourceB.setActive(true);
            resourceB = resourceRepository.saveAndFlush(resourceB);
            resourceIds.add(resourceB.getId());

            Resource resourceC = new Resource();
            resourceC.setResourceName("Test Oxygen Cylinders " + token);
            resourceC.setResourceCode("T_OXY_" + token);
            resourceC.setUnitOfMeasurement("cylinders");
            resourceC.setAssetClass(AssetClass.OXYGEN);
            resourceC.setDepartment(deptA);
            resourceC.setCategory(category);
            resourceC.setSafetyThresholdPercentage(25.0);
            resourceC.setActive(true);
            resourceC = resourceRepository.saveAndFlush(resourceC);
            resourceIds.add(resourceC.getId());

            return new TestResources(deptA, deptB, resourceA, resourceB, resourceC);
        });
    }

    MockMultipartFile csvFile(String fileName, List<String> rows) {
        StringBuilder sb = new StringBuilder(HEADER).append("\n");
        for (String row : rows) {
            sb.append(row).append("\n");
        }
        return new MockMultipartFile(
                "file",
                fileName,
                "text/csv",
                sb.toString().getBytes(StandardCharsets.UTF_8)
        );
    }

    String row(
            LocalDate date,
            Resource resource,
            double total,
            double available,
            double inUse,
            double unavailable
    ) {
        return row(
                date.toString(),
                resource.getDepartment().getDepartmentCode(),
                resource.getResourceCode(),
                resource.getUnitOfMeasurement(),
                total,
                available,
                inUse,
                unavailable,
                "PARTIALLY_AVAILABLE",
                "CONFIRMED",
                "HOSPITAL_ERP_EXPORT",
                "Controlled test observation"
        );
    }

    String row(
            String date,
            String departmentCode,
            String resourceCode,
            String unit,
            double total,
            double available,
            double inUse,
            double unavailable,
            String availabilityStatus,
            String reliability,
            String dataSource,
            String remarks
    ) {
        return String.join(",",
                date,
                departmentCode,
                resourceCode,
                unit,
                String.valueOf(total),
                String.valueOf(available),
                String.valueOf(inUse),
                String.valueOf(unavailable),
                availabilityStatus,
                reliability,
                dataSource,
                remarks
        );
    }

    ImportBatch trackBatch(Long batchId) {
        batchIds.add(batchId);
        ImportBatch batch = importBatchRepository.findById(batchId).orElseThrow();
        if (batch.getStoragePath() != null && !batch.getStoragePath().isBlank()) {
            uploadedFiles.add(Path.of(batch.getStoragePath()));
        }
        return batch;
    }

    void trackUploadedFile(Path path) {
        if (path != null) {
            uploadedFiles.add(path);
        }
    }

    void cleanup() {
        transactionTemplate.executeWithoutResult(status -> {
            for (Long resId : resourceIds) {
                jdbcTemplate.update(
                        "DELETE FROM observation_audit_events "
                                + "WHERE entity_type = 'BED_SNAPSHOT' AND entity_id IN ("
                                + "SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)",
                        resId
                );
                jdbcTemplate.update(
                        "DELETE FROM asset_dq_assessments WHERE resource_id = ?",
                        resId
                );
                jdbcTemplate.update(
                        "DELETE FROM data_quality_assessments "
                                + "WHERE snapshot_id IN ("
                                + "SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)",
                        resId
                );
                jdbcTemplate.update(
                        "DELETE FROM resource_current_status WHERE resource_id = ?",
                        resId
                );
                jdbcTemplate.update(
                        "DELETE FROM resource_daily_snapshots WHERE resource_id = ?",
                        resId
                );
            }
            for (Long batchId : batchIds) {
                jdbcTemplate.update(
                        "DELETE FROM observation_audit_events WHERE entity_type = 'IMPORT_BATCH' AND entity_id = ?",
                        batchId
                );
                jdbcTemplate.update(
                        "DELETE FROM import_batches WHERE id = ?",
                        batchId
                );
            }
            for (Long resId : resourceIds) {
                jdbcTemplate.update(
                        "DELETE FROM resources WHERE id = ?",
                        resId
                );
            }
            for (Long deptId : departmentIds) {
                jdbcTemplate.update(
                        "DELETE FROM departments WHERE id = ?",
                        deptId
                );
            }
            for (Long catId : categoryIds) {
                jdbcTemplate.update(
                        "DELETE FROM resource_categories WHERE id = ?",
                        catId
                );
            }
            for (Long hospId : hospitalIds) {
                jdbcTemplate.update(
                        "DELETE FROM hospitals WHERE id = ?",
                        hospId
                );
            }
        });

        for (Path path : uploadedFiles) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // Best-effort temp upload cleanup
            }
        }

        hospitalIds.clear();
        departmentIds.clear();
        categoryIds.clear();
        resourceIds.clear();
        batchIds.clear();
        uploadedFiles.clear();
    }

    record TestResources(
            Department deptA,
            Department deptB,
            Resource resourceA,
            Resource resourceB,
            Resource resourceC
    ) {
    }
}
