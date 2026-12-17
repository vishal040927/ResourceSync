
package resourcesync.backend.service;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class ResourceService {

    private static final double DEFAULT_SAFETY_THRESHOLD = 20.0;

    private final ResourceRepository resourceRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceCategoryRepository categoryRepository;

    public ResourceService(
            ResourceRepository resourceRepository,
            DepartmentRepository departmentRepository,
            ResourceCategoryRepository categoryRepository
    ) {
        this.resourceRepository = resourceRepository;
        this.departmentRepository = departmentRepository;
        this.categoryRepository = categoryRepository;
    }

    public Resource registerResource(
            Resource resource,
            Long departmentId,
            Long categoryId) {

        validateRequiredFields(resource);

        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Department not found"));

        if (!Boolean.TRUE.equals(department.getActive())) {
            throw new IllegalArgumentException(
                    "Cannot register a resource under an inactive department");
        }

        ResourceCategory category = categoryRepository.findById(categoryId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Resource category not found"));

        if (!Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException(
                    "Cannot use an inactive resource category");
        }

        String resourceName = resource.getResourceName().trim();
        String resourceCode = resource.getResourceCode()
                .trim().toUpperCase(java.util.Locale.ROOT);

        boolean duplicateCode =
                resourceRepository.existsByDepartmentIdAndResourceCodeIgnoreCase(
                        departmentId,
                        resourceCode
                );

        if (duplicateCode) {
            throw new IllegalArgumentException(
                    "This resource code already exists in the selected department");
        }

        double threshold = resource.getSafetyThresholdPercentage() == null
                ? DEFAULT_SAFETY_THRESHOLD
                : resource.getSafetyThresholdPercentage();

        validateSafetyThreshold(threshold);

        resource.setResourceName(resourceName);
        resource.setResourceCode(resourceCode);
        resource.setUnitOfMeasurement(
                resource.getUnitOfMeasurement().trim()
        );
        resource.setDepartment(department);
        resource.setCategory(category);
        resource.setSafetyThresholdPercentage(threshold);
        resource.setActive(true);

        return resourceRepository.save(resource);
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
                .orElseThrow(() ->
                        new IllegalArgumentException("Resource not found"));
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

        validateRequiredFields(updatedResource);

        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Department not found"));

        if (!Boolean.TRUE.equals(department.getActive())) {
            throw new IllegalArgumentException(
                    "Cannot assign a resource to an inactive department");
        }

        ResourceCategory category = categoryRepository.findById(categoryId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Resource category not found"));

        if (!Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException(
                    "Cannot assign an inactive resource category");
        }

        String resourceCode = updatedResource.getResourceCode()
                .trim()
                .toUpperCase(java.util.Locale.ROOT);

        resourceRepository.findByDepartmentIdAndResourceCode(
                departmentId,
                resourceCode
        ).ifPresent(resource -> {
            if (!resource.getId().equals(id)) {
                throw new IllegalArgumentException(
                        "This resource code already exists in the selected department");
            }
        });

        // Preserve the existing threshold when the request omits it.
        Double requestedThreshold =
                updatedResource.getSafetyThresholdPercentage();

        if (requestedThreshold != null) {
            validateSafetyThreshold(requestedThreshold);
            existingResource.setSafetyThresholdPercentage(
                    requestedThreshold);
        }

        existingResource.setResourceName(
                updatedResource.getResourceName().trim()
        );
        existingResource.setResourceCode(resourceCode);
        existingResource.setDescription(updatedResource.getDescription());
        existingResource.setUnitOfMeasurement(
                updatedResource.getUnitOfMeasurement().trim()
        );
        existingResource.setDepartment(department);
        existingResource.setCategory(category);

        return resourceRepository.save(existingResource);
    }

    public Resource deactivateResource(Long id) {

        Resource resource = getResourceById(id);

        if (!Boolean.TRUE.equals(resource.getActive())) {
            throw new IllegalArgumentException("Resource is already inactive");
        }

        resource.setActive(false);

        return resourceRepository.save(resource);
    }

    private void validateRequiredFields(Resource resource) {

        if (resource == null) {
            throw new IllegalArgumentException("Resource details are required");
        }

        if (resource.getResourceName() == null
                || resource.getResourceName().isBlank()) {
            throw new IllegalArgumentException("Resource name is required");
        }

        if (resource.getResourceCode() == null
                || resource.getResourceCode().isBlank()) {
            throw new IllegalArgumentException("Resource code is required");
        }

        if (resource.getUnitOfMeasurement() == null
                || resource.getUnitOfMeasurement().isBlank()) {
            throw new IllegalArgumentException(
                    "Unit of measurement is required");
        }
    }

    private void validateSafetyThreshold(Double threshold) {

        if (threshold == null
                || !Double.isFinite(threshold)
                || threshold < 0
                || threshold > 100) {

            throw new IllegalArgumentException(
                    "Safety threshold must be a finite value between 0 and 100");
        }
    }
}
