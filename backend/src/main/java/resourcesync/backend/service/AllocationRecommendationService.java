package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.AllocationRecommendation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.repository.AllocationRecommendationRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Section 10: Unified explainable resource allocation recommendations derived strictly
 * from deterministic engines (Crisis Prevention Window, Bottleneck Intelligence,
 * and pending Redistribution proposals). Human approval mandatory — zero auto-execution.
 */
@Service
public class AllocationRecommendationService {

    private final AllocationRecommendationRepository repo;
    private final ResourceRepository resourceRepository;
    private final CrisisPreventionService crisisService;
    private final BottleneckIntelligenceService bottleneckService;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public AllocationRecommendationService(
            AllocationRecommendationRepository repo,
            ResourceRepository resourceRepository,
            CrisisPreventionService crisisService,
            BottleneckIntelligenceService bottleneckService,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.repo = repo;
        this.resourceRepository = resourceRepository;
        this.crisisService = crisisService;
        this.bottleneckService = bottleneckService;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public List<AllocationRecommendation> generateDeterministicRecommendations(
            String actorUsername,
            String actorRole
    ) {
        singleHospitalGuard.requireSingleActiveHospital();
        List<AllocationRecommendation> created = new ArrayList<>();

        // 1. Crisis prevention window triggers (rule-based only; skips QUARANTINED / INSUFFICIENT_DATA)
        for (var cw : crisisService.computeAllCrisisWindows()) {
            if (cw.dataStatus() != AnalyticsDataStatus.VALID_DATA) {
                continue;
            }
            if (!"CRITICAL".equals(cw.riskLevel()) && !"HIGH".equals(cw.riskLevel())) {
                continue;
            }
            String recType = "CRITICAL".equals(cw.riskLevel())
                    ? "REPLENISHMENT_REQUIRED" : "SAFETY_THRESHOLD_APPROACHING";
            String dedupeKey = recType + ":" + cw.resourceId() + ":" + cw.projectedThresholdCrossingDate();
            if (repo.findByDedupeKeyAndApprovalStatus(dedupeKey, "PENDING_APPROVAL").isPresent()) {
                continue;
            }
            Resource resource = resourceRepository.findById(cw.resourceId()).orElse(null);
            if (resource == null) continue;

            AllocationRecommendation rec = new AllocationRecommendation();
            rec.setResource(resource);
            rec.setDepartmentCode(cw.departmentCode());
            rec.setRecommendationType(recType);
            rec.setPriority(cw.riskLevel());
            rec.setPriorityScore(cw.priorityScore());
            rec.setReason(cw.explanation());
            rec.setEvidenceJson("{\"asOfDate\":\"" + cw.asOfDate() + "\",\"current\":" + cw.currentAvailableQuantity()
                    + ",\"target\":" + cw.safetyTargetQuantity() + ",\"burnRate\":" + cw.averageDailyBurnRate()
                    + ",\"daysRemaining\":" + cw.daysRemaining() + "}");
            rec.setAssumptionsText(cw.assumptions());
            rec.setSuggestedAction(cw.suggestedAction());
            rec.setDataBasis(CrisisPreventionService.PROJECTION_METHOD);
            rec.setDedupeKey(dedupeKey);
            rec.setApprovalStatus("PENDING_APPROVAL");
            rec.setCreatedBy(actorUsername);

            AllocationRecommendation saved = repo.saveAndFlush(rec);
            created.add(saved);
            auditEventService.recordEvent("ALLOCATION_RECOMMENDATION", saved.getId(), "RECOMMENDATION_GENERATED",
                    null, "PENDING_APPROVAL", actorUsername, actorRole, null, saved.getRecommendationType(), null);
        }

        // 2. Cross-resource bottleneck triggers
        for (var bn : bottleneckService.evaluateAllBottlenecks()) {
            if (bn.dataStatus() != AnalyticsDataStatus.VALID_DATA) {
                continue;
            }
            if (!"CRITICAL".equals(bn.bottleneckSeverity()) && !"HIGH".equals(bn.bottleneckSeverity())) {
                continue;
            }
            String dedupeKey = "BOTTLENECK:" + bn.dependencyId();
            if (repo.findByDedupeKeyAndApprovalStatus(dedupeKey, "PENDING_APPROVAL").isPresent()) {
                continue;
            }
            Resource resource = resourceRepository.findById(bn.sourceResourceId()).orElse(null);
            if (resource == null) continue;

            double score = "CRITICAL".equals(bn.bottleneckSeverity()) ? 90.0 : 72.0;
            AllocationRecommendation rec = new AllocationRecommendation();
            rec.setResource(resource);
            rec.setDepartmentCode(bn.sourceDepartmentCode());
            rec.setRecommendationType("DEPENDENCY_BOTTLENECK");
            rec.setPriority(bn.bottleneckSeverity());
            rec.setPriorityScore(score);
            rec.setReason(bn.explanation());
            rec.setEvidenceJson("{\"dependencyId\":" + bn.dependencyId()
                    + ",\"limitingResource\":\"" + bn.limitingResourceCode()
                    + "\",\"supportable\":" + bn.supportableSourceUnits()
                    + ",\"sourceRef\":" + bn.sourceReferenceQuantity() + "}");
            rec.setAssumptionsText(bn.assumptions());
            rec.setSuggestedAction("Increase verified availability of limiting resource " + bn.limitingResourceCode()
                    + " or review operational allocation for " + bn.sourceResourceCode() + ".");
            rec.setDataBasis("DETERMINISTIC_DEPENDENCY_EVALUATION");
            rec.setDedupeKey(dedupeKey);
            rec.setApprovalStatus("PENDING_APPROVAL");
            rec.setCreatedBy(actorUsername);

            AllocationRecommendation saved = repo.saveAndFlush(rec);
            created.add(saved);
            auditEventService.recordEvent("ALLOCATION_RECOMMENDATION", saved.getId(), "RECOMMENDATION_GENERATED",
                    null, "PENDING_APPROVAL", actorUsername, actorRole, null, saved.getRecommendationType(), null);
        }

        return created;
    }

    @Transactional
    public AllocationRecommendation decide(
            Long id,
            String decision,
            String remarks,
            String actorUsername,
            String actorRole
    ) {
        if (remarks == null || remarks.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision remarks are required");
        }
        String normDecision = decision == null ? "" : decision.trim().toUpperCase(Locale.ROOT);
        if (!List.of("APPROVED", "REJECTED", "DISMISSED").contains(normDecision)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision must be APPROVED, REJECTED, or DISMISSED");
        }
        AllocationRecommendation rec = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Recommendation not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(rec.getResource());

        if (!"PENDING_APPROVAL".equals(rec.getApprovalStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING_APPROVAL recommendations can be decided");
        }
        if ("INTERNAL_REDISTRIBUTION".equals(rec.getRecommendationType())
                && !"DISMISSED".equals(normDecision)
                && !"ADMIN".equalsIgnoreCase(actorRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Administrator approval is required for internal redistribution recommendations");
        }
        if (!"ADMIN".equalsIgnoreCase(actorRole) && !"MANAGER".equalsIgnoreCase(actorRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only ADMIN or MANAGER can decide recommendations");
        }

        rec.setApprovalStatus(normDecision);
        rec.setReviewedBy(actorUsername);
        rec.setReviewedRole(actorRole);
        rec.setReviewedAt(LocalDateTime.now());
        rec.setReviewRemarks(remarks.trim());
        AllocationRecommendation saved = repo.saveAndFlush(rec);

        auditEventService.recordEvent("ALLOCATION_RECOMMENDATION", saved.getId(),
                "RECOMMENDATION_" + normDecision,
                "PENDING_APPROVAL", normDecision, actorUsername, actorRole, null, remarks.trim(), saved.getEvidenceJson());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<AllocationRecommendation> listAll(String status) {
        singleHospitalGuard.requireSingleActiveHospital();
        if (status == null || status.isBlank()) {
            return repo.findAllByOrderByPriorityScoreDescCreatedAtDesc();
        }
        return repo.findByApprovalStatusOrderByPriorityScoreDescCreatedAtDesc(status.trim().toUpperCase(Locale.ROOT));
    }
}
