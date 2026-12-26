package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.CategorySafetyThreshold;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.ObservationAuditEvent;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.CategorySafetyThresholdRepository;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.ObservationAuditEventRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceBedProfileRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Strictly read-only deterministic analytics over stored CONFIRMED_SYNTHETIC
 * demonstration records (datasetMode = SYNTHETIC_EXPERIMENT).
 * Never mutates operational summaries, shortage alerts, or model registries.
 */
@Service
public class DemonstrationAnalyticsService {

    public static final String METHOD_LABEL = "DETERMINISTIC_DEMONSTRATION_ANALYTICS_NOT_ML";
    public static final String DEMO_EVAL_ENTITY_TYPE = "DEMONSTRATION_EVALUATION";
    private static final String SYNTHETIC_MODE = "SYNTHETIC_EXPERIMENT";

    public record DemonstrationTrendPoint(
            LocalDate date,
            Double primaryValue,
            Double secondaryValue,
            String unit
    ) {
    }

    public record DemonstrationResourceInsight(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String departmentCode,
            String departmentName,
            AssetClass assetClass,
            String subtypeOrType,
            String unitOfMeasurement,
            int observationCount,
            LocalDate earliestDate,
            LocalDate latestDate,
            int calendarSpanDays,
            double completenessPercent,
            Double meanQualityScore,
            Double latestTotalOrOpening,
            Double latestAvailableOrClosing,
            Double latestOccupiedOrConsumed,
            Double latestUnavailable,
            Double occupancyPercent,
            Double availabilityPercent,
            Double recent7DayAvg,
            Double prior7DayAvg,
            Double deltaPercent,
            Double safetyTargetQuantity,
            Integer estimatedDaysOfCover,
            Integer stockoutOrThresholdDays,
            Double totalUnmetDemand,
            String riskLevel,
            String deterministicNote,
            List<DemonstrationTrendPoint> recentTrend
    ) {
    }

    public record DemonstrationThresholdRule(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String categoryLabel,
            String unitOfMeasurement,
            String operatorLabel,
            String thresholdValueLabel,
            boolean configured,
            boolean enabled,
            LocalDateTime updatedAt
    ) {
    }

    public record DemonstrationReviewEvent(
            Long id,
            String action,
            String previousStatus,
            String newStatus,
            String actorUsername,
            String actorRole,
            String remarks,
            LocalDateTime occurredAt
    ) {
    }

    public record DemonstrationAlertCondition(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String categoryLabel,
            String unitOfMeasurement,
            String severity,
            String conditionLabel,
            String observedValueLabel,
            String thresholdLabel,
            int breachDays,
            LocalDate latestObservationDate,
            String explanation,
            String suggestedAction,
            String nonOperationalNotice,
            String reviewStatus,
            String reviewedBy,
            LocalDateTime reviewedAt,
            String actionTakenBy,
            LocalDateTime actionTakenAt,
            String actionRemarks,
            String resolvedBy,
            LocalDateTime resolvedAt,
            List<DemonstrationReviewEvent> reviewHistory
    ) {
    }

    public record DemonstrationIntelligenceResponse(
            boolean available,
            String disclosure,
            String calculationMethod,
            boolean isMlForecast,
            String mlStatusNote,
            String bottleneckNote,
            String redistributionNote,
            String recommendationsNote,
            int totalResources,
            int totalObservations,
            List<DemonstrationResourceInsight> resources,
            List<DemonstrationThresholdRule> thresholdRules,
            List<DemonstrationAlertCondition> demonstrationAlerts
    ) {
    }

    private final ResourceRepository resourceRepository;
    private final ResourceBedProfileRepository bedProfileRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final DataQualityAssessmentRepository legacyDqRepository;
    private final AssetDqAssessmentRepository assetDqRepository;
    private final ObservationAuditEventRepository auditEventRepository;
    private final AuditEventService auditEventService;
    private final CategorySafetyThresholdRepository categoryThresholdRepository;
    private final SingleHospitalGuard singleHospitalGuard;

    public DemonstrationAnalyticsService(
            ResourceRepository resourceRepository,
            ResourceBedProfileRepository bedProfileRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            DataQualityAssessmentRepository legacyDqRepository,
            AssetDqAssessmentRepository assetDqRepository,
            ObservationAuditEventRepository auditEventRepository,
            AuditEventService auditEventService,
            CategorySafetyThresholdRepository categoryThresholdRepository,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.resourceRepository = resourceRepository;
        this.bedProfileRepository = bedProfileRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.legacyDqRepository = legacyDqRepository;
        this.assetDqRepository = assetDqRepository;
        this.auditEventRepository = auditEventRepository;
        this.auditEventService = auditEventService;
        this.categoryThresholdRepository = categoryThresholdRepository;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    @Transactional(readOnly = true)
    public DemonstrationIntelligenceResponse computeDemonstrationSummary() {
        var hospital = singleHospitalGuard.requireSingleActiveHospital();
        var categoryConfigs = categoryThresholdRepository
                .findByHospitalIdAndConfigurationScopeOrderByAssetClassAsc(hospital.getId(), SYNTHETIC_MODE)
                .stream()
                .collect(java.util.stream.Collectors.toMap(CategorySafetyThreshold::getAssetClass, c -> c));

        List<Resource> demoResources = resourceRepository.findByActiveTrue().stream()
                .filter(r -> r.getDepartment() != null
                        && r.getDepartment().getHospital() != null
                        && hospital.getId().equals(r.getDepartment().getHospital().getId()))
                .filter(r -> r.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC)
                .sorted(Comparator.comparing(Resource::getResourceCode))
                .toList();

        List<DemonstrationResourceInsight> insights = new ArrayList<>();
        List<DemonstrationThresholdRule> thresholdRules = new ArrayList<>();
        List<DemonstrationAlertCondition> demonstrationAlerts = new ArrayList<>();
        int totalObservations = 0;

        for (Resource r : demoResources) {
            CategorySafetyThreshold catCfg = categoryConfigs.get(r.getAssetClass());
            DemonstrationResourceInsight insight = switch (r.getAssetClass()) {
                case BED -> analyzeBed(r, catCfg);
                case OXYGEN -> analyzeOxygen(r, catCfg);
                case MEDICINE -> analyzeMedicine(r);
            };
            if (insight != null && insight.observationCount() > 0) {
                insights.add(insight);
                totalObservations += insight.observationCount();
            }
            thresholdRules.add(buildDemoThresholdRule(r, catCfg));
            DemonstrationAlertCondition alertCond = evaluateDemoAlertCondition(r, insight, catCfg);
            if (alertCond != null) {
                demonstrationAlerts.add(enrichWithReviewState(alertCond));
            }
        }

        return new DemonstrationIntelligenceResponse(
                !insights.isEmpty(),
                "Demonstration insights computed strictly from stored non-operational records. Excluded from live hospital summaries, alerts, and decisions.",
                METHOD_LABEL,
                false,
                "Frozen NHS bed models are incompatible with unseen demonstration sites; operational ML inference remains disabled.",
                "Cross-resource bottleneck ratios require verified clinical dependency definitions (none configured for demonstration resources).",
                "Cross-department redistribution requires operationally eligible resources and verified staffing/equipment ratios.",
                "Operational recommendations require verified hospital resources and human decision review; demonstration data cannot trigger live actions.",
                insights.size(),
                totalObservations,
                insights,
                thresholdRules,
                demonstrationAlerts
        );
    }

    private DemonstrationThresholdRule buildDemoThresholdRule(Resource r, CategorySafetyThreshold catCfg) {
        boolean catEnabled = catCfg == null ? Boolean.TRUE.equals(r.getActive()) : Boolean.TRUE.equals(catCfg.getEnabled());
        LocalDateTime updated = catCfg != null ? catCfg.getUpdatedAt() : r.getUpdatedAt();
        return switch (r.getAssetClass()) {
            case BED -> {
                Double pct = catCfg != null ? catCfg.getThresholdValue() : r.getSafetyThresholdPercentage();
                boolean configured = pct != null && Double.isFinite(pct);
                yield new DemonstrationThresholdRule(
                        r.getId(), r.getResourceCode(), r.getResourceName(),
                        "Beds", r.getUnitOfMeasurement(),
                        "Available % < threshold",
                        configured ? round1(pct) + "%" : "Configuration required",
                        configured, catEnabled, updated
                );
            }
            case OXYGEN -> {
                Double reserve = catCfg != null ? catCfg.getThresholdValue() : null;
                if (reserve == null) {
                    ResourceOxygenProfile profile = oxygenProfileRepository.findById(r.getId()).orElse(null);
                    reserve = profile != null ? profile.getSafetyReserveQuantity() : null;
                }
                boolean configured = reserve != null && Double.isFinite(reserve) && reserve >= 0.0;
                yield new DemonstrationThresholdRule(
                        r.getId(), r.getResourceCode(), r.getResourceName(),
                        "Oxygen", r.getUnitOfMeasurement(),
                        "Closing stock <= safety reserve",
                        configured ? round1(reserve) + " " + r.getUnitOfMeasurement() : "Configuration required",
                        configured, catEnabled, updated
                );
            }
            case MEDICINE -> {
                Double daysThreshold = catCfg != null ? catCfg.getThresholdValue() : 7.0;
                boolean configured = daysThreshold != null && Double.isFinite(daysThreshold);
                yield new DemonstrationThresholdRule(
                        r.getId(), r.getResourceCode(), r.getResourceName(),
                        "Medicines", r.getUnitOfMeasurement(),
                        "Days of cover < threshold (or stockout / unmet demand > 0)",
                        configured ? round1(daysThreshold) + " days" : "Configuration required",
                        configured, catEnabled, updated
                );
            }
        };
    }

    private DemonstrationAlertCondition evaluateDemoAlertCondition(
            Resource r,
            DemonstrationResourceInsight insight,
            CategorySafetyThreshold catCfg
    ) {
        if (insight == null || insight.observationCount() == 0) {
            return null;
        }
        if (catCfg != null && !Boolean.TRUE.equals(catCfg.getEnabled())) {
            return null;
        }
        String notice = "Demonstration-only threshold evaluation — excluded from operational alerts and hospital decisions.";
        return switch (r.getAssetClass()) {
            case BED -> {
                int breachDays = insight.stockoutOrThresholdDays() == null ? 0 : insight.stockoutOrThresholdDays();
                double thresholdPct = (catCfg != null && catCfg.getThresholdValue() != null)
                        ? catCfg.getThresholdValue()
                        : (r.getSafetyThresholdPercentage() == null ? 20.0 : r.getSafetyThresholdPercentage());
                double latestAvailPct = insight.availabilityPercent() == null ? 0.0 : insight.availabilityPercent();
                if (breachDays == 0 && latestAvailPct >= thresholdPct) {
                    yield null;
                }
                String severity = (latestAvailPct < thresholdPct * 0.5 || breachDays >= 90)
                        ? "CRITICAL"
                        : (latestAvailPct < thresholdPct || breachDays >= 30 ? "HIGH" : "MODERATE");
                yield new DemonstrationAlertCondition(
                        r.getId(), r.getResourceCode(), r.getResourceName(), "Beds", r.getUnitOfMeasurement(),
                        severity,
                        "Bed availability below " + round1(thresholdPct) + "% safety threshold",
                        "Latest " + latestAvailPct + "% avail (" + round1(insight.latestAvailableOrClosing()) + " / " + round1(insight.latestTotalOrOpening()) + " " + r.getUnitOfMeasurement() + "); " + breachDays + " breach day(s) in 180-day history",
                        round1(thresholdPct) + "% min available",
                        breachDays,
                        insight.latestDate(),
                        "Deterministic evaluation of stored demonstration bed snapshots recorded " + breachDays + " day(s) below the " + round1(thresholdPct) + "% minimum availability threshold.",
                        "Review bed turnover, discharge readiness, and surge capacity plans in demonstration review.",
                        notice,
                        "NEW", null, null, null, null, null, null, null, List.of()
                );
            }
            case OXYGEN -> {
                int breachDays = insight.stockoutOrThresholdDays() == null ? 0 : insight.stockoutOrThresholdDays();
                double reserve = (catCfg != null && catCfg.getThresholdValue() != null)
                        ? catCfg.getThresholdValue()
                        : (insight.safetyTargetQuantity() == null ? 0.0 : insight.safetyTargetQuantity());
                double closing = insight.latestAvailableOrClosing() == null ? 0.0 : insight.latestAvailableOrClosing();
                if (breachDays == 0 && (reserve <= 0.0 || closing > reserve)) {
                    yield null;
                }
                String severity = closing <= reserve * 0.5 ? "CRITICAL" : "HIGH";
                yield new DemonstrationAlertCondition(
                        r.getId(), r.getResourceCode(), r.getResourceName(), "Oxygen", r.getUnitOfMeasurement(),
                        severity,
                        "Oxygen closing stock at or below safety reserve",
                        "Latest " + round1(closing) + " " + r.getUnitOfMeasurement() + " (" + breachDays + " breach day(s))",
                        round1(reserve) + " " + r.getUnitOfMeasurement() + " reserve",
                        breachDays,
                        insight.latestDate(),
                        "Deterministic evaluation of stored demonstration oxygen records detected stock at or below the configured safety reserve.",
                        "Verify vendor replenishment lead time and LMO tank refill schedule.",
                        notice,
                        "NEW", null, null, null, null, null, null, null, List.of()
                );
            }
            case MEDICINE -> {
                int stockoutDays = insight.stockoutOrThresholdDays() == null ? 0 : insight.stockoutOrThresholdDays();
                double unmet = insight.totalUnmetDemand() == null ? 0.0 : insight.totalUnmetDemand();
                double closing = insight.latestAvailableOrClosing() == null ? 0.0 : insight.latestAvailableOrClosing();
                Integer daysCover = insight.estimatedDaysOfCover();
                double thresholdDays = (catCfg != null && catCfg.getThresholdValue() != null)
                        ? catCfg.getThresholdValue()
                        : 7.0;
                boolean daysCoverBreach = daysCover != null && daysCover < thresholdDays;
                boolean stockoutOrUnmet = stockoutDays > 0 || unmet > 0.0 || closing <= 0.0;
                if (!daysCoverBreach && !stockoutOrUnmet) {
                    yield null;
                }
                String severity = (closing <= 0.0
                        || (stockoutDays >= 14 && unmet > 0.0)
                        || (daysCover != null && daysCover < thresholdDays * 0.5))
                        ? "CRITICAL"
                        : "HIGH";
                String condLabel = (daysCoverBreach && stockoutOrUnmet)
                        ? "Medicine days of cover below " + round1(thresholdDays) + " days & stockout / unmet demand detected"
                        : (daysCoverBreach
                                ? "Medicine days of cover below " + round1(thresholdDays) + " days"
                                : "Medicine stockout / unmet demand detected");
                String coverText = daysCover != null ? daysCover + " days cover; " : "";
                yield new DemonstrationAlertCondition(
                        r.getId(), r.getResourceCode(), r.getResourceName(), "Medicines", r.getUnitOfMeasurement(),
                        severity,
                        condLabel,
                        coverText + stockoutDays + " stockout day(s), " + round1(unmet) + " " + r.getUnitOfMeasurement() + " total unmet demand (latest closing " + round1(closing) + ")",
                        round1(thresholdDays) + " days min cover (or zero stockout / unmet demand)",
                        stockoutDays,
                        insight.latestDate(),
                        "Deterministic evaluation of stored demonstration medicine records against the " + round1(thresholdDays) + "-day minimum cover threshold (closing stock / 7-day avg daily issue) and stockout/unmet-demand safety rule.",
                        "Audit reorder lead time, consumption burn rate, and emergency procurement triggers for this SKU.",
                        notice,
                        "NEW", null, null, null, null, null, null, null, List.of()
                );
            }
        };
    }

    @Transactional
    public DemonstrationAlertCondition recordDemonstrationEvaluationAction(
            Long resourceId,
            String actionType,
            String remarks,
            String actorUsername,
            String actorRole
    ) {
        if (resourceId == null || resourceId <= 0) {
            throw new IllegalArgumentException("A valid demonstration resource ID is required.");
        }
        if (actionType == null || actionType.isBlank()) {
            throw new IllegalArgumentException("Action type is required (REVIEW, ACTION, or RESOLVE).");
        }
        String normalizedAction = actionType.trim().toUpperCase();
        String trimmedRemarks = remarks == null ? "" : remarks.trim();
        if (trimmedRemarks.length() > 1000) {
            throw new IllegalArgumentException("Remarks cannot exceed 1000 characters.");
        }

        var hospital = singleHospitalGuard.requireSingleActiveHospital();
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Demonstration resource not found."));
        if (resource.getDepartment() == null
                || resource.getDepartment().getHospital() == null
                || !hospital.getId().equals(resource.getDepartment().getHospital().getId())) {
            throw new IllegalArgumentException("Resource does not belong to the active hospital.");
        }
        if (resource.getProvenanceStatus() != ProvenanceStatus.CONFIRMED_SYNTHETIC) {
            throw new IllegalArgumentException("Only CONFIRMED_SYNTHETIC demonstration evaluations can be reviewed through this endpoint.");
        }

        CategorySafetyThreshold catCfg = categoryThresholdRepository
                .findByHospitalIdAndAssetClassAndConfigurationScope(
                        hospital.getId(), resource.getAssetClass(), SYNTHETIC_MODE)
                .orElse(null);
        DemonstrationResourceInsight insight = switch (resource.getAssetClass()) {
            case BED -> analyzeBed(resource, catCfg);
            case OXYGEN -> analyzeOxygen(resource, catCfg);
            case MEDICINE -> analyzeMedicine(resource);
        };
        DemonstrationAlertCondition base = evaluateDemoAlertCondition(resource, insight, catCfg);
        if (base == null) {
            throw new IllegalArgumentException("No qualifying demonstration threshold evaluation exists for " + resource.getResourceCode() + ".");
        }
        DemonstrationAlertCondition current = enrichWithReviewState(base);
        String currentStatus = current.reviewStatus();

        String auditAction;
        String nextStatus;
        String finalRemarks;
        switch (normalizedAction) {
            case "REVIEW" -> {
                if ("RESOLVED".equals(currentStatus)) {
                    throw new IllegalArgumentException("Resolved demonstration evaluations cannot be newly reviewed.");
                }
                auditAction = "DEMO_EVAL_REVIEWED";
                nextStatus = "NEW".equals(currentStatus) ? "REVIEWED" : currentStatus;
                finalRemarks = trimmedRemarks.isEmpty()
                        ? "Demonstration evaluation reviewed by " + actorUsername
                        : trimmedRemarks;
            }
            case "ACTION" -> {
                if ("NEW".equals(currentStatus)) {
                    throw new IllegalArgumentException("Review the demonstration evaluation before recording an investigation action.");
                }
                if ("RESOLVED".equals(currentStatus)) {
                    throw new IllegalArgumentException("Cannot record an action on a resolved demonstration evaluation.");
                }
                if (trimmedRemarks.isEmpty()) {
                    throw new IllegalArgumentException("Investigation action remarks are required.");
                }
                auditAction = "DEMO_EVAL_ACTION_RECORDED";
                nextStatus = "ACTION_RECORDED";
                finalRemarks = trimmedRemarks;
            }
            case "RESOLVE" -> {
                if (!"ACTION_RECORDED".equals(currentStatus)) {
                    throw new IllegalArgumentException("Record an investigation action before resolving the demonstration evaluation.");
                }
                if (trimmedRemarks.isEmpty()) {
                    throw new IllegalArgumentException("Resolution remarks are required.");
                }
                auditAction = "DEMO_EVAL_RESOLVED";
                nextStatus = "RESOLVED";
                finalRemarks = trimmedRemarks;
            }
            default -> throw new IllegalArgumentException("Unsupported actionType: " + actionType);
        }

        auditEventService.recordEvent(
                DEMO_EVAL_ENTITY_TYPE,
                resource.getId(),
                auditAction,
                currentStatus,
                nextStatus,
                actorUsername,
                actorRole,
                SYNTHETIC_MODE,
                finalRemarks,
                "{\"resourceCode\":\"" + resource.getResourceCode() + "\",\"provenanceStatus\":\"CONFIRMED_SYNTHETIC\",\"quarantined\":true,\"nonOperational\":true}"
        );

        return enrichWithReviewState(base);
    }

    private DemonstrationAlertCondition enrichWithReviewState(DemonstrationAlertCondition base) {
        List<ObservationAuditEvent> events = auditEventRepository
                .findByEntityTypeAndEntityIdOrderByOccurredAtDesc(DEMO_EVAL_ENTITY_TYPE, base.resourceId());
        if (events.isEmpty()) {
            return base;
        }

        String status = events.get(0).getNewStatus() != null ? events.get(0).getNewStatus() : "NEW";
        String reviewedBy = null;
        LocalDateTime reviewedAt = null;
        String actionBy = null;
        LocalDateTime actionAt = null;
        String actionRemarks = null;
        String resolvedBy = null;
        LocalDateTime resolvedAt = null;

        List<DemonstrationReviewEvent> history = new ArrayList<>();
        for (ObservationAuditEvent e : events) {
            history.add(new DemonstrationReviewEvent(
                    e.getId(),
                    e.getAction(),
                    e.getPreviousStatus(),
                    e.getNewStatus(),
                    e.getActorUsername(),
                    e.getActorRole(),
                    e.getRemarks(),
                    e.getOccurredAt()
            ));
            if ("DEMO_EVAL_REVIEWED".equals(e.getAction()) && reviewedAt == null) {
                reviewedBy = e.getActorUsername();
                reviewedAt = e.getOccurredAt();
            } else if ("DEMO_EVAL_ACTION_RECORDED".equals(e.getAction()) && actionAt == null) {
                actionBy = e.getActorUsername();
                actionAt = e.getOccurredAt();
                actionRemarks = e.getRemarks();
            } else if ("DEMO_EVAL_RESOLVED".equals(e.getAction()) && resolvedAt == null) {
                resolvedBy = e.getActorUsername();
                resolvedAt = e.getOccurredAt();
                if (actionRemarks == null) {
                    actionRemarks = e.getRemarks();
                }
            }
        }

        return new DemonstrationAlertCondition(
                base.resourceId(), base.resourceCode(), base.resourceName(), base.categoryLabel(),
                base.unitOfMeasurement(), base.severity(), base.conditionLabel(), base.observedValueLabel(),
                base.thresholdLabel(), base.breachDays(), base.latestObservationDate(),
                base.explanation(), base.suggestedAction(), base.nonOperationalNotice(),
                status, reviewedBy, reviewedAt, actionBy, actionAt, actionRemarks, resolvedBy, resolvedAt, history
        );
    }

    private DemonstrationResourceInsight analyzeBed(Resource r, CategorySafetyThreshold catCfg) {
        List<ResourceDailySnapshot> rows = bedSnapshotRepository
                .findByResourceIdAndDatasetMode(r.getId(), SYNTHETIC_MODE).stream()
                .filter(s -> ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus()))
                .sorted(Comparator.comparing(ResourceDailySnapshot::getSnapshotDate))
                .toList();
        if (rows.isEmpty()) return null;

        ResourceBedProfile profile = bedProfileRepository.findById(r.getId()).orElse(null);
        String subtype = profile != null ? profile.getBedSubtype() : "BED";
        ResourceDailySnapshot latest = rows.get(rows.size() - 1);

        double total = latest.getTotalQuantity() == null ? 0.0 : latest.getTotalQuantity();
        double inUse = latest.getInUseQuantity() == null ? 0.0 : latest.getInUseQuantity();
        double unavail = latest.getUnavailableQuantity() == null ? 0.0 : latest.getUnavailableQuantity();
        double avail = Math.max(0.0, total - inUse - unavail);
        double occPct = total > 0 ? round1((inUse / total) * 100.0) : 0.0;
        double availPct = total > 0 ? round1((avail / total) * 100.0) : 0.0;

        int belowThresholdDays = 0;
        double thresholdPct = (catCfg != null && catCfg.getThresholdValue() != null)
                ? catCfg.getThresholdValue()
                : (r.getSafetyThresholdPercentage() == null ? 20.0 : r.getSafetyThresholdPercentage());
        for (ResourceDailySnapshot s : rows) {
            double t = s.getTotalQuantity() == null ? 0.0 : s.getTotalQuantity();
            double a = s.getAvailableQuantity() == null ? 0.0 : s.getAvailableQuantity();
            if (t > 0 && ((a / t) * 100.0) < thresholdPct) {
                belowThresholdDays++;
            }
        }

        Double recent7 = avgLastN(rows.stream().map(ResourceDailySnapshot::getInUseQuantity).toList(), 7, 0);
        Double prior7 = avgLastN(rows.stream().map(ResourceDailySnapshot::getInUseQuantity).toList(), 7, 7);
        Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                ? round1(((recent7 - prior7) / prior7) * 100.0)
                : null;

        Double meanDq = computeLegacyOrV2Mean(AssetClass.BED, rows.stream().map(ResourceDailySnapshot::getId).toList());
        LocalDate earliest = rows.get(0).getSnapshotDate();
        LocalDate latestDate = latest.getSnapshotDate();
        int span = (int) ChronoUnit.DAYS.between(earliest, latestDate) + 1;
        double completeness = span > 0 ? round1(Math.min(100.0, (rows.size() * 100.0) / span)) : 100.0;

        String risk = availPct < thresholdPct ? "HIGH" : (occPct >= 85.0 ? "MODERATE" : "LOW");
        List<DemonstrationTrendPoint> trend = rows.subList(Math.max(0, rows.size() - 14), rows.size()).stream()
                .map(s -> new DemonstrationTrendPoint(s.getSnapshotDate(), s.getInUseQuantity(), s.getAvailableQuantity(), r.getUnitOfMeasurement()))
                .toList();

        return new DemonstrationResourceInsight(
                r.getId(), r.getResourceCode(), r.getResourceName(),
                r.getDepartment().getDepartmentCode(), r.getDepartment().getDepartmentName(),
                AssetClass.BED, subtype, r.getUnitOfMeasurement(),
                rows.size(), earliest, latestDate, span, completeness, meanDq,
                total, avail, inUse, unavail, occPct, availPct,
                recent7, prior7, delta,
                round1(total * (thresholdPct / 100.0)), null, belowThresholdDays, 0.0,
                risk,
                "Deterministic bed utilization: Available = Total - Occupied - Unavailable (" + avail + " of " + total + " " + r.getUnitOfMeasurement() + ").",
                trend
        );
    }

    private DemonstrationResourceInsight analyzeOxygen(Resource r, CategorySafetyThreshold catCfg) {
        List<OxygenDailyObservation> rows = oxygenRepository
                .findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                        r.getId(), SYNTHETIC_MODE, OxygenDailyObservation.APPROVED);
        if (rows.isEmpty()) return null;

        ResourceOxygenProfile profile = oxygenProfileRepository.findById(r.getId()).orElse(null);
        String oxyType = profile != null ? profile.getOxygenAssetType().name() : "OXYGEN";
        Double reserve = (catCfg != null && catCfg.getThresholdValue() != null)
                ? catCfg.getThresholdValue()
                : (profile != null && profile.getSafetyReserveQuantity() != null
                        ? profile.getSafetyReserveQuantity() : 0.0);
        final double effectiveReserve = reserve;

        OxygenDailyObservation latest = rows.get(rows.size() - 1);
        double closing = latest.getClosingStock() == null ? 0.0 : latest.getClosingStock();
        double opening = latest.getOpeningStock() == null ? 0.0 : latest.getOpeningStock();
        double cons = latest.getConsumptionQuantity() == null ? 0.0 : latest.getConsumptionQuantity();
        double unmetSum = rows.stream().mapToDouble(o -> o.getUnmetDemandQuantity() == null ? 0.0 : o.getUnmetDemandQuantity()).sum();
        int stockoutDays = (int) rows.stream().filter(o -> o.getClosingStock() != null && o.getClosingStock() <= effectiveReserve).count();

        List<Double> consSeries = rows.stream().map(OxygenDailyObservation::getConsumptionQuantity).toList();
        Double recent7 = avgLastN(consSeries, 7, 0);
        Double prior7 = avgLastN(consSeries, 7, 7);
        Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                ? round1(((recent7 - prior7) / prior7) * 100.0)
                : null;

        Integer daysCover = (recent7 != null && recent7 > 0)
                ? (int) Math.max(0, Math.floor((closing - reserve) / recent7))
                : null;

        Double meanDq = computeAssetV2Mean(AssetClass.OXYGEN, rows.stream().map(OxygenDailyObservation::getId).toList());
        LocalDate earliest = rows.get(0).getObservationDate();
        LocalDate latestDate = latest.getObservationDate();
        int span = (int) ChronoUnit.DAYS.between(earliest, latestDate) + 1;
        double completeness = span > 0 ? round1(Math.min(100.0, (rows.size() * 100.0) / span)) : 100.0;

        String risk = (daysCover != null && daysCover <= 3) ? "HIGH" : (daysCover != null && daysCover <= 7 ? "MODERATE" : "LOW");
        List<DemonstrationTrendPoint> trend = rows.subList(Math.max(0, rows.size() - 14), rows.size()).stream()
                .map(o -> new DemonstrationTrendPoint(o.getObservationDate(), o.getClosingStock(), o.getConsumptionQuantity(), r.getUnitOfMeasurement()))
                .toList();

        return new DemonstrationResourceInsight(
                r.getId(), r.getResourceCode(), r.getResourceName(),
                r.getDepartment().getDepartmentCode(), r.getDepartment().getDepartmentName(),
                AssetClass.OXYGEN, oxyType, r.getUnitOfMeasurement(),
                rows.size(), earliest, latestDate, span, completeness, meanDq,
                opening, closing, cons, null, null, null,
                recent7, prior7, delta,
                reserve, daysCover, stockoutDays, round1(unmetSum),
                risk,
                "Deterministic LMO stock burn: closing " + round1(closing) + " " + r.getUnitOfMeasurement() + " vs safety reserve " + round1(reserve) + ".",
                trend
        );
    }

    private DemonstrationResourceInsight analyzeMedicine(Resource r) {
        List<MedicineDailyObservation> rows = medicineRepository
                .findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                        r.getId(), SYNTHETIC_MODE, MedicineDailyObservation.APPROVED);
        if (rows.isEmpty()) return null;

        ResourceMedicineProfile profile = medicineProfileRepository.findById(r.getId()).orElse(null);
        String tier = profile != null && profile.getCriticalityTier() != null ? profile.getCriticalityTier() : "MEDICINE";
        MedicineDailyObservation latest = rows.get(rows.size() - 1);

        double closing = latest.getClosingStock() == null ? 0.0 : latest.getClosingStock();
        double opening = latest.getOpeningStock() == null ? 0.0 : latest.getOpeningStock();
        double issued = latest.getQuantityIssuedDispensed() == null ? 0.0 : latest.getQuantityIssuedDispensed();
        double unmetSum = rows.stream().mapToDouble(m -> m.getUnmetDemandQuantity() == null ? 0.0 : m.getUnmetDemandQuantity()).sum();
        int stockoutDays = (int) rows.stream().filter(m -> Boolean.TRUE.equals(m.getStockoutFlag()) || (m.getClosingStock() != null && m.getClosingStock() <= 0.0)).count();

        List<Double> issuedSeries = rows.stream().map(MedicineDailyObservation::getQuantityIssuedDispensed).toList();
        Double recent7 = avgLastN(issuedSeries, 7, 0);
        Double prior7 = avgLastN(issuedSeries, 7, 7);
        Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                ? round1(((recent7 - prior7) / prior7) * 100.0)
                : null;

        Integer daysCover = (recent7 != null && recent7 > 0)
                ? (int) Math.max(0, Math.floor(closing / recent7))
                : null;

        Double meanDq = computeAssetV2Mean(AssetClass.MEDICINE, rows.stream().map(MedicineDailyObservation::getId).toList());
        LocalDate earliest = rows.get(0).getObservationDate();
        LocalDate latestDate = latest.getObservationDate();
        int span = (int) ChronoUnit.DAYS.between(earliest, latestDate) + 1;
        double completeness = span > 0 ? round1(Math.min(100.0, (rows.size() * 100.0) / span)) : 100.0;

        String risk = (closing <= 0.0 || (daysCover != null && daysCover <= 3) || stockoutDays > 0)
                ? (closing <= 0.0 || (daysCover != null && daysCover <= 3) ? "HIGH" : "MODERATE")
                : "LOW";
        List<DemonstrationTrendPoint> trend = rows.subList(Math.max(0, rows.size() - 14), rows.size()).stream()
                .map(m -> new DemonstrationTrendPoint(m.getObservationDate(), m.getClosingStock(), m.getQuantityIssuedDispensed(), r.getUnitOfMeasurement()))
                .toList();

        return new DemonstrationResourceInsight(
                r.getId(), r.getResourceCode(), r.getResourceName(),
                r.getDepartment().getDepartmentCode(), r.getDepartment().getDepartmentName(),
                AssetClass.MEDICINE, tier, r.getUnitOfMeasurement(),
                rows.size(), earliest, latestDate, span, completeness, meanDq,
                opening, closing, issued, null, null, null,
                recent7, prior7, delta,
                null, daysCover, stockoutDays, round1(unmetSum),
                risk,
                "SKU-specific stock tracking (" + r.getUnitOfMeasurement() + "): " + stockoutDays + " stockout day(s), unmet demand " + round1(unmetSum) + ".",
                trend
        );
    }

    private Double computeLegacyOrV2Mean(AssetClass assetClass, List<Long> ids) {
        Double v2 = computeAssetV2Mean(assetClass, ids);
        if (v2 != null) return v2;
        double sum = 0.0;
        int count = 0;
        for (Long id : ids) {
            DataQualityAssessment dqa = legacyDqRepository.findBySnapshotId(id).orElse(null);
            if (dqa != null && dqa.getQualityScore() != null) {
                sum += dqa.getQualityScore();
                count++;
            }
        }
        return count > 0 ? round1(sum / count) : null;
    }

    private Double computeAssetV2Mean(AssetClass assetClass, List<Long> ids) {
        double sum = 0.0;
        int count = 0;
        for (Long id : ids) {
            AssetDqAssessment dq = assetDqRepository.findByObservationTypeAndObservationId(assetClass, id).orElse(null);
            if (dq != null && dq.getQualityScore() != null) {
                sum += dq.getQualityScore();
                count++;
            }
        }
        return count > 0 ? round1(sum / count) : null;
    }

    private Double avgLastN(List<Double> values, int n, int offsetFromEnd) {
        int end = values.size() - offsetFromEnd;
        int start = Math.max(0, end - n);
        if (end <= start) return null;
        double sum = 0.0;
        int count = 0;
        for (int i = start; i < end; i++) {
            Double v = values.get(i);
            if (v != null && Double.isFinite(v)) {
                sum += v;
                count++;
            }
        }
        return count > 0 ? round1(sum / count) : null;
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
