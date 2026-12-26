package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.MlModelRegistryEntry;
import resourcesync.backend.enums.AssetClass;

import java.util.List;

public interface MlModelRegistryRepository extends JpaRepository<MlModelRegistryEntry, String> {

    List<MlModelRegistryEntry> findByAssetClass(AssetClass assetClass);

    List<MlModelRegistryEntry> findByResearchCategoryCode(String researchCategoryCode);
}
