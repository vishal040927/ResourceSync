package resourcesync.backend.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class DonorInterventionRequest {

    @NotNull
    @Positive
    private Long recipientResourceId;

    @NotNull
    @Positive
    private Double requiredQuantity;

    public Long getRecipientResourceId() {
        return recipientResourceId;
    }

    public void setRecipientResourceId(Long recipientResourceId) {
        this.recipientResourceId = recipientResourceId;
    }

    public Double getRequiredQuantity() {
        return requiredQuantity;
    }

    public void setRequiredQuantity(Double requiredQuantity) {
        this.requiredQuantity = requiredQuantity;
    }
}