package resourcesync.backend.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.MlModelRegistryEntry;
import resourcesync.backend.entity.ResourceResearchMapping;
import resourcesync.backend.enums.ResearchMappingStatus;
import resourcesync.backend.service.ResearchMappingService;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/research-mappings")
@CrossOrigin(origins = "http://localhost:5173")
public class ResearchMappingController {

    public record ProposeMappingRequest(
            Long resourceId,
            String researchCategoryCode,
            String equivalenceRationale,
            LocalDate expiresAt
    ) {}

    public record NotesRequest(String remarks) {}

    public record ResearchMappingResponse(
            Long id,
            Long resourceId,
            String resourceCode,
            String resourceName,
            String researchCategoryCode,
            ResearchMappingStatus approvalStatus,
            String equivalenceRationale,
            String clinicalAttestedBy,
            String clinicalAttestedRole,
            LocalDateTime clinicalAttestedAt,
            String clinicalAttestationNotes,
            String adminApprovedBy,
            LocalDateTime adminApprovedAt,
            String adminRemarks,
            LocalDate expiresAt,
            Boolean active,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    private final ResearchMappingService mappingService;

    public ResearchMappingController(ResearchMappingService mappingService) {
        this.mappingService = mappingService;
    }

    @GetMapping
    public ResponseEntity<List<ResearchMappingResponse>> getAllMappings() {
        return ResponseEntity.ok(mappingService.getAllMappings().stream().map(this::toResponse).toList());
    }

    @GetMapping("/model-registry")
    public ResponseEntity<List<MlModelRegistryEntry>> getModelRegistry() {
        return ResponseEntity.ok(mappingService.getModelRegistry());
    }

    @PostMapping
    public ResponseEntity<ResearchMappingResponse> propose(
            @RequestBody ProposeMappingRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(mappingService.proposeMapping(
                req.resourceId(), req.researchCategoryCode(), req.equivalenceRationale(),
                req.expiresAt(), actor.username(), actor.role())));
    }

    @PostMapping("/{id}/attest")
    public ResponseEntity<ResearchMappingResponse> attest(
            @PathVariable Long id,
            @RequestBody NotesRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toResponse(mappingService.attestClinically(
                id, req.remarks(), actor.username(), actor.role())));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ResearchMappingResponse> approve(
            @PathVariable Long id,
            @RequestBody NotesRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toResponse(mappingService.approveByAdmin(
                id, req.remarks(), actor.username(), actor.role())));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<ResearchMappingResponse> reject(
            @PathVariable Long id,
            @RequestBody NotesRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toResponse(mappingService.rejectOrRevoke(
                id, req.remarks(), false, actor.username(), actor.role())));
    }

    @PostMapping("/{id}/revoke")
    public ResponseEntity<ResearchMappingResponse> revoke(
            @PathVariable Long id,
            @RequestBody NotesRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(toResponse(mappingService.rejectOrRevoke(
                id, req.remarks(), true, actor.username(), actor.role())));
    }

    private ResearchMappingResponse toResponse(ResourceResearchMapping m) {
        return new ResearchMappingResponse(
                m.getId(),
                m.getResource().getId(),
                m.getResource().getResourceCode(),
                m.getResource().getResourceName(),
                m.getResearchCategoryCode(),
                m.getApprovalStatus(),
                m.getEquivalenceRationale(),
                m.getClinicalAttestedBy(),
                m.getClinicalAttestedRole(),
                m.getClinicalAttestedAt(),
                m.getClinicalAttestationNotes(),
                m.getAdminApprovedBy(),
                m.getAdminApprovedAt(),
                m.getAdminRemarks(),
                m.getExpiresAt(),
                m.getActive(),
                m.getCreatedAt(),
                m.getUpdatedAt()
        );
    }
}
