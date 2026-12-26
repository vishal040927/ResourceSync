package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceDependency;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.ResourceBedProfileRepository;
import resourcesync.backend.repository.ResourceDependencyRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Novelty 1: Cross-Resource Bottleneck Intelligence.
 * Evaluates configurable dependencies strictly using verified ratios and eligible data.
 * Never invents clinical ratios or compares raw unlike quantities.
 */
@Service
public class BottleneckIntelligenceService {

    private static final Set<String> VALID_DEPENDENCY_TYPES = Set.of(
            "OXYGEN_SUPPLY", "STAFFING", "EQUIPMENT", "MEDICINE_PROTOCOL", "OTHER"
    );

    public record CreateDependencyRequest(
            Long sourceResourceId,
            Long requiredResourceId,
            String dependencyType,
            Double requiredPerSourceUnit,
            String ratioUnitDescription,
            String ratioBasisNote
    ) {
    }

    public record VerifyRatioRequest(
            Double requiredPerSourceUnit,
            String ratioUnitDescription,
            String ratioBasisNote
    ) {
    }

    public record DependencyEvaluationResult(
            Long dependencyId,
            Long sourceResourceId,
            String sourceResourceCode,
            String sourceResourceName,
            String sourceDepartmentCode,
            String sourceUnit,
            Long requiredResourceId,
            String requiredResourceCode,
            String requiredResourceName,
            String requiredDepartmentCode,
            String requiredUnit,
            String dependencyType,
            boolean active,
            Double requiredPerSourceUnit,
            boolean ratioClinicallyVerified,
            String clinicallyVerifiedBy,
            AnalyticsDataStatus dataStatus,
            String bottleneckSeverity,
            String limitingResourceCode,
            Double sourceReferenceQuantity,
            Double requiredAvailableQuantity,
            Double supportableSourceUnits,
            String explanation,
            String evidence,
            String assumptions
    ) {
    }

    private final ResourceDependencyRepository dependencyRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceBedProfileRepository bedProfileRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final DeterministicDataEligibilityService eligibilityService;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public BottleneckIntelligenceService(
            ResourceDependencyRepository dependencyRepository,
            ResourceRepository resourceRepository,
            ResourceBedProfileRepository bedProfileRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            DeterministicDataEligibilityService eligibilityService,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.dependencyRepository = dependencyRepository;
        this.resourceRepository = resourceRepository;
        this.bedProfileRepository = bedProfileRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.eligibilityService = eligibilityService;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public ResourceDependency createDependency(
            CreateDependencyRequest req,
            String actorUsername,
            String actorRole
    ) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (req == null || req.sourceResourceId() == null || req.requiredResourceId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sourceResourceId and requiredResourceId are required");
        }
        if (req.sourceResourceId().equals(req.requiredResourceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A resource cannot depend on itself");
        }
        String depType = req.dependencyType() == null ? "" : req.dependencyType().trim().toUpperCase(Locale.ROOT);
        if (!VALID_DEPENDENCY_TYPES.contains(depType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid dependencyType: " + depType);
        }
        if (req.requiredPerSourceUnit() != null
                && (!Double.isFinite(req.requiredPerSourceUnit()) || req.requiredPerSourceUnit() <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "requiredPerSourceUnit must be a finite positive number");
        }
        if (req.requiredPerSourceUnit() != null && (req.ratioBasisNote() == null || req.ratioBasisNote().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "ratioBasisNote is required when specifying a dependency ratio");
        }

        Resource source = resourceRepository.findById(req.sourceResourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source resource not found"));
        Resource required = resourceRepository.findById(req.requiredResourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Required resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(source);
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(required);

        if (dependencyRepository.existsBySourceResourceIdAndRequiredResourceIdAndDependencyType(
                source.getId(), required.getId(), depType)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This dependency definition already exists");
        }

        ResourceDependency dep = new ResourceDependency();
        dep.setSourceResource(source);
        dep.setRequiredResource(required);
        dep.setDependencyType(depType);
        dep.setRequiredPerSourceUnit(req.requiredPerSourceUnit());
        dep.setRatioUnitDescription(blankToNull(req.ratioUnitDescription()));
        dep.setRatioBasisNote(blankToNull(req.ratioBasisNote()));
        dep.setActive(true);
        dep.setCreatedBy(actorUsername);
        ResourceDependency saved = dependencyRepository.saveAndFlush(dep);

        auditEventService.recordEvent("RESOURCE_DEPENDENCY", saved.getId(), "DEPENDENCY_CREATED",
                null, "ACTIVE_UNVERIFIED", actorUsername, actorRole, null,
                source.getResourceCode() + " depends on " + required.getResourceCode() + " (" + depType + ")",
                null);
        return saved;
    }

    @Transactional
    public ResourceDependency verifyDependencyRatio(
            Long dependencyId,
            VerifyRatioRequest req,
            String actorUsername,
            String actorRole
    ) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (req == null || req.requiredPerSourceUnit() == null
                || !Double.isFinite(req.requiredPerSourceUnit()) || req.requiredPerSourceUnit() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A finite positive requiredPerSourceUnit is required");
        }
        if (req.ratioBasisNote() == null || req.ratioBasisNote().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Clinical/operational ratioBasisNote is required");
        }
        ResourceDependency dep = dependencyRepository.findById(dependencyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dependency not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(dep.getSourceResource());

        dep.setRequiredPerSourceUnit(req.requiredPerSourceUnit());
        dep.setRatioUnitDescription(blankToNull(req.ratioUnitDescription()));
        dep.setRatioBasisNote(req.ratioBasisNote().trim());
        dep.setClinicallyVerifiedBy(actorUsername);
        dep.setClinicallyVerifiedAt(LocalDateTime.now());
        ResourceDependency saved = dependencyRepository.saveAndFlush(dep);

        auditEventService.recordEvent("RESOURCE_DEPENDENCY", saved.getId(), "RATIO_VERIFIED",
                "UNVERIFIED", "VERIFIED", actorUsername, actorRole, null,
                "Verified ratio " + req.requiredPerSourceUnit() + ": " + req.ratioBasisNote().trim(),
                null);
        return saved;
    }

    @Transactional
    public ResourceDependency setActive(Long dependencyId, boolean active, String actorUsername, String actorRole) {
        singleHospitalGuard.requireSingleActiveHospital();
        ResourceDependency dep = dependencyRepository.findById(dependencyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dependency not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(dep.getSourceResource());
        String prev = Boolean.TRUE.equals(dep.getActive()) ? "ACTIVE" : "INACTIVE";
        dep.setActive(active);
        ResourceDependency saved = dependencyRepository.saveAndFlush(dep);
        auditEventService.recordEvent("RESOURCE_DEPENDENCY", saved.getId(),
                active ? "DEPENDENCY_ACTIVATED" : "DEPENDENCY_DEACTIVATED",
                prev, active ? "ACTIVE" : "INACTIVE", actorUsername, actorRole, null, null, null);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<ResourceDependency> listAllDependencies() {
        singleHospitalGuard.requireSingleActiveHospital();
        return dependencyRepository.findAllByOrderByIdAsc();
    }

    @Transactional(readOnly = true)
    public List<DependencyEvaluationResult> evaluateAllBottlenecks() {
        singleHospitalGuard.requireSingleActiveHospital();
        return dependencyRepository.findByActiveTrueOrderByIdAsc().stream()
                .map(this::evaluateDependency)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DependencyEvaluationResult> evaluateForResource(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return dependencyRepository.findBySourceResourceIdAndActiveTrueOrderByIdAsc(resourceId).stream()
                .map(this::evaluateDependency)
                .toList();
    }

    private DependencyEvaluationResult evaluateDependency(ResourceDependency dep) {
        Resource src = dep.getSourceResource();
        Resource req = dep.getRequiredResource();
        boolean ratioVerified = dep.getRequiredPerSourceUnit() != null
                && dep.getRequiredPerSourceUnit() > 0
                && dep.getClinicallyVerifiedBy() != null
                && dep.getClinicallyVerifiedAt() != null;

        if (eligibilityService.isQuarantinedResource(src) || eligibilityService.isQuarantinedResource(req)) {
            return buildResult(dep, ratioVerified, AnalyticsDataStatus.QUARANTINED, "INDETERMINATE",
                    null, null, null, null,
                    "One or both linked resources are quarantined pending provenance verification; bottleneck evaluation is blocked.",
                    "sourceQuarantined=" + eligibilityService.isQuarantinedResource(src)
                            + ", requiredQuarantined=" + eligibilityService.isQuarantinedResource(req),
                    "Quarantined records are strictly excluded from bottleneck intelligence.");
        }

        if (!ratioVerified) {
            return buildResult(dep, false, AnalyticsDataStatus.INSUFFICIENT_DATA, "INDETERMINATE",
                    null, null, null, null,
                    "Cannot compare " + src.getUnitOfMeasurement() + " against " + req.getUnitOfMeasurement()
                            + " without a clinically verified requiredPerSourceUnit ratio. No clinical ratio was invented.",
                    "ratio=" + dep.getRequiredPerSourceUnit() + ", verifiedBy=" + dep.getClinicallyVerifiedBy(),
                    "Requires explicit clinical/operational verification by ADMIN or MANAGER.");
        }

        Double srcRefQty = resolveSourceReferenceQuantity(src);
        Double reqAvailQty = resolveRequiredAvailableQuantity(req);
        AnalyticsDataStatus srcStatus = resolveStatus(src);
        AnalyticsDataStatus reqStatus = resolveStatus(req);

        if (srcStatus == AnalyticsDataStatus.STALE_DATA || reqStatus == AnalyticsDataStatus.STALE_DATA) {
            return buildResult(dep, true, AnalyticsDataStatus.STALE_DATA, "INDETERMINATE",
                    null, srcRefQty, reqAvailQty, null,
                    "Eligible observations exist but are stale; refresh and approve current observations before evaluating bottleneck severity.",
                    "sourceStatus=" + srcStatus + ", requiredStatus=" + reqStatus,
                    "Stale data is never treated as current operational bottleneck proof.");
        }

        if (srcRefQty == null || reqAvailQty == null) {
            List<String> missing = new ArrayList<>();
            if (srcRefQty == null) missing.add("source eligible quantity (" + src.getResourceCode() + ")");
            if (reqAvailQty == null) missing.add("required eligible available quantity (" + req.getResourceCode() + ")");
            return buildResult(dep, true, AnalyticsDataStatus.INSUFFICIENT_DATA, "INDETERMINATE",
                    null, srcRefQty, reqAvailQty, null,
                    "Missing eligible approved operational inputs: " + String.join(", ", missing) + ".",
                    "sourceStatus=" + srcStatus + ", requiredStatus=" + reqStatus,
                    "Never substitutes zero or synthetic figures for missing verified observations.");
        }

        double ratio = dep.getRequiredPerSourceUnit();
        double supportableRaw = reqAvailQty / ratio;
        double supportable = src.getAssetClass() == AssetClass.BED
                ? Math.floor(supportableRaw)
                : DeterministicDataEligibilityService.round2(supportableRaw);

        String severity;
        String limiting = null;
        String explanation;
        if (srcRefQty <= 0) {
            severity = "NONE";
            explanation = "Source reference quantity is 0; required resource supports " + supportable + " " + src.getUnitOfMeasurement() + ".";
        } else if (supportable < srcRefQty) {
            double shortfallRatio = (srcRefQty - supportable) / srcRefQty;
            severity = shortfallRatio >= 0.25 ? "CRITICAL" : "HIGH";
            limiting = req.getResourceCode();
            explanation = req.getResourceCode() + " (" + reqAvailQty + " " + req.getUnitOfMeasurement()
                    + ") constrains " + src.getResourceCode() + " to " + supportable + " of " + srcRefQty
                    + " " + src.getUnitOfMeasurement() + " under verified ratio " + ratio + ".";
        } else if (supportable < srcRefQty * 1.15) {
            severity = "MEDIUM";
            limiting = req.getResourceCode();
            explanation = req.getResourceCode() + " provides tight headroom (" + supportable
                    + " supportable vs " + srcRefQty + " " + src.getUnitOfMeasurement() + " reference demand/capacity).";
        } else {
            severity = "NONE";
            explanation = req.getResourceCode() + " adequately supports " + src.getResourceCode()
                    + " (" + supportable + " supportable vs " + srcRefQty + " " + src.getUnitOfMeasurement() + ").";
        }

        String evidence = src.getResourceCode() + " qty=" + srcRefQty + " " + src.getUnitOfMeasurement()
                + "; " + req.getResourceCode() + " avail=" + reqAvailQty + " " + req.getUnitOfMeasurement()
                + "; ratio=" + ratio + " (verified by " + dep.getClinicallyVerifiedBy() + ")";
        String assumptions = dep.getRatioBasisNote() == null ? "Hospital-verified dependency ratio" : dep.getRatioBasisNote();

        return buildResult(dep, true, AnalyticsDataStatus.VALID_DATA, severity, limiting,
                srcRefQty, reqAvailQty, supportable, explanation, evidence, assumptions);
    }

    private AnalyticsDataStatus resolveStatus(Resource r) {
        int staleDays = DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS;
        return switch (r.getAssetClass()) {
            case BED -> eligibilityService.loadEligibleBeds(r, staleDays).status();
            case OXYGEN -> eligibilityService.loadEligibleOxygen(r, staleDays).status();
            case MEDICINE -> eligibilityService.loadEligibleMedicine(r, staleDays).status();
        };
    }

    private Double resolveSourceReferenceQuantity(Resource r) {
        int staleDays = DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS;
        return switch (r.getAssetClass()) {
            case BED -> {
                var w = eligibilityService.loadEligibleBeds(r, staleDays);
                if (w.eligibleSnapshots().isEmpty()) yield null;
                ResourceDailySnapshot latest = w.eligibleSnapshots().get(w.eligibleSnapshots().size() - 1);
                ResourceBedProfile profile = bedProfileRepository.findById(r.getId()).orElse(null);
                if (profile != null && profile.getVerifiedPhysicalCapacity() != null && profile.getVerifiedPhysicalCapacity() > 0) {
                    yield profile.getVerifiedPhysicalCapacity().doubleValue();
                }
                yield latest.getInUseQuantity();
            }
            case OXYGEN -> {
                var w = eligibilityService.loadEligibleOxygen(r, staleDays);
                if (w.eligibleObservations().isEmpty()) yield null;
                OxygenDailyObservation o = w.eligibleObservations().get(w.eligibleObservations().size() - 1);
                yield o.getConsumptionQuantity() != null ? o.getConsumptionQuantity() : o.getAvgFlowRate();
            }
            case MEDICINE -> {
                var w = eligibilityService.loadEligibleMedicine(r, staleDays);
                if (w.eligibleObservations().isEmpty()) yield null;
                yield w.eligibleObservations().get(w.eligibleObservations().size() - 1).getQuantityIssuedDispensed();
            }
        };
    }

    private Double resolveRequiredAvailableQuantity(Resource r) {
        int staleDays = DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS;
        return switch (r.getAssetClass()) {
            case BED -> {
                var w = eligibilityService.loadEligibleBeds(r, staleDays);
                yield w.eligibleSnapshots().isEmpty() ? null
                        : w.eligibleSnapshots().get(w.eligibleSnapshots().size() - 1).getAvailableQuantity();
            }
            case OXYGEN -> {
                var w = eligibilityService.loadEligibleOxygen(r, staleDays);
                if (w.eligibleObservations().isEmpty()) yield null;
                OxygenDailyObservation o = w.eligibleObservations().get(w.eligibleObservations().size() - 1);
                ResourceOxygenProfile p = oxygenProfileRepository.findById(r.getId()).orElse(null);
                if (p != null && p.getOxygenAssetType().isFlowBased()) {
                    yield o.getAvgFlowRate();
                }
                yield o.getClosingStock();
            }
            case MEDICINE -> {
                var w = eligibilityService.loadEligibleMedicine(r, staleDays);
                yield w.eligibleObservations().isEmpty() ? null
                        : w.eligibleObservations().get(w.eligibleObservations().size() - 1).getClosingStock();
            }
        };
    }

    private DependencyEvaluationResult buildResult(
            ResourceDependency dep,
            boolean ratioVerified,
            AnalyticsDataStatus dataStatus,
            String severity,
            String limitingCode,
            Double srcRef,
            Double reqAvail,
            Double supportable,
            String explanation,
            String evidence,
            String assumptions
    ) {
        Resource s = dep.getSourceResource();
        Resource r = dep.getRequiredResource();
        return new DependencyEvaluationResult(
                dep.getId(), s.getId(), s.getResourceCode(), s.getResourceName(),
                s.getDepartment().getDepartmentCode(), s.getUnitOfMeasurement(),
                r.getId(), r.getResourceCode(), r.getResourceName(),
                r.getDepartment().getDepartmentCode(), r.getUnitOfMeasurement(),
                dep.getDependencyType(), Boolean.TRUE.equals(dep.getActive()),
                dep.getRequiredPerSourceUnit(), ratioVerified, dep.getClinicallyVerifiedBy(),
                dataStatus, severity, limitingCode, srcRef, reqAvail, supportable,
                explanation, evidence, assumptions
        );
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
