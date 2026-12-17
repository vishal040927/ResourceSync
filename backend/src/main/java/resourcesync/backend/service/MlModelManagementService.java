
package resourcesync.backend.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

@Service
public class MlModelManagementService {

    private static final String ML_SERVICE_URL =
            "http://127.0.0.1:8000";

    private static final Set<String> ALLOWED_DATASET_MODES =
            Set.of("SYNTHETIC_EXPERIMENT", "GENUINE_HOSPITAL");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public MlModelManagementService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public List<?> listModels(String datasetMode) {
        String mode = validateMode(datasetMode);

        return sendGetListRequest(
                "/api/v1/ml/models?datasetMode=" + encode(mode));
    }

    public Map<String, Object> getResourceModel(
            Long resourceId,
            String datasetMode) {

        validateResourceId(resourceId);
        String mode = validateMode(datasetMode);

        return sendGetRequest(
                "/api/v1/ml/models/" + resourceId
                        + "?datasetMode=" + encode(mode));
    }

    public Map<String, Object> getResourceModelVersions(
            Long resourceId,
            String datasetMode) {

        validateResourceId(resourceId);
        String mode = validateMode(datasetMode);

        return sendGetRequest(
                "/api/v1/ml/models/" + resourceId
                        + "/versions?datasetMode=" + encode(mode));
    }

    public Map<String, Object> getResourceModelStatus(
            Long resourceId,
            String datasetMode) {

        validateResourceId(resourceId);
        String mode = validateMode(datasetMode);

        return sendGetRequest(
                "/api/v1/ml/models/" + resourceId
                        + "/status?datasetMode=" + encode(mode));
    }

    private String validateMode(String datasetMode) {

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

    private void validateResourceId(Long resourceId) {

        if (resourceId == null || resourceId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid resource ID is required.");
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String sendGet(String endpoint) {

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ML_SERVICE_URL + endpoint))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 404) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Requested model was not found. "
                                + response.body());
            }

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "ML service returned HTTP "
                                + response.statusCode()
                                + ". Response: " + response.body());
            }

            return response.body();

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Model management request was interrupted.",
                    exception);

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to communicate with Python ML service.",
                    exception);
        }
    }

    private List<?> sendGetListRequest(String endpoint) {

        String response = sendGet(endpoint);

        try {
            if (response == null || response.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "ML service returned an empty model list.");
            }

            return objectMapper.readValue(response, List.class);

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to parse ML model list.",
                    exception);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sendGetRequest(String endpoint) {

        String response = sendGet(endpoint);

        try {
            if (response == null || response.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "ML service returned an empty response.");
            }

            return objectMapper.readValue(response, Map.class);

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to parse model management response.",
                    exception);
        }
    }
}
