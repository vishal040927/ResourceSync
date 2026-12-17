package resourcesync.backend.dto.response;

import java.util.List;

public class DonorInterventionResponse {

    private Long recipientResourceId;
    private String recipientResourceName;
    private String recipientDepartment;

    private double requiredQuantity;
    private double totalSafeDonorQuantity;
    private double remainingShortage;

    private boolean sufficientDonorCapacity;
    private String recommendationStatus;
    private String recommendationNote;

    private List<DonorCandidate> donors;

    public static class DonorCandidate {

        private Long resourceId;
        private String resourceName;
        private String resourceCode;
        private String departmentName;

        private double totalQuantity;
        private double availableQuantity;
        private double safetyReserveQuantity;
        private double safeSurplusQuantity;

        private double recommendedTransferQuantity;
        private double remainingAvailableAfterTransfer;

        private String dataReliability;
        private String lastUpdatedAt;

        public Long getResourceId() {
            return resourceId;
        }

        public void setResourceId(Long resourceId) {
            this.resourceId = resourceId;
        }

        public String getResourceName() {
            return resourceName;
        }

        public void setResourceName(String resourceName) {
            this.resourceName = resourceName;
        }

        public String getResourceCode() {
            return resourceCode;
        }

        public void setResourceCode(String resourceCode) {
            this.resourceCode = resourceCode;
        }

        public String getDepartmentName() {
            return departmentName;
        }

        public void setDepartmentName(String departmentName) {
            this.departmentName = departmentName;
        }

        public double getTotalQuantity() {
            return totalQuantity;
        }

        public void setTotalQuantity(double totalQuantity) {
            this.totalQuantity = totalQuantity;
        }

        public double getAvailableQuantity() {
            return availableQuantity;
        }

        public void setAvailableQuantity(double availableQuantity) {
            this.availableQuantity = availableQuantity;
        }

        public double getSafetyReserveQuantity() {
            return safetyReserveQuantity;
        }

        public void setSafetyReserveQuantity(double safetyReserveQuantity) {
            this.safetyReserveQuantity = safetyReserveQuantity;
        }

        public double getSafeSurplusQuantity() {
            return safeSurplusQuantity;
        }

        public void setSafeSurplusQuantity(double safeSurplusQuantity) {
            this.safeSurplusQuantity = safeSurplusQuantity;
        }

        public double getRecommendedTransferQuantity() {
            return recommendedTransferQuantity;
        }

        public void setRecommendedTransferQuantity(
                double recommendedTransferQuantity) {
            this.recommendedTransferQuantity = recommendedTransferQuantity;
        }

        public double getRemainingAvailableAfterTransfer() {
            return remainingAvailableAfterTransfer;
        }

        public void setRemainingAvailableAfterTransfer(
                double remainingAvailableAfterTransfer) {
            this.remainingAvailableAfterTransfer =
                    remainingAvailableAfterTransfer;
        }

        public String getDataReliability() {
            return dataReliability;
        }

        public void setDataReliability(String dataReliability) {
            this.dataReliability = dataReliability;
        }

        public String getLastUpdatedAt() {
            return lastUpdatedAt;
        }

        public void setLastUpdatedAt(String lastUpdatedAt) {
            this.lastUpdatedAt = lastUpdatedAt;
        }
    }

    public Long getRecipientResourceId() {
        return recipientResourceId;
    }

    public void setRecipientResourceId(Long recipientResourceId) {
        this.recipientResourceId = recipientResourceId;
    }

    public String getRecipientResourceName() {
        return recipientResourceName;
    }

    public void setRecipientResourceName(String recipientResourceName) {
        this.recipientResourceName = recipientResourceName;
    }

    public String getRecipientDepartment() {
        return recipientDepartment;
    }

    public void setRecipientDepartment(String recipientDepartment) {
        this.recipientDepartment = recipientDepartment;
    }

    public double getRequiredQuantity() {
        return requiredQuantity;
    }

    public void setRequiredQuantity(double requiredQuantity) {
        this.requiredQuantity = requiredQuantity;
    }

    public double getTotalSafeDonorQuantity() {
        return totalSafeDonorQuantity;
    }

    public void setTotalSafeDonorQuantity(double totalSafeDonorQuantity) {
        this.totalSafeDonorQuantity = totalSafeDonorQuantity;
    }

    public double getRemainingShortage() {
        return remainingShortage;
    }

    public void setRemainingShortage(double remainingShortage) {
        this.remainingShortage = remainingShortage;
    }

    public boolean isSufficientDonorCapacity() {
        return sufficientDonorCapacity;
    }

    public void setSufficientDonorCapacity(boolean sufficientDonorCapacity) {
        this.sufficientDonorCapacity = sufficientDonorCapacity;
    }

    public String getRecommendationStatus() {
        return recommendationStatus;
    }

    public void setRecommendationStatus(String recommendationStatus) {
        this.recommendationStatus = recommendationStatus;
    }

    public String getRecommendationNote() {
        return recommendationNote;
    }

    public void setRecommendationNote(String recommendationNote) {
        this.recommendationNote = recommendationNote;
    }

    public List<DonorCandidate> getDonors() {
        return donors;
    }

    public void setDonors(List<DonorCandidate> donors) {
        this.donors = donors;
    }
}