
package resourcesync.backend.controller;

import resourcesync.backend.dto.response.DataQualityAssessmentBatchResponse;
import resourcesync.backend.dto.response.DataQualityAssessmentResponse;
import resourcesync.backend.enums.DataQualityLevel;
import resourcesync.backend.service.DataQualityAssessmentService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/data-quality")
public class DataQualityAssessmentController {

    private final DataQualityAssessmentService assessmentService;

    public DataQualityAssessmentController(
            DataQualityAssessmentService assessmentService
    ) {
        this.assessmentService = assessmentService;
    }

    // Assess one resource snapshot.
    @PostMapping("/assess/{snapshotId}")
    public ResponseEntity<DataQualityAssessmentResponse> assessSnapshot(
            @PathVariable Long snapshotId
    ) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(assessmentService.assessSnapshot(snapshotId));
    }

    // Assess all snapshots in independent batches.
    @PostMapping("/assess-all")
    public ResponseEntity<DataQualityAssessmentBatchResponse> assessAll() {

        return ResponseEntity.ok(
                assessmentService.assessAllSnapshots()
        );
    }

    // Retrieve an assessment using its snapshot ID.
    @GetMapping("/snapshot/{snapshotId}")
    public ResponseEntity<DataQualityAssessmentResponse> getBySnapshot(
            @PathVariable Long snapshotId
    ) {

        return ResponseEntity.ok(
                assessmentService.getAssessmentBySnapshotId(snapshotId)
        );
    }

    // Retrieve all quality assessments.
    @GetMapping
    public ResponseEntity<List<DataQualityAssessmentResponse>> getAll() {

        return ResponseEntity.ok(
                assessmentService.getAllAssessments()
        );
    }

    // Retrieve assessments by quality level.
    @GetMapping("/level/{level}")
    public ResponseEntity<List<DataQualityAssessmentResponse>> getByLevel(
            @PathVariable DataQualityLevel level
    ) {

        return ResponseEntity.ok(
                assessmentService.getAssessmentsByLevel(level)
        );
    }
}
