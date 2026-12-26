package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.AssetCurrentSummary;

public interface AssetCurrentSummaryRepository extends JpaRepository<AssetCurrentSummary, Long> {
}
