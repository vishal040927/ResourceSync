package resourcesync.backend.controller;

import resourcesync.backend.entity.Hospital;
import resourcesync.backend.service.HospitalService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/hospitals")
@CrossOrigin(origins = "http://localhost:5173")
public class HospitalController {

    private final HospitalService hospitalService;

    public HospitalController(HospitalService hospitalService) {
        this.hospitalService = hospitalService;
    }

    // Register a new hospital
    @PostMapping
    public ResponseEntity<Hospital> registerHospital(
            @RequestBody Hospital hospital) {

        Hospital savedHospital =
                hospitalService.registerHospital(hospital);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(savedHospital);
    }

    // Get all hospitals
    @GetMapping
    public ResponseEntity<List<Hospital>> getAllHospitals() {

        return ResponseEntity.ok(
                hospitalService.getAllHospitals()
        );
    }

    // Get hospital by ID
    @GetMapping("/{id}")
    public ResponseEntity<Hospital> getHospitalById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                hospitalService.getHospitalById(id)
        );
    }

    // Get hospitals by city
    @GetMapping("/city/{city}")
    public ResponseEntity<List<Hospital>> getHospitalsByCity(
            @PathVariable String city) {

        return ResponseEntity.ok(
                hospitalService.getHospitalsByCity(city)
        );
    }

    // Update hospital
    @PutMapping("/{id}")
    public ResponseEntity<Hospital> updateHospital(
            @PathVariable Long id,
            @RequestBody Hospital hospital) {

        return ResponseEntity.ok(
                hospitalService.updateHospital(id, hospital)
        );
    }

    // Deactivate hospital
    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<Hospital> deactivateHospital(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                hospitalService.deactivateHospital(id)
        );
    }
}
