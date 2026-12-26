package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.MlModelRegistryEntry;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceResearchMapping;
import resourcesync.backend.enums.ResearchMappingStatus;
import resourcesync.backend.repository.MlModelRegistryRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceResearchMappingRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
public class ResearchMappingService {

    private final ResourceResearchMappingRepository mappingRepository;
    private final MlModelRegistryRepository modelRegistryRepository;
    private final ResourceRepository resourceRepository;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public ResearchMappingService(
            ResourceResearchMappingRepository mappingRepository,
            MlModelRegistryRepository modelRegistryRepository,
            ResourceRepository resourceRepository,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.mappingRepository = mappingRepository;
        this.modelRegistryRepository = modelRegistryRepository;
        this.resourceRepository = resourceRepository;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public List<ResourceResearchMapping> getAllMappings() {
        return mappingRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<MlModelRegistryEntry> getModelRegistry() {
        return modelRegistryRepository.findAll();
    }

    @Transactional
    public ResourceResearchMapping proposeMapping(
            Long resourceId,
            String researchCategoryCode,
            String equivalenceRationale,
            LocalDate expiresAt,
            String actorUsername,
            String actorRole
    ) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);

        String normCode = researchCategoryCode == null ? "" : researchCategoryCode.trim().toUpperCase(Locale.ROOT);
        if (!ObservationSourceValidator.PERMITTED_RESEARCH_CATEGORIES.contains(normCode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only the four approved NHS research category codes are allowed: "
                            + ObservationSourceValidator.PERMITTED_RESEARCH_CATEGORIES);
        }
        if (equivalenceRationale == null || equivalenceRationale.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Documented clinical-definition equivalence rationale is required");
        }
        if (expiresAt == null || !expiresAt.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mapping expiry/review date must be in the future");
        }

        ResourceResearchMapping mapping = new ResourceResearchMapping();
        mapping.setResource(resource);
        mapping.setResearchCategoryCode(normCode);
        mapping.setApprovalStatus(ResearchMappingStatus.PENDING_APPROVAL);
        mapping.setEquivalenceRationale(equivalenceRationale.trim());
        mapping.setExpiresAt(expiresAt);
        mapping.setActive(false);

        ResourceResearchMapping saved = mappingRepository.saveAndFlush(mapping);
        auditEventService.recordEvent(
                "RESEARCH_MAPPING", saved.getId(), "MAPPING_PROPOSED",
                null, "PENDING_APPROVAL", actorUsername, actorRole, null,
                normCode + ": " + equivalenceRationale.trim(), null
        );
        return saved;
    }

    @Transactional
    public ResourceResearchMapping attestClinically(
            Long mappingId,
            String attestationNotes,
            String actorUsername,
            String actorRole
    ) {
        ResourceResearchMapping mapping = mappingRepository.findById(mappingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Research mapping not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(mapping.getResource());

        if (mapping.getApprovalStatus() != ResearchMappingStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PENDING_APPROVAL mappings can receive clinical attestation");
        }
        if (attestationNotes == null || attestationNotes.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Attestation notes are required");
        }
        mapping.setClinicalAttestedBy(actorUsername);
        mapping.setClinicalAttestedRole(actorRole);
        mapping.setClinicalAttestedAt(LocalDateTime.now());
        mapping.setClinicalAttestationNotes(attestationNotes.trim());
        ResourceResearchMapping saved = mappingRepository.saveAndFlush(mapping);

        auditEventService.recordEvent(
                "RESEARCH_MAPPING", saved.getId(), "MAPPING_CLINICAL_ATTESTED",
                "PENDING_APPROVAL", "PENDING_APPROVAL", actorUsername, actorRole, null,
                attestationNotes.trim(), null
        );
        return saved;
    }

    @Transactional
    public ResourceResearchMapping approveByAdmin(
            Long mappingId,
            String adminRemarks,
            String actorUsername,
            String actorRole
    ) {
        ResourceResearchMapping mapping = mappingRepository.findById(mappingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Research mapping not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(mapping.getResource());

        if (mapping.getApprovalStatus() != ResearchMappingStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only PENDING_APPROVAL mappings can be approved");
        }
        if (mapping.getClinicalAttestedBy() == null || mapping.getClinicalAttestedAt() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Clinical/manager attestation is required before ADMIN approval");
        }
        if (!mapping.getExpiresAt().isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot approve a mapping whose expiry/review date has passed");
        }
        if (adminRemarks == null || adminRemarks.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ADMIN approval remarks are required");
        }

        mapping.setApprovalStatus(ResearchMappingStatus.APPROVED);
        mapping.setAdminApprovedBy(actorUsername);
        mapping.setAdminApprovedAt(LocalDateTime.now());
        mapping.setAdminRemarks(adminRemarks.trim());
        mapping.setActive(true);
        ResourceResearchMapping saved = mappingRepository.saveAndFlush(mapping);

        auditEventService.recordEvent(
                "RESEARCH_MAPPING", saved.getId(), "MAPPING_APPROVED",
                "PENDING_APPROVAL", "APPROVED", actorUsername, actorRole, null,
                adminRemarks.trim(), null
        );
        return saved;
    }

    @Transactional
    public ResourceResearchMapping rejectOrRevoke(
            Long mappingId,
            String remarks,
            boolean revoke,
            String actorUsername,
            String actorRole
    ) {
        ResourceResearchMapping mapping = mappingRepository.findById(mappingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Research mapping not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(mapping.getResource());

        if (remarks == null || remarks.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Remarks are required");
        }
        String prev = mapping.getApprovalStatus().name();
        ResearchMappingStatus next = revoke ? ResearchMappingStatus.REVOKED : ResearchMappingStatus.REJECTED;
        mapping.setApprovalStatus(next);
        mapping.setActive(false);
        mapping.setAdminRemarks(remarks.trim());
        ResourceResearchMapping saved = mappingRepository.saveAndFlush(mapping);

        auditEventService.recordEvent(
                "RESEARCH_MAPPING", saved.getId(), revoke ? "MAPPING_REVOKED" : "MAPPING_REJECTED",
                prev, next.name(), actorUsername, actorRole, null,
                remarks.trim(), null
        );
        return saved;
    }
}
