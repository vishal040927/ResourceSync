
package resourcesync.backend.controller;

import jakarta.validation.Valid;

import resourcesync.backend.dto.request.SnapshotVerificationRequest;
import resourcesync.backend.dto.response.ResourceDailySnapshotResponse;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.service.SnapshotVerificationService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import resourcesync.backend.util.SecurityActorUtil;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/snapshot-verification")
@CrossOrigin(origins = "http://localhost:5173")
public class SnapshotVerificationController {

    private final SnapshotVerificationService verificationService;
    private final ResourceDailySnapshotRepository snapshotRepository;

    public SnapshotVerificationController(
            SnapshotVerificationService verificationService,
            ResourceDailySnapshotRepository snapshotRepository
    ) {
        this.verificationService = verificationService;
        this.snapshotRepository = snapshotRepository;
    }

    // ---------------------------------------------------------
    // GET PENDING OBSERVATIONS
    // ---------------------------------------------------------

    @GetMapping("/pending")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getPendingObservations() {

        return getObservations(ResourceDailySnapshot.PENDING);
    }

    // ---------------------------------------------------------
    // GET APPROVED OBSERVATIONS
    // ---------------------------------------------------------

    @GetMapping("/approved")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getApprovedObservations() {

        return getObservations(ResourceDailySnapshot.APPROVED);
    }

    // ---------------------------------------------------------
    // GET REJECTED OBSERVATIONS
    // ---------------------------------------------------------

    @GetMapping("/rejected")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getRejectedObservations() {

        return getObservations(ResourceDailySnapshot.REJECTED);
    }

    private ResponseEntity<List<ResourceDailySnapshotResponse>>
    getObservations(String verificationStatus) {

        List<ResourceDailySnapshotResponse> responses =
                snapshotRepository
                        .findByDatasetModeAndVerificationStatusOrderByRecordedAtDesc(
                                ResourceDailySnapshot.GENUINE_HOSPITAL,
                                verificationStatus
                        )
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    // ---------------------------------------------------------
    // APPROVE OBSERVATION
    // ---------------------------------------------------------

    @PostMapping("/{snapshotId}/approve")
    public ResponseEntity<ResourceDailySnapshotResponse> approveSnapshot(
            @PathVariable Long snapshotId,
            @Valid @RequestBody SnapshotVerificationRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        ResourceDailySnapshot snapshot =
                verificationService.approveSnapshot(snapshotId, request, actor.username(), actor.role());

        return ResponseEntity.ok(convertToResponse(snapshot));
    }

    // ---------------------------------------------------------
    // REJECT OBSERVATION
    // ---------------------------------------------------------

    @PostMapping("/{snapshotId}/reject")
    public ResponseEntity<ResourceDailySnapshotResponse> rejectSnapshot(
            @PathVariable Long snapshotId,
            @Valid @RequestBody SnapshotVerificationRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        ResourceDailySnapshot snapshot =
                verificationService.rejectSnapshot(snapshotId, request, actor.username(), actor.role());

        return ResponseEntity.ok(convertToResponse(snapshot));
    }

    // ---------------------------------------------------------
    // RESPONSE MAPPER
    // ---------------------------------------------------------

    private ResourceDailySnapshotResponse convertToResponse(
            ResourceDailySnapshot snapshot
    ) {

        return new ResourceDailySnapshotResponse(
                snapshot.getId(),
                snapshot.getResource().getId(),
                snapshot.getResource().getResourceName(),
                snapshot.getResource().getResourceCode(),
                snapshot.getResource().getUnitOfMeasurement(),
                snapshot.getSnapshotDate(),
                snapshot.getTotalQuantity(),
                snapshot.getAvailableQuantity(),
                snapshot.getInUseQuantity(),
                snapshot.getUnavailableQuantity(),
                snapshot.getAvailabilityStatus(),
                snapshot.getDataReliability(),
                snapshot.getDataSource(),
                snapshot.getRemarks(),
                snapshot.getDatasetMode(),
                snapshot.getVerificationStatus(),
                snapshot.getVerifiedBy(),
                snapshot.getVerifiedAt(),
                snapshot.getVerificationRemarks(),
                snapshot.getRecordedAt(),
                snapshot.getProvenanceStatus(),
                snapshot.getQuarantined(),
                snapshot.getProvenanceNotes()
        );
    }
}
