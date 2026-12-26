package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.dto.request.ResourceAvailabilityRequest;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.util.SecurityActorUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ResourceDailySnapshotService {

    private static final String AUTO_VALIDATED_ACTOR = "AUTO_BACKEND_VALIDATION";

    private final ResourceDailySnapshotRepository snapshotRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceCurrentStatusRepository statusRepository;
    private final DataQualityAssessmentService dataQualityAssessmentService;
    private final AssetDqV2Service assetDqV2Service;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;

    public ResourceDailySnapshotService(
            ResourceDailySnapshotRepository snapshotRepository,
            ResourceRepository resourceRepository,
            ResourceCurrentStatusRepository statusRepository,
            DataQualityAssessmentService dataQualityAssessmentService,
            AssetDqV2Service assetDqV2Service,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService
    ) {
        this.snapshotRepository = snapshotRepository;
        this.resourceRepository = resourceRepository;
        this.statusRepository = statusRepository;
        this.dataQualityAssessmentService = dataQualityAssessmentService;
        this.assetDqV2Service = assetDqV2Service;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
    }

    public ResourceDailySnapshot createGenuineDailySnapshot(ResourceAvailabilityRequest request) {
        if (request == null || request.getResourceId() == null) {
            throw new IllegalArgumentException("Resource ID is required");
        }
        if (request.getSnapshotDate() == null) {
            throw new IllegalArgumentException("Observation date is required");
        }
        LocalDate selectedDate = request.getSnapshotDate();
        if (selectedDate.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Future-dated observations are not allowed");
        }

        Resource resource = resourceRepository.findById(request.getResourceId())
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        if (!Boolean.TRUE.equals(resource.getActive())) {
            throw new IllegalArgumentException("Cannot enter data for an inactive resource");
        }
        if (Boolean.TRUE.equals(resource.getQuarantined())) {
            throw new IllegalArgumentException(
                    "Cannot submit genuine operational observations for a quarantined resource pending provenance verification"
            );
        }
        if (resource.getAssetClass() != AssetClass.BED) {
            throw new IllegalArgumentException(
                    "Use the asset-specific oxygen or medicine observation endpoint for non-bed resources"
            );
        }

        validateManualEntry(request);

        if (snapshotRepository.existsByResourceIdAndSnapshotDateAndDatasetMode(
                resource.getId(), selectedDate, ResourceDailySnapshot.GENUINE_HOSPITAL)) {
            throw new IllegalArgumentException("An observation already exists for this resource on " + selectedDate);
        }

        double total = request.getTotalQuantity();
        double inUse = request.getInUseQuantity();
        double unavailable = request.getUnavailableQuantity() == null ? 0.0 : request.getUnavailableQuantity();
        double available = request.getAvailableQuantity() == null
                ? (total - inUse - unavailable)
                : request.getAvailableQuantity();

        String availability = calculateAvailabilityStatus(total, available);
        String reliability = normalize(request.getDataReliability());
        String dataSource = request.getDataSource() == null || request.getDataSource().isBlank()
                ? "HOSPITAL_MANUAL_ENTRY"
                : request.getDataSource().trim();

        if (ObservationSourceValidator.isInvalidOrSyntheticSource(dataSource, request.getRemarks())) {
            throw new IllegalArgumentException("Synthetic or test data sources are not permitted for genuine observations");
        }

        ResourceDailySnapshot snapshot = new ResourceDailySnapshot();
        snapshot.setResource(resource);
        snapshot.setSnapshotDate(selectedDate);
        snapshot.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
        snapshot.setVerificationStatus(ResourceDailySnapshot.APPROVED);
        snapshot.setVerifiedBy(AUTO_VALIDATED_ACTOR);
        snapshot.setVerifiedAt(LocalDateTime.now());
        snapshot.setVerificationRemarks("Accepted automatically by backend validation");
        snapshot.setTotalQuantity(total);
        snapshot.setAvailableQuantity(available);
        snapshot.setInUseQuantity(inUse);
        snapshot.setUnavailableQuantity(unavailable);
        snapshot.setAvailabilityStatus(availability);
        snapshot.setDataReliability(reliability);
        snapshot.setDataSource(dataSource);
        snapshot.setRemarks(request.getRemarks());

        ResourceDailySnapshot savedSnapshot = snapshotRepository.saveAndFlush(snapshot);

        dataQualityAssessmentService.assessSnapshot(savedSnapshot.getId());
        assetDqV2Service.assessBedSnapshot(savedSnapshot);
        updateCurrentStatusIfCurrent(savedSnapshot, AUTO_VALIDATED_ACTOR);

        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        auditEventService.recordEvent("BED_SNAPSHOT", savedSnapshot.getId(), "AUTO_VALIDATED_ACCEPTED",
                null, ResourceDailySnapshot.APPROVED, actor.username(), actor.role(),
                null, "Manual bed observation accepted automatically by backend validation", null);
        return savedSnapshot;
    }

    private void updateCurrentStatusIfCurrent(ResourceDailySnapshot snapshot, String verifiedBy) {
        if (snapshot.getSnapshotDate() == null
                || !snapshot.getSnapshotDate().equals(LocalDate.now())) {
            return;
        }
        ResourceCurrentStatus currentStatus =
                statusRepository.findByResourceId(snapshot.getResource().getId()).orElse(null);
        if (currentStatus == null) {
            currentStatus = new ResourceCurrentStatus();
            currentStatus.setResource(snapshot.getResource());
        }
        currentStatus.setTotalQuantity(snapshot.getTotalQuantity());
        currentStatus.setAvailableQuantity(snapshot.getAvailableQuantity());
        currentStatus.setInUseQuantity(snapshot.getInUseQuantity());
        currentStatus.setUnavailableQuantity(snapshot.getUnavailableQuantity());
        currentStatus.setAvailabilityStatus(snapshot.getAvailabilityStatus());
        currentStatus.setDataReliability(snapshot.getDataReliability());
        currentStatus.setDataSource(snapshot.getDataSource());
        currentStatus.setRemarks(snapshot.getRemarks());
        currentStatus.setSourceSnapshotId(snapshot.getId());
        currentStatus.setAsOfDate(snapshot.getSnapshotDate());
        currentStatus.setVerifiedBy(verifiedBy);
        statusRepository.saveAndFlush(currentStatus);
    }

    private void validateManualEntry(ResourceAvailabilityRequest request) {
        Double total = request.getTotalQuantity();
        Double inUse = request.getInUseQuantity();
        Double unavailable = request.getUnavailableQuantity() == null ? 0.0 : request.getUnavailableQuantity();
        Double available = request.getAvailableQuantity() == null && total != null && inUse != null
                ? (total - inUse - unavailable)
                : request.getAvailableQuantity();

        if (total == null || available == null || inUse == null) {
            throw new IllegalArgumentException("Total capacity and occupied/in-use bed quantities are required");
        }
        if (!Double.isFinite(total) || !Double.isFinite(available)
                || !Double.isFinite(inUse) || !Double.isFinite(unavailable)) {
            throw new IllegalArgumentException("Quantities must be valid finite numbers");
        }
        if (total < 0 || available < 0 || inUse < 0 || unavailable < 0) {
            throw new IllegalArgumentException("Quantities cannot be negative");
        }
        if (Math.abs((available + inUse + unavailable) - total) > 0.000001) {
            throw new IllegalArgumentException("Total capacity must equal Available + Occupied/In Use + Unavailable");
        }
        if (request.getDataReliability() == null || request.getDataReliability().isBlank()) {
            throw new IllegalArgumentException("Data reliability is required");
        }
        if (request.getDataSource() != null && request.getDataSource().length() > 150) {
            throw new IllegalArgumentException("Data source cannot exceed 150 characters");
        }
        if (request.getRemarks() != null && request.getRemarks().length() > 500) {
            throw new IllegalArgumentException("Remarks cannot exceed 500 characters");
        }
    }

    private String calculateAvailabilityStatus(double total, double available) {
        if (available <= 0) return "UNAVAILABLE";
        if (Math.abs(available - total) <= 0.000001) return "AVAILABLE";
        return "PARTIALLY_AVAILABLE";
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) return "UNKNOWN";
        return value.trim().toUpperCase(Locale.ROOT);
    }

    public ResourceDailySnapshot createDailySnapshot(Long resourceId) {
        throw new IllegalArgumentException("This legacy operation is disabled. Use POST /api/resource-snapshots/manual.");
    }

    private String normalizeDatasetMode(String datasetMode) {
        if (datasetMode == null || datasetMode.isBlank()) {
            throw new IllegalArgumentException("Dataset mode is required");
        }
        String normalized = datasetMode.trim().toUpperCase(Locale.ROOT);
        if (!ResourceDailySnapshot.GENUINE_HOSPITAL.equals(normalized)
                && !ResourceDailySnapshot.SYNTHETIC_EXPERIMENT.equals(normalized)) {
            throw new IllegalArgumentException("Invalid dataset mode");
        }
        return normalized;
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getAllSnapshots(String datasetMode) {
        return snapshotRepository.findByDatasetMode(normalizeDatasetMode(datasetMode));
    }

    @Transactional(readOnly = true)
    public ResourceDailySnapshot getSnapshotById(Long id, String datasetMode) {
        String mode = normalizeDatasetMode(datasetMode);
        ResourceDailySnapshot snapshot = snapshotRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Snapshot not found"));
        if (!mode.equals(snapshot.getDatasetMode())) {
            throw new IllegalArgumentException("Snapshot not found");
        }
        return snapshot;
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByResource(Long resourceId, String datasetMode) {
        String mode = normalizeDatasetMode(datasetMode);
        if (!resourceRepository.existsById(resourceId)) {
            throw new IllegalArgumentException("Resource not found");
        }
        return snapshotRepository.findByResourceIdAndDatasetMode(resourceId, mode);
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByDate(LocalDate snapshotDate, String datasetMode) {
        String mode = normalizeDatasetMode(datasetMode);
        if (snapshotDate == null) throw new IllegalArgumentException("Snapshot date is required");
        return snapshotRepository.findBySnapshotDateAndDatasetMode(snapshotDate, mode);
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByResourceAndDateRange(
            Long resourceId, LocalDate startDate, LocalDate endDate, String datasetMode) {
        String mode = normalizeDatasetMode(datasetMode);
        if (!resourceRepository.existsById(resourceId)) {
            throw new IllegalArgumentException("Resource not found");
        }
        validateDateRange(startDate, endDate);
        return snapshotRepository.findByResourceIdAndSnapshotDateBetweenAndDatasetMode(
                resourceId, startDate, endDate, mode);
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByDateRange(
            LocalDate startDate, LocalDate endDate, String datasetMode) {
        String mode = normalizeDatasetMode(datasetMode);
        validateDateRange(startDate, endDate);
        return snapshotRepository.findBySnapshotDateBetweenAndDatasetMode(startDate, endDate, mode);
    }

    private void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("Start date and end date are required");
        }
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("Start date cannot be after end date");
        }
    }
}
