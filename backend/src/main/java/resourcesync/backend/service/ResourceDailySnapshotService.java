
package resourcesync.backend.service;

import resourcesync.backend.dto.request.ResourceAvailabilityRequest;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ResourceDailySnapshotService {

    private final ResourceDailySnapshotRepository snapshotRepository;
    private final ResourceCurrentStatusRepository statusRepository;
    private final ResourceRepository resourceRepository;
    private final DataQualityAssessmentService dataQualityAssessmentService;

    public ResourceDailySnapshotService(
            ResourceDailySnapshotRepository snapshotRepository,
            ResourceCurrentStatusRepository statusRepository,
            ResourceRepository resourceRepository,
            DataQualityAssessmentService dataQualityAssessmentService
    ) {
        this.snapshotRepository = snapshotRepository;
        this.statusRepository = statusRepository;
        this.resourceRepository = resourceRepository;
        this.dataQualityAssessmentService = dataQualityAssessmentService;
    }

    // MANUAL GENUINE HOSPITAL ENTRY

    public ResourceDailySnapshot createGenuineDailySnapshot(
            ResourceAvailabilityRequest request
    ) {
        if (request == null || request.getResourceId() == null) {
            throw new IllegalArgumentException("Resource ID is required");
        }

        if (request.getSnapshotDate() == null) {
            throw new IllegalArgumentException("Observation date is required");
        }

        LocalDate selectedDate = request.getSnapshotDate();
        LocalDate today = LocalDate.now();

        if (selectedDate.isAfter(today)) {
            throw new IllegalArgumentException(
                    "Future-dated observations are not allowed"
            );
        }

        Resource resource = resourceRepository.findById(request.getResourceId())
                .orElseThrow(() ->
                        new IllegalArgumentException("Resource not found"));

        if (!Boolean.TRUE.equals(resource.getActive())) {
            throw new IllegalArgumentException(
                    "Cannot enter data for an inactive resource"
            );
        }

        validateManualEntry(request);

        if (snapshotRepository.existsByResourceIdAndSnapshotDateAndDatasetMode(
                resource.getId(),
                selectedDate,
                ResourceDailySnapshot.GENUINE_HOSPITAL
        )) {
            throw new IllegalArgumentException(
                    "An observation already exists for this resource on "
                            + selectedDate
            );
        }

        double total = request.getTotalQuantity();
        double available = request.getAvailableQuantity();
        double inUse = request.getInUseQuantity();
        double unavailable = request.getUnavailableQuantity();

        String availability = calculateAvailabilityStatus(total, available);
        String reliability = normalize(request.getDataReliability());

        String dataSource = request.getDataSource() == null
                || request.getDataSource().isBlank()
                ? "HOSPITAL_MANUAL_ENTRY"
                : request.getDataSource().trim();

        ResourceDailySnapshot snapshot = new ResourceDailySnapshot();

        snapshot.setResource(resource);
        snapshot.setSnapshotDate(selectedDate);
        snapshot.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);

        snapshot.setTotalQuantity(total);
        snapshot.setAvailableQuantity(available);
        snapshot.setInUseQuantity(inUse);
        snapshot.setUnavailableQuantity(unavailable);

        snapshot.setAvailabilityStatus(availability);
        snapshot.setDataReliability(reliability);
        snapshot.setDataSource(dataSource);
        snapshot.setRemarks(request.getRemarks());

        ResourceDailySnapshot savedSnapshot =
                snapshotRepository.saveAndFlush(snapshot);

        // Automatically assess the newly saved genuine observation.
        dataQualityAssessmentService.assessSnapshot(savedSnapshot.getId());

        /*
         * Only today's entry updates the live current-status record.
         * Backdated entries are retained as history and must not replace
         * the current operational status.
         */
        if (selectedDate.equals(today)) {
            updateCurrentStatus(
                    resource,
                    total,
                    available,
                    inUse,
                    unavailable,
                    availability,
                    reliability,
                    dataSource,
                    request.getRemarks()
            );
        }

        return savedSnapshot;
    }

    private void updateCurrentStatus(
            Resource resource,
            double total,
            double available,
            double inUse,
            double unavailable,
            String availability,
            String reliability,
            String dataSource,
            String remarks
    ) {
        ResourceCurrentStatus currentStatus =
                statusRepository.findByResourceId(resource.getId())
                        .orElse(null);

        if (currentStatus == null) {
            currentStatus = new ResourceCurrentStatus();
            currentStatus.setResource(resource);
        }

        currentStatus.setTotalQuantity(total);
        currentStatus.setAvailableQuantity(available);
        currentStatus.setInUseQuantity(inUse);
        currentStatus.setUnavailableQuantity(unavailable);
        currentStatus.setAvailabilityStatus(availability);
        currentStatus.setDataReliability(reliability);
        currentStatus.setDataSource(dataSource);
        currentStatus.setRemarks(remarks);

        statusRepository.saveAndFlush(currentStatus);
    }

    private void validateManualEntry(ResourceAvailabilityRequest request) {
        Double total = request.getTotalQuantity();
        Double available = request.getAvailableQuantity();
        Double inUse = request.getInUseQuantity();
        Double unavailable = request.getUnavailableQuantity();

        if (total == null || available == null
                || inUse == null || unavailable == null) {
            throw new IllegalArgumentException(
                    "Enter all four resource quantities"
            );
        }

        if (!Double.isFinite(total)
                || !Double.isFinite(available)
                || !Double.isFinite(inUse)
                || !Double.isFinite(unavailable)) {
            throw new IllegalArgumentException(
                    "Quantities must be valid finite numbers"
            );
        }

        if (total < 0 || available < 0 || inUse < 0 || unavailable < 0) {
            throw new IllegalArgumentException(
                    "Quantities cannot be negative"
            );
        }

        double calculatedTotal = available + inUse + unavailable;

        if (Math.abs(calculatedTotal - total) > 0.000001) {
            throw new IllegalArgumentException(
                    "Total quantity must equal Available + In Use + Unavailable"
            );
        }

        if (request.getDataReliability() == null
                || request.getDataReliability().isBlank()) {
            throw new IllegalArgumentException(
                    "Data reliability is required"
            );
        }

        if (request.getDataSource() != null
                && request.getDataSource().length() > 150) {
            throw new IllegalArgumentException(
                    "Data source cannot exceed 150 characters"
            );
        }

        if (request.getRemarks() != null
                && request.getRemarks().length() > 500) {
            throw new IllegalArgumentException(
                    "Remarks cannot exceed 500 characters"
            );
        }
    }

    private String calculateAvailabilityStatus(
            double total,
            double available
    ) {
        if (available <= 0) {
            return "UNAVAILABLE";
        }

        if (Math.abs(available - total) <= 0.000001) {
            return "AVAILABLE";
        }

        return "PARTIALLY_AVAILABLE";
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "UNKNOWN";
        }

        return value.trim().toUpperCase(Locale.ROOT);
    }

    // LEGACY SNAPSHOT CREATION - DISABLED

    public ResourceDailySnapshot createDailySnapshot(Long resourceId) {
        throw new IllegalArgumentException(
                "This legacy operation is disabled. "
                        + "Use POST /api/resource-snapshots/manual."
        );
    }

    // DATASET MODE VALIDATION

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

    // SNAPSHOT HISTORY

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getAllSnapshots(String datasetMode) {
        return snapshotRepository.findByDatasetMode(
                normalizeDatasetMode(datasetMode)
        );
    }

    @Transactional(readOnly = true)
    public ResourceDailySnapshot getSnapshotById(
            Long id,
            String datasetMode
    ) {
        String mode = normalizeDatasetMode(datasetMode);

        ResourceDailySnapshot snapshot = snapshotRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Snapshot not found"));

        if (!mode.equals(snapshot.getDatasetMode())) {
            throw new IllegalArgumentException("Snapshot not found");
        }

        return snapshot;
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByResource(
            Long resourceId,
            String datasetMode
    ) {
        String mode = normalizeDatasetMode(datasetMode);

        if (!resourceRepository.existsById(resourceId)) {
            throw new IllegalArgumentException("Resource not found");
        }

        return snapshotRepository.findByResourceIdAndDatasetMode(
                resourceId,
                mode
        );
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByDate(
            LocalDate snapshotDate,
            String datasetMode
    ) {
        String mode = normalizeDatasetMode(datasetMode);

        if (snapshotDate == null) {
            throw new IllegalArgumentException("Snapshot date is required");
        }

        return snapshotRepository.findBySnapshotDateAndDatasetMode(
                snapshotDate,
                mode
        );
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByResourceAndDateRange(
            Long resourceId,
            LocalDate startDate,
            LocalDate endDate,
            String datasetMode
    ) {
        String mode = normalizeDatasetMode(datasetMode);

        if (!resourceRepository.existsById(resourceId)) {
            throw new IllegalArgumentException("Resource not found");
        }

        validateDateRange(startDate, endDate);

        return snapshotRepository
                .findByResourceIdAndSnapshotDateBetweenAndDatasetMode(
                        resourceId,
                        startDate,
                        endDate,
                        mode
                );
    }

    @Transactional(readOnly = true)
    public List<ResourceDailySnapshot> getSnapshotsByDateRange(
            LocalDate startDate,
            LocalDate endDate,
            String datasetMode
    ) {
        String mode = normalizeDatasetMode(datasetMode);

        validateDateRange(startDate, endDate);

        return snapshotRepository.findBySnapshotDateBetweenAndDatasetMode(
                startDate,
                endDate,
                mode
        );
    }

    private void validateDateRange(
            LocalDate startDate,
            LocalDate endDate
    ) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException(
                    "Start date and end date are required"
            );
        }

        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(
                    "Start date cannot be after end date"
            );
        }
    }
}
