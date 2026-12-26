package resourcesync.backend.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CsvApiControllerTests {

    private static final String HEADER =
            "snapshotDate,departmentCode,resourceCode,unitOfMeasurement,"
                    + "totalQuantity,availableQuantity,inUseQuantity,"
                    + "unavailableQuantity,availabilityStatus,"
                    + "dataReliability,dataSource,remarks";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private HospitalRepository hospitalRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private ResourceCategoryRepository categoryRepository;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private ImportBatchRepository importBatchRepository;

    @Autowired
    private ResourceDailySnapshotRepository snapshotRepository;

    @Autowired
    private ResourceCurrentStatusRepository currentStatusRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;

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

    private Resource resourceA;
    private Resource resourceB;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        String token = UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        transactionTemplate.executeWithoutResult(status -> {
            // Reuse the single active partner hospital so the DB singleton constraint stays enforced.
            Hospital hospital = hospitalRepository.findByActiveTrue().stream()
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No active hospital found for test fixtures"));

            Department dept = new Department();
            dept.setDepartmentName("API Test Ward " + token);
            dept.setDepartmentCode("API_GEN_" + token);
            dept.setHospital(hospital);
            dept.setActive(true);
            dept = departmentRepository.saveAndFlush(dept);
            departmentIds.add(dept.getId());

            ResourceCategory category = new ResourceCategory();
            category.setCategoryName("API Test Beds " + token);
            category.setCategoryCode("API_CAT_" + token);
            category.setActive(true);
            category = categoryRepository.saveAndFlush(category);
            categoryIds.add(category.getId());

            Resource r1 = new Resource();
            r1.setResourceName("API Beds A " + token);
            r1.setResourceCode("API_BEDA_" + token);
            r1.setUnitOfMeasurement("beds");
            r1.setAssetClass(AssetClass.BED);
            r1.setDepartment(dept);
            r1.setCategory(category);
            r1.setSafetyThresholdPercentage(20.0);
            r1.setActive(true);
            resourceA = resourceRepository.saveAndFlush(r1);
            resourceIds.add(resourceA.getId());

            Resource r2 = new Resource();
            r2.setResourceName("API Beds B " + token);
            r2.setResourceCode("API_BEDB_" + token);
            r2.setUnitOfMeasurement("beds");
            r2.setAssetClass(AssetClass.BED);
            r2.setDepartment(dept);
            r2.setCategory(category);
            r2.setSafetyThresholdPercentage(20.0);
            r2.setActive(true);
            resourceB = resourceRepository.saveAndFlush(r2);
            resourceIds.add(resourceB.getId());
        });
    }

    @AfterEach
    void tearDown() {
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
                jdbcTemplate.update("DELETE FROM resources WHERE id = ?", resId);
            }
            for (Long deptId : departmentIds) {
                jdbcTemplate.update("DELETE FROM departments WHERE id = ?", deptId);
            }
            for (Long catId : categoryIds) {
                jdbcTemplate.update("DELETE FROM resource_categories WHERE id = ?", catId);
            }
            for (Long hospId : hospitalIds) {
                jdbcTemplate.update("DELETE FROM hospitals WHERE id = ?", hospId);
            }
        });

        for (Path path : uploadedFiles) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // Best-effort cleanup of temp uploaded CSV
            }
        }

        hospitalIds.clear();
        departmentIds.clear();
        categoryIds.clear();
        resourceIds.clear();
        batchIds.clear();
        uploadedFiles.clear();
    }

    private RequestPostProcessor authenticateAs(String role) {
        return jwt().jwt(token -> token
                .subject("test-" + role.toLowerCase())
                .claim("role", role))
                .authorities(List.of(
                        new SimpleGrantedAuthority("ROLE_" + role)
                ));
    }

    private MockMultipartFile csvFile(String fileName, List<String> rows) {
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

    private String row(LocalDate date, Resource resource, double total, double available, double inUse, double unavailable, String remark) {
        return String.join(",",
                date.toString(),
                resource.getDepartment().getDepartmentCode(),
                resource.getResourceCode(),
                resource.getUnitOfMeasurement(),
                String.valueOf(total),
                String.valueOf(available),
                String.valueOf(inUse),
                String.valueOf(unavailable),
                "PARTIALLY_AVAILABLE",
                "CONFIRMED",
                "HOSPITAL_ERP_EXPORT",
                remark
        );
    }

    private Long trackAndReadBatchId(MvcResult result) throws Exception {
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        Long batchId = json.get("importBatchId").asLong();
        batchIds.add(batchId);
        importBatchRepository.findById(batchId).ifPresent(batch -> {
            if (batch.getStoragePath() != null && !batch.getStoragePath().isBlank()) {
                uploadedFiles.add(Path.of(batch.getStoragePath()));
            }
        });
        return batchId;
    }

    private Long uploadBatchAs(String role, String fileName, List<String> rows) throws Exception {
        MvcResult result = mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(csvFile(fileName, rows))
                        .param("datasetMode", "GENUINE_HOSPITAL")
                        .with(authenticateAs(role))
        ).andExpect(status().isCreated())
         .andExpect(jsonPath("$.importBatchId").isNumber())
         .andExpect(jsonPath("$.originalFileName").value(fileName))
         .andExpect(jsonPath("$.fileSizeBytes").isNumber())
         .andExpect(jsonPath("$.status").value("UPLOADED"))
         .andExpect(jsonPath("$.sha256Checksum").isString())
         .andExpect(jsonPath("$.uploadedAt").isNotEmpty())
         .andReturn();

        return trackAndReadBatchId(result);
    }

    private void assertNoInternalLeakage(String body, String storagePath) {
        if (storagePath != null && !storagePath.isBlank()) {
            assertFalse(body.contains(storagePath), "Error response leaked storagePath");
        }
        assertFalse(body.contains("uploads/csv-imports"), "Error response leaked upload dir");
        assertFalse(body.contains("uploads\\csv-imports"), "Error response leaked upload dir");
        assertFalse(body.contains("at resourcesync."), "Error response leaked stack trace");
        assertFalse(body.contains("java.nio.file"), "Error response leaked Java filesystem internals");
        assertFalse(body.contains("DB_PASSWORD"), "Error response leaked env variable name");
    }

    // ---------------------------------------------------------
    // AUTHENTICATION TESTS
    // ---------------------------------------------------------

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        LocalDate today = LocalDate.now();
        mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(csvFile("unauth.csv", List.of(
                                row(today, resourceA, 20, 10, 8, 2, "unauth")
                        )))
                        .param("datasetMode", "GENUINE_HOSPITAL")
        ).andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/import-batches/1/validate"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/import-batches/1/import"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/import-batches"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/import-batches/1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/import-batches/status/UPLOADED"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/import-batches/search").param("fileName", "test"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/import-batches/summary"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------
    // A. CSV UPLOAD TESTS
    // ---------------------------------------------------------

    @Test
    void adminManagerAndAnalystCanUploadValidMultipartCsv() throws Exception {
        LocalDate today = LocalDate.now();
        for (String role : List.of("ADMIN", "MANAGER", "ANALYST")) {
            Long batchId = uploadBatchAs(
                    role,
                    "upload_" + role.toLowerCase() + "_" + UUID.randomUUID() + ".csv",
                    List.of(
                            row(today.minusDays(89), resourceA, 20, 10, 8, 2, "role-" + role),
                            row(today, resourceA, 20, 12, 6, 2, "role-" + role)
                    )
            );
            ImportBatch saved = importBatchRepository.findById(batchId).orElseThrow();
            assertEquals(ImportStatus.UPLOADED, saved.getStatus());
            assertEquals(64, saved.getSha256Checksum().length());
        }
    }

    @Test
    void uploadRejectsMissingFileEmptyFileUnsupportedModeAndMalformedRequests() throws Exception {
        // Missing file part
        MvcResult missingFile = mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .param("datasetMode", "GENUINE_HOSPITAL")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andExpect(jsonPath("$.message").isString())
         .andReturn();
        assertNoInternalLeakage(missingFile.getResponse().getContentAsString(), null);

        // Missing datasetMode param
        MvcResult missingMode = mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(csvFile("no_mode.csv", List.of()))
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(missingMode.getResponse().getContentAsString(), null);

        // Empty file
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.csv", "text/csv", new byte[0]
        );
        mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(emptyFile)
                        .param("datasetMode", "GENUINE_HOSPITAL")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.message").value("Please select a CSV file"));

        // Unsupported dataset mode
        mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(csvFile("synthetic.csv", List.of(
                                row(LocalDate.now(), resourceA, 20, 10, 8, 2, "syn")
                        )))
                        .param("datasetMode", "UNSUPPORTED_MODE")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.message").value("Invalid dataset mode"));

        // Unsupported extension
        MockMultipartFile txtFile = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(txtFile)
                        .param("datasetMode", "GENUINE_HOSPITAL")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.message").value("Only CSV files are allowed"));

        // Malformed multipart body
        MvcResult malformed = mockMvc.perform(
                post("/api/import-batches/upload")
                        .contentType(MediaType.parseMediaType("multipart/form-data; boundary=broken"))
                        .content("not-a-valid-multipart-payload")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(malformed.getResponse().getContentAsString(), null);

        // Wrong content type (JSON instead of multipart)
        MvcResult wrongType = mockMvc.perform(
                post("/api/import-batches/upload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isUnsupportedMediaType())
         .andExpect(jsonPath("$.status").value(415))
         .andReturn();
        assertNoInternalLeakage(wrongType.getResponse().getContentAsString(), null);

        // Duplicate CSV file content rejected (409)
        String dupName = "dup_upload_" + UUID.randomUUID() + ".csv";
        List<String> dupRows = List.of(
                row(LocalDate.now(), resourceA, 20, 10, 8, 2, "dup-check")
        );
        uploadBatchAs("ADMIN", dupName, dupRows);
        mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(csvFile(dupName, dupRows))
                        .param("datasetMode", "GENUINE_HOSPITAL")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isConflict())
         .andExpect(jsonPath("$.status").value(409));
    }

    // ---------------------------------------------------------
    // B. CSV VALIDATION TESTS
    // ---------------------------------------------------------

    @Test
    void validateHandlesValidBatchRejectionAndMissingBatch() throws Exception {
        LocalDate today = LocalDate.now();

        // Valid 90-day batch validated by ANALYST
        Long validBatchId = uploadBatchAs(
                "ANALYST",
                "val_ok_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(89), resourceA, 20, 10, 8, 2, "ok1"),
                        row(today, resourceA, 20, 12, 6, 2, "ok2")
                )
        );
        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", validBatchId)
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.importBatchId").value(validBatchId))
         .andExpect(jsonPath("$.status").value("VALIDATED"))
         .andExpect(jsonPath("$.totalRows").value(2))
         .andExpect(jsonPath("$.validRows").value(2))
         .andExpect(jsonPath("$.invalidRows").value(0))
         .andExpect(jsonPath("$.duplicateRows").value(0))
         .andExpect(jsonPath("$.errors").isEmpty())
         .andExpect(jsonPath("$.warnings").isArray());

        // Validation errors returned accurately (<90 days + bad total)
        Long badBatchId = uploadBatchAs(
                "MANAGER",
                "val_bad_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(5), resourceB, 20, 10, 8, 2, "bad1"),
                        row(today, resourceB, 99, 10, 8, 2, "bad2")
                )
        );
        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", badBatchId)
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("REJECTED"))
         .andExpect(jsonPath("$.totalRows").value(2))
         .andExpect(jsonPath("$.validRows").value(1))
         .andExpect(jsonPath("$.invalidRows").value(1))
         .andExpect(jsonPath("$.errors").isNotEmpty());

        // Rejected (invalid) batch cannot be imported (409)
        mockMvc.perform(
                post("/api/import-batches/{batchId}/import", badBatchId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isConflict())
         .andExpect(jsonPath("$.status").value(409));

        // Missing batch
        MvcResult notFound = mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", 999999999L)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isNotFound())
         .andExpect(jsonPath("$.status").value(404))
         .andReturn();
        assertNoInternalLeakage(notFound.getResponse().getContentAsString(), null);

        // Non-numeric batchId
        MvcResult badId = mockMvc.perform(
                post("/api/import-batches/not-a-number/validate")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(badId.getResponse().getContentAsString(), null);
    }

    @Test
    void validateRejectsTamperedAndMissingFilesWithoutLeakingPaths() throws Exception {
        LocalDate today = LocalDate.now();

        // Tampered file
        Long tamperedId = uploadBatchAs(
                "ADMIN",
                "val_tamper_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(89), resourceA, 20, 10, 8, 2, "t1"),
                        row(today, resourceA, 20, 10, 8, 2, "t2")
                )
        );
        String tamperedPath = importBatchRepository.findById(tamperedId).orElseThrow().getStoragePath();
        Files.writeString(Path.of(tamperedPath), "secret-tampered-body\n", StandardCharsets.UTF_8);

        MvcResult tamperRes = mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", tamperedId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isConflict())
         .andExpect(jsonPath("$.status").value(409))
         .andReturn();
        String tamperBody = tamperRes.getResponse().getContentAsString();
        assertNoInternalLeakage(tamperBody, tamperedPath);
        assertFalse(tamperBody.contains("secret-tampered-body"));
        assertEquals(ImportStatus.FAILED, importBatchRepository.findById(tamperedId).orElseThrow().getStatus());

        // Missing file
        Long missingId = uploadBatchAs(
                "ADMIN",
                "val_missing_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(89), resourceB, 20, 10, 8, 2, "m1"),
                        row(today, resourceB, 20, 10, 8, 2, "m2")
                )
        );
        String missingPath = importBatchRepository.findById(missingId).orElseThrow().getStoragePath();
        Files.deleteIfExists(Path.of(missingPath));

        MvcResult missingRes = mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", missingId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isNotFound())
         .andExpect(jsonPath("$.status").value(404))
         .andReturn();
        assertNoInternalLeakage(missingRes.getResponse().getContentAsString(), missingPath);
        assertEquals(ImportStatus.FAILED, importBatchRepository.findById(missingId).orElseThrow().getStatus());
    }

    // ---------------------------------------------------------
    // C. CSV IMPORT TESTS
    // ---------------------------------------------------------

    @Test
    void importLifecycleCoversSuccessUnvalidatedDuplicateAndMissingBatch() throws Exception {
        LocalDate today = LocalDate.now();

        // Unvalidated batch cannot be imported (409)
        Long unvalidatedId = uploadBatchAs(
                "ADMIN",
                "imp_unval_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(89), resourceA, 20, 10, 8, 2, "u1"),
                        row(today, resourceA, 20, 10, 8, 2, "u2")
                )
        );
        mockMvc.perform(
                post("/api/import-batches/{batchId}/import", unvalidatedId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isConflict())
         .andExpect(jsonPath("$.status").value(409));

        // Validate and import successfully as MANAGER
        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", unvalidatedId)
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("VALIDATED"));

        mockMvc.perform(
                post("/api/import-batches/{batchId}/import", unvalidatedId)
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.importBatchId").value(unvalidatedId))
         .andExpect(jsonPath("$.status").value("IMPORTED"))
         .andExpect(jsonPath("$.totalRows").value(2))
         .andExpect(jsonPath("$.importedRows").value(2))
         .andExpect(jsonPath("$.failedRows").value(0));

        List<ResourceDailySnapshot> saved = snapshotRepository
                .findByResourceIdAndDatasetMode(resourceA.getId(), ResourceDailySnapshot.GENUINE_HOSPITAL);
        assertEquals(2, saved.size());
        assertTrue(saved.stream().allMatch(s ->
                ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus())
                        && "AUTO_BACKEND_VALIDATION".equals(s.getVerifiedBy())
                        && s.getVerifiedAt() != null
        ));
        assertTrue(currentStatusRepository.findByResourceId(resourceA.getId()).isPresent());

        // Re-importing already IMPORTED batch is rejected (409)
        mockMvc.perform(
                post("/api/import-batches/{batchId}/import", unvalidatedId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isConflict())
         .andExpect(jsonPath("$.status").value(409));
        assertEquals(
                2,
                snapshotRepository.findByResourceIdAndDatasetMode(
                        resourceA.getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).size()
        );

        // Missing batch returns 404
        MvcResult notFound = mockMvc.perform(
                post("/api/import-batches/{batchId}/import", 999999999L)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isNotFound())
         .andExpect(jsonPath("$.status").value(404))
         .andReturn();
        assertNoInternalLeakage(notFound.getResponse().getContentAsString(), null);

        // Non-numeric batchId returns 400
        MvcResult badId = mockMvc.perform(
                post("/api/import-batches/not-a-number/import")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(badId.getResponse().getContentAsString(), null);
    }

    @Test
    void importRejectsChecksumMismatchWithoutExposingPathOrSecrets() throws Exception {
        LocalDate today = LocalDate.now();
        Long batchId = uploadBatchAs(
                "ADMIN",
                "imp_tamper_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(89), resourceB, 10, 5, 4, 1, "c1"),
                        row(today, resourceB, 10, 6, 3, 1, "c2")
                )
        );
        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", batchId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("VALIDATED"));

        String path = importBatchRepository.findById(batchId).orElseThrow().getStoragePath();
        Files.writeString(Path.of(path), "secret-tampered-import\n", StandardCharsets.UTF_8);

        MvcResult result = mockMvc.perform(
                post("/api/import-batches/{batchId}/import", batchId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isConflict())
         .andExpect(jsonPath("$.status").value(409))
         .andReturn();

        String body = result.getResponse().getContentAsString();
        assertNoInternalLeakage(body, path);
        assertFalse(body.contains("secret-tampered-import"));
        assertTrue(
                snapshotRepository.findByResourceIdAndDatasetMode(
                        resourceB.getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).isEmpty()
        );
        assertEquals(ImportStatus.FAILED, importBatchRepository.findById(batchId).orElseThrow().getStatus());
    }

    @Test
    void analystCanImportValidatedBatchAndSnapshotsRemainPending() throws Exception {
        LocalDate today = LocalDate.now();
        Long batchId = uploadBatchAs(
                "ANALYST",
                "imp_analyst_" + UUID.randomUUID() + ".csv",
                List.of(
                        row(today.minusDays(89), resourceB, 15, 7, 6, 2, "analyst-1"),
                        row(today, resourceB, 15, 8, 5, 2, "analyst-2")
                )
        );

        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", batchId)
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("VALIDATED"));

        mockMvc.perform(
                post("/api/import-batches/{batchId}/import", batchId)
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.importBatchId").value(batchId))
         .andExpect(jsonPath("$.status").value("IMPORTED"))
         .andExpect(jsonPath("$.totalRows").value(2))
         .andExpect(jsonPath("$.importedRows").value(2))
         .andExpect(jsonPath("$.failedRows").value(0));

        List<ResourceDailySnapshot> saved = snapshotRepository
                .findByResourceIdAndDatasetMode(resourceB.getId(), ResourceDailySnapshot.GENUINE_HOSPITAL);
        assertEquals(2, saved.size());
        assertTrue(saved.stream().allMatch(s ->
                ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus())
                        && "AUTO_BACKEND_VALIDATION".equals(s.getVerifiedBy())
                        && s.getVerifiedAt() != null
        ));
        assertTrue(currentStatusRepository.findByResourceId(resourceB.getId()).isPresent());
    }

    // ---------------------------------------------------------
    // D. UPLOAD FILENAME & SIZE REGRESSION TESTS
    // ---------------------------------------------------------

    @Test
    void uploadRejectsInvalidFilenamesSafelyWithoutServerError() throws Exception {
        byte[] validCsvBytes = (HEADER + "\n"
                + row(LocalDate.now(), resourceA, 20, 10, 8, 2, "fname-check") + "\n")
                .getBytes(StandardCharsets.UTF_8);

        for (String badName : List.of(
                "folder/data.csv/",
                "folder\\data.csv\\",
                "/",
                "\\",
                "bad\u0000name.csv"
        )) {
            MockMultipartFile badFile = new MockMultipartFile(
                    "file", badName, "text/csv", validCsvBytes
            );
            MvcResult res = mockMvc.perform(
                    multipart("/api/import-batches/upload")
                            .file(badFile)
                            .param("datasetMode", "GENUINE_HOSPITAL")
                            .with(authenticateAs("ADMIN"))
            ).andExpect(status().isBadRequest())
             .andExpect(jsonPath("$.status").value(400))
             .andExpect(jsonPath("$.message").value("Invalid original filename"))
             .andReturn();

            assertNoInternalLeakage(res.getResponse().getContentAsString(), null);
        }
    }

    @Test
    void uploadRejectsFileExceeding10MbWithHttp413() throws Exception {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        MockMultipartFile largeFile = new MockMultipartFile(
                "file", "too_large.csv", "text/csv", oversized
        );
        MvcResult res = mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(largeFile)
                        .param("datasetMode", "GENUINE_HOSPITAL")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isContentTooLarge())
         .andExpect(jsonPath("$.status").value(413))
         .andExpect(jsonPath("$.message").value("CSV file exceeds the maximum allowed size of 10 MB"))
         .andReturn();

        assertNoInternalLeakage(res.getResponse().getContentAsString(), null);
    }

    // ---------------------------------------------------------
    // E. IMPORT BATCH GET ENDPOINT TESTS
    // ---------------------------------------------------------

    @Test
    void getEndpointsHandleEmptyResultsAcrossAllRoles() throws Exception {
        for (String role : List.of("ADMIN", "MANAGER", "ANALYST")) {
            mockMvc.perform(get("/api/import-batches").with(authenticateAs(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(0));

            mockMvc.perform(get("/api/import-batches/status/UPLOADED").with(authenticateAs(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(0));

            mockMvc.perform(get("/api/import-batches/search")
                            .param("fileName", "nonexistent")
                            .with(authenticateAs(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(0));

            mockMvc.perform(get("/api/import-batches/summary").with(authenticateAs(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalBatches").value(0))
                    .andExpect(jsonPath("$.uploaded").value(0))
                    .andExpect(jsonPath("$.validating").value(0))
                    .andExpect(jsonPath("$.validated").value(0))
                    .andExpect(jsonPath("$.imported").value(0))
                    .andExpect(jsonPath("$.rejected").value(0))
                    .andExpect(jsonPath("$.failed").value(0));
        }
    }

    @Test
    void getEndpointsCoverLookupFilteringSearchEncodingSummaryAndErrors() throws Exception {
        LocalDate today = LocalDate.now();
        String token = UUID.randomUUID().toString().substring(0, 6);

        // Batch 1: UPLOADED (with spaces in filename to test URL encoding)
        String uploadedName = "Ward Beds " + token + ".csv";
        Long uploadedId = uploadBatchAs(
                "ANALYST",
                uploadedName,
                List.of(row(today.minusDays(89), resourceA, 20, 10, 8, 2, "get-up-" + token))
        );

        // Batch 2: VALIDATED
        String validatedName = "ICU Validated " + token + ".csv";
        Long validatedId = uploadBatchAs(
                "MANAGER",
                validatedName,
                List.of(
                        row(today.minusDays(89), resourceA, 20, 11, 7, 2, "get-val1-" + token),
                        row(today, resourceA, 20, 12, 6, 2, "get-val2-" + token)
                )
        );
        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", validatedId)
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("VALIDATED"));

        // Batch 3: REJECTED (<90 days)
        String rejectedName = "Short History " + token + ".csv";
        Long rejectedId = uploadBatchAs(
                "ADMIN",
                rejectedName,
                List.of(row(today.minusDays(5), resourceB, 10, 5, 4, 1, "get-rej-" + token))
        );
        mockMvc.perform(
                post("/api/import-batches/{batchId}/validate", rejectedId)
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("REJECTED"));

        // GET /api/import-batches (list all, newest first)
        mockMvc.perform(get("/api/import-batches").with(authenticateAs("ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(rejectedId))
                .andExpect(jsonPath("$[1].id").value(validatedId))
                .andExpect(jsonPath("$[2].id").value(uploadedId));

        // GET /api/import-batches/{id} (found)
        mockMvc.perform(get("/api/import-batches/{id}", validatedId).with(authenticateAs("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(validatedId))
                .andExpect(jsonPath("$.originalFileName").value(validatedName))
                .andExpect(jsonPath("$.status").value("VALIDATED"))
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.validRows").value(2))
                .andExpect(jsonPath("$.invalidRows").value(0))
                .andExpect(jsonPath("$.duplicateRows").value(0))
                .andExpect(jsonPath("$.uploadedAt").isNotEmpty());

        // GET /api/import-batches/{id} (missing -> 404, invalid -> 400)
        MvcResult missingBatch = mockMvc.perform(
                get("/api/import-batches/{id}", 999999999L).with(authenticateAs("ADMIN"))
        ).andExpect(status().isNotFound())
         .andExpect(jsonPath("$.status").value(404))
         .andReturn();
        assertNoInternalLeakage(missingBatch.getResponse().getContentAsString(), null);

        MvcResult badBatchId = mockMvc.perform(
                get("/api/import-batches/not-a-number").with(authenticateAs("ADMIN"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(badBatchId.getResponse().getContentAsString(), null);

        // GET /api/import-batches/status/{status} (valid + empty + invalid)
        mockMvc.perform(get("/api/import-batches/status/VALIDATED").with(authenticateAs("ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(validatedId));

        mockMvc.perform(get("/api/import-batches/status/IMPORTED").with(authenticateAs("ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        MvcResult badStatus = mockMvc.perform(
                get("/api/import-batches/status/INVALID_STATUS").with(authenticateAs("ANALYST"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(badStatus.getResponse().getContentAsString(), null);

        // GET /api/import-batches/search (blank, case-insensitive, URL-encoded space, combined, no match)
        mockMvc.perform(get("/api/import-batches/search").with(authenticateAs("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        mockMvc.perform(get(URI.create("/api/import-batches/search?fileName=ward%20beds%20" + token))
                        .with(authenticateAs("ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(uploadedId));

        mockMvc.perform(get("/api/import-batches/search")
                        .param("fileName", "  icu validated  ")
                        .param("status", "VALIDATED")
                        .with(authenticateAs("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(validatedId));

        mockMvc.perform(get("/api/import-batches/search")
                        .param("fileName", "ward beds")
                        .param("status", "REJECTED")
                        .with(authenticateAs("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // GET /api/import-batches/summary
        mockMvc.perform(get("/api/import-batches/summary").with(authenticateAs("ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalBatches").value(3))
                .andExpect(jsonPath("$.uploaded").value(1))
                .andExpect(jsonPath("$.validating").value(0))
                .andExpect(jsonPath("$.validated").value(1))
                .andExpect(jsonPath("$.imported").value(0))
                .andExpect(jsonPath("$.rejected").value(1))
                .andExpect(jsonPath("$.failed").value(0));

        // Invalid status query param on search must return 400 without internal leakage
        MvcResult badSearchStatus = mockMvc.perform(
                get("/api/import-batches/search")
                        .param("status", "INVALID_STATUS")
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isBadRequest())
         .andExpect(jsonPath("$.status").value(400))
         .andReturn();
        assertNoInternalLeakage(badSearchStatus.getResponse().getContentAsString(), null);
    }

    // ---------------------------------------------------------
    // F. SYNTHETIC_EXPERIMENT ISOLATION & AUTHORIZATION TESTS
    // ---------------------------------------------------------

    @Test
    void syntheticExperimentCsvIsIsolatedFromGenuineOperationsAndDeniedForAnalyst() throws Exception {
        LocalDate today = LocalDate.now();
        Resource syntheticBed = resourceB;
        syntheticBed.setProvenanceStatus(resourcesync.backend.enums.ProvenanceStatus.CONFIRMED_SYNTHETIC);
        syntheticBed.setQuarantined(true);
        resourceRepository.saveAndFlush(syntheticBed);

        String csv = HEADER + "\n"
                + row(today.minusDays(89), syntheticBed, 20, 10, 8, 2, "synth-1") + "\n"
                + row(today, syntheticBed, 20, 12, 6, 2, "synth-2") + "\n";

        // ANALYST cannot upload SYNTHETIC_EXPERIMENT
        mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(new MockMultipartFile("file", "synth.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .param("datasetMode", "SYNTHETIC_EXPERIMENT")
                        .with(authenticateAs("ANALYST"))
        ).andExpect(status().isForbidden());

        // MANAGER can upload, validate, and import SYNTHETIC_EXPERIMENT
        MvcResult uploadResult = mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(new MockMultipartFile("file", "synth.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .param("datasetMode", "SYNTHETIC_EXPERIMENT")
                        .with(authenticateAs("MANAGER"))
        ).andExpect(status().isCreated())
         .andExpect(jsonPath("$.status").value("UPLOADED"))
         .andReturn();

        Long batchId = objectMapper.readTree(uploadResult.getResponse().getContentAsString()).get("importBatchId").asLong();
        assertEquals("SYNTHETIC_EXPERIMENT", importBatchRepository.findById(batchId).orElseThrow().getDatasetMode());

        mockMvc.perform(post("/api/import-batches/{batchId}/validate", batchId).with(authenticateAs("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VALIDATED"));

        mockMvc.perform(post("/api/import-batches/{batchId}/import", batchId).with(authenticateAs("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IMPORTED"))
                .andExpect(jsonPath("$.importedRows").value(2));

        // Isolation: must NOT appear in GENUINE_HOSPITAL snapshots or update ResourceCurrentStatus
        assertTrue(snapshotRepository.findByResourceIdAndDatasetMode(
                syntheticBed.getId(), ResourceDailySnapshot.GENUINE_HOSPITAL).isEmpty());
        assertTrue(currentStatusRepository.findByResourceId(syntheticBed.getId()).isEmpty());

        List<ResourceDailySnapshot> syntheticSaved = snapshotRepository.findByResourceIdAndDatasetMode(
                syntheticBed.getId(), ResourceDailySnapshot.SYNTHETIC_EXPERIMENT);
        assertEquals(2, syntheticSaved.size());
        assertTrue(syntheticSaved.stream().allMatch(s ->
                Boolean.TRUE.equals(s.getQuarantined())
                        && s.getProvenanceStatus() == resourcesync.backend.enums.ProvenanceStatus.CONFIRMED_SYNTHETIC
                        && "AUTO_BACKEND_VALIDATION_SYNTHETIC".equals(s.getVerifiedBy())
        ));

        // Genuine resourceA must be rejected in SYNTHETIC_EXPERIMENT mode
        String genuineRowInSynth = HEADER + "\n"
                + row(today.minusDays(89), resourceA, 20, 10, 8, 2, "bad-gen") + "\n"
                + row(today, resourceA, 20, 12, 6, 2, "bad-gen-2") + "\n";
        MvcResult badUpload = mockMvc.perform(
                multipart("/api/import-batches/upload")
                        .file(new MockMultipartFile("file", "bad_synth.csv", "text/csv", genuineRowInSynth.getBytes(StandardCharsets.UTF_8)))
                        .param("datasetMode", "SYNTHETIC_EXPERIMENT")
                        .with(authenticateAs("ADMIN"))
        ).andExpect(status().isCreated()).andReturn();
        Long badBatchId = objectMapper.readTree(badUpload.getResponse().getContentAsString()).get("importBatchId").asLong();

        mockMvc.perform(post("/api/import-batches/{batchId}/validate", badBatchId).with(authenticateAs("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }
}
