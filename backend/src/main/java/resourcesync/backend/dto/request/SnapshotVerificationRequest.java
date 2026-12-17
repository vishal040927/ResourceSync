
package resourcesync.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class SnapshotVerificationRequest {

    @NotBlank(message = "Verifier name is required")
    @Size(max = 100, message = "Verifier name cannot exceed 100 characters")
    private String verifiedBy;

    @Size(max = 500, message = "Verification remarks cannot exceed 500 characters")
    private String verificationRemarks;

    public String getVerifiedBy() {
        return verifiedBy;
    }

    public void setVerifiedBy(String verifiedBy) {
        this.verifiedBy = verifiedBy;
    }

    public String getVerificationRemarks() {
        return verificationRemarks;
    }

    public void setVerificationRemarks(String verificationRemarks) {
        this.verificationRemarks = verificationRemarks;
    }
}
