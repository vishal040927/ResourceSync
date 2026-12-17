
package resourcesync.backend.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import resourcesync.backend.dto.response.MlTrainingObservationResponse;

@Service
public class MlIntegrationService {

    private static final String ML_SERVICE_URL =
            "http://127.0.0.1:8000";

    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private static final String GENUINE_HOSPITAL =
            "GENUINE_HOSPITAL";

    private static final Set<String> ALLOWED_DATASET_MODES =
            Set.of(SYNTHETIC_EXPERIMENT, GENUINE_HOSPITAL);

    private static final Duration DATASET_TIMEOUT =
            Duration.ofSeconds(300);

    private static final Duration ML_OPERATION_TIMEOUT =
            Duration.ofSeconds(300);

    private static final int GENUINE_HISTORY_MONTHS = 6;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final MlDatasetPreparationService mlDatasetPreparationService;

    public MlIntegrationService(
            ObjectMapper objectMapper,
            MlDatasetPreparationService mlDatasetPreparationService) {

        this.objectMapper = objectMapper;
        this.mlDatasetPreparationService = mlDatasetPreparationService;

        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public Map<String, Object> checkMlServiceHealth() {
        return sendGetRequest("/health");
    }

    public Map<String, Object> getMlServiceInformation() {
        return sendGetRequest("/");
    }

    public Map<String, Object> generateDatasetFeatures(
            Double minimumQualityScore,
            String datasetMode) {

        String mode = validateDatasetParameters(
                minimumQualityScore, datasetMode);

        List<MlTrainingObservationResponse> observations =
                mlDatasetPreparationService.prepareDataset(
                        minimumQualityScore, mode);

        if (observations.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No eligible observations found for dataset mode: " + mode);
        }

        return sendPostRequest(
                "/api/v1/ml/dataset/features",
                Map.of("observations", observations),
                DATASET_TIMEOUT);
    }

    public Map<String, Object> evaluateForecast(
            Double minimumQualityScore,
            String datasetMode) {

        String mode = validateDatasetParameters(
                minimumQualityScore, datasetMode);

        Map<String, Object> featureResponse =
                generateDatasetFeatures(minimumQualityScore, mode);

        List<?> featureRows = extractFeatureRows(featureResponse);

        Map<String, Object> evaluationRequest = new LinkedHashMap<>();
        evaluationRequest.put("datasetMode", mode);
        evaluationRequest.put("featureRows", featureRows);

        Map<String, Object> evaluationResponse = sendPostRequest(
                "/api/v1/ml/forecast/evaluate",
                evaluationRequest,
                ML_OPERATION_TIMEOUT);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasetMode", mode);
        result.put("featureGeneration", buildFeatureSummary(featureResponse));
        result.put("evaluation", evaluationResponse);

        return result;
    }

    public Map<String, Object> trainForecastModels(
            Double minimumQualityScore,
            String datasetMode) {

        String mode = validateDatasetParameters(
                minimumQualityScore, datasetMode);

        // Training is restricted to synthetic experimental data.
        if (!SYNTHETIC_EXPERIMENT.equals(mode)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Model training is restricted to SYNTHETIC_EXPERIMENT data. "
                            + "GENUINE_HOSPITAL data is permitted only for "
                            + "prediction and forecasting.");
        }

        Map<String, Object> featureResponse =
                generateDatasetFeatures(minimumQualityScore, mode);

        List<?> featureRows = extractFeatureRows(featureResponse);

        Map<String, Object> trainingRequest = new LinkedHashMap<>();
        trainingRequest.put("datasetMode", mode);
        trainingRequest.put("featureRows", featureRows);

        Map<String, Object> trainingResponse = sendPostRequest(
                "/api/v1/ml/forecast/train",
                trainingRequest,
                ML_OPERATION_TIMEOUT);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasetMode", mode);
        result.put("featureGeneration", buildFeatureSummary(featureResponse));
        result.put("training", trainingResponse);

        return result;
    }

    public Map<String, Object> predictResourceForecast(
            Long resourceId,
            Double minimumQualityScore,
            String datasetMode) {

        String mode = validateDatasetParameters(
                minimumQualityScore, datasetMode);

        List<MlTrainingObservationResponse> history =
                getResourceHistory(resourceId, minimumQualityScore, mode);

        MlTrainingObservationResponse latest =
                history.get(history.size() - 1);

        LocalDate forecastDate = latest.getSnapshotDate().plusDays(1);

        Map<String, Object> featureRow =
                buildPredictionFeatureRow(history, latest, forecastDate);

        Map<String, Object> predictionRequest = new LinkedHashMap<>();
        predictionRequest.put("datasetMode", mode);
        predictionRequest.put("featureRow", featureRow);

        Map<String, Object> prediction = sendPostRequest(
                "/api/v1/ml/forecast/predict",
                predictionRequest,
                ML_OPERATION_TIMEOUT);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasetMode", mode);
        result.put("resourceId", resourceId);
        result.put("resourceName", latest.getResourceName());
        result.put("resourceCode", latest.getResourceCode());
        result.put("historicalObservationCount", history.size());
        result.put("latestObservedDate", latest.getSnapshotDate());
        result.put("historyWindowMonths",
                GENUINE_HOSPITAL.equals(mode)
                        ? GENUINE_HISTORY_MONTHS : null);
        result.put("requestedForecastDate", forecastDate);
        result.put("prediction", prediction);

        return result;
    }

    public Map<String, Object> predictResourceForecastHorizon(
            Long resourceId,
            Integer forecastDays,
            Double safetyThresholdPercentage,
            Double minimumQualityScore,
            String datasetMode) {

        String mode = validateDatasetParameters(
                minimumQualityScore, datasetMode);

        if (forecastDays == null || forecastDays < 1 || forecastDays > 10) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Forecast days must be between 1 and 10.");
        }

        if (safetyThresholdPercentage == null
                || !Double.isFinite(safetyThresholdPercentage)
                || safetyThresholdPercentage < 0
                || safetyThresholdPercentage > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Safety threshold must be between 0 and 100.");
        }

        List<MlTrainingObservationResponse> history =
                getResourceHistory(resourceId, minimumQualityScore, mode);

        MlTrainingObservationResponse latest =
                history.get(history.size() - 1);

        LocalDate forecastDate = latest.getSnapshotDate().plusDays(1);

        Map<String, Object> featureRow =
                buildPredictionFeatureRow(history, latest, forecastDate);

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("datasetMode", mode);
        requestBody.put("featureRow", featureRow);
        requestBody.put("forecastDays", forecastDays);
        requestBody.put(
                "safetyThresholdPercentage",
                safetyThresholdPercentage);

        Map<String, Object> forecast = sendPostRequest(
                "/api/v1/ml/forecast/predict/horizon",
                requestBody,
                ML_OPERATION_TIMEOUT);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasetMode", mode);
        result.put("resourceId", resourceId);
        result.put("resourceName", latest.getResourceName());
        result.put("resourceCode", latest.getResourceCode());
        result.put("historicalObservationCount", history.size());
        result.put("latestObservedDate", latest.getSnapshotDate());
        result.put("historyWindowMonths",
                GENUINE_HOSPITAL.equals(mode)
                        ? GENUINE_HISTORY_MONTHS : null);
        result.put("requestedForecastDays", forecastDays);
        result.put("forecast", forecast);

        return result;
    }

    public Map<String, Object> predictAllResources(
            Double minimumQualityScore,
            String datasetMode) {

        String mode = validateDatasetParameters(
                minimumQualityScore, datasetMode);

        List<MlTrainingObservationResponse> observations =
                mlDatasetPreparationService.prepareDataset(
                        minimumQualityScore, mode);

        if (observations.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No eligible observations found for batch forecasting.");
        }

        Map<Long, List<MlTrainingObservationResponse>> grouped =
                new TreeMap<>();

        for (MlTrainingObservationResponse observation : observations) {
            grouped.computeIfAbsent(
                    observation.getResourceId(),
                    ignored -> new ArrayList<>()).add(observation);
        }

        List<Map<String, Object>> predictionRequests = new ArrayList<>();
        List<Map<String, Object>> skippedResources = new ArrayList<>();

        for (Map.Entry<Long, List<MlTrainingObservationResponse>> entry
                : grouped.entrySet()) {

            List<MlTrainingObservationResponse> history = entry.getValue();

            history.sort(Comparator.comparing(
                    MlTrainingObservationResponse::getSnapshotDate));

            // Apply the six-calendar-month window separately to each
            // resource. Synthetic history remains unrestricted.
            history = applyGenuineRollingWindow(history, mode);

            if (history.isEmpty()) {
                continue;
            }

            MlTrainingObservationResponse latest =
                    history.get(history.size() - 1);

            try {
                validateLatestObservation(latest);

                LocalDate forecastDate =
                        latest.getSnapshotDate().plusDays(1);

                Map<String, Object> request = new LinkedHashMap<>();
                request.put("datasetMode", mode);
                request.put(
                        "featureRow",
                        buildPredictionFeatureRow(
                                history, latest, forecastDate));

                predictionRequests.add(request);

            } catch (ResponseStatusException exception) {
                Map<String, Object> skipped = new LinkedHashMap<>();
                skipped.put("resourceId", entry.getKey());
                skipped.put("resourceName", latest.getResourceName());
                skipped.put("reason", exception.getReason());
                skippedResources.add(skipped);
            }
        }

        if (predictionRequests.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No resources have valid latest observations.");
        }

        Object predictions = sendPostArrayRequest(
                "/api/v1/ml/forecast/predict/batch",
                predictionRequests,
                ML_OPERATION_TIMEOUT);

        int successfulCount =
                predictions instanceof List<?> list ? list.size() : 0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasetMode", mode);
        result.put("totalResourcesFound", grouped.size());
        result.put("predictionRequestsSent", predictionRequests.size());
        result.put("successfulPredictions", successfulCount);
        result.put("skippedResources", skippedResources);
        result.put("predictions", predictions);
        result.put("forecastGeneratedAt", Instant.now());

        return result;
    }

    // ---------------------------------------------------------
    // RESOURCE HISTORY
    // ---------------------------------------------------------

    private List<MlTrainingObservationResponse> getResourceHistory(
            Long resourceId,
            Double minimumQualityScore,
            String mode) {

        if (resourceId == null || resourceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid resource ID is required.");
        }

        List<MlTrainingObservationResponse> observations =
                mlDatasetPreparationService.prepareDataset(
                        minimumQualityScore, mode);

        List<MlTrainingObservationResponse> history = observations.stream()
                .filter(item -> resourceId.equals(item.getResourceId()))
                .sorted(Comparator.comparing(
                        MlTrainingObservationResponse::getSnapshotDate))
                .toList();

        // Only genuine prediction history is restricted to six months.
        history = applyGenuineRollingWindow(history, mode);

        if (history.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "No eligible observations found for resource ID "
                            + resourceId
                            + " within the applicable history window.");
        }

        validateLatestObservation(history.get(history.size() - 1));
        return history;
    }

    // ---------------------------------------------------------
    // SIX-CALENDAR-MONTH GENUINE HISTORY WINDOW
    // ---------------------------------------------------------

    private List<MlTrainingObservationResponse> applyGenuineRollingWindow(
            List<MlTrainingObservationResponse> history,
            String mode) {

        if (!GENUINE_HOSPITAL.equals(mode)) {
            return history;
        }

        if (history == null || history.isEmpty()) {
            return List.of();
        }

        LocalDate latestObservationDate = history.stream()
                .map(MlTrainingObservationResponse::getSnapshotDate)
                .filter(date -> date != null)
                .max(LocalDate::compareTo)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "Genuine resource history has no valid observation dates."));

        LocalDate cutoffDate =
                latestObservationDate.minusMonths(GENUINE_HISTORY_MONTHS);

        List<MlTrainingObservationResponse> filteredHistory =
                history.stream()
                        .filter(item -> item.getSnapshotDate() != null)
                        .filter(item ->
                                !item.getSnapshotDate().isBefore(cutoffDate))
                        .sorted(Comparator.comparing(
                                MlTrainingObservationResponse::getSnapshotDate))
                        .toList();

        return filteredHistory;
    }

    // ---------------------------------------------------------
    // PREDICTION FEATURE ROW
    // ---------------------------------------------------------

    private Map<String, Object> buildPredictionFeatureRow(
            List<MlTrainingObservationResponse> history,
            MlTrainingObservationResponse latest,
            LocalDate forecastDate) {

        Map<String, Object> row = new LinkedHashMap<>();

        row.put("snapshotId", latest.getSnapshotId());
        row.put("resourceId", latest.getResourceId());
        row.put("resourceName", latest.getResourceName());
        row.put("resourceCode", latest.getResourceCode());
        row.put("departmentCode", latest.getDepartmentCode());
        row.put("snapshotDate", forecastDate);

        row.put("dayOfWeek", forecastDate.getDayOfWeek().getValue() - 1);
        row.put("dayOfMonth", forecastDate.getDayOfMonth());
        row.put("month", forecastDate.getMonthValue());

        row.put("previousAvailableQuantity", latest.getAvailableQuantity());
        row.put("previousInUseQuantity", latest.getInUseQuantity());
        row.put("previousTotalQuantity", latest.getTotalQuantity());

        LocalDate lagDate = forecastDate.minusDays(7);

        MlTrainingObservationResponse lag = history.stream()
                .filter(item -> lagDate.equals(item.getSnapshotDate()))
                .findFirst()
                .orElse(null);

        row.put(
                "sevenDayAvailableQuantity",
                lag == null ? null : lag.getAvailableQuantity());

        row.put(
                "sevenDayInUseQuantity",
                lag == null ? null : lag.getInUseQuantity());

        List<MlTrainingObservationResponse> lastSeven =
                history.subList(
                        Math.max(0, history.size() - 7),
                        history.size());

        row.put(
                "previousSevenObservationAverageInUse",
                averageInUse(lastSeven));

        row.put(
                "previousSevenObservationAverageAvailable",
                averageAvailable(lastSeven));

        row.put("targetAvailableQuantity", null);
        row.put("targetInUseQuantity", null);
        row.put("qualityScore", latest.getQualityScore());
        row.put("dataReliability", latest.getDataReliability());
        row.put("trainingEligible", false);
        row.put(
                "eligibilityReason",
                "Future forecast input. Target quantities are not observed.");

        return row;
    }

    private Double averageInUse(
            List<MlTrainingObservationResponse> history) {

        double sum = 0;
        int count = 0;

        for (MlTrainingObservationResponse item : history) {
            if (item.getInUseQuantity() != null) {
                sum += item.getInUseQuantity();
                count++;
            }
        }

        return count == 0 ? null : sum / count;
    }

    private Double averageAvailable(
            List<MlTrainingObservationResponse> history) {

        double sum = 0;
        int count = 0;

        for (MlTrainingObservationResponse item : history) {
            if (item.getAvailableQuantity() != null) {
                sum += item.getAvailableQuantity();
                count++;
            }
        }

        return count == 0 ? null : sum / count;
    }

    // ---------------------------------------------------------
    // LATEST OBSERVATION VALIDATION
    // ---------------------------------------------------------

    private void validateLatestObservation(
            MlTrainingObservationResponse latest) {

        if (latest.getSnapshotDate() == null
                || latest.getTotalQuantity() == null
                || latest.getAvailableQuantity() == null
                || latest.getInUseQuantity() == null) {

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Latest observation is missing required date or quantities.");
        }

        if (latest.getTotalQuantity() < 0
                || latest.getAvailableQuantity() < 0
                || latest.getInUseQuantity() < 0) {

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Latest observation contains negative quantities.");
        }

        if (latest.getAvailableQuantity() + latest.getInUseQuantity()
                > latest.getTotalQuantity()) {

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Latest available and in-use quantities exceed total capacity.");
        }
    }

    // ---------------------------------------------------------
    // DATASET MODE VALIDATION
    // ---------------------------------------------------------

    private String validateDatasetParameters(
            Double minimumQualityScore,
            String datasetMode) {

        if (minimumQualityScore == null
                || !Double.isFinite(minimumQualityScore)
                || minimumQualityScore < 0
                || minimumQualityScore > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Minimum quality score must be between 0 and 100.");
        }

        if (datasetMode == null || datasetMode.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Dataset mode is required.");
        }

        String mode = datasetMode.trim().toUpperCase();

        if (!ALLOWED_DATASET_MODES.contains(mode)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid dataset mode. Allowed values: "
                            + ALLOWED_DATASET_MODES);
        }

        return mode;
    }

    // ---------------------------------------------------------
    // FEATURE RESPONSE HELPERS
    // ---------------------------------------------------------

    private List<?> extractFeatureRows(
            Map<String, Object> featureResponse) {

        Object value = featureResponse.get("featureRows");

        if (!(value instanceof List<?> rows) || rows.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Feature generation returned no feature rows.");
        }

        return rows;
    }

    private Map<String, Object> buildFeatureSummary(
            Map<String, Object> featureResponse) {

        Map<String, Object> summary = new LinkedHashMap<>();

        for (String key : List.of(
                "totalObservations",
                "generatedFeatureRows",
                "trainingEligibleRows",
                "excludedRows",
                "uniqueResources",
                "duplicateResourceDates",
                "warnings",
                "generatedAt")) {

            if (featureResponse.containsKey(key)) {
                summary.put(key, featureResponse.get(key));
            }
        }

        return summary;
    }

    // ---------------------------------------------------------
    // ML SERVICE GET REQUEST
    // ---------------------------------------------------------

    private Map<String, Object> sendGetRequest(String endpoint) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ML_SERVICE_URL + endpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "ML service returned HTTP " + response.statusCode()
                                + ". Response: " + response.body());
            }

            return parseJsonResponse(response.body());

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ML service request was interrupted.", exception);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to communicate with the ML service.", exception);
        }
    }

    // ---------------------------------------------------------
    // ML SERVICE POST REQUEST
    // ---------------------------------------------------------

    private Map<String, Object> sendPostRequest(
            String endpoint,
            Map<String, Object> body,
            Duration timeout) {

        try {
            String json = objectMapper.writeValueAsString(body);
            return sendJsonPost(endpoint, json, timeout);

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to serialize ML request.", exception);
        }
    }

    private Object sendPostArrayRequest(
            String endpoint,
            List<Map<String, Object>> body,
            Duration timeout) {

        try {
            String json = objectMapper.writeValueAsString(body);
            String response = sendJsonPostBody(endpoint, json, timeout);
            return objectMapper.readValue(response, Object.class);

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to process batch prediction response.",
                    exception);
        }
    }

    private Map<String, Object> sendJsonPost(
            String endpoint,
            String json,
            Duration timeout) {

        return parseJsonResponse(
                sendJsonPostBody(endpoint, json, timeout));
    }

    private String sendJsonPostBody(
            String endpoint,
            String json,
            Duration timeout) {

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ML_SERVICE_URL + endpoint))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());

            System.out.println(
                    "FastAPI endpoint: " + endpoint
                            + " | HTTP status: " + response.statusCode());

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "FastAPI returned HTTP " + response.statusCode()
                                + ". Response: " + response.body());
            }

            return response.body();

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ML service request was interrupted.", exception);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to communicate with the ML service.", exception);
        }
    }

    // ---------------------------------------------------------
    // JSON RESPONSE PARSING
    // ---------------------------------------------------------

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonResponse(String responseBody) {
        try {
            if (responseBody == null || responseBody.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "ML service returned an empty response.");
            }

            return objectMapper.readValue(responseBody, Map.class);

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to parse ML service JSON response.", exception);
        }
    }
}
