
package resourcesync.backend.controller;

import resourcesync.backend.dto.request.ImportBatchSearchRequest;
import resourcesync.backend.dto.response.ImportBatchResponse;
import resourcesync.backend.dto.response.ImportBatchSummaryResponse;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.service.CsvTemplateRegistry;
import resourcesync.backend.service.ImportBatchService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/import-batches")
@CrossOrigin(origins = "http://localhost:5173")
public class ImportBatchController {

    private final ImportBatchService importBatchService;

    public ImportBatchController(
            ImportBatchService importBatchService
    ) {
        this.importBatchService = importBatchService;
    }

    @GetMapping
    public ResponseEntity<List<ImportBatchResponse>> getAllImportBatches() {

        return ResponseEntity.ok(
                importBatchService.getAllImportBatches()
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<ImportBatchResponse> getImportBatchById(
            @PathVariable Long id
    ) {

        return ResponseEntity.ok(
                importBatchService.getImportBatchById(id)
        );
    }

    @GetMapping("/status/{status}")
    public ResponseEntity<List<ImportBatchResponse>> getImportBatchesByStatus(
            @PathVariable ImportStatus status
    ) {

        return ResponseEntity.ok(
                importBatchService.getImportBatchesByStatus(status)
        );
    }

    @GetMapping("/search")
    public ResponseEntity<List<ImportBatchResponse>> searchImportBatches(
            @ModelAttribute ImportBatchSearchRequest request
    ) {

        return ResponseEntity.ok(
                importBatchService.searchImportBatches(request)
        );
    }

    @GetMapping("/summary")
    public ResponseEntity<ImportBatchSummaryResponse> getImportBatchSummary() {

        return ResponseEntity.ok(
                importBatchService.getImportBatchSummary()
        );
    }

    @GetMapping("/templates")
    public ResponseEntity<List<CsvTemplateRegistry.CsvTemplateSpec>> getCsvTemplates() {
        return ResponseEntity.ok(CsvTemplateRegistry.ALL_TEMPLATES);
    }
}
