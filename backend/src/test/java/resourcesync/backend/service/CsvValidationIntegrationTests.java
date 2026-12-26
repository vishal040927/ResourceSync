package resourcesync.backend.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.dto.response.CsvRowValidationError;
import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.dto.response.CsvValidationResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CsvValidationIntegrationTests {

    @Autowired
    private CsvUploadService csvUploadService;

    @Autowired
    private CsvValidationService csvValidationService;

    @Autowired
    private CsvImportService csvImportService;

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;
    private CsvTestFixtureHelper fixtures;
    private CsvTestFixtureHelper.TestResources testData;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        fixtures = new CsvTestFixtureHelper(
                hospitalRepository,
                departmentRepository,
                categoryRepository,
                resourceRepository,
                importBatchRepository,
                jdbcTemplate,
                transactionTemplate
        );
        testData = fixtures.createIsolatedFixtures();
    }

    @AfterEach
    void tearDown() {
        fixtures.cleanup();
    }

    private ImportBatch upload(String fileName, List<String> rows) {
        CsvUploadResponse uploaded = csvUploadService.uploadCsv(
                fixtures.csvFile(fileName, rows),
                "GENUINE_HOSPITAL"
        );
        return fixtures.trackBatch(uploaded.getImportBatchId());
    }

    private void seedSnapshot(LocalDate date) {
        transactionTemplate.executeWithoutResult(status -> {
            ResourceDailySnapshot snapshot = new ResourceDailySnapshot();
            snapshot.setResource(testData.resourceA());
            snapshot.setSnapshotDate(date);
            snapshot.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
            snapshot.setVerificationStatus(ResourceDailySnapshot.PENDING);
            snapshot.setTotalQuantity(20.0);
            snapshot.setAvailableQuantity(10.0);
            snapshot.setInUseQuantity(8.0);
            snapshot.setUnavailableQuantity(2.0);
            snapshot.setAvailabilityStatus("PARTIALLY_AVAILABLE");
            snapshot.setDataReliability("CONFIRMED");
            snapshot.setDataSource("HOSPITAL_ERP_EXPORT");
            snapshotRepository.saveAndFlush(snapshot);
        });
    }

    private ImportBatch createSyntheticStatusBatch(
            String fileName,
            ImportStatus targetStatus
    ) {
        ImportBatch batch = upload(
                fileName,
                List.of(fixtures.row(
                        LocalDate.now().toString(),
                        testData.deptA().getDepartmentCode(),
                        testData.resourceA().getResourceCode(),
                        testData.resourceA().getUnitOfMeasurement(),
                        10, 5, 4, 1,
                        "PARTIALLY_AVAILABLE",
                        "CONFIRMED",
                        "HOSPITAL_ERP_EXPORT",
                        "Fixture batch " + targetStatus.name()
                ))
        );
        transactionTemplate.executeWithoutResult(status -> {
            ImportBatch managed =
                    importBatchRepository.findById(batch.getId()).orElseThrow();
            managed.setStatus(targetStatus);
            importBatchRepository.saveAndFlush(managed);
        });
        return batch;
    }

    @Test
    void exactlyNinetyCalendarDaysPassesInitialCoverageRule() {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(89);

        ImportBatch batch = upload(
                "exact_90_days_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(start, testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 11, 7, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("VALIDATED", response.getStatus());
        assertTrue(response.getErrors().isEmpty());
        assertEquals(2, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(0, response.getInvalidRows());
        assertEquals(0, response.getDuplicateRows());

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.VALIDATED, persisted.getStatus());
    }

    @Test
    void fewerThanNinetyCalendarDaysFailsInitialCoverageRule() {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(88);

        ImportBatch batch = upload(
                "under_90_days_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(start, testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 11, 7, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(1, response.getErrors().size());
        assertEquals(0, response.getErrors().get(0).getRowNumber());
        assertTrue(
                response.getErrors().get(0).getErrorMessage()
                        .contains("at least 90 calendar days")
        );
        assertEquals(2, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(0, response.getInvalidRows());
    }

    @Test
    void missingDatesGenerateWarningsWithoutRejection() {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(89);

        ImportBatch batch = upload(
                "missing_dates_warning_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(start, testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 10, 8, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("VALIDATED", response.getStatus());
        assertTrue(response.getErrors().isEmpty());
        assertEquals(1, response.getWarnings().size());
        assertTrue(
                response.getWarnings().get(0)
                        .contains("88 missing observation date(s)")
        );
    }

    @Test
    void missingDatesAreCalculatedIndependentlyPerResource() {
        LocalDate today = LocalDate.now();

        ImportBatch batch = upload(
                "per_resource_warnings_" + UUID.randomUUID() + ".csv",
                List.of(
                        // Resource A: 90-day span, 2 observed -> 88 missing
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2),
                        // Resource B: 3 consecutive days -> 0 missing
                        fixtures.row(today.minusDays(5), testData.resourceB(), 10, 5, 4, 1),
                        fixtures.row(today.minusDays(4), testData.resourceB(), 10, 6, 3, 1),
                        fixtures.row(today.minusDays(3), testData.resourceB(), 10, 7, 2, 1),
                        // Resource C: 5-day span, 2 observed -> 3 missing
                        fixtures.row(today.minusDays(4), testData.resourceC(), 50, 30, 15, 5),
                        fixtures.row(today, testData.resourceC(), 50, 28, 17, 5)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("VALIDATED", response.getStatus());
        assertEquals(2, response.getWarnings().size());
        assertTrue(
                response.getWarnings().stream().anyMatch(
                        w -> w.contains("Resource ID " + testData.resourceA().getId())
                                && w.contains("88 missing observation date(s)")
                )
        );
        assertTrue(
                response.getWarnings().stream().anyMatch(
                        w -> w.contains("Resource ID " + testData.resourceC().getId())
                                && w.contains("3 missing observation date(s)")
                )
        );
        assertFalse(
                response.getWarnings().stream().anyMatch(
                        w -> w.contains("Resource ID " + testData.resourceB().getId())
                )
        );
    }

    @Test
    void invalidRowsDoNotSatisfyNinetyDayCoverage() {
        LocalDate today = LocalDate.now();

        ImportBatch batch = upload(
                "invalid_rows_coverage_" + UUID.randomUUID() + ".csv",
                List.of(
                        // Invalid row 120 days earlier (negative quantity)
                        fixtures.row(today.minusDays(120), testData.resourceA(), 20, -1, 19, 2),
                        // Valid rows span only 10 calendar days
                        fixtures.row(today.minusDays(9), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(3, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(1, response.getInvalidRows());
        assertTrue(
                response.getErrors().stream().anyMatch(
                        e -> e.getRowNumber() == 2
                                && e.getErrorMessage().contains("cannot be negative")
                )
        );
        assertTrue(
                response.getErrors().stream().anyMatch(
                        e -> e.getRowNumber() == 0
                                && e.getErrorMessage().contains("Found 10 days")
                )
        );
    }

    @Test
    void invalidRowsDoNotCreateOrSuppressMissingDateWarnings() {
        LocalDate today = LocalDate.now();

        ImportBatch batch = upload(
                "invalid_rows_warnings_" + UUID.randomUUID() + ".csv",
                List.of(
                        // Resource B: consecutive valid days + invalid future/gap row
                        // Must produce ZERO missing-date warning for Resource B.
                        fixtures.row(today.minusDays(2), testData.resourceB(), 10, 5, 4, 1),
                        fixtures.row(today.minusDays(1), testData.resourceB(), 10, 5, 4, 1),
                        fixtures.row(today.plusDays(5), testData.resourceB(), 10, 5, 4, 1),
                        // Resource A: day-2 valid, day-1 INVALID (bad total), today valid
                        // Invalid day-1 row must NOT suppress the 1 missing date warning!
                        fixtures.row(today.minusDays(2), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today.minusDays(1), testData.resourceA(), 99, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 10, 8, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(1, response.getWarnings().size());
        assertTrue(
                response.getWarnings().get(0)
                        .contains("Resource ID " + testData.resourceA().getId())
        );
        assertTrue(
                response.getWarnings().get(0)
                        .contains("1 missing observation date(s)")
        );
        assertFalse(
                response.getWarnings().stream().anyMatch(
                        w -> w.contains("Resource ID " + testData.resourceB().getId())
                )
        );
    }

    @Test
    void duplicateRecordsWithinCsvReportAccurateRowNumberAndCounts() {
        LocalDate today = LocalDate.now();

        ImportBatch batch = upload(
                "in_csv_duplicate_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2),
                        fixtures.row(today, testData.resourceA(), 20, 11, 7, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(3, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(1, response.getInvalidRows());
        assertEquals(1, response.getDuplicateRows());
        assertEquals(1, response.getErrors().size());

        CsvRowValidationError err = response.getErrors().get(0);
        assertEquals(4, err.getRowNumber());
        assertEquals(testData.resourceA().getResourceCode(), err.getResourceCode());
        assertTrue(err.getErrorMessage().contains("Duplicate resource and observation date within CSV"));
    }

    @Test
    void existingDatabaseDuplicatesReportAccurateRowNumberAndCounts() {
        LocalDate today = LocalDate.now();
        LocalDate existingDate = today.minusDays(5);
        seedSnapshot(existingDate);

        ImportBatch batch = upload(
                "db_duplicate_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(existingDate, testData.resourceA(), 20, 11, 7, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(3, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(1, response.getInvalidRows());
        assertEquals(1, response.getDuplicateRows());
        assertEquals(1, response.getErrors().size());

        CsvRowValidationError err = response.getErrors().get(0);
        assertEquals(3, err.getRowNumber());
        assertEquals(testData.resourceA().getResourceCode(), err.getResourceCode());
        assertTrue(err.getErrorMessage().contains("Snapshot already exists"));
    }

    @Test
    void duplicateRowWithAdditionalErrorIsNotDoubleCounted() {
        LocalDate today = LocalDate.now();
        LocalDate existingDate = today.minusDays(5);
        seedSnapshot(existingDate);

        ImportBatch batch = upload(
                "db_dup_plus_error_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        // Row 3: BOTH DB duplicate AND quantity mismatch
                        fixtures.row(
                                existingDate.toString(),
                                testData.deptA().getDepartmentCode(),
                                testData.resourceA().getResourceCode(),
                                "beds",
                                99, 10, 8, 2,
                                "PARTIALLY_AVAILABLE",
                                "CONFIRMED",
                                "HOSPITAL_ERP_EXPORT",
                                "Duplicate plus invalid total"
                        ),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(3, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(1, response.getInvalidRows());
        assertEquals(1, response.getDuplicateRows());
        assertEquals(1, response.getErrors().size());
        assertEquals(3, response.getErrors().get(0).getRowNumber());
        assertTrue(response.getErrors().get(0).getErrorMessage().contains("Snapshot already exists"));
        assertTrue(response.getErrors().get(0).getErrorMessage().contains("Total quantity must equal"));
    }

    @Test
    void subsequentUploadUnderNinetyDaysPassesAfterGenuineImportedBatch() {
        LocalDate today = LocalDate.now();

        ImportBatch initial = upload(
                "initial_90_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(90), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today.minusDays(1), testData.resourceA(), 20, 11, 7, 2)
                )
        );
        assertEquals("VALIDATED", csvValidationService.validateCsv(initial.getId()).getStatus());
        assertEquals("IMPORTED", csvImportService.importCsv(initial.getId()).getStatus());

        ImportBatch subsequent = upload(
                "subsequent_1_day_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(subsequent.getId());

        assertEquals("VALIDATED", response.getStatus());
        assertTrue(response.getErrors().isEmpty());
        assertEquals(1, response.getValidRows());
    }

    @Test
    void failedRejectedAndValidatedBatchesDoNotSatisfyInitialRule() {
        LocalDate today = LocalDate.now();

        createSyntheticStatusBatch("prev_failed_" + UUID.randomUUID() + ".csv", ImportStatus.FAILED);
        createSyntheticStatusBatch("prev_rejected_" + UUID.randomUUID() + ".csv", ImportStatus.REJECTED);
        createSyntheticStatusBatch("prev_validated_" + UUID.randomUUID() + ".csv", ImportStatus.VALIDATED);

        ImportBatch candidate = upload(
                "candidate_short_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(10), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 11, 7, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(candidate.getId());

        assertEquals("REJECTED", response.getStatus());
        assertTrue(
                response.getErrors().stream().anyMatch(
                        e -> e.getErrorMessage().contains("at least 90 calendar days")
                )
        );
    }

    @Test
    void invalidFieldsDatesUnitsQuantitiesAndMissingDataSourceAreRejected() {
        LocalDate today = LocalDate.now();

        ImportBatch batch = upload(
                "invalid_fields_" + UUID.randomUUID() + ".csv",
                List.of(
                        // Valid 90-day anchor rows
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 10, 8, 2),
                        // Row 4: wrong unit + sum mismatch
                        fixtures.row(
                                today.minusDays(1).toString(),
                                testData.deptA().getDepartmentCode(),
                                testData.resourceA().getResourceCode(),
                                "liters",
                                25, 10, 8, 2,
                                "PARTIALLY_AVAILABLE",
                                "CONFIRMED",
                                "HOSPITAL_ERP_EXPORT",
                                ""
                        ),
                        // Row 5: bad date + missing dataSource
                        fixtures.row(
                                "2026-99-99",
                                testData.deptA().getDepartmentCode(),
                                testData.resourceA().getResourceCode(),
                                "beds",
                                20, 10, 8, 2,
                                "PARTIALLY_AVAILABLE",
                                "CONFIRMED",
                                "",
                                ""
                        ),
                        // Row 6: future date
                        fixtures.row(today.plusDays(1), testData.resourceA(), 20, 10, 8, 2)
                )
        );

        CsvValidationResponse response =
                csvValidationService.validateCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(5, response.getTotalRows());
        assertEquals(2, response.getValidRows());
        assertEquals(3, response.getInvalidRows());
        assertEquals(3, response.getErrors().size());
        assertTrue(response.getErrors().get(0).getErrorMessage().contains("Unit does not match"));
        assertTrue(response.getErrors().get(1).getErrorMessage().contains("yyyy-MM-dd"));
        assertTrue(response.getErrors().get(1).getErrorMessage().contains("Data source is required"));
        assertTrue(response.getErrors().get(2).getErrorMessage().contains("Future observation dates"));
    }

    @Test
    void checksumMismatchPersistsFailedStatusWithoutExposingStoragePath()
            throws Exception {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "checksum_mismatch_val_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 10, 8, 2)
                )
        );

        Files.writeString(
                Path.of(batch.getStoragePath()),
                "tampered,content\n",
                StandardCharsets.UTF_8
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvValidationService.validateCsv(batch.getId())
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertFalse(exception.getReason().contains(batch.getStoragePath()));
        assertFalse(exception.getReason().contains("tampered"));

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, persisted.getStatus());
    }

    @Test
    void missingFilePersistsFailedStatusWithoutExposingStoragePath()
            throws Exception {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "missing_file_val_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 10, 8, 2)
                )
        );

        Files.deleteIfExists(Path.of(batch.getStoragePath()));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvValidationService.validateCsv(batch.getId())
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertFalse(exception.getReason().contains(batch.getStoragePath()));

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, persisted.getStatus());
    }

    @Test
    void missingHeadersPersistsFailedStatusAcrossRollback() {
        ImportBatch batch = fixtures.trackBatch(
                csvUploadService.uploadCsv(
                        new org.springframework.mock.web.MockMultipartFile(
                                "file",
                                "bad_headers_" + UUID.randomUUID() + ".csv",
                                "text/csv",
                                "snapshotDate,departmentCode\n2026-01-01,DEPT\n"
                                        .getBytes(StandardCharsets.UTF_8)
                        ),
                        "GENUINE_HOSPITAL"
                ).getImportBatchId()
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvValidationService.validateCsv(batch.getId())
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, persisted.getStatus());
    }

    @Test
    void revalidatingImportedBatchReturnsConflictWithoutCorruptingStatus() {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "already_imported_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 10, 8, 2)
                )
        );
        assertEquals("VALIDATED", csvValidationService.validateCsv(batch.getId()).getStatus());
        assertEquals("IMPORTED", csvImportService.importCsv(batch.getId()).getStatus());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvValidationService.validateCsv(batch.getId())
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.IMPORTED, persisted.getStatus());
    }
}
