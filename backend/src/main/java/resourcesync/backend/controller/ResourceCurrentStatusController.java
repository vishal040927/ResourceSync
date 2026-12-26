package resourcesync.backend.controller;

import jakarta.validation.Valid;

import resourcesync.backend.dto.request.ResourceAvailabilityRequest;
import resourcesync.backend.dto.response.ResourceCurrentStatusResponse;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.service.ResourceCurrentStatusService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/resource-status")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceCurrentStatusController {

    private final ResourceCurrentStatusService statusService;

    public ResourceCurrentStatusController(
            ResourceCurrentStatusService statusService
    ) {
        this.statusService = statusService;
    }

    @PostMapping
    public ResponseEntity<ResourceCurrentStatusResponse> saveOrUpdateStatus(
            @Valid @RequestBody ResourceAvailabilityRequest request
    ) {

        ResourceCurrentStatus status = new ResourceCurrentStatus();

        status.setTotalQuantity(request.getTotalQuantity());
        status.setAvailableQuantity(request.getAvailableQuantity());
        status.setInUseQuantity(request.getInUseQuantity());
        status.setUnavailableQuantity(request.getUnavailableQuantity());
        status.setAvailabilityStatus(request.getAvailabilityStatus());
        status.setDataReliability(request.getDataReliability());
        status.setDataSource(request.getDataSource());
        status.setRemarks(request.getRemarks());

        ResourceCurrentStatus savedStatus =
                statusService.saveOrUpdateStatus(
                        status,
                        request.getResourceId()
                );

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(convertToResponse(savedStatus));
    }

    @GetMapping
    public ResponseEntity<List<ResourceCurrentStatusResponse>> getAllStatuses() {

        List<ResourceCurrentStatusResponse> responses =
                statusService.getAllStatuses()
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/resource/{resourceId}")
    public ResponseEntity<ResourceCurrentStatusResponse> getStatusByResourceId(
            @PathVariable Long resourceId
    ) {

        ResourceCurrentStatus status =
                statusService.getStatusByResourceId(resourceId);

        return ResponseEntity.ok(convertToResponse(status));
    }

    @GetMapping("/availability/{availabilityStatus}")
    public ResponseEntity<List<ResourceCurrentStatusResponse>>
    getStatusesByAvailability(
            @PathVariable String availabilityStatus
    ) {

        List<ResourceCurrentStatusResponse> responses =
                statusService.getStatusesByAvailability(availabilityStatus)
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/reliability/{dataReliability}")
    public ResponseEntity<List<ResourceCurrentStatusResponse>>
    getStatusesByReliability(
            @PathVariable String dataReliability
    ) {

        List<ResourceCurrentStatusResponse> responses =
                statusService.getStatusesByReliability(dataReliability)
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    private ResourceCurrentStatusResponse convertToResponse(
            ResourceCurrentStatus status
    ) {

        return new ResourceCurrentStatusResponse(
                status.getId(),
                status.getResource().getId(),
                status.getResource().getResourceName(),
                status.getResource().getResourceCode(),
                status.getResource().getUnitOfMeasurement(),
                status.getTotalQuantity(),
                status.getAvailableQuantity(),
                status.getInUseQuantity(),
                status.getUnavailableQuantity(),
                status.getAvailabilityStatus(),
                status.getDataReliability(),
                status.getDataSource(),
                status.getRemarks(),
                status.getLastUpdatedAt(),
                status.getCreatedAt(),
                status.getSourceSnapshotId(),
                status.getAsOfDate(),
                status.getVerifiedBy(),
                status.getProvenanceStatus(),
                status.getQuarantined(),
                status.getProvenanceNotes()
        );
    }
}