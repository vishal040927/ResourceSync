package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.AssetCurrentSummary;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.RejectionReasonCode;
import resourcesync.backend.repository.AssetCurrentSummaryRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
public class AssetVerificationService {

    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final ResourceCurrentStatusRepository currentStatusRepository;
    private final AssetCurrentSummaryRepository assetSummaryRepository;
    private final DataQualityAssessmentService legacyDqService;
    private final AssetDqV2Service dqV2Service;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public AssetVerificationService(
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            ResourceCurrentStatusRepository currentStatusRepository,
            AssetCurrentSummaryRepository assetSummaryRepository,
            DataQualityAssessmentService legacyDqService,
            AssetDqV2Service dqV2Service,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.currentStatusRepository = currentStatusRepository;
        this.assetSummaryRepository = assetSummaryRepository;
        this.legacyDqService = legacyDqService;
        this.dqV2Service = dqV2Service;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public Object approve(
            AssetClass assetClass,
            Long observationId,
            String remarks,
            String actorUsername,
            String actorRole
    ) {
        if (actorUsername == null || actorUsername.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated actor identity is required");
        }
        String normRemarks = blankToNull(remarks);
        if (normRemarks != null && normRemarks.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Verification remarks cannot exceed 500 characters");
        }

        return switch (assetClass) {
            case BED -> approveBed(observationId, normRemarks, actorUsername.trim(), actorRole);
            case OXYGEN -> approveOxygen(observationId, normRemarks, actorUsername.trim(), actorRole);
            case MEDICINE -> approveMedicine(observationId, normRemarks, actorUsername.trim(), actorRole);
        };
    }

    @Transactional
    public Object reject(
            AssetClass assetClass,
            Long observationId,
            RejectionReasonCode reasonCode,
            String remarks,
            String actorUsername,
            String actorRole
    ) {
        if (actorUsername == null || actorUsername.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated actor identity is required");
        }
        if (reasonCode == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A structured rejectionReasonCode is required");
        }
        if (remarks == null || remarks.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A rejection reason is required");
        }
        if (remarks.trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Verification remarks cannot exceed 500 characters");
        }

        return switch (assetClass) {
            case BED -> rejectBed(observationId, reasonCode, remarks.trim(), actorUsername.trim(), actorRole);
            case OXYGEN -> rejectOxygen(observationId, reasonCode, remarks.trim(), actorUsername.trim(), actorRole);
            case MEDICINE -> rejectMedicine(observationId, reasonCode, remarks.trim(), actorUsername.trim(), actorRole);
        };
    }

    private ResourceDailySnapshot approveBed(Long id, String remarks, String actor, String role) {
        ResourceDailySnapshot snapshot = bedSnapshotRepository
                .findForVerification(id, ResourceDailySnapshot.GENUINE_HOSPITAL)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Genuine bed snapshot not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(snapshot.getResource());
        if (!ResourceDailySnapshot.PENDING.equals(snapshot.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING observations can be approved");
        }
        if (Boolean.TRUE.equals(snapshot.getQuarantined())
                || Boolean.TRUE.equals(snapshot.getResource().getQuarantined())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot approve a quarantined record with unverified or synthetic provenance");
        }

        snapshot.setVerificationStatus(ResourceDailySnapshot.APPROVED);
        snapshot.setDataReliability("CONFIRMED");
        snapshot.setVerifiedBy(actor);
        snapshot.setVerifiedAt(LocalDateTime.now());
        snapshot.setVerificationRemarks(remarks);
        snapshot.setRejectionReasonCode(null);
        ResourceDailySnapshot saved = bedSnapshotRepository.saveAndFlush(snapshot);

        legacyDqService.assessSnapshot(saved.getId());
        dqV2Service.assessBedSnapshot(saved);

        if (LocalDate.now().equals(saved.getSnapshotDate())) {
            var current = currentStatusRepository.findByResourceId(saved.getResource().getId()).orElse(null);
            boolean newerExists = current != null && current.getLastUpdatedAt() != null
                    && saved.getRecordedAt() != null
                    && current.getLastUpdatedAt().isAfter(saved.getRecordedAt());
            if (!newerExists) {
                if (current == null) {
                    current = new resourcesync.backend.entity.ResourceCurrentStatus();
                    current.setResource(saved.getResource());
                }
                current.setTotalQuantity(saved.getTotalQuantity());
                current.setAvailableQuantity(saved.getAvailableQuantity());
                current.setInUseQuantity(saved.getInUseQuantity());
                current.setUnavailableQuantity(saved.getUnavailableQuantity());
                current.setAvailabilityStatus(saved.getAvailabilityStatus());
                current.setDataReliability(saved.getDataReliability());
                current.setDataSource(saved.getDataSource());
                current.setRemarks(saved.getRemarks());
                current.setSourceSnapshotId(saved.getId());
                current.setAsOfDate(saved.getSnapshotDate());
                current.setVerifiedBy(actor);
                currentStatusRepository.saveAndFlush(current);
            }
        }

        auditEventService.recordEvent("BED_SNAPSHOT", saved.getId(), "APPROVED",
                "PENDING", "APPROVED", actor, role, null, remarks, null);
        return saved;
    }

    private ResourceDailySnapshot rejectBed(Long id, RejectionReasonCode reasonCode, String remarks, String actor, String role) {
        ResourceDailySnapshot snapshot = bedSnapshotRepository
                .findForVerification(id, ResourceDailySnapshot.GENUINE_HOSPITAL)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Genuine bed snapshot not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(snapshot.getResource());
        if (!ResourceDailySnapshot.PENDING.equals(snapshot.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING observations can be rejected");
        }
        snapshot.setVerificationStatus(ResourceDailySnapshot.REJECTED);
        snapshot.setVerifiedBy(actor);
        snapshot.setVerifiedAt(LocalDateTime.now());
        snapshot.setRejectionReasonCode(reasonCode.name());
        snapshot.setVerificationRemarks(remarks);
        ResourceDailySnapshot saved = bedSnapshotRepository.saveAndFlush(snapshot);

        auditEventService.recordEvent("BED_SNAPSHOT", saved.getId(), "REJECTED",
                "PENDING", "REJECTED", actor, role, reasonCode.name(), remarks, null);
        return saved;
    }

    private OxygenDailyObservation approveOxygen(Long id, String remarks, String actor, String role) {
        OxygenDailyObservation obs = oxygenRepository
                .findForVerification(id, OxygenDailyObservation.GENUINE_HOSPITAL)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Oxygen observation not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(obs.getResource());
        if (!OxygenDailyObservation.PENDING.equals(obs.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING oxygen observations can be approved");
        }
        if (Boolean.TRUE.equals(obs.getResource().getQuarantined())
                || obs.getResource().getProvenanceStatus() == resourcesync.backend.enums.ProvenanceStatus.CONFIRMED_SYNTHETIC
                || obs.getResource().getProvenanceStatus() == resourcesync.backend.enums.ProvenanceStatus.UNKNOWN_PROVENANCE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot approve an observation for a quarantined resource pending provenance verification");
        }
        obs.setVerificationStatus(OxygenDailyObservation.APPROVED);
        obs.setDataReliability("CONFIRMED");
        obs.setVerifiedBy(actor);
        obs.setVerifiedAt(LocalDateTime.now());
        obs.setRejectionReasonCode(null);
        obs.setVerificationRemarks(remarks);
        OxygenDailyObservation saved = oxygenRepository.saveAndFlush(obs);

        dqV2Service.assessOxygenObservation(saved);

        if (LocalDate.now().equals(saved.getObservationDate())) {
            AssetCurrentSummary summary = assetSummaryRepository.findById(saved.getResource().getId())
                    .orElseGet(AssetCurrentSummary::new);
            summary.setResourceId(saved.getResource().getId());
            summary.setAssetClass(AssetClass.OXYGEN);
            summary.setUnitOfMeasurement(saved.getUnitOfMeasurement());
            summary.setAsOfDate(saved.getObservationDate());
            summary.setSourceObservationId(saved.getId());
            summary.setVerifiedBy(actor);
            summary.setClosingStock(saved.getClosingStock());
            summary.setLatestFlowRate(saved.getAvgFlowRate());
            summary.setFlowUnit(saved.getFlowUnit());
            summary.setUptimeHours(saved.getUptimeHours());
            summary.setStockoutFlag(saved.getClosingStock() != null && saved.getClosingStock() <= 0.0);
            summary.setDataReliability(saved.getDataReliability());
            summary.setDataSource(saved.getDataSource());
            assetSummaryRepository.saveAndFlush(summary);
        }

        auditEventService.recordEvent("OXYGEN_OBSERVATION", saved.getId(), "APPROVED",
                "PENDING", "APPROVED", actor, role, null, remarks, null);
        return saved;
    }

    private OxygenDailyObservation rejectOxygen(Long id, RejectionReasonCode reasonCode, String remarks, String actor, String role) {
        OxygenDailyObservation obs = oxygenRepository
                .findForVerification(id, OxygenDailyObservation.GENUINE_HOSPITAL)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Oxygen observation not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(obs.getResource());
        if (!OxygenDailyObservation.PENDING.equals(obs.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING oxygen observations can be rejected");
        }
        obs.setVerificationStatus(OxygenDailyObservation.REJECTED);
        obs.setVerifiedBy(actor);
        obs.setVerifiedAt(LocalDateTime.now());
        obs.setRejectionReasonCode(reasonCode.name());
        obs.setVerificationRemarks(remarks);
        OxygenDailyObservation saved = oxygenRepository.saveAndFlush(obs);

        auditEventService.recordEvent("OXYGEN_OBSERVATION", saved.getId(), "REJECTED",
                "PENDING", "REJECTED", actor, role, reasonCode.name(), remarks, null);
        return saved;
    }

    private MedicineDailyObservation approveMedicine(Long id, String remarks, String actor, String role) {
        MedicineDailyObservation obs = medicineRepository
                .findForVerification(id, MedicineDailyObservation.GENUINE_HOSPITAL)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicine observation not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(obs.getResource());
        if (!MedicineDailyObservation.PENDING.equals(obs.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING medicine observations can be approved");
        }
        if (Boolean.TRUE.equals(obs.getResource().getQuarantined())
                || obs.getResource().getProvenanceStatus() == resourcesync.backend.enums.ProvenanceStatus.CONFIRMED_SYNTHETIC
                || obs.getResource().getProvenanceStatus() == resourcesync.backend.enums.ProvenanceStatus.UNKNOWN_PROVENANCE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot approve an observation for a quarantined resource pending provenance verification");
        }
        obs.setVerificationStatus(MedicineDailyObservation.APPROVED);
        obs.setDataReliability("CONFIRMED");
        obs.setVerifiedBy(actor);
        obs.setVerifiedAt(LocalDateTime.now());
        obs.setRejectionReasonCode(null);
        obs.setVerificationRemarks(remarks);
        MedicineDailyObservation saved = medicineRepository.saveAndFlush(obs);

        dqV2Service.assessMedicineObservation(saved);

        if (LocalDate.now().equals(saved.getObservationDate())) {
            AssetCurrentSummary summary = assetSummaryRepository.findById(saved.getResource().getId())
                    .orElseGet(AssetCurrentSummary::new);
            summary.setResourceId(saved.getResource().getId());
            summary.setAssetClass(AssetClass.MEDICINE);
            summary.setUnitOfMeasurement(saved.getUnitOfMeasurement());
            summary.setAsOfDate(saved.getObservationDate());
            summary.setSourceObservationId(saved.getId());
            summary.setVerifiedBy(actor);
            summary.setClosingStock(saved.getClosingStock());
            summary.setLatestFlowRate(null);
            summary.setFlowUnit(null);
            summary.setUptimeHours(null);
            summary.setStockoutFlag(saved.getStockoutFlag());
            summary.setDataReliability(saved.getDataReliability());
            summary.setDataSource(saved.getDataSource());
            assetSummaryRepository.saveAndFlush(summary);
        }

        auditEventService.recordEvent("MEDICINE_OBSERVATION", saved.getId(), "APPROVED",
                "PENDING", "APPROVED", actor, role, null, remarks, null);
        return saved;
    }

    private MedicineDailyObservation rejectMedicine(Long id, RejectionReasonCode reasonCode, String remarks, String actor, String role) {
        MedicineDailyObservation obs = medicineRepository
                .findForVerification(id, MedicineDailyObservation.GENUINE_HOSPITAL)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicine observation not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(obs.getResource());
        if (!MedicineDailyObservation.PENDING.equals(obs.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only PENDING medicine observations can be rejected");
        }
        obs.setVerificationStatus(MedicineDailyObservation.REJECTED);
        obs.setVerifiedBy(actor);
        obs.setVerifiedAt(LocalDateTime.now());
        obs.setRejectionReasonCode(reasonCode.name());
        obs.setVerificationRemarks(remarks);
        MedicineDailyObservation saved = medicineRepository.saveAndFlush(obs);

        auditEventService.recordEvent("MEDICINE_OBSERVATION", saved.getId(), "REJECTED",
                "PENDING", "REJECTED", actor, role, reasonCode.name(), remarks, null);
        return saved;
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
