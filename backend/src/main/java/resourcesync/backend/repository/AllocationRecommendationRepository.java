package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.AllocationRecommendation;

import java.util.List;
import java.util.Optional;

public interface AllocationRecommendationRepository extends JpaRepository<AllocationRecommendation, Long> {

    @EntityGraph(attributePaths = {"resource", "resource.department"})
    List<AllocationRecommendation> findAllByOrderByPriorityScoreDescCreatedAtDesc();

    @EntityGraph(attributePaths = {"resource", "resource.department"})
    List<AllocationRecommendation> findByApprovalStatusOrderByPriorityScoreDescCreatedAtDesc(String approvalStatus);

    Optional<AllocationRecommendation> findByDedupeKeyAndApprovalStatus(String dedupeKey, String approvalStatus);
}
