package resourcesync.backend.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import resourcesync.backend.dto.response.CsvUploadResponse;
import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.service.CsvUploadService;
import resourcesync.backend.util.SecurityActorUtil;

@RestController
@RequestMapping("/api/import-batches")
@CrossOrigin(origins = "http://localhost:5173")
public class CsvUploadController {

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
            @RequestParam(value = "templateType", required = false, defaultValue = "BED_SNAPSHOT_V1")
            CsvTemplateType templateType,
            @AuthenticationPrincipal Jwt jwt
    ) {
        SecurityActorUtil.Actor actor = jwt != null
                ? SecurityActorUtil.fromJwt(jwt)
                : SecurityActorUtil.currentOrFallback("system", "SYSTEM");

        CsvUploadResponse response = csvUploadService.uploadCsv(
                file, datasetMode, templateType, actor.username(), actor.role());

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
}
