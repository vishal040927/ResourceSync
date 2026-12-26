package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Novelty 5: Unified Data Quality & Reliability Intelligence facade preserving DQ-V2 and
 * exposing missing values, duplicates, invalid quantities, unit/arithmetic consistency,
 * outlier flags, provenance, quarantine, freshness, and series completeness.
 */
@Service
public class DataQualityIntelligenceService {

    public record DqAssessmentItem(
            String version,
            AssetClass observationType,
            Long observationId,
            Double qualityScore,
            String qualityLevel,
            Double completenessScore,
            Double consistencyScore,
            Double reliabilityScore,
            Double freshnessScore,
            Integer seriesGapDays,
            String missingFields,
            String qualityIssues,
            LocalDateTime assessedAt
    ) {
    }

    public record ResourceDqIntelligence(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String departmentCode,
            AssetClass assetClass,
            String canonicalUnit,
            String provenanceStatus,
            boolean quarantined,
            String freshnessStatus,
            Integer daysSinceLatestObservation,
            int totalObservations,
            int approvedObservations,
            int pendingObservations,
            int rejectedObservations,
            int duplicateKeysDetected,
            int unitMismatchCount,
            int arithmeticIssueCount,
            int invalidQuantityCount,
            int missingFieldRecordCount,
            Double meanQualityScore,
            DeterministicDataEligibilityService.SeriesCompleteness seriesCompleteness,
            DeterministicDataEligibilityService.OutlierReport outlierReport,
            List<DqAssessmentItem> recentAssessments,
            List<String> qualityWarnings
    ) {
    }

    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final AssetDqAssessmentRepository assetDqRepository;
    private final DataQualityAssessmentRepository legacyDqRepository;
    private final DeterministicDataEligibilityService eligibilityService;
    private final SingleHospitalGuard singleHospitalGuard;

    public DataQualityIntelligenceService(
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            AssetDqAssessmentRepository assetDqRepository,
            DataQualityAssessmentRepository legacyDqRepository,
            DeterministicDataEligibilityService eligibilityService,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.resourceRepository = resourceRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.assetDqRepository = assetDqRepository;
        this.legacyDqRepository = legacyDqRepository;
        this.eligibilityService = eligibilityService;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    @Transactional(readOnly = true)
    public List<ResourceDqIntelligence> getAllResourceDqIntelligence() {
        singleHospitalGuard.requireSingleActiveHospital();
        return resourceRepository.findByActiveTrue().stream()
                .map(this::buildForResource)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResourceDqIntelligence getResourceDqIntelligence(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return buildForResource(resource);
    }

    private ResourceDqIntelligence buildForResource(Resource resource) {
        boolean quarantined = eligibilityService.isQuarantinedResource(resource);
        List<String> warnings = new ArrayList<>();
        if (quarantined) {
            warnings.add("Resource provenance is " + resource.getProvenanceStatus()
                    + " (quarantined) — excluded from genuine analytical calculations.");
        }

        List<LocalDate> allDates = new ArrayList<>();
        List<Double> metricSeries = new ArrayList<>();
        Set<LocalDate> seenDates = new HashSet<>();
        int duplicates = 0;
        int unitMismatches = 0;
        int arithIssues = 0;
        int invalidQty = 0;
        int missingFieldCount = 0;
        int total = 0;
        int approved = 0;
        int pending = 0;
        int rejected = 0;
        List<DqAssessmentItem> assessments = new ArrayList<>();
        List<Double> scores = new ArrayList<>();

        switch (resource.getAssetClass()) {
            case BED -> {
                List<ResourceDailySnapshot> rows = bedSnapshotRepository
                        .findByResourceIdAndDatasetMode(resource.getId(), ResourceDailySnapshot.GENUINE_HOSPITAL);
                total = rows.size();
                for (ResourceDailySnapshot s : rows) {
                    if (ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus())) approved++;
                    else if (ResourceDailySnapshot.PENDING.equals(s.getVerificationStatus())) pending++;
                    else if (ResourceDailySnapshot.REJECTED.equals(s.getVerificationStatus())) rejected++;

                    if (s.getSnapshotDate() != null) {
                        if (!seenDates.add(s.getSnapshotDate())) duplicates++;
                        allDates.add(s.getSnapshotDate());
                    }
                    if (s.getTotalQuantity() == null || s.getAvailableQuantity() == null
                            || s.getInUseQuantity() == null || s.getUnavailableQuantity() == null) {
                        missingFieldCount++;
                    } else if (s.getTotalQuantity() < 0 || s.getAvailableQuantity() < 0
                            || s.getInUseQuantity() < 0 || s.getUnavailableQuantity() < 0) {
                        invalidQty++;
                    } else {
                        if (Math.abs(s.getTotalQuantity()
                                - (s.getAvailableQuantity() + s.getInUseQuantity() + s.getUnavailableQuantity()))
                                > ObservationSourceValidator.COUNT_TOLERANCE) {
                            arithIssues++;
                        }
                        if (!quarantined && !Boolean.TRUE.equals(s.getQuarantined())
                                && ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus())) {
                            metricSeries.add(s.getInUseQuantity());
                        }
                    }
                    AssetDqAssessment v2 = assetDqRepository
                            .findByObservationTypeAndObservationId(AssetClass.BED, s.getId()).orElse(null);
                    if (v2 != null) {
                        assessments.add(toItem(v2));
                        scores.add(v2.getQualityScore());
                    } else {
                        DataQualityAssessment v1 = legacyDqRepository.findBySnapshotId(s.getId()).orElse(null);
                        if (v1 != null) {
                            assessments.add(new DqAssessmentItem(
                                    v1.getAssessmentVersion() == null ? "DQ-V1" : v1.getAssessmentVersion(),
                                    AssetClass.BED, s.getId(), v1.getQualityScore(),
                                    v1.getQualityLevel() == null ? null : v1.getQualityLevel().name(),
                                    v1.getCompletenessScore(), v1.getConsistencyScore(),
                                    v1.getReliabilityScore(), v1.getFreshnessScore(),
                                    null, v1.getMissingFields(), v1.getQualityIssues(), v1.getAssessedAt()
                            ));
                            scores.add(v1.getQualityScore());
                        }
                    }
                }
            }
            case OXYGEN -> {
                List<OxygenDailyObservation> rows = oxygenRepository
                        .findByResourceIdAndDatasetModeOrderByObservationDateDesc(
                                resource.getId(), OxygenDailyObservation.GENUINE_HOSPITAL);
                total = rows.size();
                for (OxygenDailyObservation o : rows) {
                    if (OxygenDailyObservation.APPROVED.equals(o.getVerificationStatus())) approved++;
                    else if (OxygenDailyObservation.PENDING.equals(o.getVerificationStatus())) pending++;
                    else if (OxygenDailyObservation.REJECTED.equals(o.getVerificationStatus())) rejected++;

                    if (o.getObservationDate() != null) {
                        if (!seenDates.add(o.getObservationDate())) duplicates++;
                        allDates.add(o.getObservationDate());
                    }
                    if (!resource.getUnitOfMeasurement().equalsIgnoreCase(o.getUnitOfMeasurement())) {
                        unitMismatches++;
                    }
                    if (o.getConsumptionQuantity() != null && !quarantined
                            && OxygenDailyObservation.APPROVED.equals(o.getVerificationStatus())) {
                        metricSeries.add(o.getConsumptionQuantity());
                    } else if (o.getAvgFlowRate() != null && !quarantined
                            && OxygenDailyObservation.APPROVED.equals(o.getVerificationStatus())) {
                        metricSeries.add(o.getAvgFlowRate());
                    }
                    AssetDqAssessment v2 = assetDqRepository
                            .findByObservationTypeAndObservationId(AssetClass.OXYGEN, o.getId()).orElse(null);
                    if (v2 != null) {
                        assessments.add(toItem(v2));
                        scores.add(v2.getQualityScore());
                        if (v2.getMissingFields() != null && !v2.getMissingFields().isBlank()) missingFieldCount++;
                        if (v2.getConsistencyScore() < 100.0) arithIssues++;
                    }
                }
            }
            case MEDICINE -> {
                List<MedicineDailyObservation> rows = medicineRepository
                        .findByResourceIdAndDatasetModeOrderByObservationDateDesc(
                                resource.getId(), MedicineDailyObservation.GENUINE_HOSPITAL);
                total = rows.size();
                for (MedicineDailyObservation m : rows) {
                    if (MedicineDailyObservation.APPROVED.equals(m.getVerificationStatus())) approved++;
                    else if (MedicineDailyObservation.PENDING.equals(m.getVerificationStatus())) pending++;
                    else if (MedicineDailyObservation.REJECTED.equals(m.getVerificationStatus())) rejected++;

                    if (m.getObservationDate() != null) {
                        if (!seenDates.add(m.getObservationDate())) duplicates++;
                        allDates.add(m.getObservationDate());
                    }
                    if (!resource.getUnitOfMeasurement().equalsIgnoreCase(m.getUnitOfMeasurement())) {
                        unitMismatches++;
                    }
                    if (m.getQuantityIssuedDispensed() != null && !quarantined
                            && MedicineDailyObservation.APPROVED.equals(m.getVerificationStatus())) {
                        metricSeries.add(m.getQuantityIssuedDispensed());
                    }
                    AssetDqAssessment v2 = assetDqRepository
                            .findByObservationTypeAndObservationId(AssetClass.MEDICINE, m.getId()).orElse(null);
                    if (v2 != null) {
                        assessments.add(toItem(v2));
                        scores.add(v2.getQualityScore());
                        if (v2.getMissingFields() != null && !v2.getMissingFields().isBlank()) missingFieldCount++;
                        if (v2.getConsistencyScore() < 100.0) arithIssues++;
                    }
                }
            }
        }

        DeterministicDataEligibilityService.SeriesCompleteness completeness =
                eligibilityService.computeSeriesCompleteness(allDates);
        DeterministicDataEligibilityService.OutlierReport outliers =
                eligibilityService.detectOutliersIqr(metricSeries);

        Integer ageDays = completeness.latestDate() == null
                ? null
                : (int) Math.max(0L, java.time.temporal.ChronoUnit.DAYS.between(completeness.latestDate(), LocalDate.now()));
        String freshness;
        if (completeness.latestDate() == null || quarantined) {
            freshness = quarantined ? "QUARANTINED" : "NO_DATA";
        } else if (ageDays <= 1) {
            freshness = completeness.missingDays() == 0 ? "FRESH" : "DISCONTINUOUS";
        } else if (ageDays <= 7) {
            freshness = "RECENT";
        } else {
            freshness = "STALE";
        }

        if (duplicates > 0) warnings.add(duplicates + " duplicate date record(s) detected.");
        if (unitMismatches > 0) warnings.add(unitMismatches + " unit mismatch record(s) detected.");
        if (arithIssues > 0) warnings.add(arithIssues + " arithmetic/consistency issue(s) flagged.");
        if (completeness.missingDays() > 0) {
            warnings.add("Series contains " + completeness.missingDays() + " missing calendar day(s).");
        }
        if ("OUTLIERS_DETECTED".equals(outliers.status())) {
            warnings.add("Deterministic IQR outlier check flagged " + outliers.outlierValues().size() + " observation(s).");
        }
        if (assessments.isEmpty()) {
            warnings.add("No DQ assessments recorded for this resource yet.");
        }

        return new ResourceDqIntelligence(
                resource.getId(),
                resource.getResourceCode(),
                resource.getResourceName(),
                resource.getDepartment().getDepartmentCode(),
                resource.getAssetClass(),
                resource.getUnitOfMeasurement(),
                resource.getProvenanceStatus() == null ? "UNVERIFIED_PENDING_REVIEW" : resource.getProvenanceStatus().name(),
                quarantined,
                freshness,
                ageDays,
                total,
                approved,
                pending,
                rejected,
                duplicates,
                unitMismatches,
                arithIssues,
                invalidQty,
                missingFieldCount,
                DeterministicDataEligibilityService.mean(scores),
                completeness,
                outliers,
                assessments.stream().limit(20).toList(),
                warnings
        );
    }

    private DqAssessmentItem toItem(AssetDqAssessment v2) {
        return new DqAssessmentItem(
                v2.getAssessmentVersion(),
                v2.getObservationType(),
                v2.getObservationId(),
                v2.getQualityScore(),
                v2.getQualityLevel().name(),
                v2.getCompletenessScore(),
                v2.getConsistencyScore(),
                v2.getReliabilityScore(),
                v2.getWallClockFreshnessScore(),
                v2.getSeriesGapDays(),
                v2.getMissingFields(),
                v2.getQualityIssues(),
                v2.getAssessedAt()
        );
    }
}
