package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.CategorySafetyThreshold;
import resourcesync.backend.enums.AssetClass;

import java.util.List;
import java.util.Optional;

public interface CategorySafetyThresholdRepository extends JpaRepository<CategorySafetyThreshold, Long> {

    List<CategorySafetyThreshold> findByHospitalIdAndConfigurationScopeOrderByAssetClassAsc(
            Long hospitalId,
            String configurationScope
    );

    Optional<CategorySafetyThreshold> findByHospitalIdAndAssetClassAndConfigurationScope(
            Long hospitalId,
            AssetClass assetClass,
            String configurationScope
    );
}
