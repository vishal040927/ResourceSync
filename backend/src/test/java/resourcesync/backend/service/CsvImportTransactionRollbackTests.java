package resourcesync.backend.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
class CsvImportTransactionRollbackTests {

    @Autowired
    private CsvUploadService csvUploadService;

    @Autowired
    private CsvValidationService csvValidationService;

    @Autowired
    private CsvImportService csvImportService;

    @MockitoSpyBean
    private DataQualityAssessmentService dataQualityAssessmentService;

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

    @Test
    void assessmentFailureRollsBackAllSnapshotsAndAssessmentsAtomically() {
        LocalDate today = LocalDate.now();
        CsvUploadResponse uploaded = csvUploadService.uploadCsv(
                fixtures.csvFile(
                        "rollback_test_" + UUID.randomUUID() + ".csv",
                        List.of(
                                fixtures.row(today.minusDays(89), testData.resourceA(), 20, 10, 8, 2),
                                fixtures.row(today.minusDays(1), testData.resourceA(), 20, 11, 7, 2),
                                fixtures.row(today, testData.resourceA(), 20, 12, 6, 2)
                        )
                ),
                "GENUINE_HOSPITAL"
        );
        ImportBatch batch = fixtures.trackBatch(uploaded.getImportBatchId());

        assertEquals(
                "VALIDATED",
                csvValidationService.validateCsv(batch.getId()).getStatus()
        );

        // Allow snapshot #1 assessment to run against PostgreSQL, then fail on #2.
        AtomicInteger calls = new AtomicInteger(0);
        doAnswer(invocation -> {
            if (calls.incrementAndGet() >= 2) {
                throw new IllegalStateException("Simulated quality assessment failure");
            }
            return invocation.callRealMethod();
        }).when(dataQualityAssessmentService).assessSnapshot(anyLong());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> csvImportService.importCsv(batch.getId())
        );
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getStatusCode());

        // Zero snapshots and zero assessments may remain after rollback.
        List<ResourceDailySnapshot> snapshotsAfter =
                snapshotRepository.findByResourceIdAndDatasetMode(
                        testData.resourceA().getId(),
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                );
        assertTrue(
                snapshotsAfter.isEmpty(),
                "Partial snapshots must not survive transaction rollback"
        );

        Integer assessmentsCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM data_quality_assessments "
                        + "WHERE snapshot_id IN ("
                        + "SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)",
                Integer.class,
                testData.resourceA().getId()
        );
        assertEquals(0, assessmentsCount);

        ImportBatch persisted =
                importBatchRepository.findById(batch.getId()).orElseThrow();
        assertEquals(ImportStatus.FAILED, persisted.getStatus());
        assertFalse(
                importBatchRepository.existsByDatasetModeAndStatus(
                        ResourceDailySnapshot.GENUINE_HOSPITAL,
                        ImportStatus.IMPORTED
                )
        );
    }
}
