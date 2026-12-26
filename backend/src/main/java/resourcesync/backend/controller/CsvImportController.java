
package resourcesync.backend.controller;

import resourcesync.backend.dto.response.CsvImportResponse;
import resourcesync.backend.service.CsvImportService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/import-batches")
public class CsvImportController {

    private final CsvImportService csvImportService;

    public CsvImportController(
            CsvImportService csvImportService
    ) {
        this.csvImportService = csvImportService;
    }

    @PostMapping("/{batchId}/import")
    public ResponseEntity<CsvImportResponse> importCsv(
            @PathVariable Long batchId
    ) {
        return ResponseEntity.ok(
                csvImportService.importCsv(batchId)
        );
    }
}
