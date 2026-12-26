package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.RedistributionRecommendation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.RedistributionRecommendationRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Novelty 4: Persisted intra-hospital department-level redistribution intelligence.
 * Requires administrator approval. Never executes automatic transfers or modifies live stock.
 */
@Service
public class RedistributionService {

    public record ProposeRedistributionRequest(
            Long sourceResourceId,
            Long destinationResourceId,
            Double proposedQuantity,
            String staffingConstraintStatus,
            String equipmentConstraintStatus,
            String rationale
    ) {
    }

    public record ReviewDecisionRequest(String remarks) {
    }

    private final RedistributionRecommendationRepository repo;
    private final ResourceRepository resourceRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final DeterministicDataEligibilityService eligibilityService;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public RedistributionService(
            RedistributionRecommendationRepository repo,
            ResourceRepository resourceRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            DeterministicDataEligibilityService eligibilityService,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.repo = repo;
        this.resourceRepository = resourceRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.eligibilityService = eligibilityService;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public RedistributionRecommendation propose(
            ProposeRedistributionRequest req,
            String actorUsername,
            String actorRole
    ) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (req == null || req.sourceResourceId() == null || req.destinationResourceId() == null
                || req.proposedQuantity() == null || !Double.isFinite(req.proposedQuantity()) || req.proposedQuantity() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "sourceResourceId, destinationResourceId, and positive proposedQuantity are required");
        }
        if (req.sourceResourceId().equals(req.destinationResourceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination resources must differ");
        }

        Resource src = resourceRepository.findById(req.sourceResourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source resource not found"));
        Resource dst = resourceRepository.findById(req.destinationResourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Destination resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(src);
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(dst);

        if (eligibilityService.isQuarantinedResource(src) || eligibilityService.isQuarantinedResource(dst)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Quarantined resources cannot participate in redistribution recommendations");
        }
        if (src.getDepartment().getId().equals(dst.getDepartment().getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Intra-hospital redistribution requires different source and destination departments");
        }
        if (!isCompatible(src, dst)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Resources are incompatible (must share asset class, category, unit, and resource identity/SKU)");
        }

        AvailabilityState srcState = readEligibleAvailability(src);
        AvailabilityState dstState = readEligibleAvailability(dst);
        if (srcState == null || dstState == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Both source and destination require eligible approved non-quarantined observations before proposing redistribution");
        }

        double safeSurplus = Math.max(0.0, srcState.available - srcState.safetyReserve);
        if (req.proposedQuantity() > safeSurplus + 1e-6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Proposed quantity (" + req.proposedQuantity() + ") exceeds source safe surplus ("
                            + DeterministicDataEligibilityService.round2(safeSurplus) + " " + src.getUnitOfMeasurement() + ")");
        }

        String staffing = normalizeConstraint(req.staffingConstraintStatus());
        String equipment = normalizeConstraint(req.equipmentConstraintStatus());
        double srcAfter = DeterministicDataEligibilityService.round2(srcState.available - req.proposedQuantity());
        double dstAfter = DeterministicDataEligibilityService.round2(dstState.available + req.proposedQuantity());
        double dstGap = DeterministicDataEligibilityService.round2(Math.max(0.0, dstState.safetyReserve - dstState.available));

        RedistributionRecommendation rec = new RedistributionRecommendation();
        rec.setSourceResource(src);
        rec.setDestinationResource(dst);
        rec.setSourceDepartmentCode(src.getDepartment().getDepartmentCode());
        rec.setDestinationDepartmentCode(dst.getDepartment().getDepartmentCode());
        rec.setUnitOfMeasurement(src.getUnitOfMeasurement());
        rec.setProposedQuantity(DeterministicDataEligibilityService.round2(req.proposedQuantity()));
        rec.setSourceAvailableBefore(DeterministicDataEligibilityService.round2(srcState.available));
        rec.setSourceSafetyReserve(DeterministicDataEligibilityService.round2(srcState.safetyReserve));
        rec.setSourceAvailableAfter(srcAfter);
        rec.setDestinationAvailableBefore(DeterministicDataEligibilityService.round2(dstState.available));
        rec.setDestinationAvailableAfter(dstAfter);
        rec.setDestinationShortageGap(dstGap);
        rec.setCompatibilityVerified(true);
        rec.setStaffingConstraintStatus(staffing);
        rec.setEquipmentConstraintStatus(equipment);
        rec.setEvidenceJson("{\"sourceAvail\":" + srcState.available + ",\"sourceReserve\":" + srcState.safetyReserve
                + ",\"destAvail\":" + dstState.available + ",\"destReserve\":" + dstState.safetyReserve
                + ",\"unit\":\"" + src.getUnitOfMeasurement() + "\"}");
        rec.setAssumptionsText("Advisory intra-hospital proposal only. Staffing=" + staffing + ", Equipment=" + equipment
                + ". Does not transfer patients or alter live stock automatically.");
        rec.setExplanation((req.rationale() == null || req.rationale().isBlank())
                ? "Move " + req.proposedQuantity() + " " + src.getUnitOfMeasurement() + " from "
                + src.getDepartment().getDepartmentCode() + " to " + dst.getDepartment().getDepartmentCode()
                + " while keeping source above safety reserve (" + DeterministicDataEligibilityService.round2(srcState.safetyReserve) + ")."
                : req.rationale().trim());
        rec.setApprovalStatus("PENDING_APPROVAL");
        rec.setCreatedBy(actorUsername);

        RedistributionRecommendation saved = repo.saveAndFlush(rec);
        auditEventService.recordEvent("REDISTRIBUTION", saved.getId(), "REDISTRIBUTION_PROPOSED",
                null, "PENDING_APPROVAL", actorUsername, actorRole, null, saved.getExplanation(), saved.getEvidenceJson());
        return saved;
    }

    @Transactional
    public RedistributionRecommendation decide(
            Long id,
            boolean approve,
            String remarks,
            String actorUsername,
            String actorRole
    ) {
        if (!"ADMIN".equalsIgnoreCase(actorRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Administrator approval is required for intra-hospital redistribution decisions");
        }
        if (remarks == null || remarks.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision remarks are required");
        }
        RedistributionRecommendation rec = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Redistribution recommendation not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(rec.getSourceResource());
        if (!"PENDING_APPROVAL".equals(rec.getApprovalStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING_APPROVAL redistributions can be decided");
        }
        if (approve && (!"VERIFIED_COMPATIBLE".equals(rec.getStaffingConstraintStatus())
                || !"VERIFIED_COMPATIBLE".equals(rec.getEquipmentConstraintStatus()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot approve redistribution without VERIFIED_COMPATIBLE staffing and equipment evidence");
        }
        String newStatus = approve ? "APPROVED" : "REJECTED";
        rec.setApprovalStatus(newStatus);
        rec.setReviewedBy(actorUsername);
        rec.setReviewedRole(actorRole);
        rec.setReviewedAt(LocalDateTime.now());
        rec.setReviewRemarks(remarks.trim());
        RedistributionRecommendation saved = repo.saveAndFlush(rec);

        auditEventService.recordEvent("REDISTRIBUTION", saved.getId(),
                approve ? "REDISTRIBUTION_APPROVED" : "REDISTRIBUTION_REJECTED",
                "PENDING_APPROVAL", newStatus, actorUsername, actorRole, null, remarks.trim(), saved.getEvidenceJson());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<RedistributionRecommendation> listAll(String status) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (status == null || status.isBlank()) {
            return repo.findAllByOrderByCreatedAtDesc();
        }
        return repo.findByApprovalStatusOrderByCreatedAtDesc(status.trim().toUpperCase(Locale.ROOT));
    }

    private boolean isCompatible(Resource a, Resource b) {
        if (a.getAssetClass() != b.getAssetClass() || a.getCategory() == null || b.getCategory() == null) {
            return false;
        }
        if (!a.getCategory().getCategoryCode().equalsIgnoreCase(b.getCategory().getCategoryCode())) {
            return false;
        }
        if (!a.getUnitOfMeasurement().equalsIgnoreCase(b.getUnitOfMeasurement())) {
            return false;
        }
        if (a.getAssetClass() == AssetClass.MEDICINE) {
            ResourceMedicineProfile pa = medicineProfileRepository.findById(a.getId()).orElse(null);
            ResourceMedicineProfile pb = medicineProfileRepository.findById(b.getId()).orElse(null);
            return pa != null && pb != null && pa.getMedicineCode().equalsIgnoreCase(pb.getMedicineCode())
                    && pa.getStrength().equalsIgnoreCase(pb.getStrength())
                    && pa.getFormulation().equalsIgnoreCase(pb.getFormulation());
        }
        if (a.getAssetClass() == AssetClass.OXYGEN) {
            ResourceOxygenProfile pa = oxygenProfileRepository.findById(a.getId()).orElse(null);
            ResourceOxygenProfile pb = oxygenProfileRepository.findById(b.getId()).orElse(null);
            return pa != null && pb != null && pa.getOxygenAssetType().isStockBearing()
                    && pb.getOxygenAssetType().isStockBearing()
                    && pa.getOxygenAssetType() == pb.getOxygenAssetType();
        }
        return a.getResourceName().equalsIgnoreCase(b.getResourceName());
    }

    private record AvailabilityState(double available, double safetyReserve) {}

    private AvailabilityState readEligibleAvailability(Resource r) {
        int staleDays = DeterministicDataEligibilityService.DEFAULT_STALE_AFTER_DAYS;
        return switch (r.getAssetClass()) {
            case BED -> {
                var w = eligibilityService.loadEligibleBeds(r, staleDays);
                if (w.eligibleSnapshots().isEmpty()) yield null;
                ResourceDailySnapshot s = w.eligibleSnapshots().get(w.eligibleSnapshots().size() - 1);
                double reserve = s.getTotalQuantity() * (r.getSafetyThresholdPercentage() / 100.0);
                yield new AvailabilityState(s.getAvailableQuantity(), reserve);
            }
            case OXYGEN -> {
                var w = eligibilityService.loadEligibleOxygen(r, staleDays);
                if (w.eligibleObservations().isEmpty()) yield null;
                OxygenDailyObservation o = w.eligibleObservations().get(w.eligibleObservations().size() - 1);
                if (o.getClosingStock() == null) yield null;
                ResourceOxygenProfile p = oxygenProfileRepository.findById(r.getId()).orElse(null);
                double reserve = (p != null && p.getSafetyReserveQuantity() != null)
                        ? p.getSafetyReserveQuantity()
                        : (p != null && p.getStorageCapacity() != null
                            ? p.getStorageCapacity() * (r.getSafetyThresholdPercentage() / 100.0) : 0.0);
                yield new AvailabilityState(o.getClosingStock(), reserve);
            }
            case MEDICINE -> {
                var w = eligibilityService.loadEligibleMedicine(r, staleDays);
                if (w.eligibleObservations().isEmpty()) yield null;
                MedicineDailyObservation m = w.eligibleObservations().get(w.eligibleObservations().size() - 1);
                ResourceMedicineProfile p = medicineProfileRepository.findById(r.getId()).orElse(null);
                double reserve = (p != null && p.getMaxStorageCapacity() != null)
                        ? p.getMaxStorageCapacity() * (r.getSafetyThresholdPercentage() / 100.0) : 0.0;
                yield new AvailabilityState(m.getClosingStock(), reserve);
            }
        };
    }

    private String normalizeConstraint(String raw) {
        if (raw == null || raw.isBlank()) return "UNVERIFIED_REQUIRED";
        String n = raw.trim().toUpperCase(Locale.ROOT);
        if (!List.of("VERIFIED_COMPATIBLE", "CONSTRAINED", "UNVERIFIED_REQUIRED").contains(n)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid constraint status: " + n);
        }
        return n;
    }
}
