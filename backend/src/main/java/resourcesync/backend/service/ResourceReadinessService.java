package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.MlModelRegistryEntry;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.entity.ResourceResearchMapping;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.enums.ReadinessState;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.MlModelRegistryRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceBedProfileRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceResearchMappingRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class ResourceReadinessService {

    public static final int MIN_HISTORY_DAYS = 90;
    public static final int TARGET_HISTORY_DAYS = 180;

    public record ResourceReadinessSummary(
            Long resourceId,
            String resourceCode,
            String resourceName,
            String departmentCode,
            String categoryCode,
            AssetClass assetClass,
            String canonicalUnit,
            ReadinessState readinessState,
            boolean profileExists,
            boolean subtypeVerified,
            boolean capacityVerified,
            int approvedObservationCount,
            int minimumHistoryDays,
            int targetHistoryDays,
            int calendarSpanDays,
            int missingDaysInWindow,
            LocalDate earliestApprovedDate,
            LocalDate latestApprovedDate,
            Integer daysSinceLatestObservation,
            String freshnessStatus,
            Double meanQualityScore,
            String researchMappingStatus,
            String mappedResearchCategory,
            boolean compatibleApprovedModelAvailable,
            boolean forecastingEnabled,
            String provenanceStatus,
            boolean quarantined,
            List<String> blockingReasons
    ) {
    }

    private final ResourceRepository resourceRepository;
    private final ResourceBedProfileRepository bedProfileRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final AssetDqAssessmentRepository assetDqRepository;
    private final DataQualityAssessmentRepository legacyDqRepository;
    private final ResourceResearchMappingRepository mappingRepository;
    private final MlModelRegistryRepository modelRegistryRepository;
    private final SingleHospitalGuard singleHospitalGuard;

    public ResourceReadinessService(
            ResourceRepository resourceRepository,
            ResourceBedProfileRepository bedProfileRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            AssetDqAssessmentRepository assetDqRepository,
            DataQualityAssessmentRepository legacyDqRepository,
            ResourceResearchMappingRepository mappingRepository,
            MlModelRegistryRepository modelRegistryRepository,
            SingleHospitalGuard singleHospitalGuard
    ) {
        this.resourceRepository = resourceRepository;
        this.bedProfileRepository = bedProfileRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.assetDqRepository = assetDqRepository;
        this.legacyDqRepository = legacyDqRepository;
        this.mappingRepository = mappingRepository;
        this.modelRegistryRepository = modelRegistryRepository;
        this.singleHospitalGuard = singleHospitalGuard;
    }

    @Transactional(readOnly = true)
    public List<ResourceReadinessSummary> computeAllActiveReadiness() {
        singleHospitalGuard.requireSingleActiveHospital();
        return resourceRepository.findByActiveTrue().stream()
                .map(this::evaluateResource)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResourceReadinessSummary computeReadiness(Long resourceId) {
        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        return evaluateResource(resource);
    }

    private ResourceReadinessSummary evaluateResource(Resource resource) {
        List<String> blocking = new ArrayList<>();
        ProvenanceStatus resProv = resource.getProvenanceStatus() == null
                ? ProvenanceStatus.UNVERIFIED_PENDING_REVIEW
                : resource.getProvenanceStatus();
        boolean resourceQuarantined = Boolean.TRUE.equals(resource.getQuarantined())
                || resProv == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || resProv == ProvenanceStatus.UNKNOWN_PROVENANCE;
        if (resourceQuarantined) {
            blocking.add("Resource provenance is " + resProv.name()
                    + " (quarantined) — excluded from genuine-data readiness until documented hospital verification.");
        }

        boolean profileExists = false;
        boolean subtypeVerified = false;
        boolean capacityVerified = false;

        switch (resource.getAssetClass()) {
            case BED -> {
                Optional<ResourceBedProfile> p = bedProfileRepository.findById(resource.getId());
                if (p.isPresent()) {
                    profileExists = true;
                    subtypeVerified = p.get().getBedSubtype() != null
                            && !ResourceBedProfile.UNSPECIFIED_SUBTYPE.equals(p.get().getBedSubtype());
                    capacityVerified = p.get().getVerifiedPhysicalCapacity() != null
                            && p.get().getCapacityVerifiedBy() != null
                            && p.get().getCapacityVerifiedAt() != null;
                }
                if (!profileExists) blocking.add("Bed profile is missing.");
                if (profileExists && !subtypeVerified) {
                    blocking.add("Bed subtype is unverified (UNSPECIFIED_PENDING_VERIFICATION).");
                }
                if (profileExists && !capacityVerified) {
                    blocking.add("Verified physical capacity has not been attested by ADMIN.");
                }
            }
            case OXYGEN -> {
                Optional<ResourceOxygenProfile> p = oxygenProfileRepository.findById(resource.getId());
                if (p.isPresent()) {
                    profileExists = true;
                    subtypeVerified = p.get().getOxygenAssetType() != null;
                    capacityVerified = (p.get().getStorageCapacity() != null || p.get().getRatedFlowCapacity() != null)
                            && p.get().getCapacityVerifiedBy() != null
                            && p.get().getCapacityVerifiedAt() != null;
                }
                if (!profileExists) blocking.add("Oxygen asset profile is missing.");
                if (profileExists && !capacityVerified) {
                    blocking.add("Oxygen storage/flow capacity has not been attested by ADMIN.");
                }
            }
            case MEDICINE -> {
                Optional<ResourceMedicineProfile> p = medicineProfileRepository.findById(resource.getId());
                if (p.isPresent()) {
                    profileExists = true;
                    subtypeVerified = true;
                    capacityVerified = p.get().getMaxStorageCapacity() != null
                            && p.get().getCapacityVerifiedBy() != null
                            && p.get().getCapacityVerifiedAt() != null;
                }
                if (!profileExists) blocking.add("Medicine SKU profile is missing.");
            }
        }

        List<LocalDate> approvedDates = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        collectApprovedEligibleHistory(resource, approvedDates, scores);

        approvedDates.sort(LocalDate::compareTo);
        int approvedCount = approvedDates.size();
        LocalDate earliest = approvedDates.isEmpty() ? null : approvedDates.get(0);
        LocalDate latest = approvedDates.isEmpty() ? null : approvedDates.get(approvedDates.size() - 1);
        int span = (earliest == null || latest == null)
                ? 0
                : (int) ChronoUnit.DAYS.between(earliest, latest) + 1;
        int missingDays = Math.max(0, span - approvedCount);

        Integer daysSinceLatest = latest == null
                ? null
                : (int) Math.max(0L, ChronoUnit.DAYS.between(latest, LocalDate.now()));
        String freshnessStatus;
        if (latest == null) {
            freshnessStatus = "NO_DATA";
        } else if (daysSinceLatest <= 1) {
            freshnessStatus = missingDays == 0 ? "FRESH" : "DISCONTINUOUS";
        } else {
            freshnessStatus = "STALE";
        }

        Double meanDq = scores.isEmpty()
                ? null
                : Math.round(scores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0) * 100.0) / 100.0;

        if (approvedCount < MIN_HISTORY_DAYS) {
            blocking.add("Insufficient verified continuous history: "
                    + approvedCount + " / " + MIN_HISTORY_DAYS + " minimum approved days.");
        }
        if (missingDays > 0) {
            blocking.add("Observation history contains " + missingDays + " missing calendar day(s).");
        }
        if ("STALE".equals(freshnessStatus)) {
            blocking.add("Latest approved observation is stale (" + daysSinceLatest + " day(s) behind today).");
        }
        if (meanDq != null && meanDq < 65.0) {
            blocking.add("Mean data quality score is below 65.0 (" + meanDq + ").");
        }

        // Check research mapping (only active, approved, non-expired mappings count)
        LocalDate today = LocalDate.now();
        List<ResourceResearchMapping> activeMappings =
                mappingRepository.findByResourceIdAndActiveTrue(resource.getId()).stream()
                        .filter(m -> m.getExpiresAt() != null && !m.getExpiresAt().isBefore(today))
                        .toList();
        String mappingStatus = activeMappings.isEmpty() ? "UNMAPPED" : "APPROVED";
        String mappedCategory = activeMappings.isEmpty()
                ? null
                : activeMappings.get(0).getResearchCategoryCode();

        if (activeMappings.isEmpty() && resource.getAssetClass() == AssetClass.BED) {
            blocking.add("Research model category mapping is not established (unmapped).");
        }

        // Check immutable model registry — frozen NHS 141-feature models are unseen_hospital_compatible=false
        List<MlModelRegistryEntry> matchingModels = modelRegistryRepository.findByAssetClass(resource.getAssetClass())
                .stream()
                .filter(m -> mappedCategory == null || mappedCategory.equals(m.getResearchCategoryCode()))
                .filter(m -> Boolean.TRUE.equals(m.getUnseenHospitalCompatible()))
                .filter(m -> Boolean.TRUE.equals(m.getApprovedForOperationalUse()))
                .toList();
        boolean modelApproved = !matchingModels.isEmpty();
        if (!modelApproved) {
            blocking.add("No compatible operationally approved forecasting model exists in registry.");
        }

        ReadinessState state = determineState(
                profileExists,
                subtypeVerified,
                approvedCount,
                missingDays,
                freshnessStatus,
                meanDq,
                modelApproved
        );

        return new ResourceReadinessSummary(
                resource.getId(),
                resource.getResourceCode(),
                resource.getResourceName(),
                resource.getDepartment().getDepartmentCode(),
                resource.getCategory().getCategoryCode(),
                resource.getAssetClass(),
                resource.getUnitOfMeasurement(),
                state,
                profileExists,
                subtypeVerified,
                capacityVerified,
                approvedCount,
                MIN_HISTORY_DAYS,
                TARGET_HISTORY_DAYS,
                span,
                missingDays,
                earliest,
                latest,
                daysSinceLatest,
                freshnessStatus,
                meanDq,
                mappingStatus,
                mappedCategory,
                modelApproved,
                false,
                resProv.name(),
                resourceQuarantined,
                blocking
        );
    }

    private ReadinessState determineState(
            boolean profileExists,
            boolean subtypeVerified,
            int approvedCount,
            int missingDays,
            String freshnessStatus,
            Double meanDq,
            boolean modelApproved
    ) {
        if (!profileExists) {
            return ReadinessState.NO_PROFILE;
        }
        if (approvedCount >= MIN_HISTORY_DAYS
                && ("STALE".equals(freshnessStatus) || (meanDq != null && meanDq < 65.0))) {
            return ReadinessState.SUSPENDED_STALE_OR_DRIFT;
        }
        if (approvedCount < MIN_HISTORY_DAYS) {
            return ReadinessState.COLLECTING_INITIAL_DATA;
        }
        if (!subtypeVerified || approvedCount < TARGET_HISTORY_DAYS || missingDays > 0 || !"FRESH".equals(freshnessStatus)) {
            return ReadinessState.MIN_HISTORY_MET_PENDING_AUDIT;
        }
        if (!modelApproved) {
            return ReadinessState.DATA_READY_MODEL_UNVERIFIED;
        }
        return ReadinessState.EVALUATED_AWAITING_APPROVAL;
    }

    private void collectApprovedEligibleHistory(
            Resource resource,
            List<LocalDate> approvedDates,
            List<Double> scores
    ) {
        switch (resource.getAssetClass()) {
            case BED -> {
                ProvenanceStatus resProv = resource.getProvenanceStatus();
                boolean resQuarantined = Boolean.TRUE.equals(resource.getQuarantined())
                        || resProv == ProvenanceStatus.CONFIRMED_SYNTHETIC
                        || resProv == ProvenanceStatus.UNKNOWN_PROVENANCE;
                if (resQuarantined) {
                    return;
                }
                for (ResourceDailySnapshot s : bedSnapshotRepository.findByResourceIdAndDatasetMode(
                        resource.getId(), ResourceDailySnapshot.GENUINE_HOSPITAL)) {
                    if (Boolean.TRUE.equals(s.getQuarantined())
                            || s.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC
                            || s.getProvenanceStatus() == ProvenanceStatus.UNKNOWN_PROVENANCE
                            || !ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus())
                            || !"CONFIRMED".equalsIgnoreCase(s.getDataReliability())
                            || s.getVerifiedBy() == null || s.getVerifiedBy().isBlank()
                            || s.getVerifiedAt() == null
                            || ObservationSourceValidator.isInvalidOrSyntheticSource(s.getDataSource(), s.getRemarks())) {
                        continue;
                    }
                    approvedDates.add(s.getSnapshotDate());
                    Optional<AssetDqAssessment> v2 = assetDqRepository.findByObservationTypeAndObservationId(
                            AssetClass.BED, s.getId());
                    if (v2.isPresent()) {
                        scores.add(v2.get().getQualityScore());
                    } else {
                        legacyDqRepository.findBySnapshotId(s.getId())
                                .map(DataQualityAssessment::getQualityScore)
                                .ifPresent(scores::add);
                    }
                }
            }
            case OXYGEN -> {
                for (OxygenDailyObservation o : oxygenRepository
                        .findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                                resource.getId(),
                                OxygenDailyObservation.GENUINE_HOSPITAL,
                                OxygenDailyObservation.APPROVED)) {
                    if (!"CONFIRMED".equalsIgnoreCase(o.getDataReliability())
                            || o.getVerifiedBy() == null || o.getVerifiedAt() == null
                            || ObservationSourceValidator.isInvalidOrSyntheticSource(o.getDataSource(), o.getRemarks())) {
                        continue;
                    }
                    approvedDates.add(o.getObservationDate());
                    assetDqRepository.findByObservationTypeAndObservationId(AssetClass.OXYGEN, o.getId())
                            .map(AssetDqAssessment::getQualityScore)
                            .ifPresent(scores::add);
                }
            }
            case MEDICINE -> {
                for (MedicineDailyObservation m : medicineRepository
                        .findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                                resource.getId(),
                                MedicineDailyObservation.GENUINE_HOSPITAL,
                                MedicineDailyObservation.APPROVED)) {
                    if (!"CONFIRMED".equalsIgnoreCase(m.getDataReliability())
                            || m.getVerifiedBy() == null || m.getVerifiedAt() == null
                            || ObservationSourceValidator.isInvalidOrSyntheticSource(m.getDataSource(), m.getRemarks())) {
                        continue;
                    }
                    approvedDates.add(m.getObservationDate());
                    assetDqRepository.findByObservationTypeAndObservationId(AssetClass.MEDICINE, m.getId())
                            .map(AssetDqAssessment::getQualityScore)
                            .ifPresent(scores::add);
                }
            }
        }
    }
}
