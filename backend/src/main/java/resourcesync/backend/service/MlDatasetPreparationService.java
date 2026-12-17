
package resourcesync.backend.service;

import resourcesync.backend.dto.response.MlDatasetSummaryResponse;
import resourcesync.backend.dto.response.MlTrainingObservationResponse;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class MlDatasetPreparationService {

    private static final Logger logger =
            LoggerFactory.getLogger(MlDatasetPreparationService.class);

    public static final String SYNTHETIC_EXPERIMENT = "SYNTHETIC_EXPERIMENT";
    public static final String GENUINE_HOSPITAL = "GENUINE_HOSPITAL";

    private final ResourceDailySnapshotRepository snapshotRepository;
    private final DataQualityAssessmentRepository qualityAssessmentRepository;
    private final DataSource dataSource;

    public MlDatasetPreparationService(
            ResourceDailySnapshotRepository snapshotRepository,
            DataQualityAssessmentRepository qualityAssessmentRepository,
            DataSource dataSource
    ) {
        this.snapshotRepository = snapshotRepository;
        this.qualityAssessmentRepository = qualityAssessmentRepository;
        this.dataSource = dataSource;
    }

    // ---------------------------------------------------------
    // PREPARE ML DATASET
    // ---------------------------------------------------------

    @Transactional(readOnly = true)
    public List<MlTrainingObservationResponse> prepareDataset(
            Double minimumQualityScore,
            String datasetMode
    ) {

        validateMinimumScore(minimumQualityScore);

        String mode = normalizeMode(datasetMode);

        logger.info("==============================================");
        logger.info("ML DATASET PREPARATION STARTED");
        logger.info("Requested dataset mode: {}", mode);
        logger.info("Minimum quality score requested: {}", minimumQualityScore);

        logDatabaseConnection();

        long totalDatabaseRecords = snapshotRepository.count();

        logger.info(
                "Total snapshot records retrieved through JPA database: {}",
                totalDatabaseRecords
        );

        List<ResourceDailySnapshot> snapshots =
                snapshotRepository.findByDatasetMode(mode);

        logger.info(
                "Snapshots retrieved for dataset mode {}: {}",
                mode,
                snapshots.size()
        );

        Map<Long, DataQualityAssessment> qualityAssessments =
                loadQualityAssessments(snapshots);

        List<MlTrainingObservationResponse> observations =
                new ArrayList<>();

        int excluded = 0;
        int excludedForQuality = 0;

        for (ResourceDailySnapshot snapshot : snapshots) {

            String exclusionReason = getExclusionReason(snapshot, mode);

            if (exclusionReason != null) {

                excluded++;

                logger.warn(
                        "Snapshot excluded. ID={}, ResourceID={}, Date={}, Reason={}",
                        snapshot.getId(),
                        snapshot.getResource() == null
                                ? null : snapshot.getResource().getId(),
                        snapshot.getSnapshotDate(),
                        exclusionReason
                );

                continue;
            }

            DataQualityAssessment qualityAssessment =
                    qualityAssessments.get(snapshot.getId());

            if (qualityAssessment == null) {

                excluded++;
                excludedForQuality++;

                logger.warn(
                        "Snapshot excluded because quality assessment is missing. "
                                + "SnapshotID={}, ResourceID={}",
                        snapshot.getId(),
                        snapshot.getResource().getId()
                );

                continue;
            }

            Double qualityScore = qualityAssessment.getQualityScore();

            String qualityLevel =
                    qualityAssessment.getQualityLevel() == null
                            ? null
                            : qualityAssessment.getQualityLevel().name();

            if (qualityScore == null
                    || !Double.isFinite(qualityScore)
                    || qualityScore < minimumQualityScore
                    || qualityLevel == null
                    || qualityLevel.isBlank()) {

                excluded++;
                excludedForQuality++;

                logger.warn(
                        "Snapshot excluded because quality requirements were not met. "
                                + "SnapshotID={}, QualityScore={}, MinimumRequired={}",
                        snapshot.getId(),
                        qualityScore,
                        minimumQualityScore
                );

                continue;
            }

            Resource resource = snapshot.getResource();

            observations.add(new MlTrainingObservationResponse(
                    snapshot.getId(),
                    resource.getId(),
                    resource.getResourceName(),
                    resource.getResourceCode(),
                    resource.getDepartment().getDepartmentCode(),
                    snapshot.getSnapshotDate(),
                    snapshot.getTotalQuantity(),
                    snapshot.getAvailableQuantity(),
                    snapshot.getInUseQuantity(),
                    snapshot.getUnavailableQuantity(),
                    snapshot.getAvailabilityStatus(),
                    snapshot.getDataReliability(),
                    snapshot.getDataSource(),
                    qualityScore,
                    qualityLevel
            ));

            logger.info(
                    "Eligible snapshot: ID={}, Resource={}, Date={}, "
                            + "Mode={}, Source={}, Verification={}, "
                            + "QualityScore={}, QualityLevel={}",
                    snapshot.getId(),
                    resource.getResourceName(),
                    snapshot.getSnapshotDate(),
                    snapshot.getDatasetMode(),
                    snapshot.getDataSource(),
                    snapshot.getVerificationStatus(),
                    qualityScore,
                    qualityLevel
            );
        }

        observations.sort(
                Comparator.comparing(
                        MlTrainingObservationResponse::getResourceId
                ).thenComparing(
                        MlTrainingObservationResponse::getSnapshotDate
                )
        );

        logger.info("ML DATASET PREPARATION COMPLETED");
        logger.info("Requested mode: {}", mode);
        logger.info("Snapshots retrieved: {}", snapshots.size());
        logger.info("Eligible observations: {}", observations.size());
        logger.info("Total excluded observations: {}", excluded);
        logger.info("Excluded due to quality requirements: {}", excludedForQuality);
        logger.info("==============================================");

        return observations;
    }

    // ---------------------------------------------------------
    // LOAD QUALITY ASSESSMENTS IN ONE BATCH
    // ---------------------------------------------------------

    private Map<Long, DataQualityAssessment> loadQualityAssessments(
            List<ResourceDailySnapshot> snapshots
    ) {

        Map<Long, DataQualityAssessment> assessmentsBySnapshotId =
                new HashMap<>();

        if (snapshots == null || snapshots.isEmpty()) {
            return assessmentsBySnapshotId;
        }

        List<Long> snapshotIds = snapshots.stream()
                .map(ResourceDailySnapshot::getId)
                .filter(id -> id != null)
                .toList();

        if (snapshotIds.isEmpty()) {
            return assessmentsBySnapshotId;
        }

        List<DataQualityAssessment> assessments =
                qualityAssessmentRepository.findAllBySnapshotIdIn(snapshotIds);

        for (DataQualityAssessment assessment : assessments) {

            if (assessment == null
                    || assessment.getSnapshot() == null
                    || assessment.getSnapshot().getId() == null) {
                continue;
            }

            assessmentsBySnapshotId.put(
                    assessment.getSnapshot().getId(),
                    assessment
            );
        }

        logger.info(
                "Quality assessments retrieved: {} for {} snapshots",
                assessments.size(),
                snapshotIds.size()
        );

        return assessmentsBySnapshotId;
    }

    // ---------------------------------------------------------
    // DATABASE CONNECTION DIAGNOSTICS
    // ---------------------------------------------------------

    private void logDatabaseConnection() {

        try (Connection connection = dataSource.getConnection()) {

            DatabaseMetaData metadata = connection.getMetaData();

            logger.info("JDBC DATABASE DIAGNOSTICS");
            logger.info("JDBC URL: {}", metadata.getURL());
            logger.info(
                    "Database product: {}",
                    metadata.getDatabaseProductName()
            );
            logger.info(
                    "Database version: {}",
                    metadata.getDatabaseProductVersion()
            );
            logger.info("Database username: {}", metadata.getUserName());

            logger.info(
                    "JDBC connection catalog: {}",
                    connection.getCatalog()
            );

            logger.info(
                    "JDBC connection schema: {}",
                    connection.getSchema()
            );

        } catch (Exception exception) {

            logger.error(
                    "Unable to retrieve JDBC database diagnostics: {}",
                    exception.getMessage(),
                    exception
            );
        }
    }

    // ---------------------------------------------------------
    // ELIGIBILITY DIAGNOSTICS
    // ---------------------------------------------------------

    private String getExclusionReason(
            ResourceDailySnapshot snapshot,
            String requestedMode
    ) {

        if (snapshot == null) {
            return "SNAPSHOT_IS_NULL";
        }

        if (snapshot.getResource() == null) {
            return "RESOURCE_IS_MISSING";
        }

        if (snapshot.getSnapshotDate() == null) {
            return "SNAPSHOT_DATE_IS_MISSING";
        }

        String recordMode = normalize(snapshot.getDatasetMode());

        if (!requestedMode.equals(recordMode.toUpperCase(Locale.ROOT))) {
            return "DATASET_MODE_MISMATCH: " + recordMode;
        }

        String source = normalize(snapshot.getDataSource());
        String remarks = normalize(snapshot.getRemarks());

        if (ResourceDailySnapshot.REJECTED.equals(
                normalize(snapshot.getVerificationStatus())
                        .toUpperCase(Locale.ROOT))) {

            return "REJECTED_VERIFICATION_STATUS";
        }

        if (isTestRecord(source, remarks)) {
            return "TEST_RECORD";
        }

        if (snapshot.getResource().getDepartment() == null) {
            return "RESOURCE_DEPARTMENT_IS_MISSING";
        }

        if (SYNTHETIC_EXPERIMENT.equals(requestedMode)) {

            if (!"synthetic_simulation".equals(source)) {
                return "INVALID_SYNTHETIC_DATA_SOURCE: " + source;
            }

            return null;
        }

        if (source.isBlank()) {
            return "GENUINE_DATA_SOURCE_IS_EMPTY";
        }

        if ("synthetic_simulation".equals(source)) {
            return "SYNTHETIC_SOURCE_IN_GENUINE_DATASET";
        }

        return null;
    }

    // ---------------------------------------------------------
    // DATASET SUMMARY
    // ---------------------------------------------------------

    @Transactional(readOnly = true)
    public MlDatasetSummaryResponse getDatasetSummary(
            Double minimumQualityScore,
            String datasetMode
    ) {

        validateMinimumScore(minimumQualityScore);

        String mode = normalizeMode(datasetMode);

        List<ResourceDailySnapshot> allSnapshots =
                snapshotRepository.findAll();

        Map<Long, DataQualityAssessment> qualityAssessments =
                loadQualityAssessments(allSnapshots);

        long included = 0;
        long excludedTest = 0;
        long excludedSynthetic = 0;
        long excludedOtherSource = 0;
        long excludedLowQuality = 0;
        long excludedEstimated = 0;

        for (ResourceDailySnapshot snapshot : allSnapshots) {

            if (snapshot == null) {
                excludedOtherSource++;
                continue;
            }

            String recordMode = normalize(snapshot.getDatasetMode())
                    .toUpperCase(Locale.ROOT);

            String source = normalize(snapshot.getDataSource());
            String remarks = normalize(snapshot.getRemarks());

            if (isTestRecord(source, remarks)) {
                excludedTest++;
                continue;
            }

            if (!mode.equals(recordMode)) {

                if (SYNTHETIC_EXPERIMENT.equals(recordMode)) {
                    excludedSynthetic++;
                } else {
                    excludedOtherSource++;
                }

                continue;
            }

            String exclusionReason = getExclusionReason(snapshot, mode);

            if (exclusionReason != null) {

                if ("RESOURCE_IS_MISSING".equals(exclusionReason)
                        || "SNAPSHOT_DATE_IS_MISSING".equals(exclusionReason)
                        || "RESOURCE_DEPARTMENT_IS_MISSING".equals(exclusionReason)) {

                    excludedLowQuality++;

                } else {
                    excludedOtherSource++;
                }

                continue;
            }

            DataQualityAssessment qualityAssessment =
                    qualityAssessments.get(snapshot.getId());

            if (qualityAssessment == null
                    || qualityAssessment.getQualityScore() == null
                    || !Double.isFinite(qualityAssessment.getQualityScore())
                    || qualityAssessment.getQualityScore() < minimumQualityScore
                    || qualityAssessment.getQualityLevel() == null) {

                excludedLowQuality++;
                continue;
            }

            included++;
        }

        logger.info(
                "Dataset summary completed. Mode={}, Total={}, Included={}, "
                        + "ExcludedLowQuality={}, MinimumQualityScore={}",
                mode,
                allSnapshots.size(),
                included,
                excludedLowQuality,
                minimumQualityScore
        );

        return new MlDatasetSummaryResponse(
                allSnapshots.size(),
                included,
                excludedTest,
                excludedSynthetic,
                excludedOtherSource,
                excludedLowQuality,
                excludedEstimated,
                minimumQualityScore,
                mode,
                LocalDateTime.now()
        );
    }

    // ---------------------------------------------------------
    // BACKWARD-COMPATIBLE METHODS
    // ---------------------------------------------------------

    @Transactional(readOnly = true)
    public List<MlTrainingObservationResponse> prepareDataset(
            Double minimumQualityScore,
            boolean includeEstimated
    ) {

        return prepareDataset(
                minimumQualityScore,
                GENUINE_HOSPITAL
        );
    }

    @Transactional(readOnly = true)
    public MlDatasetSummaryResponse getDatasetSummary(
            Double minimumQualityScore,
            boolean includeEstimated
    ) {

        return getDatasetSummary(
                minimumQualityScore,
                GENUINE_HOSPITAL
        );
    }

    // ---------------------------------------------------------
    // TEST RECORD FILTER
    // ---------------------------------------------------------

    private boolean isTestRecord(
            String source,
            String remarks
    ) {

        return source.equals("test")
                || source.equals("test data")
                || remarks.contains("test entry only")
                || remarks.contains("illustrative test")
                || remarks.contains("hardening test");
    }

    // ---------------------------------------------------------
    // NORMALIZATION
    // ---------------------------------------------------------

    private String normalizeMode(String mode) {

        String normalized = normalize(mode).toUpperCase(Locale.ROOT);

        if (!SYNTHETIC_EXPERIMENT.equals(normalized)
                && !GENUINE_HOSPITAL.equals(normalized)) {

            throw new IllegalArgumentException(
                    "datasetMode must be SYNTHETIC_EXPERIMENT or GENUINE_HOSPITAL"
            );
        }

        return normalized;
    }

    private String normalize(String value) {

        return value == null
                ? ""
                : value.trim().toLowerCase(Locale.ROOT);
    }

    private void validateMinimumScore(Double score) {

        if (score == null
                || score < 0
                || score > 100
                || !Double.isFinite(score)) {

            throw new IllegalArgumentException(
                    "Minimum quality score must be between 0 and 100"
            );
        }
    }
}
