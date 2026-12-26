
package resourcesync.backend.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceShortageAlert;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceShortageAlertRepository;

@Service
public class ShortageRiskIntegrationService {

    private static final Logger logger =
            LoggerFactory.getLogger(ShortageRiskIntegrationService.class);

    private static final double MINIMUM_QUALITY_SCORE = 65.0;
    private static final double DEFAULT_SAFETY_THRESHOLD = 20.0;

    private static final int FORECAST_DAYS = 10;

    private static final String SERVICE_TOKEN_HEADER =
            "X-ResourceSync-Service-Token";

    private final MlIntegrationService mlIntegrationService;
    private final ObjectMapper objectMapper;
    private final ResourceRepository resourceRepository;
    private final ResourceShortageAlertRepository alertRepository;

    @Value("${ml.service.url:http://127.0.0.1:8000}")
    private String mlServiceUrl;

    @Value("${ml.service.token:}")
    private String mlServiceToken;

    @Value("${resourcesync.ml.enabled:false}")
    private boolean mlEnabled = false;

    public ShortageRiskIntegrationService(
            MlIntegrationService mlIntegrationService,
            ObjectMapper objectMapper,
            ResourceRepository resourceRepository,
            ResourceShortageAlertRepository alertRepository) {

        this.mlIntegrationService = mlIntegrationService;
        this.objectMapper = objectMapper;
        this.resourceRepository = resourceRepository;
        this.alertRepository = alertRepository;
    }

    private String getRequiredMlServiceToken() {

        if (mlServiceToken == null || mlServiceToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ML service authentication token is not configured.");
        }

        return mlServiceToken;
    }

    private String getMlServiceUrl() {

        if (mlServiceUrl == null || mlServiceUrl.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ML service URL is not configured.");
        }

        return mlServiceUrl.replaceAll("/+$", "");
    }

    public Map<String, Object> assessAllResources() {
        return assessAllResources(ResourceShortageAlert.GENUINE_HOSPITAL);
    }

    public Map<String, Object> assessAllResources(String datasetMode) {
        if (!mlEnabled) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Operational shortage-risk ML assessment is disabled.");
        }

        String mode = normalizeDatasetMode(datasetMode);
        HttpURLConnection connection = null;

        try {
            logger.info(
                    "Starting {}-day shortage assessment. Mode={}",
                    FORECAST_DAYS,
                    mode);

            Map<String, Object> predictionBatch =
                    mlIntegrationService.predictAllResources(
                            MINIMUM_QUALITY_SCORE,
                            mode);

            if (predictionBatch == null) {
                throw new IllegalStateException(
                        "ML integration returned a null prediction response.");
            }

            JsonNode batchNode = objectMapper.readTree(
                    objectMapper.writeValueAsString(predictionBatch));

            JsonNode predictionsNode = batchNode.get("predictions");

            if (predictionsNode == null || !predictionsNode.isArray()) {
                throw new IllegalStateException(
                        "Forecast response does not contain a predictions array.");
            }

            if (predictionsNode.isEmpty()) {
                throw new IllegalStateException(
                        "No forecast predictions are available.");
            }

            // Generate a horizon forecast using each resource's own threshold.
            ArrayNode horizonForecasts = objectMapper.createArrayNode();

            int horizonCount = 0;
            int horizonSkipped = 0;

            for (JsonNode prediction : predictionsNode) {

                Long resourceId = readLong(prediction, "resourceId");

                if (resourceId == null) {
                    horizonSkipped++;
                    logger.warn(
                            "Skipping horizon request because resource ID is missing.");
                    continue;
                }

                Resource resource = resourceRepository.findById(resourceId)
                        .orElse(null);

                if (resource == null) {
                    horizonSkipped++;
                    logger.warn(
                            "Skipping horizon request because resource {} was not found.",
                            resourceId);
                    continue;
                }

                double safetyThreshold = resolveSafetyThreshold(resource);

                Map<String, Object> horizonResult =
                        mlIntegrationService.predictResourceForecastHorizon(
                                resourceId,
                                FORECAST_DAYS,
                                safetyThreshold,
                                MINIMUM_QUALITY_SCORE,
                                mode);

                if (horizonResult == null) {
                    horizonSkipped++;
                    logger.warn(
                            "No horizon result returned for resource {}.",
                            resourceId);
                    continue;
                }

                JsonNode horizonResultNode =
                        objectMapper.valueToTree(horizonResult);

                JsonNode forecastNode = horizonResultNode.get("forecast");

                if (forecastNode == null
                        || !forecastNode.isObject()
                        || !forecastNode.has("dailyForecasts")) {

                    horizonSkipped++;
                    logger.warn(
                            "Invalid horizon response for resource {}.",
                            resourceId);
                    continue;
                }

                horizonForecasts.add(forecastNode);
                horizonCount++;
            }

            if (horizonForecasts.isEmpty()) {
                throw new IllegalStateException(
                        "No valid multi-day forecasts were generated.");
            }

            // Submit the individual horizon forecasts to Python.
            ObjectNode requestBody = objectMapper.createObjectNode();
            requestBody.set("horizonForecasts", horizonForecasts);

            byte[] requestBytes =
                    objectMapper.writeValueAsBytes(requestBody);

            String endpoint = getMlServiceUrl()
                    + "/api/v1/ml/shortage/assess";

            connection = (HttpURLConnection)
                    URI.create(endpoint).toURL().openConnection();

            connection.setRequestMethod("POST");
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(300000);
            connection.setDoOutput(true);
            connection.setDoInput(true);
            connection.setUseCaches(false);

            connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=UTF-8");

            connection.setRequestProperty(
                    "Accept",
                    "application/json");

            // Authenticate the direct Python shortage assessment request.
            connection.setRequestProperty(
                    SERVICE_TOKEN_HEADER,
                    getRequiredMlServiceToken());

            connection.setFixedLengthStreamingMode(requestBytes.length);

            try (OutputStream outputStream = connection.getOutputStream()) {
                outputStream.write(requestBytes);
                outputStream.flush();
            }

            int responseStatus = connection.getResponseCode();

            InputStream responseStream =
                    responseStatus >= 200 && responseStatus < 300
                            ? connection.getInputStream()
                            : connection.getErrorStream();

            String responseBody = readResponse(responseStream);

            if (responseStatus < 200 || responseStatus >= 300) {
                throw new IllegalStateException(
                        "Python shortage assessment failed. HTTP "
                                + responseStatus + ": " + responseBody);
            }

            if (responseBody == null || responseBody.isBlank()) {
                throw new IllegalStateException(
                        "Python shortage assessment returned an empty response.");
            }

            JsonNode assessmentResponse =
                    objectMapper.readTree(responseBody);

            JsonNode assessments = assessmentResponse.get("assessments");

            if (assessments == null || !assessments.isArray()) {
                throw new IllegalStateException(
                        "Shortage response does not contain an assessments array.");
            }

            // Persist qualifying shortage alerts.
            int created = 0;
            int updated = 0;
            int skipped = 0;

            List<Map<String, Object>> savedAlerts = new ArrayList<>();

            for (JsonNode assessment : assessments) {

                String riskLevel = assessment.path("riskLevel")
                        .asText("")
                        .toUpperCase(Locale.ROOT);

                if (!List.of("MEDIUM", "HIGH", "CRITICAL")
                        .contains(riskLevel)) {
                    skipped++;
                    continue;
                }

                Long resourceId = readLong(assessment, "resourceId");

                LocalDate forecastDate = readDate(
                        assessment,
                        "firstSafetyThresholdBreachDate");

                if (forecastDate == null) {
                    forecastDate = readDate(
                            assessment,
                            "minimumAvailabilityDate");
                }

                if (forecastDate == null) {
                    forecastDate = readDate(
                            assessment,
                            "forecastDate");
                }

                if (resourceId == null || forecastDate == null) {
                    skipped++;
                    logger.warn(
                            "Skipping assessment with missing resource ID or forecast date.");
                    continue;
                }

                Resource resource = resourceRepository.findById(resourceId)
                        .orElse(null);

                if (resource == null) {
                    skipped++;
                    logger.warn(
                            "Skipping alert because resource {} was not found.",
                            resourceId);
                    continue;
                }

                String alertKey =
                        mode + ":" + resourceId + ":" + forecastDate;

                ResourceShortageAlert alert =
                        alertRepository.findByAlertKey(alertKey).orElse(null);

                if (alert != null
                        && ResourceShortageAlert.RESOLVED.equals(
                                alert.getAlertStatus())) {
                    skipped++;
                    continue;
                }

                boolean isNew = alert == null;

                if (isNew) {
                    alert = new ResourceShortageAlert();
                    alert.setAlertKey(alertKey);
                    alert.setResource(resource);
                    alert.setDatasetMode(mode);
                    alert.setAlertType("RESOURCE_SHORTAGE");
                    alert.setAlertStatus(ResourceShortageAlert.NEW);
                }

                String reason =
                        assessment.path("riskReason").asText("");

                String attention =
                        assessment.path("recommendedAttention").asText("");

                Integer crisisWindow = readInteger(
                        assessment,
                        "crisisPreventionWindowDays");

                Double interventionQuantity = readDouble(
                        assessment,
                        "minimumInterventionQuantity");

                // Use the threshold returned by Python when available.
                // Otherwise, use the resource's actual configured threshold.
                Double threshold = readDouble(
                        assessment,
                        "safetyThresholdPercentage");

                if (threshold == null) {
                    threshold = resolveSafetyThreshold(resource);
                }

                Integer recoveryWindow = readInteger(
                        assessment,
                        "recoveryWindowDays");

                LocalDate estimatedRecoveryDate = readDate(
                        assessment,
                        "estimatedRecoveryDate");

                String recoveryStatus = assessment.path("recoveryStatus")
                        .asText("NOT_CALCULATED");

                StringBuilder message = new StringBuilder(
                        "Predicted resource shortage. ");

                message.append(reason).append(" ").append(attention);

                if (crisisWindow != null) {
                    message.append(" Crisis prevention window: ")
                            .append(crisisWindow)
                            .append(" day(s).");
                }

                if (interventionQuantity != null
                        && interventionQuantity > 0) {
                    message.append(" Estimated minimum intervention quantity: ")
                            .append(interventionQuantity)
                            .append(". This is a mathematical estimate, ")
                            .append("not a confirmed transfer.");
                }

                if ("RECOVERY_PREDICTED".equals(recoveryStatus)) {

                    if (recoveryWindow != null) {
                        message.append(" Estimated recovery window: ")
                                .append(recoveryWindow)
                                .append(" day(s) from the latest observation.");
                    }

                    if (estimatedRecoveryDate != null) {
                        message.append(" Estimated recovery date: ")
                                .append(estimatedRecoveryDate)
                                .append(".");
                    }

                } else if ("NOT_PREDICTED_WITHIN_HORIZON"
                        .equals(recoveryStatus)) {

                    message.append(
                            " Recovery is not predicted within the available forecast horizon.");

                } else if ("NOT_REQUIRED".equals(recoveryStatus)) {

                    message.append(
                            " Recovery estimation is not required because no shortage recovery is indicated.");
                }

                alert.setSeverity(riskLevel);
                alert.setMessage(message.toString());
                alert.setPredictedShortageDate(forecastDate);
                alert.setPredictedAvailableQuantity(
                        readDouble(assessment, "predictedAvailableQuantity"));
                alert.setAvailabilityPercentage(
                        readDouble(assessment, "availabilityPercentage"));
                alert.setSafetyThresholdPercentage(threshold);

                alert = alertRepository.save(alert);

                if (isNew) {
                    created++;
                } else {
                    updated++;
                }

                Map<String, Object> saved = new LinkedHashMap<>();
                saved.put("alertId", alert.getId());
                saved.put("resourceId", resourceId);
                saved.put("resourceName", resource.getResourceName());
                saved.put("severity", riskLevel);
                saved.put("forecastDate", forecastDate);
                saved.put("crisisPreventionWindowDays", crisisWindow);
                saved.put("minimumInterventionQuantity", interventionQuantity);
                saved.put("safetyThresholdPercentage", threshold);
                saved.put("recoveryWindowDays", recoveryWindow);
                saved.put("estimatedRecoveryDate", estimatedRecoveryDate);
                saved.put("recoveryStatus", recoveryStatus);
                saved.put("datasetMode", mode);
                saved.put("alertStatus", alert.getAlertStatus());

                savedAlerts.add(saved);
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> result =
                    objectMapper.readValue(responseBody, Map.class);

            result.put("datasetMode", mode);
            result.put("forecastDays", FORECAST_DAYS);
            result.put("resourcesWithHorizonForecasts", horizonCount);
            result.put("horizonForecastsSkipped", horizonSkipped);
            result.put("alertsCreated", created);
            result.put("alertsUpdated", updated);
            result.put("alertsSkipped", skipped);
            result.put("savedAlerts", savedAlerts);

            logger.info(
                    "Multi-day shortage assessment completed. "
                            + "Mode={}, horizonForecasts={}, created={}, "
                            + "updated={}, skipped={}",
                    mode,
                    horizonCount,
                    created,
                    updated,
                    skipped);

            return result;

        } catch (ResponseStatusException exception) {

            logger.error(
                    "Shortage risk assessment failed: {}",
                    exception.getMessage(),
                    exception);

            throw exception;

        } catch (Exception exception) {

            logger.error(
                    "Shortage risk assessment failed: {}",
                    exception.getMessage(),
                    exception);

            throw new IllegalStateException(
                    "Shortage risk assessment failed: "
                            + exception.getMessage(),
                    exception);

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private double resolveSafetyThreshold(Resource resource) {

        Double threshold = resource.getSafetyThresholdPercentage();

        if (threshold == null) {
            logger.warn(
                    "Resource {} has no configured safety threshold. Using default {}%.",
                    resource.getId(),
                    DEFAULT_SAFETY_THRESHOLD);
            return DEFAULT_SAFETY_THRESHOLD;
        }

        if (!Double.isFinite(threshold)
                || threshold < 0
                || threshold > 100) {
            throw new IllegalStateException(
                    "Invalid safety threshold for resource "
                            + resource.getId()
                            + ". Expected a value between 0 and 100.");
        }

        return threshold;
    }

    private String normalizeDatasetMode(String datasetMode) {

        if (datasetMode == null || datasetMode.isBlank()) {
            throw new IllegalArgumentException(
                    "Dataset mode is required.");
        }

        String mode = datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!ResourceShortageAlert.GENUINE_HOSPITAL.equals(mode)
                && !ResourceShortageAlert.SYNTHETIC_EXPERIMENT.equals(mode)) {
            throw new IllegalArgumentException("Invalid dataset mode.");
        }

        return mode;
    }

    private Long readLong(JsonNode node, String field) {

        JsonNode value = node.get(field);

        return value == null
                || value.isNull()
                || !value.canConvertToLong()
                ? null
                : value.asLong();
    }

    private Integer readInteger(JsonNode node, String field) {

        JsonNode value = node.get(field);

        return value == null
                || value.isNull()
                || !value.canConvertToInt()
                ? null
                : value.asInt();
    }

    private Double readDouble(JsonNode node, String field) {

        JsonNode value = node.get(field);

        return value == null
                || value.isNull()
                || !value.isNumber()
                ? null
                : value.asDouble();
    }

    private LocalDate readDate(JsonNode node, String field) {

        JsonNode value = node.get(field);

        if (value == null || value.isNull() || value.asText().isBlank()) {
            return null;
        }

        String dateValue = value.asText();

        try {
            return LocalDate.parse(dateValue.substring(0, 10));
        } catch (Exception exception) {
            logger.warn(
                    "Unable to parse date field {} with value {}",
                    field,
                    dateValue);
            return null;
        }
    }

    private String readResponse(InputStream inputStream)
            throws IOException {

        if (inputStream == null) {
            return "";
        }

        try (
                InputStream input = inputStream;
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()) {

            input.transferTo(output);
            return output.toString(StandardCharsets.UTF_8);
        }
    }
}
