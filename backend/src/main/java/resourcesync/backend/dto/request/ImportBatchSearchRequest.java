
package resourcesync.backend.dto.request;

import resourcesync.backend.enums.ImportStatus;

public class ImportBatchSearchRequest {

    private String fileName;

    private ImportStatus status;

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public ImportStatus getStatus() {
        return status;
    }

    public void setStatus(ImportStatus status) {
        this.status = status;
    }
}
