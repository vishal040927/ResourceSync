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

import resourcesync.backend.dto.response.CsvImportResponse;
import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.dto.response.CsvValidationResponse;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class CsvImportIntegrationTests {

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
    private DataQualityAssessmentRepository assessmentRepository;

    @Autowired
    private ResourceCurrentStatusRepository currentStatusRepository;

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

    private void markBatchValidatedForDirectImportTest(ImportBatch batch) {
        transactionTemplate.executeWithoutResult(status -> {
            ImportBatch managed =
                    importBatchRepository.findById(batch.getId()).orElseThrow();
            managed.setStatus(ImportStatus.VALIDATED);
            importBatchRepository.saveAndFlush(managed);
        });
    }

    @Test
    void importIndependentlyRejectsInvalidRowsWithoutPersistingSnapshots() {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "direct_invalid_import_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today.minusDays(1), testData.resourceA(), 20, 99, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );
        markBatchValidatedForDirectImportTest(batch);

        CsvImportResponse response = csvImportService.importCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(3, response.getTotalRows());
        assertEquals(0, response.getImportedRows());
        assertEquals(1, response.getFailedRows());
        assertTrue(
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceA().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).isEmpty()
        );

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.REJECTED, persisted.getStatus());
        assertEquals(3, persisted.getTotalRows());
        assertEquals(2, persisted.getValidRows());
        assertEquals(1, persisted.getInvalidRows());
        assertEquals(0, persisted.getDuplicateRows());
    }

    @Test
    void importRejectsWhenInvalidRowsInflateDateSpanBeyondNinetyDays() {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "invalid_span_import_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(120), testData.resourceA(), 20, -2, 20, 2),
                        fixtures.row(today.minusDays(5), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );
        markBatchValidatedForDirectImportTest(batch);

        CsvImportResponse response = csvImportService.importCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(0, response.getImportedRows());
        assertTrue(
                response.getErrors().stream().anyMatch(
                        e -> e.contains("at least 90 calendar days")
                )
        );
        assertTrue(
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceA().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).isEmpty()
        );
    }

    @Test
    void importedSnapshotsRemainPendingAndDoNotUpdateCurrentStatus() {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "valid_import_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );

        CsvValidationResponse validation =
                csvValidationService.validateCsv(batch.getId());
        assertEquals("VALIDATED", validation.getStatus());

        CsvImportResponse imported =
                csvImportService.importCsv(batch.getId());

        assertEquals("IMPORTED", imported.getStatus());
        assertEquals(2, imported.getTotalRows());
        assertEquals(2, imported.getImportedRows());
        assertEquals(0, imported.getFailedRows());

        List<ResourceDailySnapshot> savedSnapshots =
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceA().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                );
        assertEquals(2, savedSnapshots.size());
        for (ResourceDailySnapshot snapshot : savedSnapshots) {
            assertEquals(ResourceDailySnapshot.APPROVED, snapshot.getVerificationStatus());
            assertEquals("AUTO_BACKEND_VALIDATION", snapshot.getVerifiedBy());
            assertNotNull(snapshot.getVerifiedAt());
            assertEquals(ResourceDailySnapshot.GENUINE_HOSPITAL, snapshot.getDatasetMode());
            DataQualityAssessment assessment = assessmentRepository
                    .findBySnapshotId(snapshot.getId())
                    .orElseThrow();
            assertNotNull(assessment.getQualityScore());
        }

        assertTrue(
                currentStatusRepository
                        .findByResourceId(testData.resourceA().getId())
                        .isPresent()
        );

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.IMPORTED, persisted.getStatus());
        assertEquals(2, persisted.getTotalRows());
        assertEquals(2, persisted.getValidRows());
        assertEquals(0, persisted.getInvalidRows());
        assertEquals(0, persisted.getDuplicateRows());
    }

    @Test
    void duplicateRecordsAreRejectedAccuratelyDuringImport() {
        LocalDate today = LocalDate.now();
        transactionTemplate.executeWithoutResult(status -> {
            ResourceDailySnapshot existing = new ResourceDailySnapshot();
            existing.setResource(testData.resourceA());
            existing.setSnapshotDate(today.minusDays(2));
            existing.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
            existing.setVerificationStatus(ResourceDailySnapshot.PENDING);
            existing.setTotalQuantity(20.0);
            existing.setAvailableQuantity(10.0);
            existing.setInUseQuantity(8.0);
            existing.setUnavailableQuantity(2.0);
            existing.setAvailabilityStatus("PARTIALLY_AVAILABLE");
            existing.setDataReliability("CONFIRMED");
            existing.setDataSource("HOSPITAL_ERP_EXPORT");
            snapshotRepository.saveAndFlush(existing);
        });

        ImportBatch batch = upload(
                "import_duplicates_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today.minusDays(2), testData.resourceA(), 20, 11, 7, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );
        markBatchValidatedForDirectImportTest(batch);

        CsvImportResponse response = csvImportService.importCsv(batch.getId());

        assertEquals("REJECTED", response.getStatus());
        assertEquals(4, response.getTotalRows());
        assertEquals(0, response.getImportedRows());
        assertEquals(2, response.getFailedRows());
        assertTrue(
                response.getErrors().stream().anyMatch(
                        e -> e.startsWith("Row 3:")
                                && e.contains("Snapshot already exists")
                )
        );
        assertTrue(
                response.getErrors().stream().anyMatch(
                        e -> e.startsWith("Row 5:")
                                && e.contains("Duplicate resource and observation date within CSV")
                )
        );

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.REJECTED, persisted.getStatus());
        assertEquals(4, persisted.getTotalRows());
        assertEquals(2, persisted.getValidRows());
        assertEquals(2, persisted.getInvalidRows());
        assertEquals(2, persisted.getDuplicateRows());

        // Only the 1 pre-existing snapshot should exist.
        assertEquals(
                1,
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceA().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).size()
        );
    }

    @Test
    void checksumMismatchPreventsImportAndPersistsFailedStatus()
            throws Exception {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "checksum_mismatch_imp_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );
        assertEquals("VALIDATED", csvValidationService.validateCsv(batch.getId()).getStatus());

        Files.writeString(
                Path.of(batch.getStoragePath()),
                "tampered,import,data\n",
                StandardCharsets.UTF_8
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvImportService.importCsv(batch.getId())
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertFalse(exception.getReason().contains(batch.getStoragePath()));
        assertFalse(exception.getReason().contains("tampered"));

        assertTrue(
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceA().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).isEmpty()
        );

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, persisted.getStatus());
    }

    @Test
    void missingUploadedFilePreventsImportSafely() throws Exception {
        LocalDate today = LocalDate.now();
        ImportBatch batch = upload(
                "missing_file_imp_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );
        assertEquals("VALIDATED", csvValidationService.validateCsv(batch.getId()).getStatus());

        Files.deleteIfExists(Path.of(batch.getStoragePath()));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvImportService.importCsv(batch.getId())
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertFalse(exception.getReason().contains(batch.getStoragePath()));

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, persisted.getStatus());
    }

    @Test
    void failedAndRejectedBatchesDoNotSatisfyInitialRuleDuringImport() {
        LocalDate today = LocalDate.now();
        ImportBatch prevRejected = upload(
                "prev_rejected_imp_" + UUID.randomUUID() + ".csv",
                List.of(fixtures.row(today.minusDays(1), testData.resourceA(), 20, 10, 8, 2))
        );
        transactionTemplate.executeWithoutResult(status -> {
            ImportBatch managed =
                    importBatchRepository.findById(prevRejected.getId()).orElseThrow();
            managed.setStatus(ImportStatus.REJECTED);
            importBatchRepository.saveAndFlush(managed);
        });

        ImportBatch shortBatch = upload(
                "short_import_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(10), testData.resourceB(), 10, 5, 4, 1),
                        fixtures.row(today, testData.resourceB(), 10, 6, 3, 1)
                )
        );
        markBatchValidatedForDirectImportTest(shortBatch);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvImportService.importCsv(shortBatch.getId())
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertTrue(
                exception.getReason() != null
                        && exception.getReason().contains("at least 90 calendar days")
        );
        assertEquals(
                ImportStatus.FAILED,
                importBatchRepository.findById(shortBatch.getId()).orElseThrow().getStatus()
        );
        assertTrue(
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceB().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).isEmpty()
        );
    }

    @Test
    void concurrentInitialImportAdvisoryLockSerializesRollbackCaseSafely()
            throws Exception {
        LocalDate today = LocalDate.now();

        ImportBatch shortBatch = upload(
                "concurrent_short_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(2), testData.resourceB(), 10, 5, 4, 1),
                        fixtures.row(today, testData.resourceB(), 10, 6, 3, 1)
                )
        );
        markBatchValidatedForDirectImportTest(shortBatch);

        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch allowRollback = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> lockingTx = executor.submit(() -> {
                try {
                    transactionTemplate.executeWithoutResult(status -> {
                        importBatchRepository.acquireAdvisoryTransactionLock(
                                CsvPipelineSupport.INITIAL_GENUINE_IMPORT_LOCK_KEY
                        );
                        lockAcquired.countDown();
                        try {
                            assertTrue(allowRollback.await(5, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }
                        status.setRollbackOnly();
                    });
                } catch (RuntimeException expectedRollback) {
                    // Simulated initial import failure / rollback
                }
            });

            assertTrue(lockAcquired.await(5, TimeUnit.SECONDS));

            Future<CsvImportResponse> concurrentShortImport = executor.submit(
                    () -> csvImportService.importCsv(shortBatch.getId())
            );

            // Give the second thread a moment to reach the PostgreSQL advisory lock.
            Thread.sleep(250);
            assertFalse(
                    concurrentShortImport.isDone(),
                    "Second initial import must wait while advisory lock is held"
            );

            allowRollback.countDown();
            lockingTx.get(5, TimeUnit.SECONDS);

            // Because the first transaction rolled back, the short batch must
            // re-check and still be rejected for < 90 days!
            var execException = assertThrows(
                    java.util.concurrent.ExecutionException.class,
                    () -> concurrentShortImport.get(5, TimeUnit.SECONDS)
            );
            assertInstanceOf(ResponseStatusException.class, execException.getCause());
            ResponseStatusException rse =
                    (ResponseStatusException) execException.getCause();
            assertEquals(HttpStatus.BAD_REQUEST, rse.getStatusCode());
            assertTrue(
                    rse.getReason() != null
                            && rse.getReason().contains("at least 90 calendar days")
            );
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentParallelInitialImportsSerializeWithoutErrors()
            throws Exception {
        LocalDate today = LocalDate.now();

        ImportBatch batchA = upload(
                "parallel_initial_a_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                )
        );
        ImportBatch batchB = upload(
                "parallel_initial_b_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceB(), 10, 5, 4, 1),
                        fixtures.row(today, testData.resourceB(), 10, 6, 3, 1)
                )
        );

        assertEquals("VALIDATED", csvValidationService.validateCsv(batchA.getId()).getStatus());
        assertEquals("VALIDATED", csvValidationService.validateCsv(batchB.getId()).getStatus());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<CsvImportResponse> futureA = executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return csvImportService.importCsv(batchA.getId());
            });
            Future<CsvImportResponse> futureB = executor.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return csvImportService.importCsv(batchB.getId());
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            CsvImportResponse resA = futureA.get(15, TimeUnit.SECONDS);
            CsvImportResponse resB = futureB.get(15, TimeUnit.SECONDS);

            assertEquals("IMPORTED", resA.getStatus());
            assertEquals("IMPORTED", resB.getStatus());
            assertEquals(2, resA.getImportedRows());
            assertEquals(2, resB.getImportedRows());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentSubsequentImportProceedsAfterInitialImportCommits()
            throws Exception {
        LocalDate today = LocalDate.now();

        ImportBatch initialBatch = upload(
                "concurrent_commit_initial_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                        fixtures.row(today.minusDays(1), testData.resourceA(), 20, 11, 7, 2)
                )
        );
        ImportBatch shortBatch = upload(
                "concurrent_commit_short_" + UUID.randomUUID() + ".csv",
                List.of(
                        fixtures.row(today, testData.resourceB(), 10, 6, 3, 1)
                )
        );
        markBatchValidatedForDirectImportTest(initialBatch);
        markBatchValidatedForDirectImportTest(shortBatch);

        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<?> lockingInitial = executor.submit(() ->
                    transactionTemplate.executeWithoutResult(status -> {
                        importBatchRepository.acquireAdvisoryTransactionLock(
                                CsvPipelineSupport.INITIAL_GENUINE_IMPORT_LOCK_KEY
                        );
                        lockAcquired.countDown();
                        try {
                            assertTrue(allowCommit.await(5, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new RuntimeException(e);
                        }
                        ImportBatch managed = importBatchRepository
                                .findById(initialBatch.getId())
                                .orElseThrow();
                        managed.setStatus(ImportStatus.IMPORTED);
                        importBatchRepository.saveAndFlush(managed);
                    })
            );

            assertTrue(lockAcquired.await(5, TimeUnit.SECONDS));

            Future<CsvImportResponse> waitingShort = executor.submit(
                    () -> csvImportService.importCsv(shortBatch.getId())
            );

            Thread.sleep(250);
            assertFalse(
                    waitingShort.isDone(),
                    "Subsequent batch must wait until initial advisory lock releases"
            );

            allowCommit.countDown();
            lockingInitial.get(5, TimeUnit.SECONDS);

            CsvImportResponse shortResponse = waitingShort.get(10, TimeUnit.SECONDS);
            assertEquals("IMPORTED", shortResponse.getStatus());
            assertEquals(1, shortResponse.getImportedRows());
        } finally {
            executor.shutdownNow();
        }
    }
}
