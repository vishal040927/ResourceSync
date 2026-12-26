package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Novelty 3: Deterministic Rule-Based Crisis Prevention Window.
 * Clearly labelled as RULE_BASED_AVERAGE_CONSUMPTION_NOT_ML_FORECAST.
 * Never claims to be a 7-day ML prediction.
 */
@Service
public class CrisisPreventionService {

    public static final String PROJECTION_METHOD = "RULE_BASED_AVERAGE_CONSUMPTION_NOT_ML_FORECAST";
    public static final int MIN_OBSERVATIONS_FOR_BURN_RATE = 3;

    public record CrisisWindowResult(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String departmentCode,
            AssetClass assetClass,
            String unitOfMeasurement,
            AnalyticsDataStatus dataStatus,
            String projectionMethod,
            boolean isMlForecast,
            LocalDate asOfDate,
            Double currentAvailableQuantity,
            Double safetyTargetQuantity,
            Double averageDailyBurnRate,
            Double nominalLeadTimeDays,
            String criticalityTier,
            LocalDate projectedThresholdCrossingDate,
            Integer daysRemaining,
            LocalDate interventionDeadlineDate,
            double priorityScore,
            String riskLevel,
            String suggestedAction,
            String explanation,
            String assumptions
    ) {
    }

    private final ResourceRepository resourceRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final DeterministicDataEligibilityService eligibilityService;
    private final SingleHospitalGuard singleHospitalGuard;

    public CrisisPreventionService(
            ResourceRepository resourceRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            DeterministicDataEligibilityService eligibilityService,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.resourceRepository = resourceRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.eligibilityService = eligibilityService;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    @Transactional(readOnly = true)
    public List<CrisisWindowResult> computeAllCrisisWindows() {
        singleHospitalGuard.requireSingleActiveHospital();
        return resourceRepository.findByActiveTrue().stream()
                .map(this::evaluate)
                .toList();
    }

    @Transactional(readOnly = true)
    public CrisisWindowResult computeForResource(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return evaluate(resource);
    }

    private CrisisWindowResult evaluate(Resource r) {
        return switch (r.getAssetClass()) {
            case BED -> evaluateBed(r);
            case OXYGEN -> evaluateOxygen(r);
            case MEDICINE -> evaluateMedicine(r);
        };
    }

    private CrisisWindowResult evaluateBed(Resource r) {
        var w = eligibilityService.loadEligibleBeds(r, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);
        if (w.eligibleSnapshots().isEmpty()) {
            return unavailable(r, w.status(), null, null, w.explanation());
        }
        List<ResourceDailySnapshot> rows = w.eligibleSnapshots();
        ResourceDailySnapshot latest = rows.get(rows.size() - 1);
        if (latest.getTotalQuantity() == null || latest.getAvailableQuantity() == null) {
            return unavailable(r, AnalyticsDataStatus.INSUFFICIENT_DATA, null, null, "Missing bed total/available counts.");
        }
        double target = latest.getTotalQuantity() * (r.getSafetyThresholdPercentage() / 100.0);
        if (rows.size() < MIN_OBSERVATIONS_FOR_BURN_RATE) {
            return unavailable(r, AnalyticsDataStatus.INSUFFICIENT_DATA, null, "UNSPECIFIED",
                    "Need at least " + MIN_OBSERVATIONS_FOR_BURN_RATE + " approved bed observations to calculate deterministic average availability decline.");
        }
        List<Double> declines = new ArrayList<>();
        int start = Math.max(1, rows.size() - 14);
        for (int i = start; i < rows.size(); i++) {
            Double prev = rows.get(i - 1).getAvailableQuantity();
            Double curr = rows.get(i).getAvailableQuantity();
            if (prev != null && curr != null) {
                declines.add(Math.max(0.0, prev - curr));
            }
        }
        Double avgDecline = DeterministicDataEligibilityService.mean(declines);
        return buildWindow(r, w.status(), latest.getSnapshotDate(), latest.getAvailableQuantity(),
                target, avgDecline, null, "HIGH_DEFAULT_BED",
                "Rule-based average daily decline in available beds over recent approved snapshots (not an ML forecast).");
    }

    private CrisisWindowResult evaluateOxygen(Resource r) {
        ResourceOxygenProfile p = oxygenProfileRepository.findById(r.getId()).orElse(null);
        if (p != null && p.getOxygenAssetType().isFlowBased()) {
            return new CrisisWindowResult(
                    r.getId(), r.getResourceCode(), r.getResourceName(), r.getDepartment().getDepartmentCode(),
                    r.getAssetClass(), r.getUnitOfMeasurement(), AnalyticsDataStatus.INSUFFICIENT_DATA,
                    PROJECTION_METHOD, false, null, null, null, null, p.getNominalLeadTimeDays(), null,
                    null, null, null, 0.0, "NOT_APPLICABLE_FLOW_ASSET",
                    "Monitor plant flow rate and uptime directly; days-of-stock window does not apply to flow generators.",
                    "Flow-based oxygen assets (" + p.getOxygenAssetType() + ") are not depleting stock tanks.",
                    "No tank-stock depletion assumption applied."
            );
        }
        var w = eligibilityService.loadEligibleOxygen(r, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);
        if (w.eligibleObservations().isEmpty()) {
            return unavailable(r, w.status(), p == null ? null : p.getNominalLeadTimeDays(), null, w.explanation());
        }
        List<OxygenDailyObservation> rows = w.eligibleObservations();
        if (rows.size() < MIN_OBSERVATIONS_FOR_BURN_RATE) {
            return unavailable(r, AnalyticsDataStatus.INSUFFICIENT_DATA, p == null ? null : p.getNominalLeadTimeDays(), null,
                    "Need at least " + MIN_OBSERVATIONS_FOR_BURN_RATE + " approved oxygen observations to measure average consumption.");
        }
        OxygenDailyObservation latest = rows.get(rows.size() - 1);
        int start = Math.max(0, rows.size() - 14);
        Double avgCons = DeterministicDataEligibilityService.mean(
                rows.subList(start, rows.size()).stream().map(OxygenDailyObservation::getConsumptionQuantity).toList());
        Double target = p == null ? null : p.getSafetyReserveQuantity();
        if (target == null && p != null && p.getStorageCapacity() != null) {
            target = p.getStorageCapacity() * (r.getSafetyThresholdPercentage() / 100.0);
        }
        if (target == null) {
            return unavailable(r, AnalyticsDataStatus.INSUFFICIENT_DATA, p == null ? null : p.getNominalLeadTimeDays(), null,
                    "Safety reserve quantity or attested storage capacity is required to calculate threshold-crossing window.");
        }
        return buildWindow(r, w.status(), latest.getObservationDate(), latest.getClosingStock(),
                target, avgCons, p == null ? null : p.getNominalLeadTimeDays(), "VITAL_OXYGEN",
                "Linear average-consumption projection assuming zero unrecorded future deliveries (not an ML forecast).");
    }

    private CrisisWindowResult evaluateMedicine(Resource r) {
        ResourceMedicineProfile p = medicineProfileRepository.findById(r.getId()).orElse(null);
        Double leadTime = p == null ? null : p.getNominalLeadTimeDays();
        String crit = p == null ? null : p.getCriticalityTier();
        var w = eligibilityService.loadEligibleMedicine(r, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);
        if (w.eligibleObservations().isEmpty()) {
            return unavailable(r, w.status(), leadTime, crit, w.explanation());
        }
        List<MedicineDailyObservation> rows = w.eligibleObservations();
        if (rows.size() < MIN_OBSERVATIONS_FOR_BURN_RATE) {
            return unavailable(r, AnalyticsDataStatus.INSUFFICIENT_DATA, leadTime, crit,
                    "Need at least " + MIN_OBSERVATIONS_FOR_BURN_RATE + " approved medicine observations for this SKU.");
        }
        MedicineDailyObservation latest = rows.get(rows.size() - 1);
        int start = Math.max(0, rows.size() - 14);
        Double avgIssued = DeterministicDataEligibilityService.mean(
                rows.subList(start, rows.size()).stream().map(MedicineDailyObservation::getQuantityIssuedDispensed).toList());
        Double target = (p != null && p.getMaxStorageCapacity() != null)
                ? p.getMaxStorageCapacity() * (r.getSafetyThresholdPercentage() / 100.0)
                : (avgIssued != null && leadTime != null ? avgIssued * leadTime : null);
        if (target == null) {
            return unavailable(r, AnalyticsDataStatus.INSUFFICIENT_DATA, leadTime, crit,
                    "Configure attested max storage capacity or nominal supplier lead time to derive a safety-stock threshold.");
        }
        return buildWindow(r, w.status(), latest.getObservationDate(), latest.getClosingStock(),
                target, avgIssued, leadTime, crit == null ? "ESSENTIAL" : crit,
                "Linear average-issue projection assuming constant daily issue rate (not an ML forecast).");
    }

    private CrisisWindowResult buildWindow(
            Resource r, AnalyticsDataStatus dataStatus, LocalDate asOf, Double current,
            double target, Double burnRate, Double leadTime, String criticality, String assumptions) {
        double rCurrent = DeterministicDataEligibilityService.round2(current);
        double rTarget = DeterministicDataEligibilityService.round2(target);
        int critWeight = "VITAL".equalsIgnoreCase(criticality) || "VITAL_OXYGEN".equalsIgnoreCase(criticality) ? 15
                : ("ESSENTIAL".equalsIgnoreCase(criticality) || "HIGH_DEFAULT_BED".equalsIgnoreCase(criticality) ? 8 : 0);

        if (rCurrent <= rTarget) {
            double score = Math.min(100.0, 85.0 + critWeight);
            return new CrisisWindowResult(
                    r.getId(), r.getResourceCode(), r.getResourceName(), r.getDepartment().getDepartmentCode(),
                    r.getAssetClass(), r.getUnitOfMeasurement(), dataStatus, PROJECTION_METHOD, false,
                    asOf, rCurrent, rTarget, burnRate, leadTime, criticality,
                    asOf, 0, leadTime != null ? asOf.minusDays((long) Math.ceil(leadTime)) : null,
                    score, "CRITICAL",
                    "Immediate operational review required: current level is already at or below safety target.",
                    "Current eligible availability (" + rCurrent + ") is <= safety target (" + rTarget + " " + r.getUnitOfMeasurement() + ").",
                    assumptions
            );
        }

        if (burnRate == null || burnRate <= 0.0) {
            return new CrisisWindowResult(
                    r.getId(), r.getResourceCode(), r.getResourceName(), r.getDepartment().getDepartmentCode(),
                    r.getAssetClass(), r.getUnitOfMeasurement(), dataStatus, PROJECTION_METHOD, false,
                    asOf, rCurrent, rTarget, 0.0, leadTime, criticality,
                    null, null, null, Math.min(100.0, 5.0 + critWeight), "LOW",
                    "Continue routine monitoring and daily verified recording.",
                    "No positive net consumption/decline observed in the recent eligible window; no threshold breach projected.",
                    assumptions
            );
        }

        int daysRemaining = (int) Math.floor((rCurrent - rTarget) / burnRate);
        LocalDate crossingDate = asOf.plusDays(daysRemaining);
        LocalDate deadline = leadTime != null ? crossingDate.minusDays((long) Math.ceil(leadTime)) : null;

        String risk;
        double baseScore;
        String action;
        double effectiveLead = leadTime == null ? 3.0 : leadTime;
        if (daysRemaining <= effectiveLead) {
            risk = "CRITICAL";
            baseScore = 80.0;
            action = "Trigger urgent replenishment or intra-hospital redistribution review immediately (inside lead time).";
        } else if (daysRemaining <= Math.max(7.0, effectiveLead * 2.0)) {
            risk = "HIGH";
            baseScore = 60.0;
            action = "Schedule replenishment order before intervention deadline and monitor daily.";
        } else if (daysRemaining <= 14) {
            risk = "MEDIUM";
            baseScore = 40.0;
            action = "Review upcoming replenishment schedule and safety reserve.";
        } else {
            risk = "LOW";
            baseScore = 15.0;
            action = "Continue routine monitoring.";
        }

        double score = Math.min(100.0, baseScore + critWeight);
        return new CrisisWindowResult(
                r.getId(), r.getResourceCode(), r.getResourceName(), r.getDepartment().getDepartmentCode(),
                r.getAssetClass(), r.getUnitOfMeasurement(), dataStatus, PROJECTION_METHOD, false,
                asOf, rCurrent, rTarget, DeterministicDataEligibilityService.round2(burnRate),
                leadTime, criticality, crossingDate, daysRemaining, deadline,
                score, risk, action,
                "Rule-based projection estimates threshold crossing on " + crossingDate + " (" + daysRemaining
                        + " day(s) from " + asOf + ") at avg burn " + DeterministicDataEligibilityService.round2(burnRate)
                        + " " + r.getUnitOfMeasurement() + "/day. Not an ML forecast.",
                assumptions
        );
    }

    private CrisisWindowResult unavailable(
            Resource r, AnalyticsDataStatus status, Double leadTime, String crit, String msg) {
        String risk = status == AnalyticsDataStatus.QUARANTINED ? "QUARANTINED" : "INSUFFICIENT_DATA";
        return new CrisisWindowResult(
                r.getId(), r.getResourceCode(), r.getResourceName(), r.getDepartment().getDepartmentCode(),
                r.getAssetClass(), r.getUnitOfMeasurement(), status, PROJECTION_METHOD, false,
                null, null, null, null, leadTime, crit,
                null, null, null, 0.0, risk,
                "Resolve data eligibility/quarantine prerequisites before running crisis projections.",
                msg, "No projection fabricated without verified eligible observations."
        );
    }
}
