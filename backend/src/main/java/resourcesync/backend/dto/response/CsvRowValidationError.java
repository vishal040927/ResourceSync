
package resourcesync.backend.dto.response;

public class CsvRowValidationError {

    private int rowNumber;
    private String resourceCode;
    private String errorMessage;

    public CsvRowValidationError() {
    }

    public CsvRowValidationError(
            int rowNumber,
            String resourceCode,
            String errorMessage
    ) {
        this.rowNumber = rowNumber;
        this.resourceCode = resourceCode;
        this.errorMessage = errorMessage;
    }

    public int getRowNumber() {
        return rowNumber;
    }

    public String getResourceCode() {
        return resourceCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
