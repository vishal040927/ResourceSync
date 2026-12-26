package resourcesync.backend.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public class SafetyThresholdUpdateRequest {

    @NotNull(message = "Safety threshold percentage is required")
    @DecimalMin(
            value = "0.0",
            message = "Safety threshold cannot be below 0"
    )
    @DecimalMax(
            value = "100.0",
            message = "Safety threshold cannot exceed 100"
    )
    private Double safetyThresholdPercentage;

    public Double getSafetyThresholdPercentage() {
        return safetyThresholdPercentage;
    }

    public void setSafetyThresholdPercentage(
            Double safetyThresholdPercentage) {
        this.safetyThresholdPercentage = safetyThresholdPercentage;
    }
}