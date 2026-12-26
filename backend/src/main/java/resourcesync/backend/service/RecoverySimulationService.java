package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.RecoverySimulation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.RecoveryScenarioType;
import resourcesync.backend.enums.RecoveryStatus;
import resourcesync.backend.repository.RecoverySimulationRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Novelty 2: Deterministic Recovery Time & Shortage Recovery Simulation Engine.
 * Stock model: S(t+1) = S(t) - C(t) + R(t) (oxygen stock-bearing & medicines).
 * Bed model (separate): O(t+1) = clamp(O(t) + A(t) - D(t), 0, usableCapacity), Avail(t) = usableCapacity - O(t).
 * Never applies tank stock equations to flow-based PSA/concentrator/pipeline oxygen assets.
 */
@Service
public class RecoverySimulationService {

    public record SimulationRequest(
            Long resourceId,
            RecoveryScenarioType scenarioType,
            String scenarioLabel,
            Integer horizonDays,
            Double openingQuantity,
            Double dailyConsumption,
            Double dailyReplenishment,
            Integer replenishmentDelayDays,
            Double safetyTargetQuantity,
            Double totalCapacity,
            Double unavailableBeds,
            Double dailyAdmissions,
            Double dailyDischarges,
            Double replenishmentMultiplier,
            Double consumptionMultiplier,
            Boolean hypotheticalOverride
    ) {
    }

    public record SimulationPoint(
            int day,
            double value,
            double shortfall,
            double target,
            double inflow,
            double outflow
    ) {
    }

    public record SimulationResult(
            Long simulationId,
            Long resourceId,
            String resourceCode,
            String resourceName,
            AssetClass assetClass,
            RecoveryScenarioType scenarioType,
            String scenarioLabel,
            String unitOfMeasurement,
            int horizonDays,
            RecoveryStatus recoveryStatus,
            Integer recoveryDay,
            Integer thresholdBreachDay,
            Double projectedClosingQuantity,
            Double safetyTargetQuantity,
            AnalyticsDataStatus dataStatus,
            String dataBasis,
            String explanation,
            List<SimulationPoint> series
    ) {
    }

    private final RecoverySimulationRepository simulationRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final DeterministicDataEligibilityService eligibilityService;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;
    private final ObjectMapper objectMapper;

    public RecoverySimulationService(
            RecoverySimulationRepository simulationRepository,
            ResourceRepository resourceRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            DeterministicDataEligibilityService eligibilityService,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService,
            ObjectMapper objectMapper
    ) {
        this.simulationRepository = simulationRepository;
        this.resourceRepository = resourceRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.eligibilityService = eligibilityService;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
        this.objectMapper = objectMapper;
    }

    /**
     * Pure deterministic stock math: S(t+1) = S(t) - C(t) + R(t).
     * Accessible directly for unit testing without database dependencies.
     */
    public static SimulationResult computeStockSimulationMath(
            Long resourceId,
            String resourceCode,
            String resourceName,
            AssetClass assetClass,
            String unit,
            RecoveryScenarioType scenarioType,
            String label,
            int horizonDays,
            double openingStock,
            double baseDailyConsumption,
            double baseDailyReplenishment,
            int delayDays,
            double safetyTarget,
            double repMultiplier,
            double consMultiplier,
            String dataBasis
    ) {
        validateStockInputs(horizonDays, openingStock, baseDailyConsumption, baseDailyReplenishment, delayDays, safetyTarget, repMultiplier, consMultiplier);

        double effCons = baseDailyConsumption;
        double effRep = baseDailyReplenishment;
        int effDelay = Math.max(0, delayDays);

        switch (scenarioType) {
            case NORMAL_REPLENISHMENT -> effDelay = 0;
            case INCREASED_REPLENISHMENT -> effRep = baseDailyReplenishment * repMultiplier;
            case INCREASED_CONSUMPTION -> effCons = baseDailyConsumption * consMultiplier;
            case DELAYED_REPLENISHMENT -> {
                if (effDelay <= 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "replenishmentDelayDays must be >= 1 for DELAYED_REPLENISHMENT scenario");
                }
            }
            case ZERO_REPLENISHMENT -> {
                effRep = 0.0;
                effDelay = 0;
            }
            case CUSTOM -> { /* exact caller inputs */ }
        }

        double current = openingStock;
        boolean startedBelow = openingStock < safetyTarget;
        Integer breachDay = startedBelow ? 0 : null;
        Integer recoveryDay = null;
        List<SimulationPoint> series = new ArrayList<>(horizonDays + 1);
        series.add(new SimulationPoint(0, round2(current), round2(Math.max(0, safetyTarget - current)), round2(safetyTarget), 0.0, 0.0));

        for (int day = 1; day <= horizonDays; day++) {
            double r = day <= effDelay ? 0.0 : effRep;
            double rawNext = current - effCons + r;
            double shortfall = Math.max(0.0, -rawNext);
            double next = Math.max(0.0, rawNext);
            series.add(new SimulationPoint(day, round2(next), round2(shortfall), round2(safetyTarget), round2(r), round2(effCons)));

            if (breachDay == null && next < safetyTarget) {
                breachDay = day;
            }
            if (breachDay != null && recoveryDay == null && day > effDelay && next >= safetyTarget) {
                recoveryDay = day;
            }
            current = next;
        }

        double steadyNet = effRep - effCons;
        RecoveryStatus status;
        String explanation;
        if (breachDay == null) {
            status = RecoveryStatus.ALREADY_ABOVE_TARGET;
            explanation = "Stock remains at or above safety target (" + round2(safetyTarget) + " " + unit
                    + ") across all " + horizonDays + " simulated day(s). Closing: " + round2(current) + " " + unit + ".";
        } else if (recoveryDay != null) {
            status = RecoveryStatus.RECOVERED;
            explanation = "Stock recovers to target (" + round2(safetyTarget) + " " + unit + ") on day "
                    + recoveryDay + " (net steady flow " + round2(steadyNet) + " " + unit + "/day after delay " + effDelay + "d).";
        } else if (steadyNet <= 0.0) {
            status = RecoveryStatus.UNACHIEVABLE;
            explanation = "Recovery is mathematically UNACHIEVABLE under this scenario: daily replenishment ("
                    + round2(effRep) + ") does not exceed daily consumption (" + round2(effCons)
                    + ") (net flow " + round2(steadyNet) + " " + unit + "/day).";
        } else {
            status = RecoveryStatus.NOT_RECOVERED_WITHIN_HORIZON;
            explanation = "Positive net recovery (" + round2(steadyNet) + " " + unit
                    + "/day) is insufficient to restore target within " + horizonDays + " day(s); projected closing: "
                    + round2(current) + " " + unit + ".";
        }

        return new SimulationResult(
                null, resourceId, resourceCode, resourceName, assetClass,
                scenarioType, label, unit, horizonDays, status, recoveryDay, breachDay,
                round2(current), round2(safetyTarget), AnalyticsDataStatus.VALID_DATA,
                dataBasis, explanation, series
        );
    }

    /**
     * Pure deterministic bed occupancy/capacity recovery math (separate from stock equation).
     * O(t+1) = clamp(O(t) + A(t) - D(t), 0, usableCapacity), Avail(t) = usableCapacity - O(t).
     */
    public static SimulationResult computeBedRecoveryMath(
            Long resourceId,
            String resourceCode,
            String resourceName,
            RecoveryScenarioType scenarioType,
            String label,
            int horizonDays,
            double totalCapacity,
            double unavailableBeds,
            double openingOccupied,
            double dailyAdmissions,
            double dailyDischarges,
            double safetyTargetAvailableBeds,
            String dataBasis
    ) {
        if (horizonDays < 1 || horizonDays > 365) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "horizonDays must be between 1 and 365");
        }
        if (!Double.isFinite(totalCapacity) || totalCapacity <= 0
                || !Double.isFinite(unavailableBeds) || unavailableBeds < 0 || unavailableBeds > totalCapacity
                || !Double.isFinite(openingOccupied) || openingOccupied < 0
                || !Double.isFinite(dailyAdmissions) || dailyAdmissions < 0
                || !Double.isFinite(dailyDischarges) || dailyDischarges < 0
                || !Double.isFinite(safetyTargetAvailableBeds) || safetyTargetAvailableBeds < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bed recovery inputs must be finite and valid");
        }

        double usable = totalCapacity - unavailableBeds;
        double occupied = Math.min(usable, openingOccupied);
        double available = Math.max(0.0, usable - occupied);
        Integer breachDay = available < safetyTargetAvailableBeds ? 0 : null;
        Integer recoveryDay = null;
        List<SimulationPoint> series = new ArrayList<>(horizonDays + 1);
        series.add(new SimulationPoint(0, round2(available), round2(Math.max(0, safetyTargetAvailableBeds - available)),
                round2(safetyTargetAvailableBeds), 0.0, 0.0));

        for (int day = 1; day <= horizonDays; day++) {
            double rawOcc = occupied + dailyAdmissions - dailyDischarges;
            double nextOcc = Math.max(0.0, Math.min(usable, rawOcc));
            double overflow = Math.max(0.0, rawOcc - usable);
            double nextAvail = Math.max(0.0, usable - nextOcc);
            series.add(new SimulationPoint(day, round2(nextAvail), round2(overflow), round2(safetyTargetAvailableBeds),
                    round2(dailyDischarges), round2(dailyAdmissions)));

            if (breachDay == null && nextAvail < safetyTargetAvailableBeds) {
                breachDay = day;
            }
            if (breachDay != null && recoveryDay == null && nextAvail >= safetyTargetAvailableBeds) {
                recoveryDay = day;
            }
            occupied = nextOcc;
            available = nextAvail;
        }

        double netAvailabilityGain = dailyDischarges - dailyAdmissions;
        RecoveryStatus status;
        String explanation;
        if (breachDay == null) {
            status = RecoveryStatus.ALREADY_ABOVE_TARGET;
            explanation = "Available beds stay at or above target (" + round2(safetyTargetAvailableBeds)
                    + " beds) across all " + horizonDays + " day(s). Closing available: " + round2(available) + " beds.";
        } else if (recoveryDay != null) {
            status = RecoveryStatus.RECOVERED;
            explanation = "Bed availability recovers to target (" + round2(safetyTargetAvailableBeds)
                    + " beds) on day " + recoveryDay + " (discharges - admissions = " + round2(netAvailabilityGain) + " beds/day).";
        } else if (netAvailabilityGain <= 0.0) {
            status = RecoveryStatus.UNACHIEVABLE;
            explanation = "Bed recovery is UNACHIEVABLE under this scenario: daily discharges ("
                    + round2(dailyDischarges) + ") do not exceed admissions (" + round2(dailyAdmissions) + ").";
        } else {
            status = RecoveryStatus.NOT_RECOVERED_WITHIN_HORIZON;
            explanation = "Discharges exceed admissions by " + round2(netAvailabilityGain)
                    + " beds/day, but recovery exceeds the " + horizonDays + "-day horizon.";
        }

        return new SimulationResult(
                null, resourceId, resourceCode, resourceName, AssetClass.BED,
                scenarioType, label, "beds", horizonDays, status, recoveryDay, breachDay,
                round2(available), round2(safetyTargetAvailableBeds), AnalyticsDataStatus.VALID_DATA,
                dataBasis, explanation, series
        );
    }

    @Transactional
    public SimulationResult simulateAndPersist(
            SimulationRequest req,
            String actorUsername,
            String actorRole
    ) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (req == null || req.resourceId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resourceId is required");
        }
        Resource resource = resourceRepository.findById(req.resourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);

        RecoveryScenarioType scenario = req.scenarioType() == null
                ? RecoveryScenarioType.NORMAL_REPLENISHMENT : req.scenarioType();
        int horizon = req.horizonDays() == null ? 14 : req.horizonDays();
        String label = (req.scenarioLabel() == null || req.scenarioLabel().isBlank())
                ? scenario.name() : req.scenarioLabel().trim();
        boolean hypothetical = Boolean.TRUE.equals(req.hypotheticalOverride());

        // Block flow-based oxygen from tank stock equations!
        guardFlowOxygenFromStockEquation(resource);

        SimulationResult result;
        if (!hypothetical && eligibilityService.isQuarantinedResource(resource)) {
            result = new SimulationResult(
                    null, resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                    resource.getAssetClass(), scenario, label, resource.getUnitOfMeasurement(),
                    horizon, RecoveryStatus.QUARANTINED, null, null, null, null,
                    AnalyticsDataStatus.QUARANTINED, "QUARANTINED_NO_DATA",
                    "Resource is quarantined pending provenance verification. Supply hypotheticalOverride=true to run an isolated what-if scenario without using quarantined observations.",
                    List.of()
            );
        } else if (resource.getAssetClass() == AssetClass.BED) {
            result = runBedSimulation(resource, req, scenario, label, horizon, hypothetical);
        } else {
            result = runStockSimulation(resource, req, scenario, label, horizon, hypothetical);
        }

        RecoverySimulation entity = new RecoverySimulation();
        entity.setResource(resource);
        entity.setAssetClass(resource.getAssetClass());
        entity.setScenarioType(scenario);
        entity.setScenarioLabel(label);
        entity.setUnitOfMeasurement(resource.getUnitOfMeasurement());
        entity.setHorizonDays(horizon);
        entity.setOpeningQuantity(req.openingQuantity());
        entity.setDailyConsumption(req.dailyConsumption());
        entity.setDailyReplenishment(req.dailyReplenishment());
        entity.setReplenishmentDelayDays(req.replenishmentDelayDays());
        entity.setSafetyTargetQuantity(result.safetyTargetQuantity());
        entity.setTotalCapacity(req.totalCapacity());
        entity.setDailyAdmissions(req.dailyAdmissions());
        entity.setDailyDischarges(req.dailyDischarges());
        entity.setRecoveryStatus(result.recoveryStatus());
        entity.setRecoveryDay(result.recoveryDay());
        entity.setThresholdBreachDay(result.thresholdBreachDay());
        entity.setProjectedClosingQuantity(result.projectedClosingQuantity());
        entity.setDataStatus(result.dataStatus());
        entity.setDataBasis(result.dataBasis());
        entity.setExplanation(result.explanation());
        entity.setCreatedBy(actorUsername);
        try {
            Map<String, Object> assumptions = new LinkedHashMap<>();
            assumptions.put("scenarioType", scenario.name());
            assumptions.put("hypotheticalOverride", hypothetical);
            assumptions.put("replenishmentMultiplier", req.replenishmentMultiplier() == null ? 1.5 : req.replenishmentMultiplier());
            assumptions.put("consumptionMultiplier", req.consumptionMultiplier() == null ? 1.25 : req.consumptionMultiplier());
            assumptions.put("delayDays", req.replenishmentDelayDays() == null ? 0 : req.replenishmentDelayDays());
            assumptions.put("note", "Deterministic simulation only — not an ML forecast.");
            entity.setAssumptionsJson(objectMapper.writeValueAsString(assumptions));
            entity.setSeriesJson(objectMapper.writeValueAsString(result.series()));
        } catch (Exception ignored) {
            entity.setAssumptionsJson("{}");
            entity.setSeriesJson("[]");
        }

        RecoverySimulation saved = simulationRepository.saveAndFlush(entity);
        auditEventService.recordEvent("RECOVERY_SIMULATION", saved.getId(), "SIMULATION_RUN",
                null, saved.getRecoveryStatus().name(), actorUsername, actorRole, null,
                saved.getScenarioLabel() + " (" + saved.getDataBasis() + ")", null);

        return new SimulationResult(
                saved.getId(), result.resourceId(), result.resourceCode(), result.resourceName(),
                result.assetClass(), result.scenarioType(), result.scenarioLabel(), result.unitOfMeasurement(),
                result.horizonDays(), result.recoveryStatus(), result.recoveryDay(), result.thresholdBreachDay(),
                result.projectedClosingQuantity(), result.safetyTargetQuantity(), result.dataStatus(),
                result.dataBasis(), result.explanation(), result.series()
        );
    }

    @Transactional(readOnly = true)
    public List<SimulationResult> compareScenarios(List<SimulationRequest> requests) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (requests == null || requests.isEmpty() || requests.size() > 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide between 1 and 6 scenarios to compare");
        }
        List<SimulationResult> results = new ArrayList<>();
        for (SimulationRequest req : requests) {
            if (req == null || req.resourceId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resourceId is required for every compared scenario");
            }
            Resource resource = resourceRepository.findById(req.resourceId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
            singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
            RecoveryScenarioType scenario = req.scenarioType() == null
                    ? RecoveryScenarioType.NORMAL_REPLENISHMENT : req.scenarioType();
            int horizon = req.horizonDays() == null ? 14 : req.horizonDays();
            String label = (req.scenarioLabel() == null || req.scenarioLabel().isBlank())
                    ? scenario.name() : req.scenarioLabel().trim();
            boolean hypothetical = Boolean.TRUE.equals(req.hypotheticalOverride());
            guardFlowOxygenFromStockEquation(resource);
            if (!hypothetical && eligibilityService.isQuarantinedResource(resource)) {
                results.add(new SimulationResult(
                        null, resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                        resource.getAssetClass(), scenario, label, resource.getUnitOfMeasurement(),
                        horizon, RecoveryStatus.QUARANTINED, null, null, null, null,
                        AnalyticsDataStatus.QUARANTINED, "QUARANTINED_NO_DATA",
                        "Resource is quarantined pending provenance verification. Supply hypotheticalOverride=true to run an isolated what-if scenario without using quarantined observations.",
                        List.of()
                ));
                continue;
            }
            if (resource.getAssetClass() == AssetClass.BED) {
                results.add(runBedSimulation(resource, req, scenario, label, horizon, hypothetical));
            } else {
                results.add(runStockSimulation(resource, req, scenario, label, horizon, hypothetical));
            }
        }
        return results;
    }

    private void guardFlowOxygenFromStockEquation(Resource resource) {
        if (resource.getAssetClass() == AssetClass.OXYGEN) {
            ResourceOxygenProfile oxyProfile = oxygenProfileRepository.findById(resource.getId()).orElse(null);
            if (oxyProfile != null && oxyProfile.getOxygenAssetType().isFlowBased()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Flow-based oxygen assets (" + oxyProfile.getOxygenAssetType()
                                + ") cannot be simulated using the depleting tank stock equation S(t+1)=S(t)-C(t)+R(t).");
            }
        }
    }

    @Transactional(readOnly = true)
    public List<RecoverySimulation> listRecent() {
        singleHospitalGuard.requireSingleActiveHospital();
        return simulationRepository.findTop50ByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public List<RecoverySimulation> listForResource(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return simulationRepository.findByResourceIdOrderByCreatedAtDesc(resourceId);
    }

    private SimulationResult runStockSimulation(
            Resource resource, SimulationRequest req, RecoveryScenarioType scenario,
            String label, int horizon, boolean hypothetical) {
        Double opening = req.openingQuantity();
        Double cons = req.dailyConsumption();
        Double rep = req.dailyReplenishment();
        Double target = req.safetyTargetQuantity();
        String basis;

        if (hypothetical) {
            if (opening == null || cons == null || rep == null || target == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Hypothetical stock simulation requires openingQuantity, dailyConsumption, dailyReplenishment, and safetyTargetQuantity");
            }
            basis = "HYPOTHETICAL_SCENARIO_INPUT";
        } else {
            basis = "VERIFIED_OBSERVATION_BASELINE";
            if (resource.getAssetClass() == AssetClass.OXYGEN) {
                var w = eligibilityService.loadEligibleOxygen(resource, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);
                if (w.eligibleObservations().isEmpty()) {
                    return insufficientResult(resource, scenario, label, horizon, w.status(), w.explanation());
                }
                List<OxygenDailyObservation> obs = w.eligibleObservations();
                opening = opening != null ? opening : obs.get(obs.size() - 1).getClosingStock();
                cons = cons != null ? cons : DeterministicDataEligibilityService.mean(
                        obs.stream().map(OxygenDailyObservation::getConsumptionQuantity).toList());
                rep = rep != null ? rep : DeterministicDataEligibilityService.mean(
                        obs.stream().map(OxygenDailyObservation::getReplenishmentReceived).toList());
                ResourceOxygenProfile p = oxygenProfileRepository.findById(resource.getId()).orElse(null);
                target = target != null ? target : (p == null ? null : p.getSafetyReserveQuantity());
            } else {
                var w = eligibilityService.loadEligibleMedicine(resource, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);
                if (w.eligibleObservations().isEmpty()) {
                    return insufficientResult(resource, scenario, label, horizon, w.status(), w.explanation());
                }
                List<MedicineDailyObservation> obs = w.eligibleObservations();
                opening = opening != null ? opening : obs.get(obs.size() - 1).getClosingStock();
                cons = cons != null ? cons : DeterministicDataEligibilityService.mean(
                        obs.stream().map(MedicineDailyObservation::getQuantityIssuedDispensed).toList());
                rep = rep != null ? rep : DeterministicDataEligibilityService.mean(
                        obs.stream().map(MedicineDailyObservation::getReplenishmentReceived).toList());
                ResourceMedicineProfile p = medicineProfileRepository.findById(resource.getId()).orElse(null);
                if (target == null && p != null && p.getMaxStorageCapacity() != null) {
                    target = p.getMaxStorageCapacity() * (resource.getSafetyThresholdPercentage() / 100.0);
                }
            }
            if (opening == null || cons == null || rep == null || target == null) {
                return insufficientResult(resource, scenario, label, horizon, AnalyticsDataStatus.INSUFFICIENT_DATA,
                        "Verified baseline lacks opening stock, consumption, replenishment, or safety target.");
            }
        }

        return computeStockSimulationMath(
                resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                resource.getAssetClass(), resource.getUnitOfMeasurement(),
                scenario, label, horizon, opening, cons, rep,
                req.replenishmentDelayDays() == null ? 0 : req.replenishmentDelayDays(),
                target,
                req.replenishmentMultiplier() == null ? 1.5 : req.replenishmentMultiplier(),
                req.consumptionMultiplier() == null ? 1.25 : req.consumptionMultiplier(),
                basis
        );
    }

    private SimulationResult runBedSimulation(
            Resource resource, SimulationRequest req, RecoveryScenarioType scenario,
            String label, int horizon, boolean hypothetical) {
        if (hypothetical) {
            if (req.totalCapacity() == null || req.openingQuantity() == null
                    || req.dailyAdmissions() == null || req.dailyDischarges() == null
                    || req.safetyTargetQuantity() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Hypothetical bed simulation requires totalCapacity, openingQuantity (occupied), dailyAdmissions, dailyDischarges, and safetyTargetQuantity (target available beds)");
            }
            return computeBedRecoveryMath(
                    resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                    scenario, label, horizon, req.totalCapacity(),
                    req.unavailableBeds() == null ? 0.0 : req.unavailableBeds(),
                    req.openingQuantity(), req.dailyAdmissions(), req.dailyDischarges(),
                    req.safetyTargetQuantity(), "HYPOTHETICAL_SCENARIO_INPUT"
            );
        }
        var w = eligibilityService.loadEligibleBeds(resource, DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS);
        if (w.eligibleSnapshots().isEmpty()) {
            return insufficientResult(resource, scenario, label, horizon, w.status(), w.explanation());
        }
        if (req.dailyAdmissions() == null || req.dailyDischarges() == null) {
            return insufficientResult(resource, scenario, label, horizon, AnalyticsDataStatus.INSUFFICIENT_DATA,
                    "Bed occupancy recovery requires verified dailyAdmissions and dailyDischarges inputs (not recorded in daily bed snapshots).");
        }
        ResourceDailySnapshot latest = w.eligibleSnapshots().get(w.eligibleSnapshots().size() - 1);
        double totalCap = req.totalCapacity() != null ? req.totalCapacity() : latest.getTotalQuantity();
        double unavail = req.unavailableBeds() != null ? req.unavailableBeds() : latest.getUnavailableQuantity();
        double targetAvail = req.safetyTargetQuantity() != null
                ? req.safetyTargetQuantity()
                : totalCap * (resource.getSafetyThresholdPercentage() / 100.0);
        return computeBedRecoveryMath(
                resource.getId(), resource.getResourceCode(), resource.getResourceName(),
                scenario, label, horizon, totalCap, unavail, latest.getInUseQuantity(),
                req.dailyAdmissions(), req.dailyDischarges(), targetAvail, "VERIFIED_OBSERVATION_BASELINE"
        );
    }

    private SimulationResult insufficientResult(
            Resource r, RecoveryScenarioType s, String label, int horizon, AnalyticsDataStatus status, String msg) {
        return new SimulationResult(
                null, r.getId(), r.getResourceCode(), r.getResourceName(), r.getAssetClass(),
                s, label, r.getUnitOfMeasurement(), horizon,
                status == AnalyticsDataStatus.QUARANTINED ? RecoveryStatus.QUARANTINED : RecoveryStatus.INSUFFICIENT_DATA,
                null, null, null, null, status, "NO_ELIGIBLE_DATA", msg, List.of()
        );
    }

    private static void validateStockInputs(
            int horizonDays, double opening, double cons, double rep, int delayDays,
            double target, double repMult, double consMult) {
        if (horizonDays < 1 || horizonDays > 365) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "horizonDays must be between 1 and 365");
        }
        if (!Double.isFinite(opening) || opening < 0
                || !Double.isFinite(cons) || cons < 0
                || !Double.isFinite(rep) || rep < 0
                || delayDays < 0
                || !Double.isFinite(target) || target < 0
                || !Double.isFinite(repMult) || repMult <= 0
                || !Double.isFinite(consMult) || consMult <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Simulation inputs must be finite and non-negative (multipliers > 0)");
        }
    }

    private static double round2(double v) {
        return DeterministicDataEligibilityService.round2(v);
    }
}
