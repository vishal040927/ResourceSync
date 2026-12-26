package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.CategorySafetyThreshold;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.CategorySafetyThresholdRepository;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class CategorySafetyThresholdService {

    public record CategoryThresholdResponse(
            Long id,
            AssetClass assetClass,
            String categoryLabel,
            String configurationScope,
            String ruleType,
            String ruleDescription,
            String comparisonOperator,
            Double thresholdValue,
            String measurementUnit,
            boolean numericEditable,
            boolean enabled,
            String updatedBy,
            LocalDateTime updatedAt
    ) {
    }

    private final CategorySafetyThresholdRepository repository;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public CategorySafetyThresholdService(
            CategorySafetyThresholdRepository repository,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.repository = repository;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    @Transactional(readOnly = true)
    public List<CategoryThresholdResponse> getCategoryThresholds(String scope) {
        String normalizedScope = normalizeScope(scope);
        var hospital = singleHospitalGuard.requireSingleActiveHospital();
        return repository
                .findByHospitalIdAndConfigurationScopeOrderByAssetClassAsc(hospital.getId(), normalizedScope)
                .stream()
                .sorted(Comparator.comparingInt(c -> orderIndex(c.getAssetClass())))
                .map(this::toResponse)
                .toList();
    }

    public CategoryThresholdResponse updateCategoryThreshold(
            AssetClass assetClass,
            String scope,
            Double thresholdValue,
            Boolean enabled
    ) {
        if (assetClass == null) {
            throw new IllegalArgumentException("Resource category (BED, OXYGEN, MEDICINE) is required.");
        }
        String normalizedScope = normalizeScope(scope);
        var hospital = singleHospitalGuard.requireSingleActiveHospital();

        CategorySafetyThreshold entity = repository
                .findByHospitalIdAndAssetClassAndConfigurationScope(hospital.getId(), assetClass, normalizedScope)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Category threshold configuration not found for " + assetClass + " (" + normalizedScope + ")."));

        String previousState = formatAuditState(entity);

        switch (assetClass) {
            case BED -> {
                if (thresholdValue != null) {
                    if (!Double.isFinite(thresholdValue) || thresholdValue < 0.0 || thresholdValue > 100.0) {
                        throw new IllegalArgumentException("Beds threshold must be a finite percentage between 0 and 100.");
                    }
                    entity.setThresholdValue(thresholdValue);
                }
            }
            case OXYGEN -> {
                if (thresholdValue != null) {
                    if (!Double.isFinite(thresholdValue) || thresholdValue < 0.0) {
                        throw new IllegalArgumentException("Oxygen safety reserve must be a finite non-negative quantity.");
                    }
                    entity.setThresholdValue(thresholdValue);
                }
            }
            case MEDICINE -> {
                if (thresholdValue != null) {
                    if (!Double.isFinite(thresholdValue) || thresholdValue < 0.0 || thresholdValue > 365.0) {
                        throw new IllegalArgumentException(
                                "Medicines minimum days of cover must be a finite number between 0 and 365 days.");
                    }
                    entity.setThresholdValue(thresholdValue);
                }
            }
        }

        if (enabled != null) {
            entity.setEnabled(enabled);
        }

        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        entity.setUpdatedBy(actor.username());

        CategorySafetyThreshold saved = repository.save(entity);
        String newState = formatAuditState(saved);

        auditEventService.recordEvent(
                "CATEGORY_SAFETY_THRESHOLD",
                saved.getId(),
                "CATEGORY_THRESHOLD_UPDATED",
                previousState,
                newState,
                actor.username(),
                actor.role(),
                normalizedScope,
                "Updated category-wide " + categoryLabel(assetClass) + " threshold (" + normalizedScope + ")",
                null
        );

        return toResponse(saved);
    }

    private String normalizeScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return CategorySafetyThreshold.SCOPE_SYNTHETIC;
        }
        String norm = scope.trim().toUpperCase(Locale.ROOT);
        if (!CategorySafetyThreshold.SCOPE_SYNTHETIC.equals(norm)
                && !CategorySafetyThreshold.SCOPE_GENUINE.equals(norm)) {
            throw new IllegalArgumentException("Invalid configuration scope: " + scope);
        }
        return norm;
    }

    private int orderIndex(AssetClass assetClass) {
        return switch (assetClass) {
            case BED -> 0;
            case OXYGEN -> 1;
            case MEDICINE -> 2;
        };
    }

    private String categoryLabel(AssetClass assetClass) {
        return switch (assetClass) {
            case BED -> "Beds";
            case OXYGEN -> "Oxygen";
            case MEDICINE -> "Medicines";
        };
    }

    private String ruleDescription(AssetClass assetClass) {
        return switch (assetClass) {
            case BED -> "Available capacity percentage below configured threshold";
            case OXYGEN -> "Closing stock at or below configured safety reserve";
            case MEDICINE -> "Days of cover (closing stock / 7-day avg daily issue) below threshold, plus stockout / unmet demand > 0";
        };
    }

    private String formatAuditState(CategorySafetyThreshold e) {
        String val = e.getThresholdValue() == null ? "EVENT" : String.valueOf(e.getThresholdValue());
        return val + " " + e.getMeasurementUnit() + " (enabled=" + Boolean.TRUE.equals(e.getEnabled()) + ")";
    }

    private CategoryThresholdResponse toResponse(CategorySafetyThreshold e) {
        return new CategoryThresholdResponse(
                e.getId(),
                e.getAssetClass(),
                categoryLabel(e.getAssetClass()),
                e.getConfigurationScope(),
                e.getRuleType(),
                ruleDescription(e.getAssetClass()),
                e.getComparisonOperator(),
                e.getThresholdValue(),
                e.getMeasurementUnit(),
                true,
                Boolean.TRUE.equals(e.getEnabled()),
                e.getUpdatedBy(),
                e.getUpdatedAt()
        );
    }
}
