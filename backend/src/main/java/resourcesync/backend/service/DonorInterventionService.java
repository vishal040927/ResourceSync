
package resourcesync.backend.service;

import resourcesync.backend.dto.request.DonorInterventionRequest;
import resourcesync.backend.dto.response.DonorInterventionResponse;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DonorInterventionService {

    private static final int MAX_OBSERVATION_AGE_DAYS = 3;

    private static final double MINIMUM_QUALITY_SCORE = 65.0;

    private static final double EPSILON = 0.000001;

    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository snapshotRepository;
    private final DataQualityAssessmentRepository qualityAssessmentRepository;
    private final SingleHospitalGuard singleHospitalGuard;

    public DonorInterventionService(
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository snapshotRepository,
            DataQualityAssessmentRepository qualityAssessmentRepository,
            SingleHospitalGuard singleHospitalGuard) {

        this.resourceRepository = resourceRepository;
        this.snapshotRepository = snapshotRepository;
        this.qualityAssessmentRepository = qualityAssessmentRepository;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    @Transactional(readOnly = true)
    public DonorInterventionResponse recommendDonors(
            DonorInterventionRequest request) {

        validateRequest(request);
        singleHospitalGuard.requireSingleActiveHospital();

        Resource recipient = resourceRepository
                .findById(request.getRecipientResourceId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Recipient resource not found."));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(recipient);

        if (isQuarantinedResource(recipient)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Recipient resource is quarantined pending provenance verification.");
        }

        if (!Boolean.TRUE.equals(recipient.getActive())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recipient resource is inactive.");
        }

        if (recipient.getAssetClass() != AssetClass.BED) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Bed donor intervention analysis supports BED resources only.");
        }

        Department recipientDepartment = recipient.getDepartment();

        if (recipientDepartment == null
                || !recipientDepartment.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recipient department is inactive or unavailable.");
        }

        double requiredQuantity = request.getRequiredQuantity();

        LocalDate today = LocalDate.now();

        LocalDate earliestEligibleDate =
                today.minusDays(MAX_OBSERVATION_AGE_DAYS);

        // Retrieve genuine hospital observations within the
        // permitted observation-age window.
        List<ResourceDailySnapshot> recentSnapshots =
                snapshotRepository.findBySnapshotDateBetweenAndDatasetMode(
                        earliestEligibleDate,
                        today,
                        ResourceDailySnapshot.GENUINE_HOSPITAL
                );

        // Keep only observations that satisfy the basic
        // genuine-data eligibility rules.
        List<ResourceDailySnapshot> eligibleSnapshots =
                new ArrayList<>();

        List<Long> eligibleSnapshotIds = new ArrayList<>();

        for (ResourceDailySnapshot snapshot : recentSnapshots) {

            if (!isEligibleSnapshot(snapshot)) {
                continue;
            }

            eligibleSnapshots.add(snapshot);
            eligibleSnapshotIds.add(snapshot.getId());
        }

        // Retrieve quality assessments in one batch.
        List<DataQualityAssessment> assessments =
                eligibleSnapshotIds.isEmpty()
                        ? List.of()
                        : qualityAssessmentRepository
                                .findAllBySnapshotIdIn(eligibleSnapshotIds);

        Map<Long, DataQualityAssessment> assessmentBySnapshotId =
                new HashMap<>();

        for (DataQualityAssessment assessment : assessments) {

            if (assessment == null
                    || assessment.getSnapshot() == null
                    || assessment.getSnapshot().getId() == null) {
                continue;
            }

            assessmentBySnapshotId.put(
                    assessment.getSnapshot().getId(),
                    assessment
            );
        }

        // Select the latest eligible genuine observation
        // for each resource.
        Map<Long, ResourceDailySnapshot> latestSnapshots =
                new HashMap<>();

        Map<Long, DataQualityAssessment> latestAssessments =
                new HashMap<>();

        for (ResourceDailySnapshot snapshot : eligibleSnapshots) {

            DataQualityAssessment assessment =
                    assessmentBySnapshotId.get(snapshot.getId());

            if (!isEligibleAssessment(assessment)) {
                continue;
            }

            Long resourceId = snapshot.getResource().getId();

            if (resourceId == null) {
                continue;
            }

            ResourceDailySnapshot existing =
                    latestSnapshots.get(resourceId);

            if (existing == null
                    || snapshot.getSnapshotDate().isAfter(
                            existing.getSnapshotDate())) {

                latestSnapshots.put(resourceId, snapshot);
                latestAssessments.put(resourceId, assessment);
            }
        }

        List<DonorInterventionResponse.DonorCandidate> donors =
                new ArrayList<>();

        for (Map.Entry<Long, ResourceDailySnapshot> entry
                : latestSnapshots.entrySet()) {

            ResourceDailySnapshot snapshot = entry.getValue();

            Resource donorResource = snapshot.getResource();

            if (donorResource == null
                    || donorResource.getId() == null
                    || donorResource.getId().equals(recipient.getId())) {
                continue;
            }

            if (!Boolean.TRUE.equals(donorResource.getActive())) {
                continue;
            }

            Department donorDepartment = donorResource.getDepartment();

            if (donorDepartment == null
                    || !donorDepartment.isActive()) {
                continue;
            }

            // Donors must belong to a different department.
            if (donorDepartment.getId().equals(
                    recipientDepartment.getId())) {
                continue;
            }

            // Match exact resource identity, category and measurement unit.
            if (!isCompatible(recipient, donorResource)) {
                continue;
            }

            DonorInterventionResponse.DonorCandidate candidate =
                    calculateDonorCapacity(snapshot, donorResource);

            if (candidate != null
                    && candidate.getSafeSurplusQuantity() > EPSILON) {

                donors.add(candidate);
            }
        }

        // Prefer the donor with the largest safe surplus.
        donors.sort(
                Comparator.comparingDouble(
                        DonorInterventionResponse.DonorCandidate
                                ::getSafeSurplusQuantity
                ).reversed()
        );

        double remaining = requiredQuantity;
        double totalSafeCapacity = 0;

        for (DonorInterventionResponse.DonorCandidate donor : donors) {

            totalSafeCapacity += donor.getSafeSurplusQuantity();

            if (remaining <= EPSILON) {
                donor.setRecommendedTransferQuantity(0);
                donor.setRemainingAvailableAfterTransfer(
                        donor.getAvailableQuantity());
                continue;
            }

            double recommended = Math.min(
                    remaining,
                    donor.getSafeSurplusQuantity()
            );

            recommended = roundQuantity(recommended);

            double remainingAvailable = roundQuantity(
                    donor.getAvailableQuantity() - recommended
            );

            donor.setRecommendedTransferQuantity(recommended);
            donor.setRemainingAvailableAfterTransfer(
                    remainingAvailable);

            remaining = roundQuantity(remaining - recommended);
        }

        boolean sufficient = remaining <= EPSILON;

        DonorInterventionResponse response =
                new DonorInterventionResponse();

        response.setRecipientResourceId(recipient.getId());
        response.setRecipientResourceName(
                recipient.getResourceName());
        response.setRecipientDepartment(
                recipientDepartment.getDepartmentName());

        response.setRequiredQuantity(requiredQuantity);
        response.setTotalSafeDonorQuantity(
                roundQuantity(totalSafeCapacity));
        response.setRemainingShortage(
                Math.max(0, roundQuantity(remaining)));

        response.setSufficientDonorCapacity(sufficient);

        response.setRecommendationStatus(
                sufficient
                        ? "SUFFICIENT_SAFE_DONOR_CAPACITY"
                        : donors.isEmpty()
                            ? "NO_SAFE_DONOR_AVAILABLE"
                            : "PARTIAL_DONOR_CAPACITY"
        );

        response.setRecommendationNote(
                sufficient
                        ? "Compatible donor departments have sufficient "
                            + "recorded surplus above their configured "
                            + "safety reserves. Observations must satisfy "
                            + "the 3-day freshness and data-quality rules. "
                            + "This is an advisory recommendation only."
                        : "Eligible recorded donor surplus is insufficient "
                            + "to meet the requested quantity without "
                            + "breaching configured safety reserves. "
                            + "Do not assume a transfer is safe."
        );

        response.setDonors(donors);

        return response;
    }

    private boolean isEligibleSnapshot(
            ResourceDailySnapshot snapshot) {

        if (snapshot == null
                || snapshot.getId() == null
                || snapshot.getResource() == null
                || snapshot.getResource().getId() == null
                || snapshot.getSnapshotDate() == null) {
            return false;
        }

        if (!ResourceDailySnapshot.GENUINE_HOSPITAL.equals(
                normalize(snapshot.getDatasetMode()))) {
            return false;
        }

        // Only approved, non-quarantined, non-synthetic genuine observations
        // may contribute to donor capacity recommendations.
        String verificationStatus =
                normalize(snapshot.getVerificationStatus());

        if (!ResourceDailySnapshot.APPROVED.equals(verificationStatus)
                || snapshot.getVerifiedBy() == null || snapshot.getVerifiedBy().isBlank()
                || snapshot.getVerifiedAt() == null) {
            return false;
        }

        Resource resource = snapshot.getResource();

        if (resource.getDepartment() == null) {
            return false;
        }

        if (Boolean.TRUE.equals(snapshot.getQuarantined())
                || isQuarantinedProvenance(snapshot.getProvenanceStatus())
                || isQuarantinedResource(resource)) {
            return false;
        }

        String source = normalize(snapshot.getDataSource());
        String remarks = normalize(snapshot.getRemarks());

        return !ObservationSourceValidator.isInvalidOrSyntheticSource(source, remarks);
    }

    private boolean isQuarantinedResource(Resource resource) {
        return Boolean.TRUE.equals(resource.getQuarantined())
                || isQuarantinedProvenance(resource.getProvenanceStatus());
    }

    private boolean isQuarantinedProvenance(ProvenanceStatus status) {
        return status == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || status == ProvenanceStatus.UNKNOWN_PROVENANCE;
    }

    private boolean isEligibleAssessment(
            DataQualityAssessment assessment) {

        if (assessment == null
                || assessment.getQualityScore() == null
                || assessment.getQualityLevel() == null) {
            return false;
        }

        double score = assessment.getQualityScore();

        return Double.isFinite(score)
                && score >= MINIMUM_QUALITY_SCORE;
    }

    private boolean isTestRecord(
            String source,
            String remarks) {

        return "TEST".equals(source)
                || "TEST DATA".equals(source)
                || remarks.contains("TEST ENTRY ONLY")
                || remarks.contains("ILLUSTRATIVE TEST")
                || remarks.contains("HARDENING TEST");
    }

    private DonorInterventionResponse.DonorCandidate calculateDonorCapacity(
            ResourceDailySnapshot snapshot,
            Resource donorResource) {

        Double totalValue = snapshot.getTotalQuantity();
        Double availableValue = snapshot.getAvailableQuantity();

        if (totalValue == null || availableValue == null) {
            return null;
        }

        double total = totalValue;
        double available = availableValue;

        if (!Double.isFinite(total)
                || !Double.isFinite(available)
                || total <= 0
                || available < 0
                || available > total) {
            return null;
        }

        String reliability = snapshot.getDataReliability();

        if (reliability == null
                || reliability.isBlank()
                || "UNKNOWN".equalsIgnoreCase(reliability)) {
            return null;
        }

        // Use the donor resource's own configured safety threshold.
        Double thresholdValue =
                donorResource.getSafetyThresholdPercentage();

        if (thresholdValue == null
                || !Double.isFinite(thresholdValue)
                || thresholdValue < 0
                || thresholdValue > 100) {
            return null;
        }

        double safetyReserve =
                total * thresholdValue / 100.0;

        double safeSurplus = Math.max(
                0,
                available - safetyReserve
        );

        if (safeSurplus <= EPSILON) {
            return null;
        }

        Department department = donorResource.getDepartment();

        DonorInterventionResponse.DonorCandidate candidate =
                new DonorInterventionResponse.DonorCandidate();

        candidate.setResourceId(donorResource.getId());
        candidate.setResourceName(donorResource.getResourceName());
        candidate.setResourceCode(donorResource.getResourceCode());
        candidate.setDepartmentName(department.getDepartmentName());

        candidate.setTotalQuantity(roundQuantity(total));
        candidate.setAvailableQuantity(roundQuantity(available));
        candidate.setSafetyReserveQuantity(
                roundQuantity(safetyReserve));
        candidate.setSafeSurplusQuantity(
                roundQuantity(safeSurplus));

        candidate.setRecommendedTransferQuantity(0);
        candidate.setRemainingAvailableAfterTransfer(
                roundQuantity(available));

        candidate.setDataReliability(reliability);

        // This field represents when the snapshot was recorded.
        candidate.setLastUpdatedAt(
                snapshot.getRecordedAt() == null
                        ? null
                        : snapshot.getRecordedAt().toString()
        );

        return candidate;
    }

    private boolean isCompatible(
            Resource recipient,
            Resource donor) {

        if (recipient.getCategory() == null
                || donor.getCategory() == null) {
            return false;
        }

        String recipientCategory =
                normalize(recipient.getCategory().getCategoryCode());

        String donorCategory =
                normalize(donor.getCategory().getCategoryCode());

        String recipientName =
                normalize(recipient.getResourceName());

        String donorName =
                normalize(donor.getResourceName());

        String recipientUnit =
                normalize(recipient.getUnitOfMeasurement());

        String donorUnit =
                normalize(donor.getUnitOfMeasurement());

        return !recipientCategory.isBlank()
                && recipient.getAssetClass() == donor.getAssetClass()
                && recipientCategory.equals(donorCategory)
                && !recipientName.isBlank()
                && recipientName.equals(donorName)
                && !recipientUnit.isBlank()
                && recipientUnit.equals(donorUnit);
    }

    private void validateRequest(DonorInterventionRequest request) {

        if (request == null
                || request.getRecipientResourceId() == null
                || request.getRequiredQuantity() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recipient resource and required quantity are required.");
        }

        double quantity = request.getRequiredQuantity();

        if (!Double.isFinite(quantity) || quantity <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Required quantity must be a finite positive number.");
        }
    }

    private String normalize(String value) {

        if (value == null) {
            return "";
        }

        return value.trim().toUpperCase(Locale.ROOT);
    }

    private double roundQuantity(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
