package resourcesync.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class AlertActionRequest {

    @NotBlank(message = "Action remarks are required")
    @Size(max = 1000, message = "Action remarks cannot exceed 1000 characters")
    private String remarks;

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }
}