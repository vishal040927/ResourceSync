
package resourcesync.backend.controller;

import resourcesync.backend.dto.response.CsvValidationResponse;
import resourcesync.backend.service.CsvValidationService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/import-batches")
public class CsvValidationController {

    private final CsvValidationService csvValidationService;

    public CsvValidationController(
            CsvValidationService csvValidationService
    ) {
        this.csvValidationService = csvValidationService;
    }

    @PostMapping("/{batchId}/validate")
    public ResponseEntity<CsvValidationResponse> validateCsv(
            @PathVariable Long batchId
    ) {
        return ResponseEntity.ok(
                csvValidationService.validateCsv(batchId)
        );
    }
}
