package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ResourceBedProfile;

public interface ResourceBedProfileRepository extends JpaRepository<ResourceBedProfile, Long> {
}
