
package resourcesync.backend.controller;

import resourcesync.backend.dto.response.MlDatasetSummaryResponse;
import resourcesync.backend.dto.response.MlTrainingObservationResponse;
import resourcesync.backend.service.MlDatasetPreparationService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/ml-dataset")
public class MlDatasetController {

    private final MlDatasetPreparationService datasetService;

    public MlDatasetController(
            MlDatasetPreparationService datasetService
    ) {
        this.datasetService = datasetService;
    }

    @GetMapping("/observations")
    public ResponseEntity<List<MlTrainingObservationResponse>> getObservations(
            @RequestParam(defaultValue = "65") Double minimumQualityScore,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode
    ) {

        return ResponseEntity.ok(
                datasetService.prepareDataset(
                        minimumQualityScore,
                        datasetMode
                )
        );
    }

    @GetMapping("/summary")
    public ResponseEntity<MlDatasetSummaryResponse> getSummary(
            @RequestParam(defaultValue = "65") Double minimumQualityScore,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode
    ) {

        return ResponseEntity.ok(
                datasetService.getDatasetSummary(
                        minimumQualityScore,
                        datasetMode
                )
        );
    }
}
