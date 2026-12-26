package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.OxygenAssetType;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceBedProfileRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class ResourceProfileService {

    private static final Set<String> VALID_CRITICALITY = Set.of("VITAL", "ESSENTIAL", "NON_ESSENTIAL");
    private static final Set<String> VALID_STORAGE = Set.of("AMBIENT", "COLD_CHAIN_2_8C", "CONTROLLED");

    private final ResourceRepository resourceRepository;
    private final ResourceBedProfileRepository bedProfileRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenObservationRepository;
    private final MedicineDailyObservationRepository medicineObservationRepository;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public ResourceProfileService(
            ResourceRepository resourceRepository,
            ResourceBedProfileRepository bedProfileRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenObservationRepository,
            MedicineDailyObservationRepository medicineObservationRepository,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.resourceRepository = resourceRepository;
        this.bedProfileRepository = bedProfileRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenObservationRepository = oxygenObservationRepository;
        this.medicineObservationRepository = medicineObservationRepository;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public Resource requireActiveHospitalResource(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return resource;
    }

    @Transactional(readOnly = true)
    public Optional<ResourceBedProfile> getBedProfile(Long resourceId) {
        return bedProfileRepository.findById(resourceId);
    }

    @Transactional(readOnly = true)
    public Optional<ResourceOxygenProfile> getOxygenProfile(Long resourceId) {
        return oxygenProfileRepository.findById(resourceId);
    }

    @Transactional(readOnly = true)
    public Optional<ResourceMedicineProfile> getMedicineProfile(Long resourceId) {
        return medicineProfileRepository.findById(resourceId);
    }

    @Transactional(readOnly = true)
    public boolean hasAnyObservations(Resource resource) {
        return switch (resource.getAssetClass()) {
            case BED -> !bedSnapshotRepository.findByResourceId(resource.getId()).isEmpty();
            case OXYGEN -> oxygenObservationRepository.existsByResourceId(resource.getId());
            case MEDICINE -> medicineObservationRepository.existsByResourceId(resource.getId());
        };
    }

    @Transactional
    public ResourceBedProfile saveBedProfile(
            Long resourceId,
            String bedSubtype,
            String careLevel,
            Boolean oxygenPipedCapable,
            Integer ventilatorEquippedCount,
            String actorUsername,
            String actorRole
    ) {
        Resource resource = requireActiveHospitalResource(resourceId);
        if (resource.getAssetClass() != AssetClass.BED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resource is not classified as BED");
        }
        if (bedSubtype == null || bedSubtype.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bed subtype is required");
        }
        if (ventilatorEquippedCount != null && ventilatorEquippedCount < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ventilator count cannot be negative");
        }
        if (!"beds".equalsIgnoreCase(resource.getUnitOfMeasurement().trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bed resources must use canonical unit 'beds'");
        }

        ResourceBedProfile existing = bedProfileRepository.findById(resourceId).orElse(null);
        String prevSubtype = existing == null ? null : existing.getBedSubtype();
        ResourceBedProfile profile = existing != null ? existing : new ResourceBedProfile();
        profile.setResourceId(resourceId);
        profile.setBedSubtype(bedSubtype.trim().toUpperCase(Locale.ROOT));
        profile.setCareLevel(blankToNull(careLevel));
        profile.setOxygenPipedCapable(oxygenPipedCapable);
        profile.setVentilatorEquippedCount(ventilatorEquippedCount);
        profile.setCanonicalUnit("beds");
        ResourceBedProfile saved = bedProfileRepository.saveAndFlush(profile);

        auditEventService.recordEvent(
                "RESOURCE_BED_PROFILE", resourceId,
                existing == null ? "PROFILE_CREATED" : "PROFILE_UPDATED",
                prevSubtype, saved.getBedSubtype(),
                actorUsername, actorRole, null,
                "Bed profile updated (canonical unit: beds)", null
        );
        return saved;
    }

    @Transactional
    public ResourceOxygenProfile saveOxygenProfile(
            Long resourceId,
            OxygenAssetType assetType,
            String cylinderSizeCode,
            Double gasVolumePerCylinderM3,
            String canonicalUnit,
            String flowUnit,
            String supplierName,
            Double nominalLeadTimeDays,
            Double safetyReserveQuantity,
            String actorUsername,
            String actorRole
    ) {
        Resource resource = requireActiveHospitalResource(resourceId);
        if (resource.getAssetClass() != AssetClass.OXYGEN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resource is not classified as OXYGEN");
        }
        if (assetType == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Oxygen asset type is required");
        }
        String normUnit = ObservationSourceValidator.normalizeLower(canonicalUnit);
        if (!ObservationSourceValidator.PERMITTED_OXYGEN_UNITS.contains(normUnit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid oxygen canonical unit. Allowed: " + ObservationSourceValidator.PERMITTED_OXYGEN_UNITS);
        }
        if (!normUnit.equalsIgnoreCase(resource.getUnitOfMeasurement().trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Profile canonical unit must match resource unit: " + resource.getUnitOfMeasurement());
        }
        if (assetType == OxygenAssetType.CYLINDER_POOL
                && (cylinderSizeCode == null || cylinderSizeCode.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "cylinderSizeCode is required for CYLINDER_POOL assets");
        }
        String normFlowUnit = blankToNull(flowUnit);
        if (normFlowUnit != null) {
            normFlowUnit = normFlowUnit.toLowerCase(Locale.ROOT);
            if (!ObservationSourceValidator.PERMITTED_OXYGEN_FLOW_UNITS.contains(normFlowUnit)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid flow unit. Allowed: " + ObservationSourceValidator.PERMITTED_OXYGEN_FLOW_UNITS);
            }
        }
        if (assetType.isFlowBased() && normFlowUnit == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "flowUnit is required for flow-based oxygen assets");
        }
        if (gasVolumePerCylinderM3 != null && (!Double.isFinite(gasVolumePerCylinderM3) || gasVolumePerCylinderM3 <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "gasVolumePerCylinderM3 must be positive");
        }
        if (nominalLeadTimeDays != null && !ObservationSourceValidator.isFiniteNonNegative(nominalLeadTimeDays)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nominalLeadTimeDays cannot be negative");
        }
        if (safetyReserveQuantity != null && !ObservationSourceValidator.isFiniteNonNegative(safetyReserveQuantity)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "safetyReserveQuantity cannot be negative");
        }

        ResourceOxygenProfile existing = oxygenProfileRepository.findById(resourceId).orElse(null);
        if (existing != null && !existing.getCanonicalUnit().equalsIgnoreCase(normUnit) && hasAnyObservations(resource)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Canonical unit is immutable after observations exist for this resource");
        }
        String prevType = existing == null ? null : existing.getOxygenAssetType().name();
        ResourceOxygenProfile profile = existing != null ? existing : new ResourceOxygenProfile();
        profile.setResourceId(resourceId);
        profile.setOxygenAssetType(assetType);
        profile.setCylinderSizeCode(blankToNull(cylinderSizeCode));
        profile.setGasVolumePerCylinderM3(gasVolumePerCylinderM3);
        profile.setCanonicalUnit(normUnit);
        profile.setFlowUnit(normFlowUnit);
        profile.setSupplierName(blankToNull(supplierName));
        profile.setNominalLeadTimeDays(nominalLeadTimeDays);
        profile.setSafetyReserveQuantity(safetyReserveQuantity);
        ResourceOxygenProfile saved = oxygenProfileRepository.saveAndFlush(profile);

        auditEventService.recordEvent(
                "RESOURCE_OXYGEN_PROFILE", resourceId,
                existing == null ? "PROFILE_CREATED" : "PROFILE_UPDATED",
                prevType, saved.getOxygenAssetType().name(),
                actorUsername, actorRole, null,
                "Oxygen profile updated (unit: " + normUnit + ")", null
        );
        return saved;
    }

    @Transactional
    public ResourceMedicineProfile saveMedicineProfile(
            Long resourceId,
            String medicineCode,
            String externalStandardCode,
            String externalCodeSystem,
            String genericName,
            String brandName,
            String strength,
            String formulation,
            String routeOfAdministration,
            String canonicalUnit,
            Integer packSize,
            String storageRequirement,
            Double nominalLeadTimeDays,
            String criticalityTier,
            String actorUsername,
            String actorRole
    ) {
        Resource resource = requireActiveHospitalResource(resourceId);
        if (resource.getAssetClass() != AssetClass.MEDICINE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resource is not classified as MEDICINE");
        }
        if (isBlank(medicineCode) || isBlank(genericName) || isBlank(strength) || isBlank(formulation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "medicineCode, genericName, strength, and formulation are required");
        }
        String normUnit = ObservationSourceValidator.normalizeLower(canonicalUnit);
        if (!ObservationSourceValidator.PERMITTED_MEDICINE_UNITS.contains(normUnit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid medicine canonical unit. Allowed: " + ObservationSourceValidator.PERMITTED_MEDICINE_UNITS);
        }
        if (!normUnit.equalsIgnoreCase(resource.getUnitOfMeasurement().trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Profile canonical unit must match resource unit: " + resource.getUnitOfMeasurement());
        }
        if (packSize != null && packSize < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "packSize must be >= 1");
        }
        String normStorage = blankToNull(storageRequirement);
        if (normStorage != null) {
            normStorage = normStorage.toUpperCase(Locale.ROOT);
            if (!VALID_STORAGE.contains(normStorage)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid storageRequirement");
            }
        }
        String normCrit = blankToNull(criticalityTier);
        if (normCrit != null) {
            normCrit = normCrit.toUpperCase(Locale.ROOT);
            if (!VALID_CRITICALITY.contains(normCrit)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid criticalityTier");
            }
        }
        if (nominalLeadTimeDays != null && !ObservationSourceValidator.isFiniteNonNegative(nominalLeadTimeDays)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nominalLeadTimeDays cannot be negative");
        }

        ResourceMedicineProfile existing = medicineProfileRepository.findById(resourceId).orElse(null);
        if (existing != null && !existing.getCanonicalUnit().equalsIgnoreCase(normUnit) && hasAnyObservations(resource)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Canonical unit is immutable after observations exist for this resource");
        }
        String prevCode = existing == null ? null : existing.getMedicineCode();
        ResourceMedicineProfile profile = existing != null ? existing : new ResourceMedicineProfile();
        profile.setResourceId(resourceId);
        profile.setMedicineCode(medicineCode.trim().toUpperCase(Locale.ROOT));
        profile.setExternalStandardCode(blankToNull(externalStandardCode));
        profile.setExternalCodeSystem(blankToNull(externalCodeSystem));
        profile.setGenericName(genericName.trim());
        profile.setBrandName(blankToNull(brandName));
        profile.setStrength(strength.trim());
        profile.setFormulation(formulation.trim());
        profile.setRouteOfAdministration(blankToNull(routeOfAdministration));
        profile.setCanonicalUnit(normUnit);
        profile.setPackSize(packSize);
        profile.setStorageRequirement(normStorage);
        profile.setNominalLeadTimeDays(nominalLeadTimeDays);
        profile.setCriticalityTier(normCrit);
        ResourceMedicineProfile saved = medicineProfileRepository.saveAndFlush(profile);

        auditEventService.recordEvent(
                "RESOURCE_MEDICINE_PROFILE", resourceId,
                existing == null ? "PROFILE_CREATED" : "PROFILE_UPDATED",
                prevCode, saved.getMedicineCode(),
                actorUsername, actorRole, null,
                "Medicine SKU profile updated (" + saved.getStrength() + " " + saved.getFormulation() + ")", null
        );
        return saved;
    }

    @Transactional
    public void attestCapacity(
            Long resourceId,
            Double verifiedCapacity,
            Double ratedFlowCapacity,
            String remarks,
            String actorUsername,
            String actorRole
    ) {
        if (isBlank(remarks)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Supporting remarks are required for capacity attestation");
        }
        Resource resource = requireActiveHospitalResource(resourceId);
        LocalDateTime now = LocalDateTime.now();

        switch (resource.getAssetClass()) {
            case BED -> {
                if (verifiedCapacity == null || !ObservationSourceValidator.isWholeNumber(verifiedCapacity) || verifiedCapacity < 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Bed verifiedPhysicalCapacity must be a non-negative whole number");
                }
                ResourceBedProfile profile = bedProfileRepository.findById(resourceId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "Create bed profile before attesting capacity"));
                String prev = profile.getVerifiedPhysicalCapacity() == null
                        ? "UNATTESTED" : String.valueOf(profile.getVerifiedPhysicalCapacity());
                profile.setVerifiedPhysicalCapacity((int) Math.rint(verifiedCapacity));
                profile.setCapacityVerifiedBy(actorUsername);
                profile.setCapacityVerifiedAt(now);
                profile.setCapacityVerificationRemarks(remarks.trim());
                bedProfileRepository.saveAndFlush(profile);
                auditEventService.recordEvent(
                        "RESOURCE_BED_PROFILE", resourceId, "CAPACITY_ATTESTED",
                        prev, String.valueOf(profile.getVerifiedPhysicalCapacity()),
                        actorUsername, actorRole, null, remarks.trim(), null
                );
            }
            case OXYGEN -> {
                if (verifiedCapacity == null && ratedFlowCapacity == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Provide storageCapacity and/or ratedFlowCapacity for oxygen attestation");
                }
                if (verifiedCapacity != null && !ObservationSourceValidator.isFiniteNonNegative(verifiedCapacity)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "storageCapacity cannot be negative");
                }
                if (ratedFlowCapacity != null && !ObservationSourceValidator.isFiniteNonNegative(ratedFlowCapacity)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ratedFlowCapacity cannot be negative");
                }
                ResourceOxygenProfile profile = oxygenProfileRepository.findById(resourceId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "Create oxygen profile before attesting capacity"));
                if (verifiedCapacity != null) profile.setStorageCapacity(verifiedCapacity);
                if (ratedFlowCapacity != null) profile.setRatedFlowCapacity(ratedFlowCapacity);
                profile.setCapacityVerifiedBy(actorUsername);
                profile.setCapacityVerifiedAt(now);
                profile.setCapacityVerificationRemarks(remarks.trim());
                oxygenProfileRepository.saveAndFlush(profile);
                auditEventService.recordEvent(
                        "RESOURCE_OXYGEN_PROFILE", resourceId, "CAPACITY_ATTESTED",
                        null, "ATTESTED", actorUsername, actorRole, null, remarks.trim(), null
                );
            }
            case MEDICINE -> {
                if (verifiedCapacity == null || !ObservationSourceValidator.isFiniteNonNegative(verifiedCapacity)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "maxStorageCapacity cannot be negative");
                }
                ResourceMedicineProfile profile = medicineProfileRepository.findById(resourceId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                "Create medicine profile before attesting capacity"));
                profile.setMaxStorageCapacity(verifiedCapacity);
                profile.setCapacityVerifiedBy(actorUsername);
                profile.setCapacityVerifiedAt(now);
                profile.setCapacityVerificationRemarks(remarks.trim());
                medicineProfileRepository.saveAndFlush(profile);
                auditEventService.recordEvent(
                        "RESOURCE_MEDICINE_PROFILE", resourceId, "CAPACITY_ATTESTED",
                        null, String.valueOf(verifiedCapacity),
                        actorUsername, actorRole, null, remarks.trim(), null
                );
            }
        }
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
