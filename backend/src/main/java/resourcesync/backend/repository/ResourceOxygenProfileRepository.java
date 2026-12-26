package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ResourceOxygenProfile;

public interface ResourceOxygenProfileRepository extends JpaRepository<ResourceOxygenProfile, Long> {
}
