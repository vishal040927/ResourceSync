package resourcesync.backend.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.dto.request.SnapshotVerificationRequest;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.RejectionReasonCode;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@Transactional
public class SnapshotVerificationService {

    private final ResourceDailySnapshotRepository snapshotRepository;
    private final ResourceCurrentStatusRepository statusRepository;
    private final DataQualityAssessmentService dataQualityAssessmentService;
    private AssetDqV2Service assetDqV2Service;
    private AuditEventService auditEventService;
    private SingleHospitalGuard singleHospitalGuard;

    // Preserved constructor for existing unit tests.
    public SnapshotVerificationService(
            ResourceDailySnapshotRepository snapshotRepository,
            ResourceCurrentStatusRepository statusRepository,
            DataQualityAssessmentService dataQualityAssessmentService
    ) {
        this.snapshotRepository = snapshotRepository;
        this.statusRepository = statusRepository;
        this.dataQualityAssessmentService = dataQualityAssessmentService;
    }

    @Autowired(required = false)
    public void setPhase7Dependencies(
            AssetDqV2Service assetDqV2Service,
            AuditEventService auditEventService,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.assetDqV2Service = assetDqV2Service;
        this.auditEventService = auditEventService;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    public ResourceDailySnapshot approveSnapshot(
            Long snapshotId,
            SnapshotVerificationRequest request
    ) {
        String actor = (request != null && request.getVerifiedBy() != null && !request.getVerifiedBy().isBlank())
                ? request.getVerifiedBy().trim()
                : "";
        return approveSnapshot(snapshotId, request, actor, "SYSTEM");
    }

    public ResourceDailySnapshot approveSnapshot(
            Long snapshotId,
            SnapshotVerificationRequest request,
            String authoritativeActor,
            String actorRole
    ) {
        String actor = requireActor(authoritativeActor);
        validateRemarks(request);

        ResourceDailySnapshot snapshot = getPendingGenuineSnapshot(snapshotId);
        if (singleHospitalGuard != null) {
            singleHospitalGuard.verifyResourceBelongsToActiveHospital(snapshot.getResource());
        }
        if (Boolean.TRUE.equals(snapshot.getQuarantined())
                || (snapshot.getResource() != null && Boolean.TRUE.equals(snapshot.getResource().getQuarantined()))) {
            throw new IllegalArgumentException(
                    "Cannot approve a quarantined record with unverified or synthetic provenance"
            );
        }

        snapshot.setVerificationStatus(ResourceDailySnapshot.APPROVED);
        snapshot.setDataReliability("CONFIRMED");
        snapshot.setVerifiedBy(actor);
        snapshot.setVerifiedAt(LocalDateTime.now());
        snapshot.setRejectionReasonCode(null);
        snapshot.setVerificationRemarks(
                request == null ? null : normalizeRemarks(request.getVerificationRemarks())
        );

        ResourceDailySnapshot savedSnapshot = snapshotRepository.saveAndFlush(snapshot);

        dataQualityAssessmentService.assessSnapshot(savedSnapshot.getId());
        if (assetDqV2Service != null) {
            assetDqV2Service.assessBedSnapshot(savedSnapshot);
        }

        updateCurrentStatusIfCurrent(savedSnapshot, actor);

        if (auditEventService != null) {
            auditEventService.recordEvent(
                    "BED_SNAPSHOT", savedSnapshot.getId(), "APPROVED",
                    ResourceDailySnapshot.PENDING, ResourceDailySnapshot.APPROVED,
                    actor, actorRole, null, savedSnapshot.getVerificationRemarks(), null
            );
        }
        return savedSnapshot;
    }

    private void updateCurrentStatusIfCurrent(ResourceDailySnapshot snapshot, String verifiedBy) {
        if (snapshot.getSnapshotDate() == null
                || !snapshot.getSnapshotDate().equals(LocalDate.now())) {
            return;
        }
        if (snapshot.getResource() == null || snapshot.getResource().getId() == null) {
            throw new IllegalArgumentException("Approved observation has no valid resource");
        }

        ResourceCurrentStatus currentStatus =
                statusRepository.findByResourceId(snapshot.getResource().getId()).orElse(null);

        if (currentStatus != null
                && currentStatus.getLastUpdatedAt() != null
                && snapshot.getRecordedAt() != null
                && currentStatus.getLastUpdatedAt().isAfter(snapshot.getRecordedAt())) {
            return;
        }

        if (currentStatus == null) {
            currentStatus = new ResourceCurrentStatus();
            currentStatus.setResource(snapshot.getResource());
        }

        currentStatus.setTotalQuantity(snapshot.getTotalQuantity());
        currentStatus.setAvailableQuantity(snapshot.getAvailableQuantity());
        currentStatus.setInUseQuantity(snapshot.getInUseQuantity());
        currentStatus.setUnavailableQuantity(snapshot.getUnavailableQuantity());
        currentStatus.setAvailabilityStatus(snapshot.getAvailabilityStatus());
        currentStatus.setDataReliability(snapshot.getDataReliability());
        currentStatus.setDataSource(snapshot.getDataSource());
        currentStatus.setRemarks(snapshot.getRemarks());
        currentStatus.setSourceSnapshotId(snapshot.getId());
        currentStatus.setAsOfDate(snapshot.getSnapshotDate());
        currentStatus.setVerifiedBy(verifiedBy);

        statusRepository.saveAndFlush(currentStatus);
    }

    public ResourceDailySnapshot rejectSnapshot(
            Long snapshotId,
            SnapshotVerificationRequest request
    ) {
        String actor = (request != null && request.getVerifiedBy() != null && !request.getVerifiedBy().isBlank())
                ? request.getVerifiedBy().trim()
                : "";
        return rejectSnapshot(snapshotId, request, actor, "SYSTEM");
    }

    public ResourceDailySnapshot rejectSnapshot(
            Long snapshotId,
            SnapshotVerificationRequest request,
            String authoritativeActor,
            String actorRole
    ) {
        String actor = requireActor(authoritativeActor);
        validateRemarks(request);

        if (request == null || request.getVerificationRemarks() == null
                || request.getVerificationRemarks().isBlank()) {
            throw new IllegalArgumentException("A rejection reason is required");
        }

        RejectionReasonCode reasonCode = request.getRejectionReasonCode() != null
                ? request.getRejectionReasonCode()
                : RejectionReasonCode.OTHER;

        ResourceDailySnapshot snapshot = getPendingGenuineSnapshot(snapshotId);
        if (singleHospitalGuard != null) {
            singleHospitalGuard.verifyResourceBelongsToActiveHospital(snapshot.getResource());
        }

        snapshot.setVerificationStatus(ResourceDailySnapshot.REJECTED);
        snapshot.setVerifiedBy(actor);
        snapshot.setVerifiedAt(LocalDateTime.now());
        snapshot.setRejectionReasonCode(reasonCode.name());
        snapshot.setVerificationRemarks(request.getVerificationRemarks().trim());

        ResourceDailySnapshot saved = snapshotRepository.saveAndFlush(snapshot);
        if (auditEventService != null) {
            auditEventService.recordEvent(
                    "BED_SNAPSHOT", saved.getId(), "REJECTED",
                    ResourceDailySnapshot.PENDING, ResourceDailySnapshot.REJECTED,
                    actor, actorRole, reasonCode.name(), saved.getVerificationRemarks(), null
            );
        }
        return saved;
    }

    private ResourceDailySnapshot getPendingGenuineSnapshot(Long snapshotId) {
        if (snapshotId == null || snapshotId <= 0) {
            throw new IllegalArgumentException("A valid snapshot ID is required");
        }

        ResourceDailySnapshot snapshot = snapshotRepository.findForVerification(
                snapshotId,
                ResourceDailySnapshot.GENUINE_HOSPITAL
        ).orElseThrow(() -> new IllegalArgumentException("Genuine hospital snapshot not found"));

        if (!ResourceDailySnapshot.PENDING.equals(snapshot.getVerificationStatus())) {
            throw new IllegalArgumentException("Only PENDING genuine observations can be verified");
        }
        return snapshot;
    }

    private String requireActor(String actor) {
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("Verifier name is required");
        }
        String trimmed = actor.trim();
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("Verifier name cannot exceed 100 characters");
        }
        return trimmed;
    }

    private void validateRemarks(SnapshotVerificationRequest request) {
        if (request != null && request.getVerificationRemarks() != null
                && request.getVerificationRemarks().length() > 500) {
            throw new IllegalArgumentException("Verification remarks cannot exceed 500 characters");
        }
    }

    private String normalizeRemarks(String remarks) {
        if (remarks == null || remarks.isBlank()) {
            return null;
        }
        return remarks.trim();
    }
}
