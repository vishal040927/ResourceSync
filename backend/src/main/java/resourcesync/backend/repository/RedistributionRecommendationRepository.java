package resourcesync.backend.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import resourcesync.backend.entity.RedistributionRecommendation;

import java.util.List;

public interface RedistributionRecommendationRepository extends JpaRepository<RedistributionRecommendation, Long> {

    @EntityGraph(attributePaths = {"sourceResource", "destinationResource", "sourceResource.department", "destinationResource.department"})
    List<RedistributionRecommendation> findAllByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"sourceResource", "destinationResource", "sourceResource.department", "destinationResource.department"})
    List<RedistributionRecommendation> findByApprovalStatusOrderByCreatedAtDesc(String approvalStatus);
}
