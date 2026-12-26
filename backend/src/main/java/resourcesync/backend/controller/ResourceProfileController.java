package resourcesync.backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.OxygenAssetType;
import resourcesync.backend.service.ResourceProfileService;
import resourcesync.backend.util.SecurityActorUtil;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/resources/{resourceId}/profile")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceProfileController {

    public record BedProfileRequest(
            String bedSubtype,
            String careLevel,
            Boolean oxygenPipedCapable,
            Integer ventilatorEquippedCount
    ) {}

    public record OxygenProfileRequest(
            OxygenAssetType oxygenAssetType,
            String cylinderSizeCode,
            Double gasVolumePerCylinderM3,
            String canonicalUnit,
            String flowUnit,
            String supplierName,
            Double nominalLeadTimeDays,
            Double safetyReserveQuantity
    ) {}

    public record MedicineProfileRequest(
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
            String criticalityTier
    ) {}

    public record CapacityAttestationRequest(
            Double verifiedCapacity,
            Double ratedFlowCapacity,
            String remarks
    ) {}

    private final ResourceProfileService profileService;

    public ResourceProfileController(ResourceProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getProfile(@PathVariable Long resourceId) {
        Resource resource = profileService.requireActiveHospitalResource(resourceId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resourceId", resource.getId());
        body.put("resourceCode", resource.getResourceCode());
        body.put("resourceName", resource.getResourceName());
        body.put("assetClass", resource.getAssetClass());
        body.put("canonicalUnit", resource.getUnitOfMeasurement());
        body.put("unitLocked", profileService.hasAnyObservations(resource));
        switch (resource.getAssetClass()) {
            case BED -> body.put("profile", profileService.getBedProfile(resourceId).orElse(null));
            case OXYGEN -> body.put("profile", profileService.getOxygenProfile(resourceId).orElse(null));
            case MEDICINE -> body.put("profile", profileService.getMedicineProfile(resourceId).orElse(null));
        }
        return ResponseEntity.ok(body);
    }

    @PutMapping("/bed")
    public ResponseEntity<ResourceBedProfile> saveBedProfile(
            @PathVariable Long resourceId,
            @RequestBody BedProfileRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(profileService.saveBedProfile(
                resourceId, req.bedSubtype(), req.careLevel(),
                req.oxygenPipedCapable(), req.ventilatorEquippedCount(),
                actor.username(), actor.role()));
    }

    @PutMapping("/oxygen")
    public ResponseEntity<ResourceOxygenProfile> saveOxygenProfile(
            @PathVariable Long resourceId,
            @RequestBody OxygenProfileRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(profileService.saveOxygenProfile(
                resourceId, req.oxygenAssetType(), req.cylinderSizeCode(),
                req.gasVolumePerCylinderM3(), req.canonicalUnit(), req.flowUnit(),
                req.supplierName(), req.nominalLeadTimeDays(), req.safetyReserveQuantity(),
                actor.username(), actor.role()));
    }

    @PutMapping("/medicine")
    public ResponseEntity<ResourceMedicineProfile> saveMedicineProfile(
            @PathVariable Long resourceId,
            @RequestBody MedicineProfileRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        return ResponseEntity.ok(profileService.saveMedicineProfile(
                resourceId, req.medicineCode(), req.externalStandardCode(), req.externalCodeSystem(),
                req.genericName(), req.brandName(), req.strength(), req.formulation(),
                req.routeOfAdministration(), req.canonicalUnit(), req.packSize(),
                req.storageRequirement(), req.nominalLeadTimeDays(), req.criticalityTier(),
                actor.username(), actor.role()));
    }

    @PatchMapping("/capacity-attestation")
    public ResponseEntity<Map<String, Object>> attestCapacity(
            @PathVariable Long resourceId,
            @RequestBody CapacityAttestationRequest req,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = SecurityActorUtil.fromJwt(jwt);
        profileService.attestCapacity(resourceId, req.verifiedCapacity(), req.ratedFlowCapacity(),
                req.remarks(), actor.username(), actor.role());
        return ResponseEntity.ok(Map.of(
                "resourceId", resourceId,
                "status", "CAPACITY_ATTESTED",
                "attestedBy", actor.username()
        ));
    }
}
