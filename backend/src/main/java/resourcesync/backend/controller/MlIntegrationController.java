
package resourcesync.backend.controller;

import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.service.MlIntegrationService;

@RestController
@RequestMapping("/api/ml-integration")
public class MlIntegrationController {

    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private final MlIntegrationService mlIntegrationService;

    public MlIntegrationController(
            MlIntegrationService mlIntegrationService) {
        this.mlIntegrationService = mlIntegrationService;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> checkMlHealth() {
        return ResponseEntity.ok(
                mlIntegrationService.checkMlServiceHealth());
    }

    @GetMapping("/information")
    public ResponseEntity<Map<String, Object>> getMlInformation() {
        return ResponseEntity.ok(
                mlIntegrationService.getMlServiceInformation());
    }

    @PostMapping("/dataset/features")
    public ResponseEntity<Map<String, Object>> generateDatasetFeatures(
            @RequestParam(defaultValue = "65.0") Double minimumQualityScore,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode) {

        return ResponseEntity.ok(
                mlIntegrationService.generateDatasetFeatures(
                        minimumQualityScore, datasetMode));
    }

    @PostMapping("/forecast/evaluate")
    public ResponseEntity<Map<String, Object>> evaluateForecast(
            @RequestParam(defaultValue = "65.0") Double minimumQualityScore,
            @RequestParam(defaultValue = SYNTHETIC_EXPERIMENT) String datasetMode) {

        return ResponseEntity.ok(
                mlIntegrationService.evaluateForecast(
                        minimumQualityScore, datasetMode));
    }

    @PostMapping("/forecast/train")
    public ResponseEntity<Map<String, Object>> trainForecastModels(
            @RequestParam(defaultValue = "65.0") Double minimumQualityScore,
            @RequestParam(defaultValue = SYNTHETIC_EXPERIMENT) String datasetMode) {

        String normalizedMode = datasetMode == null
                ? ""
                : datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!SYNTHETIC_EXPERIMENT.equals(normalizedMode)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Model training is restricted to synthetic experimental data. "
                            + "Genuine hospital observations are used only "
                            + "for prediction and forecasting.");
        }

        return ResponseEntity.ok(
                mlIntegrationService.trainForecastModels(
                        minimumQualityScore,
                        SYNTHETIC_EXPERIMENT));
    }

    @PostMapping("/forecast/predict")
    public ResponseEntity<Map<String, Object>> predictResourceForecast(
            @RequestParam Long resourceId,
            @RequestParam(defaultValue = "65.0") Double minimumQualityScore,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode) {

        return ResponseEntity.ok(
                mlIntegrationService.predictResourceForecast(
                        resourceId, minimumQualityScore, datasetMode));
    }

    @PostMapping("/forecast/predict/horizon")
    public ResponseEntity<Map<String, Object>> predictResourceForecastHorizon(
            @RequestParam Long resourceId,
            @RequestParam(defaultValue = "7") Integer forecastDays,
            @RequestParam(defaultValue = "20.0") Double safetyThresholdPercentage,
            @RequestParam(defaultValue = "65.0") Double minimumQualityScore,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode) {

        return ResponseEntity.ok(
                mlIntegrationService.predictResourceForecastHorizon(
                        resourceId,
                        forecastDays,
                        safetyThresholdPercentage,
                        minimumQualityScore,
                        datasetMode));
    }

    @PostMapping("/forecast/predict/batch")
    public ResponseEntity<Map<String, Object>> predictAllResources(
            @RequestParam(defaultValue = "65.0") Double minimumQualityScore,
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode) {

        return ResponseEntity.ok(
                mlIntegrationService.predictAllResources(
                        minimumQualityScore, datasetMode));
    }
}
