package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.util.SecurityActorUtil;

import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ResourceService {

    private static final double DEFAULT_SAFETY_THRESHOLD = 20.0;

    private final ResourceRepository resourceRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceCategoryRepository categoryRepository;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;

    public ResourceService(
            ResourceRepository resourceRepository,
            DepartmentRepository departmentRepository,
            ResourceCategoryRepository categoryRepository,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository
    ) {
        this.resourceRepository = resourceRepository;
        this.departmentRepository = departmentRepository;
        this.categoryRepository = categoryRepository;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
    }

    public Resource registerResource(
            Resource resource,
            Long departmentId,
            Long categoryId) {

        validateRequiredFields(resource);

        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new IllegalArgumentException("Department not found"));
        singleHospitalGuard.verifyDepartmentBelongsToActiveHospital(department);

        if (!Boolean.TRUE.equals(department.getActive())) {
            throw new IllegalArgumentException("Cannot register a resource under an inactive department");
        }

        ResourceCategory category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new IllegalArgumentException("Resource category not found"));

        if (!Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException("Cannot use an inactive resource category");
        }

        String resourceName = resource.getResourceName().trim();
        String resourceCode = resource.getResourceCode().trim().toUpperCase(Locale.ROOT);

        if (resourceRepository.existsByDepartmentIdAndResourceCodeIgnoreCase(departmentId, resourceCode)) {
            throw new IllegalArgumentException("This resource code already exists in the selected department");
        }

        double threshold = resource.getSafetyThresholdPercentage() == null
                ? DEFAULT_SAFETY_THRESHOLD
                : resource.getSafetyThresholdPercentage();

        validateSafetyThreshold(threshold);

        resource.setResourceName(resourceName);
        resource.setResourceCode(resourceCode);
        resource.setUnitOfMeasurement(resource.getUnitOfMeasurement().trim());
        if (resource.getAssetClass() == null) {
            resource.setAssetClass(inferAssetClassFromCategory(category));
        }
        resource.setDepartment(department);
        resource.setCategory(category);
        resource.setSafetyThresholdPercentage(threshold);
        resource.setActive(true);
        if (resource.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC) {
            resource.setQuarantined(true);
            resource.setProvenanceNotes("Synthetic experiment resource — isolated from genuine hospital operations");
        }

        Resource saved = resourceRepository.save(resource);
        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        auditEventService.recordEvent("RESOURCE", saved.getId(), "RESOURCE_CREATED",
                null, saved.getAssetClass().name(), actor.username(), actor.role(),
                null, "Registered " + saved.getResourceCode(), null);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Resource> getAllResources() {
        return resourceRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Resource> getActiveResources() {
        return resourceRepository.findByActiveTrue();
    }

    @Transactional(readOnly = true)
    public Resource getResourceById(Long id) {
        return resourceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
    }

    @Transactional(readOnly = true)
    public List<Resource> getResourcesByDepartment(Long departmentId) {
        if (!departmentRepository.existsById(departmentId)) {
            throw new IllegalArgumentException("Department not found");
        }
        return resourceRepository.findByDepartmentId(departmentId);
    }

    @Transactional(readOnly = true)
    public List<Resource> getActiveResourcesByDepartment(Long departmentId) {
        if (!departmentRepository.existsById(departmentId)) {
            throw new IllegalArgumentException("Department not found");
        }
        return resourceRepository.findByDepartmentIdAndActiveTrue(departmentId);
    }

    @Transactional(readOnly = true)
    public List<Resource> getResourcesByCategory(Long categoryId) {
        if (!categoryRepository.existsById(categoryId)) {
            throw new IllegalArgumentException("Resource category not found");
        }
        return resourceRepository.findByCategoryId(categoryId);
    }

    public Resource updateResource(
            Long id,
            Resource updatedResource,
            Long departmentId,
            Long categoryId) {

        Resource existingResource = getResourceById(id);
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(existingResource);
        validateRequiredFields(updatedResource);

        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new IllegalArgumentException("Department not found"));
        singleHospitalGuard.verifyDepartmentBelongsToActiveHospital(department);

        if (!Boolean.TRUE.equals(department.getActive())) {
            throw new IllegalArgumentException("Cannot assign a resource to an inactive department");
        }

        ResourceCategory category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new IllegalArgumentException("Resource category not found"));

        if (!Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException("Cannot assign an inactive resource category");
        }

        String resourceCode = updatedResource.getResourceCode().trim().toUpperCase(Locale.ROOT);
        resourceRepository.findByDepartmentIdAndResourceCode(departmentId, resourceCode)
                .ifPresent(resource -> {
                    if (!resource.getId().equals(id)) {
                        throw new IllegalArgumentException(
                                "This resource code already exists in the selected department");
                    }
                });

        String newUnit = updatedResource.getUnitOfMeasurement().trim();
        if (!existingResource.getUnitOfMeasurement().equalsIgnoreCase(newUnit)
                && hasAnyObservations(existingResource)) {
            throw new IllegalArgumentException(
                    "Canonical unit is immutable after observations exist for this resource");
        }

        Double requestedThreshold = updatedResource.getSafetyThresholdPercentage();
        if (requestedThreshold != null) {
            validateSafetyThreshold(requestedThreshold);
            existingResource.setSafetyThresholdPercentage(requestedThreshold);
        }

        existingResource.setResourceName(updatedResource.getResourceName().trim());
        existingResource.setResourceCode(resourceCode);
        existingResource.setDescription(updatedResource.getDescription());
        existingResource.setUnitOfMeasurement(newUnit);
        if (updatedResource.getAssetClass() != null) {
            existingResource.setAssetClass(updatedResource.getAssetClass());
        }
        existingResource.setDepartment(department);
        existingResource.setCategory(category);

        return resourceRepository.save(existingResource);
    }

    public Resource updateSafetyThreshold(Long id, Double safetyThresholdPercentage) {
        Resource existingResource = getResourceById(id);
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(existingResource);
        if (existingResource.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC) {
            throw new IllegalArgumentException(
                    "Demonstration resources inherit their category-wide safety threshold and cannot be overridden individually.");
        }
        validateSafetyThreshold(safetyThresholdPercentage);

        Double prev = existingResource.getSafetyThresholdPercentage();
        existingResource.setSafetyThresholdPercentage(safetyThresholdPercentage);

        Resource saved = resourceRepository.save(existingResource);
        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        auditEventService.recordEvent("RESOURCE", saved.getId(), "THRESHOLD_UPDATED",
                String.valueOf(prev), String.valueOf(safetyThresholdPercentage),
                actor.username(), actor.role(), null,
                "Updated safety threshold for " + saved.getResourceCode(), null);
        return saved;
    }

    public Resource deactivateResource(Long id) {
        Resource resource = getResourceById(id);
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        if (!Boolean.TRUE.equals(resource.getActive())) {
            throw new IllegalArgumentException("Resource is already inactive");
        }
        resource.setActive(false);
        return resourceRepository.save(resource);
    }

    private AssetClass inferAssetClassFromCategory(ResourceCategory category) {
        String code = category.getCategoryCode() == null
                ? "" : category.getCategoryCode().trim().toUpperCase(Locale.ROOT);
        return switch (code) {
            case "ICU_BED", "GENERAL_BED" -> AssetClass.BED;
            case "OXYGEN" -> AssetClass.OXYGEN;
            case "MEDICINE" -> AssetClass.MEDICINE;
            default -> throw new IllegalArgumentException(
                    "Explicit assetClass (BED, OXYGEN, MEDICINE) is required for category " + code);
        };
    }

    private boolean hasAnyObservations(Resource resource) {
        return switch (resource.getAssetClass()) {
            case BED -> !bedSnapshotRepository.findByResourceId(resource.getId()).isEmpty();
            case OXYGEN -> oxygenRepository.existsByResourceId(resource.getId());
            case MEDICINE -> medicineRepository.existsByResourceId(resource.getId());
        };
    }

    private void validateRequiredFields(Resource resource) {
        if (resource == null) {
            throw new IllegalArgumentException("Resource details are required");
        }
        if (resource.getResourceName() == null || resource.getResourceName().isBlank()) {
            throw new IllegalArgumentException("Resource name is required");
        }
        if (resource.getResourceCode() == null || resource.getResourceCode().isBlank()) {
            throw new IllegalArgumentException("Resource code is required");
        }
        if (resource.getUnitOfMeasurement() == null || resource.getUnitOfMeasurement().isBlank()) {
            throw new IllegalArgumentException("Unit of measurement is required");
        }
    }

    private void validateSafetyThreshold(Double threshold) {
        if (threshold == null || !Double.isFinite(threshold) || threshold < 0 || threshold > 100) {
            throw new IllegalArgumentException("Safety threshold must be a finite value between 0 and 100");
        }
    }
}
