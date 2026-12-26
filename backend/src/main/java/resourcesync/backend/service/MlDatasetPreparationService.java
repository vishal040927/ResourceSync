
package resourcesync.backend.service;

import resourcesync.backend.dto.response.MlDatasetSummaryResponse;
import resourcesync.backend.dto.response.MlTrainingObservationResponse;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.ProvenanceStatus;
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

    private static final String APPROVED = "APPROVED";
    private static final String CONFIRMED = "CONFIRMED";
    private static final String SYNTHETIC_SOURCE = "synthetic_simulation";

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
    // PREPARE GENUINE-HOSPITAL PREDICTION DATASET
    // Synthetic observations are never returned to ML callers.
    // ---------------------------------------------------------

    @Transactional(readOnly = true)
    public List<MlTrainingObservationResponse> prepareDataset(
            Double minimumQualityScore,
            String datasetMode
    ) {

        validateMinimumScore(minimumQualityScore);

        String mode = normalizeMode(datasetMode);

        if (!GENUINE_HOSPITAL.equals(mode)) {
            throw new IllegalArgumentException(
                    "Only GENUINE_HOSPITAL observations are permitted "
                            + "for operational prediction."
            );
        }

        logger.info("==============================================");
        logger.info("GENUINE ML PREDICTION DATASET PREPARATION");
        logger.info("Requested dataset mode: {}", mode);
        logger.info("Minimum quality score: {}", minimumQualityScore);

        logDatabaseConnection();

        List<ResourceDailySnapshot> snapshots =
                snapshotRepository.findByDatasetMode(GENUINE_HOSPITAL);

        logger.info(
                "Genuine-labelled snapshots retrieved: {}",
                snapshots.size()
        );

        Map<Long, DataQualityAssessment> qualityAssessments =
                loadQualityAssessments(snapshots);

        List<MlTrainingObservationResponse> observations =
                new ArrayList<>();

        int excluded = 0;
        int excludedForQuality = 0;

        for (ResourceDailySnapshot snapshot : snapshots) {

            String exclusionReason =
                    getExclusionReason(snapshot, GENUINE_HOSPITAL);

            if (exclusionReason != null) {
                excluded++;

                logger.warn(
                        "Snapshot excluded. ID={}, Reason={}",
                        snapshot == null ? null : snapshot.getId(),
                        exclusionReason
                );

                continue;
            }

            DataQualityAssessment qualityAssessment =
                    qualityAssessments.get(snapshot.getId());

            if (!meetsQualityRequirements(
                    qualityAssessment,
                    minimumQualityScore
            )) {
                excluded++;
                excludedForQuality++;

                logger.warn(
                        "Snapshot excluded by quality requirements. ID={}",
                        snapshot.getId()
                );

                continue;
            }

            Resource resource = snapshot.getResource();

            Double qualityScore = qualityAssessment.getQualityScore();
            String qualityLevel =
                    qualityAssessment.getQualityLevel().name();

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
                    "Eligible approved observation: ID={}, ResourceID={}, "
                            + "Date={}, Source={}, Verifier={}, Quality={}",
                    snapshot.getId(),
                    resource.getId(),
                    snapshot.getSnapshotDate(),
                    snapshot.getDataSource(),
                    snapshot.getVerifiedBy(),
                    qualityScore
            );
        }

        observations.sort(
                Comparator.comparing(
                        MlTrainingObservationResponse::getResourceId
                ).thenComparing(
                        MlTrainingObservationResponse::getSnapshotDate
                )
        );

        logger.info("Prediction dataset preparation completed.");
        logger.info("Retrieved: {}", snapshots.size());
        logger.info("Eligible: {}", observations.size());
        logger.info("Excluded: {}", excluded);
        logger.info("Excluded by quality: {}", excludedForQuality);
        logger.info("==============================================");

        return observations;
    }

    // ---------------------------------------------------------
    // QUALITY REQUIREMENTS
    // ---------------------------------------------------------

    private boolean meetsQualityRequirements(
            DataQualityAssessment assessment,
            Double minimumQualityScore
    ) {

        if (assessment == null
                || assessment.getQualityScore() == null
                || !Double.isFinite(assessment.getQualityScore())
                || assessment.getQualityScore() < minimumQualityScore
                || assessment.getQualityLevel() == null) {
            return false;
        }

        return true;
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

        return assessmentsBySnapshotId;
    }

    // ---------------------------------------------------------
    // DATABASE DIAGNOSTICS
    // ---------------------------------------------------------

    private void logDatabaseConnection() {

        try (Connection connection = dataSource.getConnection()) {

            DatabaseMetaData metadata = connection.getMetaData();

            logger.info("Database product: {}",
                    metadata.getDatabaseProductName());

            logger.info("Database version: {}",
                    metadata.getDatabaseProductVersion());

            logger.info("JDBC schema: {}", connection.getSchema());

        } catch (Exception exception) {

            logger.error(
                    "Unable to retrieve database diagnostics: {}",
                    exception.getMessage()
            );
        }
    }

    // ---------------------------------------------------------
    // STRICT OBSERVATION ELIGIBILITY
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

        if (!GENUINE_HOSPITAL.equals(requestedMode)) {
            return "NON_GENUINE_DATASET_NOT_PERMITTED";
        }

        String recordMode =
                normalize(snapshot.getDatasetMode()).toUpperCase(Locale.ROOT);

        if (!GENUINE_HOSPITAL.equals(recordMode)) {
            return "DATASET_MODE_IS_NOT_GENUINE_HOSPITAL";
        }

        if (Boolean.TRUE.equals(snapshot.getQuarantined())
                || Boolean.TRUE.equals(snapshot.getResource().getQuarantined())) {
            return "RECORD_OR_RESOURCE_QUARANTINED";
        }

        ProvenanceStatus snapshotProvenance = snapshot.getProvenanceStatus();
        ProvenanceStatus resourceProvenance = snapshot.getResource().getProvenanceStatus();
        if (snapshotProvenance == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || resourceProvenance == ProvenanceStatus.CONFIRMED_SYNTHETIC) {
            return "CONFIRMED_SYNTHETIC_PROVENANCE";
        }
        if (snapshotProvenance == ProvenanceStatus.UNKNOWN_PROVENANCE
                || resourceProvenance == ProvenanceStatus.UNKNOWN_PROVENANCE) {
            return "UNKNOWN_PROVENANCE_EXCLUDED";
        }

        String verificationStatus =
                normalize(snapshot.getVerificationStatus())
                        .toUpperCase(Locale.ROOT);

        if (!APPROVED.equals(verificationStatus)) {
            return "OBSERVATION_NOT_APPROVED";
        }

        String reliability =
                normalize(snapshot.getDataReliability())
                        .toUpperCase(Locale.ROOT);

        if (!CONFIRMED.equals(reliability)) {
            return "OBSERVATION_RELIABILITY_NOT_CONFIRMED";
        }

        if (snapshot.getVerifiedBy() == null
                || snapshot.getVerifiedBy().isBlank()) {
            return "VERIFIER_IDENTITY_MISSING";
        }

        if (snapshot.getVerifiedAt() == null) {
            return "VERIFICATION_TIMESTAMP_MISSING";
        }

        String source = normalize(snapshot.getDataSource());
        String remarks = normalize(snapshot.getRemarks());

        if (source.isBlank()) {
            return "GENUINE_DATA_SOURCE_IS_EMPTY";
        }

        if (SYNTHETIC_SOURCE.equals(source)) {
            return "SYNTHETIC_SOURCE_IN_GENUINE_DATASET";
        }

        if (isTestRecord(source, remarks)) {
            return "TEST_RECORD";
        }

        if (snapshot.getResource().getDepartment() == null) {
            return "RESOURCE_DEPARTMENT_IS_MISSING";
        }

        return null;
    }

    // ---------------------------------------------------------
    // DATASET SUMMARY
    // Only approved and confirmed genuine observations count.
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

            String recordMode =
                    normalize(snapshot.getDatasetMode())
                            .toUpperCase(Locale.ROOT);

            if (SYNTHETIC_EXPERIMENT.equals(recordMode)
                    || snapshot.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC
                    || (snapshot.getResource() != null
                        && snapshot.getResource().getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC)) {
                excludedSynthetic++;
                continue;
            }

            String source = normalize(snapshot.getDataSource());
            String remarks = normalize(snapshot.getRemarks());

            if (isTestRecord(source, remarks)) {
                excludedTest++;
                continue;
            }

            if (!GENUINE_HOSPITAL.equals(recordMode)) {
                excludedOtherSource++;
                continue;
            }

            String exclusionReason =
                    getExclusionReason(snapshot, GENUINE_HOSPITAL);

            if (exclusionReason != null) {

                if (exclusionReason.contains("RELIABILITY")) {
                    excludedEstimated++;
                } else if (exclusionReason.contains("APPROVED")
                        || exclusionReason.contains("VERIFIER")
                        || exclusionReason.contains("VERIFICATION")) {
                    excludedOtherSource++;
                } else {
                    excludedOtherSource++;
                }

                continue;
            }

            DataQualityAssessment assessment =
                    qualityAssessments.get(snapshot.getId());

            if (!meetsQualityRequirements(
                    assessment,
                    minimumQualityScore
            )) {
                excludedLowQuality++;
                continue;
            }

            included++;
        }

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

        String normalized =
                normalize(mode).toUpperCase(Locale.ROOT);

        if (!GENUINE_HOSPITAL.equals(normalized)) {
            throw new IllegalArgumentException(
                    "Only GENUINE_HOSPITAL is permitted for "
                            + "operational ML dataset preparation."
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
