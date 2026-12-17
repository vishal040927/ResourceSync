
package resourcesync.backend.dto.response;

import java.util.List;

public class CsvImportResponse {

    private Long importBatchId;
    private String fileName;
    private String status;
    private int totalRows;
    private int importedRows;
    private int failedRows;
    private String message;
    private List<String> errors;

    public CsvImportResponse(
            Long importBatchId,
            String fileName,
            String status,
            int totalRows,
            int importedRows,
            int failedRows,
            String message,
            List<String> errors
    ) {
        this.importBatchId = importBatchId;
        this.fileName = fileName;
        this.status = status;
        this.totalRows = totalRows;
        this.importedRows = importedRows;
        this.failedRows = failedRows;
        this.message = message;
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

    public int getImportedRows() {
        return importedRows;
    }

    public int getFailedRows() {
        return failedRows;
    }

    public String getMessage() {
        return message;
    }

    public List<String> getErrors() {
        return errors;
    }
}
