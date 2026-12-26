package resourcesync.backend.dto.request;

import jakarta.validation.constraints.Size;
import resourcesync.backend.enums.RejectionReasonCode;

/**
 * Authoritative verifier identity is always derived from the authenticated JWT subject.
 * The deprecated verifiedBy field is retained only for backward JSON compatibility and ignored by controllers.
 */
public class SnapshotVerificationRequest {

    @Size(max = 100, message = "Verifier name cannot exceed 100 characters")
    private String verifiedBy;

    private RejectionReasonCode rejectionReasonCode;

    @Size(max = 500, message = "Verification remarks cannot exceed 500 characters")
    private String verificationRemarks;

    public String getVerifiedBy() {
        return verifiedBy;
    }

    public void setVerifiedBy(String verifiedBy) {
        this.verifiedBy = verifiedBy;
    }

    public RejectionReasonCode getRejectionReasonCode() {
        return rejectionReasonCode;
    }

    public void setRejectionReasonCode(RejectionReasonCode rejectionReasonCode) {
        this.rejectionReasonCode = rejectionReasonCode;
    }

    public String getVerificationRemarks() {
        return verificationRemarks;
    }

    public void setVerificationRemarks(String verificationRemarks) {
        this.verificationRemarks = verificationRemarks;
    }
}
