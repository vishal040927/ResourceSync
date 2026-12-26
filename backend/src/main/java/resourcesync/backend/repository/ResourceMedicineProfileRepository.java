package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.ResourceMedicineProfile;

public interface ResourceMedicineProfileRepository extends JpaRepository<ResourceMedicineProfile, Long> {
}
