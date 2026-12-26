
package resourcesync.backend.controller;

import jakarta.validation.Valid;

import resourcesync.backend.dto.request.ResourceAvailabilityRequest;
import resourcesync.backend.dto.response.ResourceDailySnapshotResponse;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.service.ResourceDailySnapshotService;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/resource-snapshots")
@CrossOrigin(origins = "http://localhost:5173")
public class ResourceDailySnapshotController {

    private final ResourceDailySnapshotService snapshotService;

    public ResourceDailySnapshotController(
            ResourceDailySnapshotService snapshotService
    ) {
        this.snapshotService = snapshotService;
    }

    @PostMapping("/manual")
    public ResponseEntity<ResourceDailySnapshotResponse> createManualEntry(
            @Valid @RequestBody ResourceAvailabilityRequest request
    ) {

        ResourceDailySnapshot snapshot =
                snapshotService.createGenuineDailySnapshot(request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(convertToResponse(snapshot));
    }

    @PostMapping("/resource/{resourceId}")
    public ResponseEntity<ResourceDailySnapshotResponse> createDailySnapshot(
            @PathVariable Long resourceId
    ) {

        ResourceDailySnapshot snapshot =
                snapshotService.createDailySnapshot(resourceId);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(convertToResponse(snapshot));
    }

    // ---------------------------------------------------------
    // ALL SNAPSHOTS
    // ---------------------------------------------------------

    @GetMapping
    public ResponseEntity<List<ResourceDailySnapshotResponse>> getAllSnapshots(
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode
    ) {

        List<ResourceDailySnapshotResponse> responses =
                snapshotService.getAllSnapshots(datasetMode)
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    // ---------------------------------------------------------
    // SNAPSHOT BY ID
    // ---------------------------------------------------------

    @GetMapping("/{id}")
    public ResponseEntity<ResourceDailySnapshotResponse> getSnapshotById(
            @PathVariable Long id,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode
    ) {

        ResourceDailySnapshot snapshot =
                snapshotService.getSnapshotById(id, datasetMode);

        return ResponseEntity.ok(convertToResponse(snapshot));
    }

    // ---------------------------------------------------------
    // SNAPSHOTS BY RESOURCE
    // ---------------------------------------------------------

    @GetMapping("/resource/{resourceId}")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getSnapshotsByResource(
            @PathVariable Long resourceId,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode
    ) {

        List<ResourceDailySnapshotResponse> responses =
                snapshotService.getSnapshotsByResource(
                                resourceId,
                                datasetMode
                        )
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    // ---------------------------------------------------------
    // SNAPSHOTS BY DATE
    // ---------------------------------------------------------

    @GetMapping("/date/{snapshotDate}")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getSnapshotsByDate(
            @PathVariable
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate snapshotDate,

            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode
    ) {

        List<ResourceDailySnapshotResponse> responses =
                snapshotService.getSnapshotsByDate(
                                snapshotDate,
                                datasetMode
                        )
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    // ---------------------------------------------------------
    // RESOURCE + DATE RANGE
    // ---------------------------------------------------------

    @GetMapping("/resource/{resourceId}/range")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getSnapshotsByResourceAndDateRange(
            @PathVariable Long resourceId,

            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate,

            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode
    ) {

        List<ResourceDailySnapshotResponse> responses =
                snapshotService.getSnapshotsByResourceAndDateRange(
                                resourceId,
                                startDate,
                                endDate,
                                datasetMode
                        )
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    // ---------------------------------------------------------
    // ALL RESOURCES + DATE RANGE
    // ---------------------------------------------------------

    @GetMapping("/range")
    public ResponseEntity<List<ResourceDailySnapshotResponse>>
    getSnapshotsByDateRange(
            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate,

            @RequestParam(defaultValue = "GENUINE_HOSPITAL")
            String datasetMode
    ) {

        List<ResourceDailySnapshotResponse> responses =
                snapshotService.getSnapshotsByDateRange(
                                startDate,
                                endDate,
                                datasetMode
                        )
                        .stream()
                        .map(this::convertToResponse)
                        .collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    // ---------------------------------------------------------
    // RESPONSE MAPPER
    // ---------------------------------------------------------

    private ResourceDailySnapshotResponse convertToResponse(
            ResourceDailySnapshot snapshot
    ) {

        return new ResourceDailySnapshotResponse(
                snapshot.getId(),
                snapshot.getResource().getId(),
                snapshot.getResource().getResourceName(),
                snapshot.getResource().getResourceCode(),
                snapshot.getResource().getUnitOfMeasurement(),
                snapshot.getSnapshotDate(),
                snapshot.getTotalQuantity(),
                snapshot.getAvailableQuantity(),
                snapshot.getInUseQuantity(),
                snapshot.getUnavailableQuantity(),
                snapshot.getAvailabilityStatus(),
                snapshot.getDataReliability(),
                snapshot.getDataSource(),
                snapshot.getRemarks(),
                snapshot.getDatasetMode(),
                snapshot.getVerificationStatus(),
                snapshot.getVerifiedBy(),
                snapshot.getVerifiedAt(),
                snapshot.getVerificationRemarks(),
                snapshot.getRecordedAt(),
                snapshot.getProvenanceStatus(),
                snapshot.getQuarantined(),
                snapshot.getProvenanceNotes()
        );
    }
}
