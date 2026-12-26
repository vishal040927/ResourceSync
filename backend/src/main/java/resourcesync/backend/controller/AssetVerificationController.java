package resourcesync.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.RejectionReasonCode;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.service.AssetVerificationService;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/observation-verification")
@CrossOrigin(origins = "http://localhost:5173")
public class AssetVerificationController {

    public record ApproveRequest(String verificationRemarks) {}
    public record RejectRequest(RejectionReasonCode rejectionReasonCode, String verificationRemarks) {}

    public record UnifiedQueueItem(
            AssetClass assetClass,
            Long id,
            Long resourceId,
            String resourceCode,
            String resourceName,
            String unitOfMeasurement,
            LocalDate observationDate,
            String dataSource,
            String dataReliability,
            Long importBatchId,
            String verificationStatus,
            String verifiedBy,
            LocalDateTime verifiedAt,
            String rejectionReasonCode,
            String verificationRemarks,
            LocalDateTime recordedAt,
            Double dqScore,
            String dqLevel,
            String dqVersion,
            String summaryLine,
            String provenanceStatus,
            Boolean quarantined,
            String provenanceNotes
    ) {}

    private final AssetVerificationService verificationService;
    private final ResourceDailySnapshotRepository bedRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final AssetDqAssessmentRepository dqV2Repository;
    private final DataQualityAssessmentRepository legacyDqRepository;

    public AssetVerificationController(
            AssetVerificationService verificationService,
            ResourceDailySnapshotRepository bedRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            AssetDqAssessmentRepository dqV2Repository,
            DataQualityAssessmentRepository legacyDqRepository
    ) {
        this.verificationService = verificationService;
        this.bedRepository = bedRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.dqV2Repository = dqV2Repository;
        this.legacyDqRepository = legacyDqRepository;
    }

    @GetMapping("/queue")
    public ResponseEntity<List<UnifiedQueueItem>> getQueue(
            @RequestParam(defaultValue = "PENDING") String status
    ) {
        String norm = status.trim().toUpperCase();
        List<UnifiedQueueItem> items = new ArrayList<>();

        for (ResourceDailySnapshot b : bedRepository
                .findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(ResourceDailySnapshot.GENUINE_HOSPITAL, norm)) {
            AssetDqAssessment v2 = dqV2Repository.findByObservationTypeAndObservationId(AssetClass.BED, b.getId()).orElse(null);
            DataQualityAssessment v1 = v2 == null ? legacyDqRepository.findBySnapshotId(b.getId()).orElse(null) : null;
            items.add(new UnifiedQueueItem(
                    AssetClass.BED, b.getId(), b.getResource().getId(), b.getResource().getResourceCode(),
                    b.getResource().getResourceName(), b.getResource().getUnitOfMeasurement(),
                    b.getSnapshotDate(), b.getDataSource(), b.getDataReliability(),
                    b.getImportBatch() == null ? null : b.getImportBatch().getId(),
                    b.getVerificationStatus(), b.getVerifiedBy(), b.getVerifiedAt(),
                    b.getRejectionReasonCode(), b.getVerificationRemarks(), b.getRecordedAt(),
                    v2 != null ? v2.getQualityScore() : (v1 != null ? v1.getQualityScore() : null),
                    v2 != null ? v2.getQualityLevel().name() : (v1 != null ? v1.getQualityLevel().name() : null),
                    v2 != null ? v2.getAssessmentVersion() : (v1 != null ? v1.getAssessmentVersion() : null),
                    "Total " + b.getTotalQuantity() + " | Avail " + b.getAvailableQuantity()
                            + " | InUse " + b.getInUseQuantity() + " | Unavail " + b.getUnavailableQuantity(),
                    b.getProvenanceStatus() == null ? null : b.getProvenanceStatus().name(),
                    Boolean.TRUE.equals(b.getQuarantined()) || Boolean.TRUE.equals(b.getResource().getQuarantined()),
                    b.getProvenanceNotes()
            ));
        }

        for (OxygenDailyObservation o : oxygenRepository
                .findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(OxygenDailyObservation.GENUINE_HOSPITAL, norm)) {
            AssetDqAssessment v2 = dqV2Repository.findByObservationTypeAndObservationId(AssetClass.OXYGEN, o.getId()).orElse(null);
            String summary = o.getClosingStock() != null
                    ? "Open " + o.getOpeningStock() + " | +Repl " + o.getReplenishmentReceived()
                            + " | -Cons " + o.getConsumptionQuantity() + " | Close " + o.getClosingStock()
                    : "AvgFlow " + o.getAvgFlowRate() + " " + o.getFlowUnit() + " | Uptime " + o.getUptimeHours() + "h";
            items.add(new UnifiedQueueItem(
                    AssetClass.OXYGEN, o.getId(), o.getResource().getId(), o.getResource().getResourceCode(),
                    o.getResource().getResourceName(), o.getUnitOfMeasurement(),
                    o.getObservationDate(), o.getDataSource(), o.getDataReliability(),
                    o.getImportBatch() == null ? null : o.getImportBatch().getId(),
                    o.getVerificationStatus(), o.getVerifiedBy(), o.getVerifiedAt(),
                    o.getRejectionReasonCode(), o.getVerificationRemarks(), o.getRecordedAt(),
                    v2 != null ? v2.getQualityScore() : null,
                    v2 != null ? v2.getQualityLevel().name() : null,
                    v2 != null ? v2.getAssessmentVersion() : null,
                    summary,
                    null,
                    Boolean.TRUE.equals(o.getResource().getQuarantined()),
                    null
            ));
        }

        for (MedicineDailyObservation m : medicineRepository
                .findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(MedicineDailyObservation.GENUINE_HOSPITAL, norm)) {
            AssetDqAssessment v2 = dqV2Repository.findByObservationTypeAndObservationId(AssetClass.MEDICINE, m.getId()).orElse(null);
            String summary = "Open " + m.getOpeningStock() + " | +Rec " + m.getReplenishmentReceived()
                    + " | -Iss " + m.getQuantityIssuedDispensed() + " | Close " + m.getClosingStock()
                    + (Boolean.TRUE.equals(m.getStockoutFlag()) ? " | STOCKOUT" : "");
            items.add(new UnifiedQueueItem(
                    AssetClass.MEDICINE, m.getId(), m.getResource().getId(), m.getResource().getResourceCode(),
                    m.getResource().getResourceName(), m.getUnitOfMeasurement(),
                    m.getObservationDate(), m.getDataSource(), m.getDataReliability(),
                    m.getImportBatch() == null ? null : m.getImportBatch().getId(),
                    m.getVerificationStatus(), m.getVerifiedBy(), m.getVerifiedAt(),
                    m.getRejectionReasonCode(), m.getVerificationRemarks(), m.getRecordedAt(),
                    v2 != null ? v2.getQualityScore() : null,
                    v2 != null ? v2.getQualityLevel().name() : null,
                    v2 != null ? v2.getAssessmentVersion() : null,
                    summary,
                    null,
                    Boolean.TRUE.equals(m.getResource().getQuarantined()),
                    null
            ));
        }

        items.sort(Comparator.comparing(UnifiedQueueItem::recordedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return ResponseEntity.ok(items);
    }

    @PostMapping("/{assetClass}/{id}/approve")
    public ResponseEntity<Map<String, Object>> approve(
            @PathVariable AssetClass assetClass,
            @PathVariable Long id,
            @RequestBody(required = false) ApproveRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        verificationService.approve(assetClass, id,
                request == null ? null : request.verificationRemarks(),
                actor.username(), actor.role());
        return ResponseEntity.ok(Map.of(
                "assetClass", assetClass.name(),
                "id", id,
                "status", "APPROVED",
                "verifiedBy", actor.username()
        ));
    }

    @PostMapping("/{assetClass}/{id}/reject")
    public ResponseEntity<Map<String, Object>> reject(
            @PathVariable AssetClass assetClass,
            @PathVariable Long id,
            @RequestBody RejectRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        verificationService.reject(assetClass, id,
                request.rejectionReasonCode(),
                request.verificationRemarks(),
                actor.username(), actor.role());
        return ResponseEntity.ok(Map.of(
                "assetClass", assetClass.name(),
                "id", id,
                "status", "REJECTED",
                "verifiedBy", actor.username(),
                "rejectionReasonCode", request.rejectionReasonCode().name()
        ));
    }
}
