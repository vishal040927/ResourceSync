package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.ResourceBedProfileRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic resource utilization analytics across beds, oxygen (stock vs flow separated),
 * and individual medicine SKUs. Uses strictly eligible approved non-quarantined data.
 */
@Service
public class UtilizationAnalyticsService {

    // Transparent heuristic utilization bands (configurable rule-based indicators, NOT clinical standards).
    public static final double UNDERUTILIZATION_PERCENT = 40.0;
    public static final double OVERUTILIZATION_PERCENT = 85.0;

    public record TrendPoint(
            LocalDate date,
            Double primaryValue,
            Double secondaryValue,
            String unit
    ) {
    }

    public record ResourceUtilizationResult(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String departmentCode,
            String departmentName,
            String categoryCode,
            AssetClass assetClass,
            String assetSubtypeOrType,
            String unitOfMeasurement,
            AnalyticsDataStatus dataStatus,
            String statusExplanation,
            int eligibleObservationCount,
            LocalDate latestObservationDate,
            Integer daysSinceLatest,
            Double denominatorCapacity,
            String capacityBasis,
            Double occupancyPercent,
            Double availabilityPercent,
            Double unavailablePercent,
            Double utilizationBandScore,
            String utilizationBand,
            Double avgDailyConsumptionOrIssue,
            Double avgDailyFlowRate,
            Double peakFlowRate,
            Double avgUptimeHours,
            Double latestClosingStock,
            Double totalUnmetDemand,
            Double totalWriteOffOrExpired,
            Integer stockoutDays,
            Double recent7DayAverage,
            Double prior7DayAverage,
            Double historicalDeltaPercent,
            Double meanQualityScore,
            String calculationBasis,
            List<TrendPoint> recentTrend
    ) {
    }

    public record DepartmentBedUtilizationSummary(
            String departmentCode,
            String departmentName,
            int eligibleBedResources,
            int totalActiveBedResources,
            AnalyticsDataStatus dataStatus,
            Double totalObservedBeds,
            Double totalOccupiedBeds,
            Double totalAvailableBeds,
            Double occupancyPercent,
            String note
    ) {
    }

    public record UtilizationDashboardResponse(
            LocalDate evaluatedOn,
            double underutilizationBandPercent,
            double overutilizationBandPercent,
            String bandDisclaimer,
            List<ResourceUtilizationResult> resources,
            List<DepartmentBedUtilizationSummary> departmentBedSummaries
    ) {
    }

    private final ResourceRepository resourceRepository;
    private final ResourceBedProfileRepository bedProfileRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final DeterministicDataEligibilityService eligibilityService;
    private final SingleHospitalGuard singleHospitalGuard;

    public UtilizationAnalyticsService(
            ResourceRepository resourceRepository,
            ResourceBedProfileRepository bedProfileRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            DeterministicDataEligibilityService eligibilityService,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.resourceRepository = resourceRepository;
        this.bedProfileRepository = bedProfileRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.eligibilityService = eligibilityService;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    @Transactional(readOnly = true)
    public UtilizationDashboardResponse computeAllUtilization() {
        singleHospitalGuard.requireSingleActiveHospital();
        List<Resource> active = resourceRepository.findByActiveTrue();
        List<ResourceUtilizationResult> results = active.stream()
                .map(this::evaluateResource)
                .toList();

        Map<String, List<ResourceUtilizationResult>> bedsByDept = new LinkedHashMap<>();
        for (ResourceUtilizationResult r : results) {
            if (r.assetClass() == AssetClass.BED && "beds".equalsIgnoreCase(r.unitOfMeasurement())) {
                bedsByDept.computeIfAbsent(r.departmentCode(), k -> new ArrayList<>()).add(r);
            }
        }
        List<DepartmentBedUtilizationSummary> deptSummaries = new ArrayList<>();
        for (Map.Entry<String, List<ResourceUtilizationResult>> e : bedsByDept.entrySet()) {
            List<ResourceUtilizationResult> list = e.getValue();
            List<ResourceUtilizationResult> valid = list.stream()
                    .filter(x -> x.dataStatus() == AnalyticsDataStatus.VALID_DATA
                            && x.denominatorCapacity() != null && x.denominatorCapacity() > 0)
                    .toList();
            if (valid.isEmpty()) {
                boolean anyQuar = list.stream().anyMatch(x -> x.dataStatus() == AnalyticsDataStatus.QUARANTINED);
                deptSummaries.add(new DepartmentBedUtilizationSummary(
                        e.getKey(), list.get(0).departmentName(), 0, list.size(),
                        anyQuar ? AnalyticsDataStatus.QUARANTINED : AnalyticsDataStatus.INSUFFICIENT_DATA,
                        null, null, null, null,
                        anyQuar
                                ? "Department bed resources are quarantined; occupancy cannot be computed."
                                : "No eligible approved bed observations with valid denominator capacity."
                ));
            } else {
                double totCap = 0.0;
                double totOcc = 0.0;
                double totAvail = 0.0;
                for (ResourceUtilizationResult v : valid) {
                    totCap += v.denominatorCapacity();
                    totOcc += v.denominatorCapacity() * (v.occupancyPercent() / 100.0);
                    totAvail += v.denominatorCapacity() * (v.availabilityPercent() / 100.0);
                }
                deptSummaries.add(new DepartmentBedUtilizationSummary(
                        e.getKey(), list.get(0).departmentName(), valid.size(), list.size(),
                        AnalyticsDataStatus.VALID_DATA,
                        round2(totCap), round2(totOcc), round2(totAvail),
                        totCap > 0 ? round2((totOcc * 100.0) / totCap) : null,
                        "Summed only across verified eligible bed resources sharing unit 'beds'."
                ));
            }
        }

        return new UtilizationDashboardResponse(
                LocalDate.now(),
                UNDERUTILIZATION_PERCENT,
                OVERUTILIZATION_PERCENT,
                "Underutilization (<40%) and overutilization (>85%) are transparent rule-based heuristic bands, not clinical standards or ML predictions.",
                results,
                deptSummaries
        );
    }

    @Transactional(readOnly = true)
    public ResourceUtilizationResult computeForResource(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return evaluateResource(resource);
    }

    private ResourceUtilizationResult evaluateResource(Resource resource) {
        return switch (resource.getAssetClass()) {
            case BED -> evaluateBed(resource);
            case OXYGEN -> evaluateOxygen(resource);
            case MEDICINE -> evaluateMedicine(resource);
        };
    }

    private ResourceUtilizationResult evaluateBed(Resource resource) {
        ResourceBedProfile profile = bedProfileRepository.findById(resource.getId()).orElse(null);
        String subtype = profile == null ? null : profile.getBedSubtype();
        var window = eligibilityService.loadEligibleBeds(resource, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);

        if (window.eligibleSnapshots().isEmpty()) {
            return emptyResult(resource, subtype, window.status(), window.explanation(),
                    window.meanQualityScore(), window.daysSinceLatest());
        }

        List<ResourceDailySnapshot> rows = window.eligibleSnapshots();
        ResourceDailySnapshot latest = rows.get(rows.size() - 1);
        Double cap = (profile != null && profile.getVerifiedPhysicalCapacity() != null
                && profile.getVerifiedPhysicalCapacity() > 0)
                ? profile.getVerifiedPhysicalCapacity().doubleValue()
                : latest.getTotalQuantity();
        String capBasis = (profile != null && profile.getVerifiedPhysicalCapacity() != null
                && profile.getVerifiedPhysicalCapacity() > 0)
                ? "VERIFIED_PHYSICAL_CAPACITY"
                : "LATEST_APPROVED_SNAPSHOT_TOTAL";

        if (cap == null || cap <= 0 || latest.getInUseQuantity() == null
                || latest.getAvailableQuantity() == null || latest.getUnavailableQuantity() == null) {
            return emptyResult(resource, subtype, AnalyticsDataStatus.INSUFFICIENT_DATA,
                    "Required denominator capacity or bed breakdown counts are missing.",
                    window.meanQualityScore(), window.daysSinceLatest());
        }

        double occPct = round2((latest.getInUseQuantity() * 100.0) / cap);
        double availPct = round2((latest.getAvailableQuantity() * 100.0) / cap);
        double unavailPct = round2((latest.getUnavailableQuantity() * 100.0) / cap);
        String band = classifyBand(occPct);

        List<Double> occSeries = rows.stream()
                .filter(s -> s.getTotalQuantity() != null && s.getTotalQuantity() > 0 && s.getInUseQuantity() != null)
                .map(s -> (s.getInUseQuantity() * 100.0) / s.getTotalQuantity())
                .toList();
        Double recent7 = windowAverage(occSeries, 0, 7);
        Double prior7 = windowAverage(occSeries, 7, 14);
        Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                ? round2(((recent7 - prior7) * 100.0) / prior7)
                : null;

        List<TrendPoint> trend = rows.stream()
                .skip(Math.max(0, rows.size() - 30))
                .map(s -> new TrendPoint(s.getSnapshotDate(), s.getInUseQuantity(), s.getAvailableQuantity(), resource.getUnitOfMeasurement()))
                .toList();

        return new ResourceUtilizationResult(
                resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                resource.getDepartment().getDepartmentCode(), resource.getDepartment().getDepartmentName(),
                resource.getCategory().getCategoryCode(), AssetClass.BED, subtype,
                resource.getUnitOfMeasurement(), window.status(), window.explanation(),
                rows.size(), latest.getSnapshotDate(), window.daysSinceLatest(),
                cap, capBasis, occPct, availPct, unavailPct, occPct, band,
                null, null, null, null, null, null, null, null,
                recent7, prior7, delta, window.meanQualityScore(),
                "RULE_BASED_APPROVED_BED_OCCUPANCY", trend
        );
    }

    private ResourceUtilizationResult evaluateOxygen(Resource resource) {
        ResourceOxygenProfile profile = oxygenProfileRepository.findById(resource.getId()).orElse(null);
        String oxyType = profile == null || profile.getOxygenAssetType() == null
                ? null : profile.getOxygenAssetType().name();
        var window = eligibilityService.loadEligibleOxygen(resource, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);

        if (window.eligibleObservations().isEmpty()) {
            return emptyResult(resource, oxyType, window.status(), window.explanation(),
                    window.meanQualityScore(), window.daysSinceLatest());
        }

        List<OxygenDailyObservation> rows = window.eligibleObservations();
        OxygenDailyObservation latest = rows.get(rows.size() - 1);
        boolean stockBearing = profile == null || profile.getOxygenAssetType().isStockBearing();

        if (stockBearing) {
            List<Double> cons = rows.stream().map(OxygenDailyObservation::getConsumptionQuantity)
                    .filter(v -> v != null && Double.isFinite(v)).toList();
            Double avgCons = DeterministicDataEligibilityService.mean(cons);
            Double cap = profile == null ? null : profile.getStorageCapacity();
            Double availPct = (cap != null && cap > 0 && latest.getClosingStock() != null)
                    ? round2((latest.getClosingStock() * 100.0) / cap) : null;
            double unmetSum = rows.stream().map(OxygenDailyObservation::getUnmetDemandQuantity)
                    .filter(v -> v != null && Double.isFinite(v)).mapToDouble(Double::doubleValue).sum();
            Double recent7 = windowAverage(cons, 0, 7);
            Double prior7 = windowAverage(cons, 7, 14);
            Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                    ? round2(((recent7 - prior7) * 100.0) / prior7) : null;

            List<TrendPoint> trend = rows.stream()
                    .skip(Math.max(0, rows.size() - 30))
                    .map(o -> new TrendPoint(o.getObservationDate(), o.getConsumptionQuantity(), o.getClosingStock(), resource.getUnitOfMeasurement()))
                    .toList();

            return new ResourceUtilizationResult(
                    resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                    resource.getDepartment().getDepartmentCode(), resource.getDepartment().getDepartmentName(),
                    resource.getCategory().getCategoryCode(), AssetClass.OXYGEN, oxyType,
                    resource.getUnitOfMeasurement(), window.status(), window.explanation(),
                    rows.size(), latest.getObservationDate(), window.daysSinceLatest(),
                    cap, cap != null ? "ATTESTED_STORAGE_CAPACITY" : "NO_CAPACITY_ATTESTED",
                    null, availPct, null, null, "NOT_APPLICABLE_STOCK_ASSET",
                    avgCons, null, null, null, latest.getClosingStock(),
                    round2(unmetSum), null, null,
                    recent7, prior7, delta, window.meanQualityScore(),
                    "RULE_BASED_APPROVED_OXYGEN_STOCK_ANALYTICS", trend
            );
        }

        // Flow-based oxygen assets (PSA_PLANT, CONCENTRATOR_BANK, PIPELINE_SUPPLY):
        // Never apply stock balance equations to production/supply flows.
        List<Double> flows = rows.stream().map(OxygenDailyObservation::getAvgFlowRate)
                .filter(v -> v != null && Double.isFinite(v)).toList();
        Double avgFlow = DeterministicDataEligibilityService.mean(flows);
        Double peakFlow = rows.stream().map(OxygenDailyObservation::getPeakFlowRate)
                .filter(v -> v != null && Double.isFinite(v)).max(Double::compareTo).orElse(null);
        Double avgUptime = DeterministicDataEligibilityService.mean(
                rows.stream().map(OxygenDailyObservation::getUptimeHours).filter(v -> v != null && Double.isFinite(v)).toList());
        Double rated = profile == null ? null : profile.getRatedFlowCapacity();
        Double utilPct = (rated != null && rated > 0 && latest.getAvgFlowRate() != null)
                ? round2((latest.getAvgFlowRate() * 100.0) / rated) : null;
        Double recent7 = windowAverage(flows, 0, 7);
        Double prior7 = windowAverage(flows, 7, 14);
        Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                ? round2(((recent7 - prior7) * 100.0) / prior7) : null;
        String flowUnit = latest.getFlowUnit() != null ? latest.getFlowUnit()
                : (profile == null ? resource.getUnitOfMeasurement() : profile.getFlowUnit());

        List<TrendPoint> trend = rows.stream()
                .skip(Math.max(0, rows.size() - 30))
                .map(o -> new TrendPoint(o.getObservationDate(), o.getAvgFlowRate(), o.getUptimeHours(), flowUnit))
                .toList();

        return new ResourceUtilizationResult(
                resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                resource.getDepartment().getDepartmentCode(), resource.getDepartment().getDepartmentName(),
                resource.getCategory().getCategoryCode(), AssetClass.OXYGEN, oxyType,
                flowUnit, window.status(), window.explanation(),
                rows.size(), latest.getObservationDate(), window.daysSinceLatest(),
                rated, rated != null ? "ATTESTED_RATED_FLOW_CAPACITY" : "NO_RATED_FLOW_ATTESTED",
                utilPct, null, null, utilPct, utilPct == null ? "INSUFFICIENT_DENOMINATOR" : classifyBand(utilPct),
                null, avgFlow, peakFlow, avgUptime, null,
                null, null, null,
                recent7, prior7, delta, window.meanQualityScore(),
                "RULE_BASED_APPROVED_OXYGEN_FLOW_ANALYTICS", trend
        );
    }

    private ResourceUtilizationResult evaluateMedicine(Resource resource) {
        ResourceMedicineProfile profile = medicineProfileRepository.findById(resource.getId()).orElse(null);
        String skuLabel = profile == null ? null : profile.getMedicineCode() + " (" + profile.getStrength() + " " + profile.getFormulation() + ")";
        var window = eligibilityService.loadEligibleMedicine(resource, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);

        if (window.eligibleObservations().isEmpty()) {
            return emptyResult(resource, skuLabel, window.status(), window.explanation(),
                    window.meanQualityScore(), window.daysSinceLatest());
        }

        List<MedicineDailyObservation> rows = window.eligibleObservations();
        MedicineDailyObservation latest = rows.get(rows.size() - 1);
        List<Double> issued = rows.stream().map(MedicineDailyObservation::getQuantityIssuedDispensed)
                .filter(v -> v != null && Double.isFinite(v)).toList();
        Double avgIssued = DeterministicDataEligibilityService.mean(issued);
        double unmetSum = rows.stream().map(MedicineDailyObservation::getUnmetDemandQuantity)
                .filter(v -> v != null && Double.isFinite(v)).mapToDouble(Double::doubleValue).sum();
        double writeOffSum = rows.stream().mapToDouble(m ->
                (m.getExpiredQuantity() == null ? 0.0 : m.getExpiredQuantity())
                        + (m.getWriteOffDamagedQuantity() == null ? 0.0 : m.getWriteOffDamagedQuantity())).sum();
        int stockoutDays = (int) rows.stream().filter(m -> Boolean.TRUE.equals(m.getStockoutFlag())).count();
        Double cap = profile == null ? null : profile.getMaxStorageCapacity();
        Double availPct = (cap != null && cap > 0)
                ? round2((latest.getClosingStock() * 100.0) / cap) : null;
        Double recent7 = windowAverage(issued, 0, 7);
        Double prior7 = windowAverage(issued, 7, 14);
        Double delta = (recent7 != null && prior7 != null && prior7 > 0)
                ? round2(((recent7 - prior7) * 100.0) / prior7) : null;

        List<TrendPoint> trend = rows.stream()
                .skip(Math.max(0, rows.size() - 30))
                .map(m -> new TrendPoint(m.getObservationDate(), m.getQuantityIssuedDispensed(), m.getClosingStock(), resource.getUnitOfMeasurement()))
                .toList();

        return new ResourceUtilizationResult(
                resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                resource.getDepartment().getDepartmentCode(), resource.getDepartment().getDepartmentName(),
                resource.getCategory().getCategoryCode(), AssetClass.MEDICINE, skuLabel,
                resource.getUnitOfMeasurement(), window.status(), window.explanation(),
                rows.size(), latest.getObservationDate(), window.daysSinceLatest(),
                cap, cap != null ? "ATTESTED_MAX_STORAGE_CAPACITY" : "NO_CAPACITY_ATTESTED",
                null, availPct, null, null, stockoutDays > 0 ? "STOCKOUT_OBSERVED" : "NOT_APPLICABLE_SKU_STOCK",
                avgIssued, null, null, null, latest.getClosingStock(),
                round2(unmetSum), round2(writeOffSum), stockoutDays,
                recent7, prior7, delta, window.meanQualityScore(),
                "RULE_BASED_APPROVED_MEDICINE_SKU_ANALYTICS", trend
        );
    }

    private ResourceUtilizationResult emptyResult(
            Resource r, String subtype, AnalyticsDataStatus status, String explanation, Double dq, Integer ageDays) {
        return new ResourceUtilizationResult(
                r.getId(), r.getResourceCode(), r.getResourceName(),
                r.getDepartment().getDepartmentCode(), r.getDepartment().getDepartmentName(),
                r.getCategory().getCategoryCode(), r.getAssetClass(), subtype,
                r.getUnitOfMeasurement(), status, explanation,
                0, null, ageDays, null, "UNAVAILABLE",
                null, null, null, null, status.name(),
                null, null, null, null, null, null, null, null,
                null, null, null, dq,
                "NO_ELIGIBLE_DATA", List.of()
        );
    }

    private String classifyBand(double occupancyPct) {
        if (occupancyPct < UNDERUTILIZATION_PERCENT) return "UNDERUTILIZED";
        if (occupancyPct > OVERUTILIZATION_PERCENT) return "OVERUTILIZED";
        return "NORMAL_BAND";
    }

    private Double windowAverage(List<Double> series, int offsetFromEnd, int endOffsetFromEnd) {
        int size = series.size();
        int end = size - offsetFromEnd;
        int start = Math.max(0, size - endOffsetFromEnd);
        if (end <= start || end <= 0) {
            return null;
        }
        return DeterministicDataEligibilityService.mean(series.subList(start, end));
    }

    private double round2(double v) {
        return DeterministicDataEligibilityService.round2(v);
    }
}
