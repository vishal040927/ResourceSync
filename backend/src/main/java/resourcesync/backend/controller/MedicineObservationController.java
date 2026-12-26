package resourcesync.backend.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.AssetCurrentSummary;
import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.MedicineBatchMovement;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.AssetCurrentSummaryRepository;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.MedicineBatchMovementRepository;
import resourcesync.backend.service.MedicineObservationService;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/medicine-observations")
@CrossOrigin(origins = "http://localhost:5173")
public class MedicineObservationController {

    public record MedicineObservationResponse(
            Long id,
            Long resourceId,
            String resourceCode,
            String resourceName,
            LocalDate observationDate,
            String unitOfMeasurement,
            Double openingStock,
            Double replenishmentReceived,
            Double quantityIssuedDispensed,
            Double consumptionQuantity,
            Double demandQuantity,
            Double unmetDemandQuantity,
            Double returnToStockQuantity,
            Double expiredQuantity,
            Double writeOffDamagedQuantity,
            Double auditAdjustmentSigned,
            String adjustmentRemarks,
            Double closingStock,
            Boolean stockoutFlag,
            Double supplierOrderPlacedQty,
            LocalDate expectedDeliveryDate,
            Double actualLeadTimeDays,
            String primaryBatchReference,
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

    private final MedicineObservationService medicineService;
    private final AssetDqAssessmentRepository dqRepository;
    private final AssetCurrentSummaryRepository summaryRepository;
    private final MedicineBatchMovementRepository batchMovementRepository;

    public MedicineObservationController(
            MedicineObservationService medicineService,
            AssetDqAssessmentRepository dqRepository,
            AssetCurrentSummaryRepository summaryRepository,
            MedicineBatchMovementRepository batchMovementRepository
    ) {
        this.medicineService = medicineService;
        this.dqRepository = dqRepository;
        this.summaryRepository = summaryRepository;
        this.batchMovementRepository = batchMovementRepository;
    }

    @PostMapping
    public ResponseEntity<MedicineObservationResponse> createManual(
            @RequestBody MedicineObservationService.MedicineObservationCommand cmd,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        MedicineDailyObservation saved = medicineService.createManualObservation(cmd, actor.username(), actor.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @GetMapping
    public ResponseEntity<List<MedicineObservationResponse>> list(
            @RequestParam(required = false) Long resourceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode
    ) {
        return ResponseEntity.ok(
                medicineService.getObservations(resourceId, startDate, endDate, status, datasetMode)
                        .stream().map(this::toResponse).toList()
        );
    }

    @GetMapping("/{id}/batches")
    public ResponseEntity<List<MedicineBatchMovement>> getBatches(@PathVariable Long id) {
        return ResponseEntity.ok(medicineService.getBatchesForObservation(id));
    }

    @GetMapping("/resource/{resourceId}/batches")
    public ResponseEntity<List<MedicineBatchMovement>> getResourceBatches(@PathVariable Long resourceId) {
        return ResponseEntity.ok(batchMovementRepository.findByResourceIdOrderByObservationDateDesc(resourceId));
    }

    @GetMapping("/summaries")
    public ResponseEntity<List<AssetCurrentSummary>> getSummaries() {
        return ResponseEntity.ok(summaryRepository.findAll().stream()
                .filter(s -> s.getAssetClass() == AssetClass.MEDICINE).toList());
    }

    private MedicineObservationResponse toResponse(MedicineDailyObservation m) {
        AssetDqAssessment dq = dqRepository
                .findByObservationTypeAndObservationId(AssetClass.MEDICINE, m.getId()).orElse(null);
        return new MedicineObservationResponse(
                m.getId(),
                m.getResource().getId(),
                m.getResource().getResourceCode(),
                m.getResource().getResourceName(),
                m.getObservationDate(),
                m.getUnitOfMeasurement(),
                m.getOpeningStock(),
                m.getReplenishmentReceived(),
                m.getQuantityIssuedDispensed(),
                m.getConsumptionQuantity(),
                m.getDemandQuantity(),
                m.getUnmetDemandQuantity(),
                m.getReturnToStockQuantity(),
                m.getExpiredQuantity(),
                m.getWriteOffDamagedQuantity(),
                m.getAuditAdjustmentSigned(),
                m.getAdjustmentRemarks(),
                m.getClosingStock(),
                m.getStockoutFlag(),
                m.getSupplierOrderPlacedQty(),
                m.getExpectedDeliveryDate(),
                m.getActualLeadTimeDays(),
                m.getPrimaryBatchReference(),
                m.getDataReliability(),
                m.getDataSource(),
                m.getRemarks(),
                m.getImportBatch() == null ? null : m.getImportBatch().getId(),
                m.getVerificationStatus(),
                m.getVerifiedBy(),
                m.getVerifiedAt(),
                m.getRejectionReasonCode(),
                m.getVerificationRemarks(),
                m.getRecordedAt(),
                dq == null ? null : dq.getQualityScore(),
                dq == null ? null : dq.getQualityLevel().name()
        );
    }
}
