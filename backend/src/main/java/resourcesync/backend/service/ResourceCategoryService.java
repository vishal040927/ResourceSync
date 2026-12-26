
package resourcesync.backend.service;

import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.repository.ResourceCategoryRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class ResourceCategoryService {

    private final ResourceCategoryRepository resourceCategoryRepository;

    public ResourceCategoryService(
            ResourceCategoryRepository resourceCategoryRepository) {
        this.resourceCategoryRepository = resourceCategoryRepository;
    }

    // Register a new resource category
    public ResourceCategory registerCategory(ResourceCategory category) {

        if (category.getCategoryName() == null ||
                category.getCategoryName().isBlank()) {
            throw new IllegalArgumentException(
                    "Category name is required");
        }

        if (category.getCategoryCode() == null ||
                category.getCategoryCode().isBlank()) {
            throw new IllegalArgumentException(
                    "Category code is required");
        }

        String categoryName = category.getCategoryName().trim();
        String categoryCode = category.getCategoryCode()
                .trim().toUpperCase();

        if (resourceCategoryRepository
                .existsByCategoryNameIgnoreCase(categoryName)) {
            throw new IllegalArgumentException(
                    "Resource category name already exists");
        }

        if (resourceCategoryRepository
                .existsByCategoryCodeIgnoreCase(categoryCode)) {
            throw new IllegalArgumentException(
                    "Resource category code already exists");
        }

        category.setCategoryName(categoryName);
        category.setCategoryCode(categoryCode);
        category.setActive(true);

        return resourceCategoryRepository.save(category);
    }

    // Get all resource categories
    @Transactional(readOnly = true)
    public List<ResourceCategory> getAllCategories() {
        return resourceCategoryRepository.findAll();
    }

    // Get only active resource categories
    @Transactional(readOnly = true)
    public List<ResourceCategory> getActiveCategories() {
        return resourceCategoryRepository.findByActiveTrue();
    }

    // Get category by ID
    @Transactional(readOnly = true)
    public ResourceCategory getCategoryById(Long id) {

        return resourceCategoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Resource category not found with ID: " + id));
    }

    // Update an existing resource category
    public ResourceCategory updateCategory(
            Long id,
            ResourceCategory updatedCategory) {

        ResourceCategory existingCategory = getCategoryById(id);

        if (updatedCategory.getCategoryName() == null ||
                updatedCategory.getCategoryName().isBlank()) {
            throw new IllegalArgumentException(
                    "Category name is required");
        }

        if (updatedCategory.getCategoryCode() == null ||
                updatedCategory.getCategoryCode().isBlank()) {
            throw new IllegalArgumentException(
                    "Category code is required");
        }

        String newName = updatedCategory.getCategoryName().trim();
        String newCode = updatedCategory.getCategoryCode()
                .trim().toUpperCase();

        resourceCategoryRepository
                .findByCategoryNameIgnoreCase(newName)
                .ifPresent(category -> {
                    if (!category.getId().equals(id)) {
                        throw new IllegalArgumentException(
                                "Resource category name already exists");
                    }
                });

        resourceCategoryRepository
                .findByCategoryCodeIgnoreCase(newCode)
                .ifPresent(category -> {
                    if (!category.getId().equals(id)) {
                        throw new IllegalArgumentException(
                                "Resource category code already exists");
                    }
                });

        existingCategory.setCategoryName(newName);
        existingCategory.setCategoryCode(newCode);
        existingCategory.setDescription(
                updatedCategory.getDescription());

        return resourceCategoryRepository.save(existingCategory);
    }

    // Deactivate a resource category
    public ResourceCategory deactivateCategory(Long id) {

        ResourceCategory category = getCategoryById(id);

        if (!Boolean.TRUE.equals(category.getActive())) {
            throw new IllegalArgumentException(
                    "Resource category is already inactive");
        }

        category.setActive(false);

        return resourceCategoryRepository.save(category);
    }
}
