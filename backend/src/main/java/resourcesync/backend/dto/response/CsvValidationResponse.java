
package resourcesync.backend.dto.response;

import java.util.List;

public class CsvValidationResponse {

    private Long importBatchId;
    private String fileName;
    private String status;
    private int totalRows;
    private int validRows;
    private int invalidRows;
    private int duplicateRows;
    private String validationSummary;
    private List<CsvRowValidationError> errors;

    public CsvValidationResponse(
            Long importBatchId,
            String fileName,
            String status,
            int totalRows,
            int validRows,
            int invalidRows,
            int duplicateRows,
            String validationSummary,
            List<CsvRowValidationError> errors
    ) {
        this.importBatchId = importBatchId;
        this.fileName = fileName;
        this.status = status;
        this.totalRows = totalRows;
        this.validRows = validRows;
        this.invalidRows = invalidRows;
        this.duplicateRows = duplicateRows;
        this.validationSummary = validationSummary;
        this.errors = errors;
    }

    public Long getImportBatchId() {
        return importBatchId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getStatus() {
        return status;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public int getValidRows() {
        return validRows;
    }

    public int getInvalidRows() {
        return invalidRows;
    }

    public int getDuplicateRows() {
        return duplicateRows;
    }

    public String getValidationSummary() {
        return validationSummary;
    }

    public List<CsvRowValidationError> getErrors() {
        return errors;
    }
}
