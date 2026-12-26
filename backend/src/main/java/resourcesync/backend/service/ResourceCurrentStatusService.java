package resourcesync.backend.service;

import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ResourceCurrentStatusService {

    private final ResourceCurrentStatusRepository statusRepository;
    private final ResourceRepository resourceRepository;

    public ResourceCurrentStatusService(
            ResourceCurrentStatusRepository statusRepository,
            ResourceRepository resourceRepository
    ) {
        this.statusRepository = statusRepository;
        this.resourceRepository = resourceRepository;
    }

    public ResourceCurrentStatus saveOrUpdateStatus(
            ResourceCurrentStatus status,
            Long resourceId
    ) {

        Resource resource = resourceRepository.findById(resourceId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Resource not found"));

        if (!Boolean.TRUE.equals(resource.getActive())) {
            throw new IllegalArgumentException(
                    "Cannot update availability for an inactive resource"
            );
        }

        validateQuantities(status);

        String availabilityStatus = normalizeValue(
                status.getAvailabilityStatus()
        );

        String dataReliability = normalizeValue(
                status.getDataReliability()
        );

        validateStatusValues(availabilityStatus, dataReliability);

        validateAvailabilityStatus(status, availabilityStatus);

        ResourceCurrentStatus existingStatus =
                statusRepository.findByResourceId(resourceId)
                        .orElse(null);

        if (existingStatus == null) {
            existingStatus = new ResourceCurrentStatus();
            existingStatus.setResource(resource);
        }

        existingStatus.setTotalQuantity(status.getTotalQuantity());
        existingStatus.setAvailableQuantity(status.getAvailableQuantity());
        existingStatus.setInUseQuantity(status.getInUseQuantity());
        existingStatus.setUnavailableQuantity(
                status.getUnavailableQuantity()
        );

        existingStatus.setAvailabilityStatus(availabilityStatus);
        existingStatus.setDataReliability(dataReliability);
        existingStatus.setDataSource(status.getDataSource());
        existingStatus.setRemarks(status.getRemarks());

        return statusRepository.save(existingStatus);
    }

    private void validateQuantities(ResourceCurrentStatus status) {

        Double total = status.getTotalQuantity();
        Double available = status.getAvailableQuantity();
        Double inUse = status.getInUseQuantity();
        Double unavailable = status.getUnavailableQuantity();

        validateNonNegative(total, "Total quantity");
        validateNonNegative(available, "Available quantity");
        validateNonNegative(inUse, "In-use quantity");
        validateNonNegative(unavailable, "Unavailable quantity");

        if (available != null && inUse != null && unavailable != null) {

            if (total == null) {
                throw new IllegalArgumentException(
                        "Total quantity is required when all other quantities are provided"
                );
            }

            double calculatedTotal = available + inUse + unavailable;

            if (Math.abs(calculatedTotal - total) > 0.000001) {
                throw new IllegalArgumentException(
                        "Total quantity must equal available + in-use + unavailable quantities"
                );
            }
        }

        if (total != null && available != null && available > total) {
            throw new IllegalArgumentException(
                    "Available quantity cannot exceed total quantity"
            );
        }

        if (total != null && inUse != null && inUse > total) {
            throw new IllegalArgumentException(
                    "In-use quantity cannot exceed total quantity"
            );
        }

        if (total != null && unavailable != null && unavailable > total) {
            throw new IllegalArgumentException(
                    "Unavailable quantity cannot exceed total quantity"
            );
        }
    }

    private void validateNonNegative(Double value, String fieldName) {

        if (value != null && value < 0) {
            throw new IllegalArgumentException(
                    fieldName + " cannot be negative"
            );
        }
    }

    private void validateStatusValues(
            String availabilityStatus,
            String dataReliability
    ) {

        List<String> allowedAvailabilityStatuses = List.of(
                "AVAILABLE",
                "PARTIALLY_AVAILABLE",
                "UNAVAILABLE",
                "UNKNOWN"
        );

        List<String> allowedReliabilityValues = List.of(
                "CONFIRMED",
                "ESTIMATED",
                "UNKNOWN"
        );

        if (!allowedAvailabilityStatuses.contains(availabilityStatus)) {
            throw new IllegalArgumentException(
                    "Invalid availability status. Allowed values: "
                            + allowedAvailabilityStatuses
            );
        }

        if (!allowedReliabilityValues.contains(dataReliability)) {
            throw new IllegalArgumentException(
                    "Invalid data reliability. Allowed values: "
                            + allowedReliabilityValues
            );
        }
    }

    private void validateAvailabilityStatus(
            ResourceCurrentStatus status,
            String availabilityStatus
    ) {

        if ("UNKNOWN".equals(availabilityStatus)) {
            return;
        }

        Double available = status.getAvailableQuantity();

        if (available == null) {
            throw new IllegalArgumentException(
                    "Available quantity is required for a known availability status"
            );
        }

        if ("AVAILABLE".equals(availabilityStatus) && available <= 0) {
            throw new IllegalArgumentException(
                    "AVAILABLE status requires an available quantity greater than zero"
            );
        }

        if ("PARTIALLY_AVAILABLE".equals(availabilityStatus)
                && (available <= 0 || status.getTotalQuantity() == null
                || available >= status.getTotalQuantity())) {
            throw new IllegalArgumentException(
                    "PARTIALLY_AVAILABLE requires available quantity greater than zero and less than total quantity"
            );
        }

        if ("UNAVAILABLE".equals(availabilityStatus) && available != 0) {
            throw new IllegalArgumentException(
                    "UNAVAILABLE status requires available quantity to be zero"
            );
        }
    }

    private String normalizeValue(String value) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Status and reliability values are required"
            );
        }

        return value.trim().toUpperCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public List<ResourceCurrentStatus> getAllStatuses() {
        return statusRepository.findAll();
    }

    @Transactional(readOnly = true)
    public ResourceCurrentStatus getStatusByResourceId(Long resourceId) {

        return statusRepository.findByResourceId(resourceId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Availability status not found for this resource"
                        ));
    }

    @Transactional(readOnly = true)
    public List<ResourceCurrentStatus> getStatusesByAvailability(
            String availabilityStatus
    ) {

        return statusRepository.findByAvailabilityStatus(
                normalizeValue(availabilityStatus)
        );
    }

    @Transactional(readOnly = true)
    public List<ResourceCurrentStatus> getStatusesByReliability(
            String dataReliability
    ) {

        return statusRepository.findByDataReliability(
                normalizeValue(dataReliability)
        );
    }
}