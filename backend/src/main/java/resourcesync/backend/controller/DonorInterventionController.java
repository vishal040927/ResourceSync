package resourcesync.backend.controller;

import resourcesync.backend.dto.request.DonorInterventionRequest;
import resourcesync.backend.dto.response.DonorInterventionResponse;
import resourcesync.backend.service.DonorInterventionService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/interventions")
@CrossOrigin(origins = "http://localhost:5173")
public class DonorInterventionController {

    private final DonorInterventionService interventionService;

    public DonorInterventionController(
            DonorInterventionService interventionService) {
        this.interventionService = interventionService;
    }

    @PostMapping("/recommendations")
    @PreAuthorize("hasAnyRole('ADMIN', 'HOSPITAL_ADMINISTRATOR')")
    public ResponseEntity<DonorInterventionResponse> recommendDonors(
            @Valid @RequestBody DonorInterventionRequest request) {

        DonorInterventionResponse response =
                interventionService.recommendDonors(request);

        return ResponseEntity.ok(response);
    }
}