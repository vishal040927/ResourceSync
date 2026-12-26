package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared provenance, quarantine, verification, DQ-score, freshness, series-completeness,
 * and deterministic outlier gate feeding all Phase 8 intelligence engines.
 */
@Service
public class DeterministicDataEligibilityService {

    public static final double MINIMUM_QUALITY_SCORE = 65.0;
    public static final int DEFAULT_STALE_AFTER_DAYS = 7;

    public record OutlierReport(
            String method,
            int sampleSize,
            Double q1,
            Double q3,
            Double iqr,
            Double lowerFence,
            Double upperFence,
            List<Double> outlierValues,
            String status
    ) {
    }

    public record SeriesCompleteness(
            LocalDate earliestDate,
            LocalDate latestDate,
            int expectedCalendarDays,
            int observedDays,
            int missingDays,
            Double completenessPercent,
            int maxGapDays
    ) {
    }

    public record EligibleBedWindow(
            Resource resource,
            AnalyticsDataStatus status,
            String explanation,
            int totalRows,
            int approvedRows,
            int quarantinedExcluded,
            int unapprovedExcluded,
            int lowQualityExcluded,
            List<ResourceDailySnapshot> eligibleSnapshots,
            Double meanQualityScore,
            Integer daysSinceLatest
    ) {
    }

    public record EligibleOxygenWindow(
            Resource resource,
            AnalyticsDataStatus status,
            String explanation,
            int totalRows,
            int approvedRows,
            int unapprovedExcluded,
            int lowQualityExcluded,
            List<OxygenDailyObservation> eligibleObservations,
            Double meanQualityScore,
            Integer daysSinceLatest
    ) {
    }

    public record EligibleMedicineWindow(
            Resource resource,
            AnalyticsDataStatus status,
            String explanation,
            int totalRows,
            int approvedRows,
            int unapprovedExcluded,
            int lowQualityExcluded,
            List<MedicineDailyObservation> eligibleObservations,
            Double meanQualityScore,
            Integer daysSinceLatest
    ) {
    }

    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final AssetDqAssessmentRepository assetDqRepository;
    private final DataQualityAssessmentRepository legacyDqRepository;

    public DeterministicDataEligibilityService(
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            AssetDqAssessmentRepository assetDqRepository,
            DataQualityAssessmentRepository legacyDqRepository
    ) {
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.assetDqRepository = assetDqRepository;
        this.legacyDqRepository = legacyDqRepository;
    }

    public boolean isQuarantinedResource(Resource resource) {
        if (resource == null) {
            return true;
        }
        ProvenanceStatus prov = resource.getProvenanceStatus() == null
                ? ProvenanceStatus.UNVERIFIED_PENDING_REVIEW
                : resource.getProvenanceStatus();
        return Boolean.TRUE.equals(resource.getQuarantined())
                || prov == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || prov == ProvenanceStatus.UNKNOWN_PROVENANCE;
    }

    public boolean isQuarantinedProvenance(ProvenanceStatus prov) {
        return prov == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || prov == ProvenanceStatus.UNKNOWN_PROVENANCE;
    }

    @Transactional(readOnly = true)
    public EligibleBedWindow loadEligibleBeds(Resource resource, int staleAfterDays) {
        if (isQuarantinedResource(resource)) {
            return new EligibleBedWindow(
                    resource,
                    AnalyticsDataStatus.QUARANTINED,
                    "Resource provenance is " + resource.getProvenanceStatus()
                            + " (quarantined); excluded from genuine deterministic intelligence.",
                    0, 0, 0, 0, 0, List.of(), null, null
            );
        }

        List<ResourceDailySnapshot> all = bedSnapshotRepository
                .findByResourceIdAndDatasetMode(resource.getId(), ResourceDailySnapshot.GENUINE_HOSPITAL)
                .stream()
                .sorted(Comparator.comparing(ResourceDailySnapshot::getSnapshotDate))
                .toList();

        int quarantinedExcluded = 0;
        int unapprovedExcluded = 0;
        int lowQualityExcluded = 0;
        int approvedCount = 0;
        List<ResourceDailySnapshot> eligible = new ArrayList<>();
        List<Double> scores = new ArrayList<>();

        for (ResourceDailySnapshot s : all) {
            if (Boolean.TRUE.equals(s.getQuarantined())
                    || isQuarantinedProvenance(s.getProvenanceStatus())
                    || ObservationSourceValidator.isInvalidOrSyntheticSource(s.getDataSource(), s.getRemarks())) {
                quarantinedExcluded++;
                continue;
            }
            if (!ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus())
                    || s.getVerifiedBy() == null || s.getVerifiedBy().isBlank()
                    || s.getVerifiedAt() == null) {
                unapprovedExcluded++;
                continue;
            }
            approvedCount++;
            if ("UNKNOWN".equalsIgnoreCase(s.getDataReliability())) {
                lowQualityExcluded++;
                continue;
            }
            Double score = resolveBedDqScore(s.getId());
            if (score != null && score < MINIMUM_QUALITY_SCORE) {
                lowQualityExcluded++;
                continue;
            }
            if (score != null) {
                scores.add(score);
            }
            eligible.add(s);
        }

        if (eligible.isEmpty()) {
            AnalyticsDataStatus status;
            String msg;
            if (quarantinedExcluded > 0 && unapprovedExcluded == 0 && approvedCount == 0) {
                status = AnalyticsDataStatus.QUARANTINED;
                msg = "All recorded bed snapshots are quarantined or synthetic/unverified provenance.";
            } else if (unapprovedExcluded > 0 && approvedCount == 0) {
                status = AnalyticsDataStatus.NOT_APPROVED;
                msg = unapprovedExcluded + " unapproved/rejected bed snapshot(s) exist; human approval is required.";
            } else {
                status = AnalyticsDataStatus.INSUFFICIENT_DATA;
                msg = "No eligible approved high-quality genuine bed snapshots are available.";
            }
            return new EligibleBedWindow(
                    resource, status, msg,
                    all.size(), approvedCount, quarantinedExcluded, unapprovedExcluded, lowQualityExcluded,
                    List.of(), mean(scores), null
            );
        }

        LocalDate latest = eligible.get(eligible.size() - 1).getSnapshotDate();
        int ageDays = (int) Math.max(0L, ChronoUnit.DAYS.between(latest, LocalDate.now()));
        AnalyticsDataStatus status = ageDays > staleAfterDays
                ? AnalyticsDataStatus.STALE_DATA
                : AnalyticsDataStatus.VALID_DATA;
        String msg = status == AnalyticsDataStatus.STALE_DATA
                ? "Latest eligible bed observation (" + latest + ") is " + ageDays + " day(s) old (threshold: " + staleAfterDays + " days)."
                : "Computed from " + eligible.size() + " eligible approved bed observation(s).";

        return new EligibleBedWindow(
                resource, status, msg,
                all.size(), approvedCount, quarantinedExcluded, unapprovedExcluded, lowQualityExcluded,
                eligible, mean(scores), ageDays
        );
    }

    @Transactional(readOnly = true)
    public EligibleOxygenWindow loadEligibleOxygen(Resource resource, int staleAfterDays) {
        if (isQuarantinedResource(resource)) {
            return new EligibleOxygenWindow(
                    resource,
                    AnalyticsDataStatus.QUARANTINED,
                    "Resource provenance is " + resource.getProvenanceStatus()
                            + " (quarantined); excluded from genuine deterministic intelligence.",
                    0, 0, 0, 0, List.of(), null, null
            );
        }

        List<OxygenDailyObservation> all = oxygenRepository
                .findByResourceIdAndDatasetModeOrderByObservationDateDesc(
                        resource.getId(), OxygenDailyObservation.GENUINE_HOSPITAL)
                .stream()
                .sorted(Comparator.comparing(OxygenDailyObservation::getObservationDate))
                .toList();

        int approvedCount = 0;
        int unapprovedExcluded = 0;
        int lowQualityExcluded = 0;
        List<OxygenDailyObservation> eligible = new ArrayList<>();
        List<Double> scores = new ArrayList<>();

        for (OxygenDailyObservation o : all) {
            if (ObservationSourceValidator.isInvalidOrSyntheticSource(o.getDataSource(), o.getRemarks())) {
                lowQualityExcluded++;
                continue;
            }
            if (!OxygenDailyObservation.APPROVED.equals(o.getVerificationStatus())
                    || o.getVerifiedBy() == null || o.getVerifiedBy().isBlank()
                    || o.getVerifiedAt() == null) {
                unapprovedExcluded++;
                continue;
            }
            approvedCount++;
            if ("UNKNOWN".equalsIgnoreCase(o.getDataReliability())) {
                lowQualityExcluded++;
                continue;
            }
            Double score = assetDqRepository.findByObservationTypeAndObservationId(AssetClass.OXYGEN, o.getId())
                    .map(AssetDqAssessment::getQualityScore)
                    .orElse(null);
            if (score != null && score < MINIMUM_QUALITY_SCORE) {
                lowQualityExcluded++;
                continue;
            }
            if (score != null) {
                scores.add(score);
            }
            eligible.add(o);
        }

        if (eligible.isEmpty()) {
            AnalyticsDataStatus status = unapprovedExcluded > 0 && approvedCount == 0
                    ? AnalyticsDataStatus.NOT_APPROVED
                    : AnalyticsDataStatus.INSUFFICIENT_DATA;
            String msg = status == AnalyticsDataStatus.NOT_APPROVED
                    ? unapprovedExcluded + " unapproved/rejected oxygen observation(s) exist; human approval is required."
                    : "No eligible approved genuine oxygen observations are available.";
            return new EligibleOxygenWindow(
                    resource, status, msg, all.size(), approvedCount, unapprovedExcluded, lowQualityExcluded,
                    List.of(), mean(scores), null
            );
        }

        LocalDate latest = eligible.get(eligible.size() - 1).getObservationDate();
        int ageDays = (int) Math.max(0L, ChronoUnit.DAYS.between(latest, LocalDate.now()));
        AnalyticsDataStatus status = ageDays > staleAfterDays
                ? AnalyticsDataStatus.STALE_DATA
                : AnalyticsDataStatus.VALID_DATA;
        String msg = status == AnalyticsDataStatus.STALE_DATA
                ? "Latest eligible oxygen observation (" + latest + ") is " + ageDays + " day(s) old."
                : "Computed from " + eligible.size() + " eligible approved oxygen observation(s).";

        return new EligibleOxygenWindow(
                resource, status, msg, all.size(), approvedCount, unapprovedExcluded, lowQualityExcluded,
                eligible, mean(scores), ageDays
        );
    }

    @Transactional(readOnly = true)
    public EligibleMedicineWindow loadEligibleMedicine(Resource resource, int staleAfterDays) {
        if (isQuarantinedResource(resource)) {
            return new EligibleMedicineWindow(
                    resource,
                    AnalyticsDataStatus.QUARANTINED,
                    "Resource provenance is " + resource.getProvenanceStatus()
                            + " (quarantined); excluded from genuine deterministic intelligence.",
                    0, 0, 0, 0, List.of(), null, null
            );
        }

        List<MedicineDailyObservation> all = medicineRepository
                .findByResourceIdAndDatasetModeOrderByObservationDateDesc(
                        resource.getId(), MedicineDailyObservation.GENUINE_HOSPITAL)
                .stream()
                .sorted(Comparator.comparing(MedicineDailyObservation::getObservationDate))
                .toList();

        int approvedCount = 0;
        int unapprovedExcluded = 0;
        int lowQualityExcluded = 0;
        List<MedicineDailyObservation> eligible = new ArrayList<>();
        List<Double> scores = new ArrayList<>();

        for (MedicineDailyObservation m : all) {
            if (ObservationSourceValidator.isInvalidOrSyntheticSource(m.getDataSource(), m.getRemarks())) {
                lowQualityExcluded++;
                continue;
            }
            if (!MedicineDailyObservation.APPROVED.equals(m.getVerificationStatus())
                    || m.getVerifiedBy() == null || m.getVerifiedBy().isBlank()
                    || m.getVerifiedAt() == null) {
                unapprovedExcluded++;
                continue;
            }
            approvedCount++;
            if ("UNKNOWN".equalsIgnoreCase(m.getDataReliability())) {
                lowQualityExcluded++;
                continue;
            }
            Double score = assetDqRepository.findByObservationTypeAndObservationId(AssetClass.MEDICINE, m.getId())
                    .map(AssetDqAssessment::getQualityScore)
                    .orElse(null);
            if (score != null && score < MINIMUM_QUALITY_SCORE) {
                lowQualityExcluded++;
                continue;
            }
            if (score != null) {
                scores.add(score);
            }
            eligible.add(m);
        }

        if (eligible.isEmpty()) {
            AnalyticsDataStatus status = unapprovedExcluded > 0 && approvedCount == 0
                    ? AnalyticsDataStatus.NOT_APPROVED
                    : AnalyticsDataStatus.INSUFFICIENT_DATA;
            String msg = status == AnalyticsDataStatus.NOT_APPROVED
                    ? unapprovedExcluded + " unapproved/rejected medicine observation(s) exist; human approval is required."
                    : "No eligible approved genuine medicine observations are available for this SKU.";
            return new EligibleMedicineWindow(
                    resource, status, msg, all.size(), approvedCount, unapprovedExcluded, lowQualityExcluded,
                    List.of(), mean(scores), null
            );
        }

        LocalDate latest = eligible.get(eligible.size() - 1).getObservationDate();
        int ageDays = (int) Math.max(0L, ChronoUnit.DAYS.between(latest, LocalDate.now()));
        AnalyticsDataStatus status = ageDays > staleAfterDays
                ? AnalyticsDataStatus.STALE_DATA
                : AnalyticsDataStatus.VALID_DATA;
        String msg = status == AnalyticsDataStatus.STALE_DATA
                ? "Latest eligible medicine observation (" + latest + ") is " + ageDays + " day(s) old."
                : "Computed from " + eligible.size() + " eligible approved medicine observation(s).";

        return new EligibleMedicineWindow(
                resource, status, msg, all.size(), approvedCount, unapprovedExcluded, lowQualityExcluded,
                eligible, mean(scores), ageDays
        );
    }

    public Double resolveBedDqScore(Long snapshotId) {
        return assetDqRepository.findByObservationTypeAndObservationId(AssetClass.BED, snapshotId)
                .map(AssetDqAssessment::getQualityScore)
                .or(() -> legacyDqRepository.findBySnapshotId(snapshotId)
                        .map(DataQualityAssessment::getQualityScore))
                .orElse(null);
    }

    public SeriesCompleteness computeSeriesCompleteness(List<LocalDate> dates) {
        if (dates == null || dates.isEmpty()) {
            return new SeriesCompleteness(null, null, 0, 0, 0, null, 0);
        }
        Set<LocalDate> unique = new HashSet<>(dates);
        List<LocalDate> sorted = unique.stream().sorted().toList();
        LocalDate start = sorted.get(0);
        LocalDate end = sorted.get(sorted.size() - 1);
        int expected = (int) ChronoUnit.DAYS.between(start, end) + 1;
        int observed = sorted.size();
        int missing = Math.max(0, expected - observed);
        int maxGap = 0;
        for (int i = 1; i < sorted.size(); i++) {
            int gap = (int) ChronoUnit.DAYS.between(sorted.get(i - 1), sorted.get(i)) - 1;
            if (gap > maxGap) {
                maxGap = gap;
            }
        }
        double pct = expected == 0 ? 0.0 : round2((observed * 100.0) / expected);
        return new SeriesCompleteness(start, end, expected, observed, missing, pct, maxGap);
    }

    public OutlierReport detectOutliersIqr(List<Double> rawValues) {
        List<Double> values = rawValues == null
                ? List.of()
                : rawValues.stream().filter(v -> v != null && Double.isFinite(v)).sorted().toList();
        int n = values.size();
        if (n < 4) {
            return new OutlierReport("IQR_1_5X", n, null, null, null, null, null, List.of(), "INSUFFICIENT_POINTS");
        }
        double q1 = percentile(values, 0.25);
        double q3 = percentile(values, 0.75);
        double iqr = q3 - q1;
        double lower = q1 - 1.5 * iqr;
        double upper = q3 + 1.5 * iqr;
        List<Double> outliers = new ArrayList<>();
        for (Double v : values) {
            if (v < lower || v > upper) {
                outliers.add(round2(v));
            }
        }
        return new OutlierReport(
                "IQR_1_5X",
                n,
                round2(q1),
                round2(q3),
                round2(iqr),
                round2(lower),
                round2(upper),
                outliers,
                outliers.isEmpty() ? "NO_OUTLIERS" : "OUTLIERS_DETECTED"
        );
    }

    private double percentile(List<Double> sorted, double p) {
        double idx = p * (sorted.size() - 1);
        int lo = (int) Math.floor(idx);
        int hi = (int) Math.ceil(idx);
        if (lo == hi) {
            return sorted.get(lo);
        }
        double frac = idx - lo;
        return sorted.get(lo) + frac * (sorted.get(hi) - sorted.get(lo));
    }

    public static Double mean(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        double sum = 0.0;
        int count = 0;
        for (Double v : values) {
            if (v != null && Double.isFinite(v)) {
                sum += v;
                count++;
            }
        }
        return count == 0 ? null : round2(sum / count);
    }

    public static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public static List<LocalDate> safeDates(List<LocalDate> list) {
        return list == null ? Collections.emptyList() : list;
    }
}
