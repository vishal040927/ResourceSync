package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.entity.ResourceShortageAlert;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceShortageAlertRepository;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Deterministic threshold evaluation for genuinely verified, non-quarantined
 * operational hospital resources and approved GENUINE_HOSPITAL observations.
 * Never evaluates synthetic, quarantined, or rejected records.
 */
@Service
@Transactional
public class OperationalThresholdAlertService {

    public record OperationalEvaluationResult(
            int eligibleResourcesEvaluated,
            int alertsCreated,
            int skippedDuplicates,
            int skippedNoThresholdOrData,
            List<Long> createdAlertIds,
            String message
    ) {
    }

    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final ResourceShortageAlertRepository alertRepository;
    private final AuditEventService auditEventService;
    private final SingleHospitalGuard singleHospitalGuard;

    public OperationalThresholdAlertService(
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            ResourceShortageAlertRepository alertRepository,
            AuditEventService auditEventService,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.resourceRepository = resourceRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.alertRepository = alertRepository;
        this.auditEventService = auditEventService;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    public OperationalEvaluationResult evaluateOperationalThresholds() {
        var hospital = singleHospitalGuard.requireSingleActiveHospital();
        List<Resource> eligibleResources = resourceRepository.findByActiveTrue().stream()
                .filter(r -> r.getDepartment() != null
                        && r.getDepartment().getHospital() != null
                        && hospital.getId().equals(r.getDepartment().getHospital().getId()))
                .filter(this::isEligibleOperationalResource)
                .sorted(Comparator.comparing(Resource::getResourceCode))
                .toList();

        int alertsCreated = 0;
        int skippedDuplicates = 0;
        int skippedNoThresholdOrData = 0;
        List<Long> createdIds = new ArrayList<>();

        for (Resource r : eligibleResources) {
            EvaluationOutcome outcome = evaluateSingleResource(r);
            switch (outcome.status()) {
                case CREATED -> {
                    alertsCreated++;
                    createdIds.add(outcome.alertId());
                }
                case DUPLICATE -> skippedDuplicates++;
                case NO_BREACH_OR_UNCONFIGURED -> skippedNoThresholdOrData++;
            }
        }

        String msg = eligibleResources.isEmpty()
                ? "0 eligible operational resources registered (all current resources are quarantined or synthetic)."
                : "Evaluated " + eligibleResources.size() + " eligible operational resource(s): "
                        + alertsCreated + " alert(s) created, " + skippedDuplicates + " duplicate(s) suppressed.";

        return new OperationalEvaluationResult(
                eligibleResources.size(),
                alertsCreated,
                skippedDuplicates,
                skippedNoThresholdOrData,
                createdIds,
                msg
        );
    }

    public boolean isEligibleOperationalResource(Resource resource) {
        if (resource == null || !Boolean.TRUE.equals(resource.getActive())) {
            return false;
        }
        if (Boolean.TRUE.equals(resource.getQuarantined())) {
            return false;
        }
        return resource.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_GENUINE;
    }

    private enum OutcomeStatus {
        CREATED,
        DUPLICATE,
        NO_BREACH_OR_UNCONFIGURED
    }

    private record EvaluationOutcome(OutcomeStatus status, Long alertId) {
    }

    private EvaluationOutcome evaluateSingleResource(Resource r) {
        if (r.getAssetClass() == null) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }
        return switch (r.getAssetClass()) {
            case BED -> evaluateBed(r);
            case OXYGEN -> evaluateOxygen(r);
            case MEDICINE -> evaluateMedicine(r);
        };
    }

    private EvaluationOutcome evaluateBed(Resource r) {
        Double thresholdPct = r.getSafetyThresholdPercentage();
        if (thresholdPct == null || !Double.isFinite(thresholdPct)) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }
        List<ResourceDailySnapshot> rows = bedSnapshotRepository
                .findByResourceIdAndDatasetMode(r.getId(), ResourceShortageAlert.GENUINE_HOSPITAL).stream()
                .filter(s -> ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus()))
                .filter(s -> !Boolean.TRUE.equals(s.getQuarantined()))
                .sorted(Comparator.comparing(ResourceDailySnapshot::getSnapshotDate))
                .toList();
        if (rows.isEmpty()) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        ResourceDailySnapshot latest = rows.get(rows.size() - 1);
        double total = latest.getTotalQuantity() == null ? 0.0 : latest.getTotalQuantity();
        double avail = latest.getAvailableQuantity() == null ? 0.0 : latest.getAvailableQuantity();
        if (total <= 0.0) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        double availPct = round1((avail / total) * 100.0);
        if (availPct >= thresholdPct) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        String severity = (avail <= 0.0 || availPct <= thresholdPct * 0.5)
                ? "CRITICAL"
                : (availPct < thresholdPct * 0.75 ? "HIGH" : "MEDIUM");

        String message = String.format(
                "Operational threshold breach for %s (%s): available %.1f%% (%.1f of %.1f %s) is below configured safety threshold %.1f%%.",
                r.getResourceName(), r.getResourceCode(), availPct, avail, total, r.getUnitOfMeasurement(), thresholdPct);

        return createAlertIfNotDuplicate(r, latest.getSnapshotDate(), severity, message, avail, availPct, thresholdPct);
    }

    private EvaluationOutcome evaluateOxygen(Resource r) {
        ResourceOxygenProfile profile = oxygenProfileRepository.findById(r.getId()).orElse(null);
        Double reserve = profile != null ? profile.getSafetyReserveQuantity() : null;
        if (reserve == null || !Double.isFinite(reserve) || reserve <= 0.0) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        List<OxygenDailyObservation> rows = oxygenRepository
                .findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                        r.getId(), ResourceShortageAlert.GENUINE_HOSPITAL, OxygenDailyObservation.APPROVED);
        if (rows.isEmpty()) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        OxygenDailyObservation latest = rows.get(rows.size() - 1);
        double closing = latest.getClosingStock() == null ? 0.0 : latest.getClosingStock();
        if (closing > reserve) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        String severity = (closing <= 0.0 || closing <= reserve * 0.5)
                ? "CRITICAL"
                : (closing <= reserve * 0.75 ? "HIGH" : "MEDIUM");
        double pctOfReserve = round1((closing / reserve) * 100.0);

        String message = String.format(
                "Operational oxygen safety-reserve breach for %s (%s): closing stock %.1f %s is at or below configured safety reserve %.1f %s.",
                r.getResourceName(), r.getResourceCode(), closing, r.getUnitOfMeasurement(), reserve, r.getUnitOfMeasurement());

        return createAlertIfNotDuplicate(r, latest.getObservationDate(), severity, message, closing, pctOfReserve, reserve);
    }

    private EvaluationOutcome evaluateMedicine(Resource r) {
        List<MedicineDailyObservation> rows = medicineRepository
                .findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                        r.getId(), ResourceShortageAlert.GENUINE_HOSPITAL, MedicineDailyObservation.APPROVED);
        if (rows.isEmpty()) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        MedicineDailyObservation latest = rows.get(rows.size() - 1);
        double closing = latest.getClosingStock() == null ? 0.0 : latest.getClosingStock();
        double unmet = latest.getUnmetDemandQuantity() == null ? 0.0 : latest.getUnmetDemandQuantity();
        boolean stockout = Boolean.TRUE.equals(latest.getStockoutFlag()) || closing <= 0.0 || unmet > 0.0;

        ResourceMedicineProfile profile = medicineProfileRepository.findById(r.getId()).orElse(null);
        Double maxCap = profile != null ? profile.getMaxStorageCapacity() : null;
        Double thresholdPct = r.getSafetyThresholdPercentage();
        Double minStockTarget = (maxCap != null && maxCap > 0.0 && thresholdPct != null && thresholdPct > 0.0)
                ? round1(maxCap * (thresholdPct / 100.0))
                : null;
        boolean belowTarget = minStockTarget != null && closing < minStockTarget;

        if (!stockout && !belowTarget) {
            return new EvaluationOutcome(OutcomeStatus.NO_BREACH_OR_UNCONFIGURED, null);
        }

        String severity = (closing <= 0.0 || unmet > 0.0) ? "CRITICAL" : "HIGH";
        double pctValue = (maxCap != null && maxCap > 0.0) ? round1((closing / maxCap) * 100.0) : 0.0;
        double thresholdDisplay = minStockTarget != null ? minStockTarget : 0.0;

        String message = stockout
                ? String.format(
                        "Operational medicine stockout/unmet demand for %s (%s): closing stock %.1f %s, unmet demand %.1f %s.",
                        r.getResourceName(), r.getResourceCode(), closing, r.getUnitOfMeasurement(), unmet, r.getUnitOfMeasurement())
                : String.format(
                        "Operational medicine stock breach for %s (%s): closing stock %.1f %s is below target %.1f %s.",
                        r.getResourceName(), r.getResourceCode(), closing, r.getUnitOfMeasurement(), thresholdDisplay, r.getUnitOfMeasurement());

        return createAlertIfNotDuplicate(r, latest.getObservationDate(), severity, message, closing, pctValue, thresholdDisplay);
    }

    private EvaluationOutcome createAlertIfNotDuplicate(
            Resource r,
            LocalDate obsDate,
            String severity,
            String message,
            double observedQty,
            double availabilityPct,
            double thresholdValue
    ) {
        List<ResourceShortageAlert> unresolved = alertRepository
                .findByResourceIdAndDatasetModeAndAlertStatusNot(
                        r.getId(),
                        ResourceShortageAlert.GENUINE_HOSPITAL,
                        ResourceShortageAlert.RESOLVED);
        if (!unresolved.isEmpty()) {
            return new EvaluationOutcome(OutcomeStatus.DUPLICATE, null);
        }

        String alertKey = ResourceShortageAlert.GENUINE_HOSPITAL + ":" + r.getId() + ":" + obsDate;
        if (alertRepository.existsByAlertKey(alertKey)) {
            return new EvaluationOutcome(OutcomeStatus.DUPLICATE, null);
        }

        ResourceShortageAlert alert = new ResourceShortageAlert();
        alert.setAlertKey(alertKey);
        alert.setResource(r);
        alert.setDatasetMode(ResourceShortageAlert.GENUINE_HOSPITAL);
        alert.setAlertType("OPERATIONAL_THRESHOLD_BREACH");
        alert.setSeverity(severity);
        alert.setMessage(message);
        alert.setPredictedShortageDate(obsDate);
        alert.setPredictedAvailableQuantity(observedQty);
        alert.setAvailabilityPercentage(availabilityPct);
        alert.setSafetyThresholdPercentage(thresholdValue);
        alert.setAlertStatus(ResourceShortageAlert.NEW);
        alert.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
        alert.setQuarantined(false);
        alert.setProvenanceNotes("Generated from verified operational observation on " + obsDate + ".");

        ResourceShortageAlert saved = alertRepository.save(alert);
        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        auditEventService.recordEvent("SHORTAGE_ALERT", saved.getId(), "ALERT_CREATED",
                null, saved.getAlertStatus(), actor.username(), actor.role(), null,
                "Operational threshold alert created for " + r.getResourceCode() + " (" + severity + ")", null);

        return new EvaluationOutcome(OutcomeStatus.CREATED, saved.getId());
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
