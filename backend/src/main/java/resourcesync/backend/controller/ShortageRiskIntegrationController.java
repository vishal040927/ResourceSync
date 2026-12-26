package resourcesync.backend.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.service.ShortageRiskIntegrationService;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/shortage-risk")
public class ShortageRiskIntegrationController {

    private static final Logger logger =
            LoggerFactory.getLogger(ShortageRiskIntegrationController.class);

    private final ShortageRiskIntegrationService shortageRiskIntegrationService;

    public ShortageRiskIntegrationController(
            ShortageRiskIntegrationService shortageRiskIntegrationService) {
        this.shortageRiskIntegrationService = shortageRiskIntegrationService;
    }

    @PostMapping("/assess-all")
    public ResponseEntity<Map<String, Object>> assessAllResources(
            @RequestParam(defaultValue = "GENUINE_HOSPITAL") String datasetMode) {
        try {
            Map<String, Object> result =
                    shortageRiskIntegrationService.assessAllResources(datasetMode);
            return ResponseEntity.ok(result);
        } catch (ResponseStatusException exception) {
            HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
            Map<String, Object> errorResponse = new LinkedHashMap<>();
            errorResponse.put("timestamp", Instant.now().toString());
            errorResponse.put("status", status.value());
            errorResponse.put("error", status.getReasonPhrase());
            errorResponse.put("message",
                    exception.getReason() == null ? status.getReasonPhrase() : exception.getReason());
            return ResponseEntity.status(status).body(errorResponse);
        } catch (IllegalArgumentException exception) {
            Map<String, Object> errorResponse = new LinkedHashMap<>();
            errorResponse.put("timestamp", Instant.now().toString());
            errorResponse.put("status", HttpStatus.BAD_REQUEST.value());
            errorResponse.put("error", "Invalid Request");
            errorResponse.put("message", exception.getMessage());
            return ResponseEntity.badRequest().body(errorResponse);
        } catch (Exception exception) {
            logger.error("Hospital-wide shortage assessment failed.");
            Map<String, Object> errorResponse = new LinkedHashMap<>();
            errorResponse.put("timestamp", Instant.now().toString());
            errorResponse.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.put("error", "Shortage Risk Assessment Failed");
            errorResponse.put("message", "Shortage risk assessment is currently unavailable.");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }
}
