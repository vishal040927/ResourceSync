package resourcesync.backend.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.AllocationRecommendation;
import resourcesync.backend.entity.RecoverySimulation;
import resourcesync.backend.entity.RedistributionRecommendation;
import resourcesync.backend.entity.ResourceDependency;
import resourcesync.backend.service.AllocationRecommendationService;
import resourcesync.backend.service.BottleneckIntelligenceService;
import resourcesync.backend.service.CrisisPreventionService;
import resourcesync.backend.service.DemonstrationAnalyticsService;
import resourcesync.backend.service.RecoverySimulationService;
import resourcesync.backend.service.RedistributionService;
import resourcesync.backend.service.UtilizationAnalyticsService;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/intelligence")
@CrossOrigin(origins = "http://localhost:5173")
public class DeterministicIntelligenceController {

    public record DependencyResponse(
            Long id,
            Long sourceResourceId,
            String sourceResourceCode,
            String sourceResourceName,
            String sourceUnit,
            Long requiredResourceId,
            String requiredResourceCode,
            String requiredResourceName,
            String requiredUnit,
            String dependencyType,
            Double requiredPerSourceUnit,
            String ratioUnitDescription,
            String ratioBasisNote,
            String clinicallyVerifiedBy,
            LocalDateTime clinicallyVerifiedAt,
            Boolean active,
            String createdBy,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {
    }

    public record SavedSimulationResponse(
            Long id,
            Long resourceId,
            String resourceCode,
            String resourceName,
            String assetClass,
            String scenarioType,
            String scenarioLabel,
            String unitOfMeasurement,
            Integer horizonDays,
            String recoveryStatus,
            Integer recoveryDay,
            Integer thresholdBreachDay,
            Double projectedClosingQuantity,
            Double safetyTargetQuantity,
            String dataStatus,
            String dataBasis,
            String explanation,
            String assumptionsJson,
            String seriesJson,
            String createdBy,
            LocalDateTime createdAt
    ) {
    }

    public record RedistributionResponse(
            Long id,
            Long sourceResourceId,
            String sourceResourceCode,
            String sourceResourceName,
            String sourceDepartmentCode,
            Long destinationResourceId,
            String destinationResourceCode,
            String destinationResourceName,
            String destinationDepartmentCode,
            String unitOfMeasurement,
            Double proposedQuantity,
            Double sourceAvailableBefore,
            Double sourceSafetyReserve,
            Double sourceAvailableAfter,
            Double destinationAvailableBefore,
            Double destinationAvailableAfter,
            Double destinationShortageGap,
            Boolean compatibilityVerified,
            String staffingConstraintStatus,
            String equipmentConstraintStatus,
            String evidenceJson,
            String assumptionsText,
            String explanation,
            String approvalStatus,
            String createdBy,
            LocalDateTime createdAt,
            String reviewedBy,
            String reviewedRole,
            LocalDateTime reviewedAt,
            String reviewRemarks
    ) {
    }

    public record RecommendationResponse(
            Long id,
            Long resourceId,
            String resourceCode,
            String resourceName,
            String departmentCode,
            String recommendationType,
            String priority,
            Double priorityScore,
            String reason,
            String evidenceJson,
            String assumptionsText,
            String suggestedAction,
            String dataBasis,
            String approvalStatus,
            String createdBy,
            LocalDateTime createdAt,
            String reviewedBy,
            String reviewedRole,
            LocalDateTime reviewedAt,
            String reviewRemarks
    ) {
    }

    private final UtilizationAnalyticsService utilizationService;
    private final BottleneckIntelligenceService bottleneckService;
    private final RecoverySimulationService recoveryService;
    private final CrisisPreventionService crisisService;
    private final RedistributionService redistributionService;
    private final AllocationRecommendationService recommendationService;
    private final DemonstrationAnalyticsService demonstrationService;

    public DeterministicIntelligenceController(
            UtilizationAnalyticsService utilizationService,
            BottleneckIntelligenceService bottleneckService,
            RecoverySimulationService recoveryService,
            CrisisPreventionService crisisService,
            RedistributionService redistributionService,
            AllocationRecommendationService recommendationService,
            DemonstrationAnalyticsService demonstrationService
    ) {
        this.utilizationService = utilizationService;
        this.bottleneckService = bottleneckService;
        this.recoveryService = recoveryService;
        this.crisisService = crisisService;
        this.redistributionService = redistributionService;
        this.recommendationService = recommendationService;
        this.demonstrationService = demonstrationService;
    }

    @GetMapping("/demonstration")
    public ResponseEntity<DemonstrationAnalyticsService.DemonstrationIntelligenceResponse> demonstrationSummary() {
        return ResponseEntity.ok(demonstrationService.computeDemonstrationSummary());
    }

    // --- Utilization analytics ---
    @GetMapping("/utilization")
    public ResponseEntity<UtilizationAnalyticsService.UtilizationDashboardResponse> getAllUtilization() {
        return ResponseEntity.ok(utilizationService.computeAllUtilization());
    }

    @GetMapping("/utilization/{resourceId}")
    public ResponseEntity<UtilizationAnalyticsService.ResourceUtilizationResult> getUtilization(
            @PathVariable Long resourceId
    ) {
        return ResponseEntity.ok(utilizationService.computeForResource(resourceId));
    }

    // --- Cross-resource dependencies & bottleneck intelligence ---
    @GetMapping("/dependencies")
    public ResponseEntity<List<DependencyResponse>> listDependencies() {
        return ResponseEntity.ok(bottleneckService.listAllDependencies().stream().map(this::toDep).toList());
    }

    @PostMapping("/dependencies")
    public ResponseEntity<DependencyResponse> createDependency(
            @RequestBody BottleneckIntelligenceService.CreateDependencyRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toDep(bottleneckService.createDependency(request, actor.username(), actor.role())));
    }

    @PostMapping("/dependencies/{id}/verify")
    public ResponseEntity<DependencyResponse> verifyDependencyRatio(
            @PathVariable Long id,
            @RequestBody BottleneckIntelligenceService.VerifyRatioRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toDep(bottleneckService.verifyDependencyRatio(id, request, actor.username(), actor.role())));
    }

    @PatchMapping("/dependencies/{id}/active")
    public ResponseEntity<DependencyResponse> toggleDependencyActive(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        boolean active = Boolean.TRUE.equals(body.get("active"));
        return ResponseEntity.ok(toDep(bottleneckService.setActive(id, active, actor.username(), actor.role())));
    }

    @GetMapping("/bottlenecks")
    public ResponseEntity<List<BottleneckIntelligenceService.DependencyEvaluationResult>> getAllBottlenecks() {
        return ResponseEntity.ok(bottleneckService.evaluateAllBottlenecks());
    }

    @GetMapping("/bottlenecks/{resourceId}")
    public ResponseEntity<List<BottleneckIntelligenceService.DependencyEvaluationResult>> getBottlenecksForResource(
            @PathVariable Long resourceId
    ) {
        return ResponseEntity.ok(bottleneckService.evaluateForResource(resourceId));
    }

    // --- Recovery simulations ---
    @GetMapping("/recovery-simulations")
    public ResponseEntity<List<SavedSimulationResponse>> listRecentSimulations() {
        return ResponseEntity.ok(recoveryService.listRecent().stream().map(this::toSim).toList());
    }

    @GetMapping("/recovery-simulations/resource/{resourceId}")
    public ResponseEntity<List<SavedSimulationResponse>> listResourceSimulations(@PathVariable Long resourceId) {
        return ResponseEntity.ok(recoveryService.listForResource(resourceId).stream().map(this::toSim).toList());
    }

    @PostMapping("/recovery-simulations")
    public ResponseEntity<RecoverySimulationService.SimulationResult> runSimulation(
            @RequestBody RecoverySimulationService.SimulationRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(recoveryService.simulateAndPersist(request, actor.username(), actor.role()));
    }

    @PostMapping("/recovery-simulations/compare")
    public ResponseEntity<List<RecoverySimulationService.SimulationResult>> compareSimulations(
            @RequestBody List<RecoverySimulationService.SimulationRequest> requests
    ) {
        return ResponseEntity.ok(recoveryService.compareScenarios(requests));
    }

    // --- Crisis prevention window (rule-based only — NOT ML forecasts) ---
    @GetMapping("/crisis-windows")
    public ResponseEntity<List<CrisisPreventionService.CrisisWindowResult>> getAllCrisisWindows() {
        return ResponseEntity.ok(crisisService.computeAllCrisisWindows());
    }

    @GetMapping("/crisis-windows/{resourceId}")
    public ResponseEntity<CrisisPreventionService.CrisisWindowResult> getCrisisWindow(@PathVariable Long resourceId) {
        return ResponseEntity.ok(crisisService.computeForResource(resourceId));
    }

    // --- Intra-hospital redistribution workflow ---
    @GetMapping("/redistributions")
    public ResponseEntity<List<RedistributionResponse>> listRedistributions(
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(redistributionService.listAll(status).stream().map(this::toRedist).toList());
    }

    @PostMapping("/redistributions/propose")
    public ResponseEntity<RedistributionResponse> proposeRedistribution(
            @RequestBody RedistributionService.ProposeRedistributionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toRedist(redistributionService.propose(request, actor.username(), actor.role())));
    }

    @PostMapping("/redistributions/{id}/approve")
    public ResponseEntity<RedistributionResponse> approveRedistribution(
            @PathVariable Long id,
            @RequestBody RedistributionService.ReviewDecisionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toRedist(redistributionService.decide(id, true, request.remarks(), actor.username(), actor.role())));
    }

    @PostMapping("/redistributions/{id}/reject")
    public ResponseEntity<RedistributionResponse> rejectRedistribution(
            @PathVariable Long id,
            @RequestBody RedistributionService.ReviewDecisionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toRedist(redistributionService.decide(id, false, request.remarks(), actor.username(), actor.role())));
    }

    // --- Unified allocation recommendations ---
    @GetMapping("/recommendations")
    public ResponseEntity<List<RecommendationResponse>> listRecommendations(
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(recommendationService.listAll(status).stream().map(this::toRec).toList());
    }

    @PostMapping("/recommendations/generate")
    public ResponseEntity<List<RecommendationResponse>> generateRecommendations(
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(recommendationService
                .generateDeterministicRecommendations(actor.username(), actor.role())
                .stream().map(this::toRec).toList());
    }

    @PostMapping("/recommendations/{id}/approve")
    public ResponseEntity<RecommendationResponse> approveRecommendation(
            @PathVariable Long id,
            @RequestBody RedistributionService.ReviewDecisionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toRec(recommendationService.decide(id, "APPROVED", request.remarks(), actor.username(), actor.role())));
    }

    @PostMapping("/recommendations/{id}/reject")
    public ResponseEntity<RecommendationResponse> rejectRecommendation(
            @PathVariable Long id,
            @RequestBody RedistributionService.ReviewDecisionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toRec(recommendationService.decide(id, "REJECTED", request.remarks(), actor.username(), actor.role())));
    }

    @PostMapping("/recommendations/{id}/dismiss")
    public ResponseEntity<RecommendationResponse> dismissRecommendation(
            @PathVariable Long id,
            @RequestBody RedistributionService.ReviewDecisionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toRec(recommendationService.decide(id, "DISMISSED", request.remarks(), actor.username(), actor.role())));
    }

    private DependencyResponse toDep(ResourceDependency d) {
        return new DependencyResponse(
                d.getId(),
                d.getSourceResource().getId(), d.getSourceResource().getResourceCode(),
                d.getSourceResource().getResourceName(), d.getSourceResource().getUnitOfMeasurement(),
                d.getRequiredResource().getId(), d.getRequiredResource().getResourceCode(),
                d.getRequiredResource().getResourceName(), d.getRequiredResource().getUnitOfMeasurement(),
                d.getDependencyType(), d.getRequiredPerSourceUnit(), d.getRatioUnitDescription(),
                d.getRatioBasisNote(), d.getClinicallyVerifiedBy(), d.getClinicallyVerifiedAt(),
                d.getActive(), d.getCreatedBy(), d.getCreatedAt(), d.getUpdatedAt()
        );
    }

    private SavedSimulationResponse toSim(RecoverySimulation s) {
        return new SavedSimulationResponse(
                s.getId(), s.getResource().getId(), s.getResource().getResourceCode(),
                s.getResource().getResourceName(), s.getAssetClass().name(),
                s.getScenarioType().name(), s.getScenarioLabel(), s.getUnitOfMeasurement(),
                s.getHorizonDays(), s.getRecoveryStatus().name(), s.getRecoveryDay(),
                s.getThresholdBreachDay(), s.getProjectedClosingQuantity(), s.getSafetyTargetQuantity(),
                s.getDataStatus().name(), s.getDataBasis(), s.getExplanation(),
                s.getAssumptionsJson(), s.getSeriesJson(), s.getCreatedBy(), s.getCreatedAt()
        );
    }

    private RedistributionResponse toRedist(RedistributionRecommendation r) {
        return new RedistributionResponse(
                r.getId(),
                r.getSourceResource().getId(), r.getSourceResource().getResourceCode(),
                r.getSourceResource().getResourceName(), r.getSourceDepartmentCode(),
                r.getDestinationResource().getId(), r.getDestinationResource().getResourceCode(),
                r.getDestinationResource().getResourceName(), r.getDestinationDepartmentCode(),
                r.getUnitOfMeasurement(), r.getProposedQuantity(),
                r.getSourceAvailableBefore(), r.getSourceSafetyReserve(), r.getSourceAvailableAfter(),
                r.getDestinationAvailableBefore(), r.getDestinationAvailableAfter(), r.getDestinationShortageGap(),
                r.getCompatibilityVerified(), r.getStaffingConstraintStatus(), r.getEquipmentConstraintStatus(),
                r.getEvidenceJson(), r.getAssumptionsText(), r.getExplanation(),
                r.getApprovalStatus(), r.getCreatedBy(), r.getCreatedAt(),
                r.getReviewedBy(), r.getReviewedRole(), r.getReviewedAt(), r.getReviewRemarks()
        );
    }

    public record DemonstrationEvaluationActionRequest(
            String actionType,
            String remarks
    ) {
    }

    @PostMapping("/demonstration/evaluations/{resourceId}/review")
    public ResponseEntity<DemonstrationAnalyticsService.DemonstrationAlertCondition> reviewDemoEvaluation(
            @PathVariable Long resourceId,
            @RequestBody DemonstrationEvaluationActionRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        var actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(demonstrationService.recordDemonstrationEvaluationAction(
                resourceId,
                request == null ? null : request.actionType(),
                request == null ? null : request.remarks(),
                actor.username(),
                actor.role()
        ));
    }

    private RecommendationResponse toRec(AllocationRecommendation r) {
        return new RecommendationResponse(
                r.getId(), r.getResource().getId(), r.getResource().getResourceCode(),
                r.getResource().getResourceName(), r.getDepartmentCode(),
                r.getRecommendationType(), r.getPriority(), r.getPriorityScore(),
                r.getReason(), r.getEvidenceJson(), r.getAssumptionsText(),
                r.getSuggestedAction(), r.getDataBasis(), r.getApprovalStatus(),
                r.getCreatedBy(), r.getCreatedAt(),
                r.getReviewedBy(), r.getReviewedRole(), r.getReviewedAt(), r.getReviewRemarks()
        );
    }
}
