package resourcesync.backend.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.AssetCurrentSummary;
import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.AssetCurrentSummaryRepository;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.service.OxygenObservationService;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/oxygen-observations")
@CrossOrigin(origins = "http://localhost:5173")
public class OxygenObservationController {

    public record OxygenObservationResponse(
            Long id,
            Long resourceId,
            String resourceCode,
            String resourceName,
            LocalDate observationDate,
            String unitOfMeasurement,
            Double openingStock,
            Double replenishmentReceived,
            Double consumptionQuantity,
            Double demandQuantity,
            Double unmetDemandQuantity,
            Double lossQuantity,
            Double auditAdjustmentSigned,
            Double closingStock,
            Integer emptyCylindersOnHand,
            String flowUnit,
            Double avgFlowRate,
            Double peakFlowRate,
            Double uptimeHours,
            Double supplierOrderPlacedQty,
            LocalDate expectedDeliveryDate,
            Double actualLeadTimeDays,
            String dataReliability,
            String dataSource,
            String remarks,
            Long importBatchId,
            String verificationStatus,
            String verifiedBy,
            LocalDateTime verifiedAt,
            String rejectionReasonCode,
            String verificationRemarks,
            LocalDateTime recordedAt,
            Double dqScore,
            String dqLevel
    ) {}

    private final OxygenObservationService oxygenService;
    private final AssetDqAssessmentRepository dqRepository;
    private final AssetCurrentSummaryRepository summaryRepository;

    public OxygenObservationController(
            OxygenObservationService oxygenService,
            AssetDqAssessmentRepository dqRepository,
            AssetCurrentSummaryRepository summaryRepository
    ) {
        this.oxygenService = oxygenService;
        this.dqRepository = dqRepository;
        this.summaryRepository = summaryRepository;
    }

    @PostMapping
    public ResponseEntity<OxygenObservationResponse> createManual(
            @RequestBody OxygenObservationService.OxygenObservationCommand cmd,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        OxygenDailyObservation saved = oxygenService.createManualObservation(cmd, actor.username(), actor.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @GetMapping
    public ResponseEntity<List<OxygenObservationResponse>> list(
            @RequestParam(required = false) Long resourceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode
    ) {
        return ResponseEntity.ok(
                oxygenService.getObservations(resourceId, startDate, endDate, status, datasetMode)
                        .stream().map(this::toResponse).toList()
        );
    }

    @GetMapping("/summaries")
    public ResponseEntity<List<AssetCurrentSummary>> getSummaries() {
        return ResponseEntity.ok(summaryRepository.findAll().stream()
                .filter(s -> s.getAssetClass() == AssetClass.OXYGEN).toList());
    }

    private OxygenObservationResponse toResponse(OxygenDailyObservation o) {
        AssetDqAssessment dq = dqRepository
                .findByObservationTypeAndObservationId(AssetClass.OXYGEN, o.getId()).orElse(null);
        return new OxygenObservationResponse(
                o.getId(),
                o.getResource().getId(),
                o.getResource().getResourceCode(),
                o.getResource().getResourceName(),
                o.getObservationDate(),
                o.getUnitOfMeasurement(),
                o.getOpeningStock(),
                o.getReplenishmentReceived(),
                o.getConsumptionQuantity(),
                o.getDemandQuantity(),
                o.getUnmetDemandQuantity(),
                o.getLossQuantity(),
                o.getAuditAdjustmentSigned(),
                o.getClosingStock(),
                o.getEmptyCylindersOnHand(),
                o.getFlowUnit(),
                o.getAvgFlowRate(),
                o.getPeakFlowRate(),
                o.getUptimeHours(),
                o.getSupplierOrderPlacedQty(),
                o.getExpectedDeliveryDate(),
                o.getActualLeadTimeDays(),
                o.getDataReliability(),
                o.getDataSource(),
                o.getRemarks(),
                o.getImportBatch() == null ? null : o.getImportBatch().getId(),
                o.getVerificationStatus(),
                o.getVerifiedBy(),
                o.getVerifiedAt(),
                o.getRejectionReasonCode(),
                o.getVerificationRemarks(),
                o.getRecordedAt(),
                dq == null ? null : dq.getQualityScore(),
                dq == null ? null : dq.getQualityLevel().name()
        );
    }
}
