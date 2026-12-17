package resourcesync.backend.repository;

import resourcesync.backend.entity.ResourceCurrentStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ResourceCurrentStatusRepository
        extends JpaRepository<ResourceCurrentStatus, Long> {

    Optional<ResourceCurrentStatus> findByResourceId(Long resourceId);

    boolean existsByResourceId(Long resourceId);

    List<ResourceCurrentStatus> findByAvailabilityStatus(String availabilityStatus);

    List<ResourceCurrentStatus> findByDataReliability(String dataReliability);

    List<ResourceCurrentStatus> findByAvailabilityStatusAndDataReliability(
            String availabilityStatus,
            String dataReliability
    );
}