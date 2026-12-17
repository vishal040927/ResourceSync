
package resourcesync.backend.service;

import resourcesync.backend.dto.request.SnapshotVerificationRequest;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@Transactional
public class SnapshotVerificationService {

    private final ResourceDailySnapshotRepository snapshotRepository;
    private final DataQualityAssessmentService dataQualityAssessmentService;

    public SnapshotVerificationService(
            ResourceDailySnapshotRepository snapshotRepository,
            DataQualityAssessmentService dataQualityAssessmentService
    ) {
        this.snapshotRepository = snapshotRepository;
        this.dataQualityAssessmentService = dataQualityAssessmentService;
    }

    // ---------------------------------------------------------
    // APPROVE GENUINE OBSERVATION
    // ---------------------------------------------------------

    public ResourceDailySnapshot approveSnapshot(
            Long snapshotId,
            SnapshotVerificationRequest request
    ) {

        validateRequest(request);

        ResourceDailySnapshot snapshot =
                getPendingGenuineSnapshot(snapshotId);

        snapshot.setVerificationStatus(
                ResourceDailySnapshot.APPROVED
        );

        snapshot.setDataReliability("CONFIRMED");

        snapshot.setVerifiedBy(request.getVerifiedBy().trim());
        snapshot.setVerifiedAt(LocalDateTime.now());

        snapshot.setVerificationRemarks(
                normalizeRemarks(request.getVerificationRemarks())
        );

        ResourceDailySnapshot savedSnapshot =
                snapshotRepository.saveAndFlush(snapshot);

        // Recalculate quality using the updated CONFIRMED reliability.
        dataQualityAssessmentService.assessSnapshot(
                savedSnapshot.getId()
        );

        return savedSnapshot;
    }

    // ---------------------------------------------------------
    // REJECT GENUINE OBSERVATION
    // ---------------------------------------------------------

    public ResourceDailySnapshot rejectSnapshot(
            Long snapshotId,
            SnapshotVerificationRequest request
    ) {

        validateRequest(request);

        if (request.getVerificationRemarks() == null
                || request.getVerificationRemarks().isBlank()) {
            throw new IllegalArgumentException(
                    "A rejection reason is required"
            );
        }

        ResourceDailySnapshot snapshot =
                getPendingGenuineSnapshot(snapshotId);

        snapshot.setVerificationStatus(
                ResourceDailySnapshot.REJECTED
        );

        snapshot.setVerifiedBy(request.getVerifiedBy().trim());
        snapshot.setVerifiedAt(LocalDateTime.now());

        snapshot.setVerificationRemarks(
                request.getVerificationRemarks().trim()
        );

        // Keep the original reliability unchanged.
        // Rejected records must never become CONFIRMED.
        // Do not create a new quality assessment for rejected records.

        return snapshotRepository.saveAndFlush(snapshot);
    }

    // ---------------------------------------------------------
    // LOAD AND VALIDATE PENDING SNAPSHOT
    // ---------------------------------------------------------

    private ResourceDailySnapshot getPendingGenuineSnapshot(
            Long snapshotId
    ) {

        if (snapshotId == null || snapshotId <= 0) {
            throw new IllegalArgumentException(
                    "A valid snapshot ID is required"
            );
        }

        ResourceDailySnapshot snapshot =
                snapshotRepository.findForVerification(
                        snapshotId,
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                ).orElseThrow(() ->
                        new IllegalArgumentException(
                                "Genuine hospital snapshot not found"
                        ));

        if (!ResourceDailySnapshot.PENDING.equals(
                snapshot.getVerificationStatus())) {
            throw new IllegalArgumentException(
                    "Only PENDING genuine observations can be verified"
            );
        }

        return snapshot;
    }

    // ---------------------------------------------------------
    // REQUEST VALIDATION
    // ---------------------------------------------------------

    private void validateRequest(
            SnapshotVerificationRequest request
    ) {

        if (request == null) {
            throw new IllegalArgumentException(
                    "Verification request is required"
            );
        }

        if (request.getVerifiedBy() == null
                || request.getVerifiedBy().isBlank()) {
            throw new IllegalArgumentException(
                    "Verifier name is required"
            );
        }

        if (request.getVerifiedBy().trim().length() > 100) {
            throw new IllegalArgumentException(
                    "Verifier name cannot exceed 100 characters"
            );
        }

        if (request.getVerificationRemarks() != null
                && request.getVerificationRemarks().length() > 500) {
            throw new IllegalArgumentException(
                    "Verification remarks cannot exceed 500 characters"
            );
        }
    }

    private String normalizeRemarks(String remarks) {

        if (remarks == null || remarks.isBlank()) {
            return null;
        }

        return remarks.trim();
    }
}
