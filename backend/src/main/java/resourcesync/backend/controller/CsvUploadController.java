
package resourcesync.backend.controller;

import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.service.CsvUploadService;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.Locale;

@RestController
@RequestMapping("/api/import-batches")
@CrossOrigin(origins = "http://localhost:5173")
public class CsvUploadController {

    private static final String SYNTHETIC_EXPERIMENT =
            "SYNTHETIC_EXPERIMENT";

    private static final String GENUINE_HOSPITAL =
            "GENUINE_HOSPITAL";

    private final CsvUploadService csvUploadService;

    public CsvUploadController(CsvUploadService csvUploadService) {
        this.csvUploadService = csvUploadService;
    }

    @PostMapping(
            value = "/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<CsvUploadResponse> uploadCsv(
            @RequestParam("file") MultipartFile file,
            @RequestParam("datasetMode") String datasetMode,
            @RequestParam("snapshotDate") LocalDate snapshotDate
    ) {

        String normalizedMode = datasetMode == null
                ? ""
                : datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!SYNTHETIC_EXPERIMENT.equals(normalizedMode)
                && !GENUINE_HOSPITAL.equals(normalizedMode)) {
            throw new IllegalArgumentException(
                    "Invalid dataset mode"
            );
        }

        CsvUploadResponse response =
                csvUploadService.uploadCsv(
                        file,
                        normalizedMode,
                        snapshotDate
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
}
