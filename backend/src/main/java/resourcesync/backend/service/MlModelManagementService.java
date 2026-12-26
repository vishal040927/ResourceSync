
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

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

@Service
public class MlModelManagementService {

    private static final String DEFAULT_ML_SERVICE_URL =
            "http://127.0.0.1:8000";

    private static final String SERVICE_TOKEN_HEADER =
            "X-ResourceSync-Service-Token";

    private static final Set<String> ALLOWED_DATASET_MODES =
            Set.of("SYNTHETIC_EXPERIMENT", "GENUINE_HOSPITAL");

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Value("${ml.service.url:http://127.0.0.1:8000}")
    private String mlServiceUrl = DEFAULT_ML_SERVICE_URL;

    @Value("${ml.service.token:}")
    private String mlServiceToken;

    @Value("${resourcesync.ml.enabled:false}")
    private boolean mlEnabled = false;

    private void requireMlEnabled() {
        if (!mlEnabled) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Operational ML model management is disabled.");
        }
    }

    public MlModelManagementService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    private String getMlServiceUrl() {

        if (mlServiceUrl == null || mlServiceUrl.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ML service URL is not configured.");
        }

        return mlServiceUrl.replaceAll("/+$", "");
    }

    private String getRequiredMlServiceToken() {

        if (mlServiceToken == null || mlServiceToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ML service authentication token is not configured.");
        }

        return mlServiceToken;
    }

    public List<?> listModels(String datasetMode) {
        requireMlEnabled();
        String mode = validateMode(datasetMode);

        return sendGetListRequest(
                "/api/v1/ml/models?datasetMode=" + encode(mode));
    }

    public Map<String, Object> getResourceModel(
            Long resourceId,
            String datasetMode) {

        requireMlEnabled();
        validateResourceId(resourceId);
        String mode = validateMode(datasetMode);

        return sendGetRequest(
                "/api/v1/ml/models/" + resourceId
                        + "?datasetMode=" + encode(mode));
    }

    public Map<String, Object> getResourceModelVersions(
            Long resourceId,
            String datasetMode) {

        requireMlEnabled();
        validateResourceId(resourceId);
        String mode = validateMode(datasetMode);

        return sendGetRequest(
                "/api/v1/ml/models/" + resourceId
                        + "/versions?datasetMode=" + encode(mode));
    }

    public Map<String, Object> getResourceModelStatus(
            Long resourceId,
            String datasetMode) {

        requireMlEnabled();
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
                    .uri(URI.create(getMlServiceUrl() + endpoint))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/json")
                    .header(
                            SERVICE_TOKEN_HEADER,
                            getRequiredMlServiceToken())
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 404) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Requested model was not found.");
            }

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "ML service returned HTTP " + response.statusCode() + ".");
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
