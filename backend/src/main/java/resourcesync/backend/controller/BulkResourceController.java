package resourcesync.backend.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import resourcesync.backend.dto.response.BulkResourceRegistrationResponse;
import resourcesync.backend.service.BulkResourceRegistrationService;

import java.io.IOException;

@RestController
@RequestMapping("/api/resources/bulk-register")
public class BulkResourceController {

    private final BulkResourceRegistrationService bulkResourceRegistrationService;

    public BulkResourceController(
            BulkResourceRegistrationService bulkResourceRegistrationService
    ) {
        this.bulkResourceRegistrationService = bulkResourceRegistrationService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BulkResourceRegistrationResponse> bulkRegister(
            @RequestParam("file") MultipartFile file
    ) throws IOException {

        BulkResourceRegistrationResponse response =
                bulkResourceRegistrationService.registerResources(file);

        return ResponseEntity.status(HttpStatus.OK).body(response);
    }
}