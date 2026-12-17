
package resourcesync.backend.service;

import resourcesync.backend.entity.Hospital;
import resourcesync.backend.repository.HospitalRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class HospitalService {

    private final HospitalRepository hospitalRepository;

    public HospitalService(HospitalRepository hospitalRepository) {
        this.hospitalRepository = hospitalRepository;
    }

    // Register the single hospital
    public Hospital registerHospital(Hospital hospital) {

        if (hospital.getHospitalName() == null ||
                hospital.getHospitalName().isBlank()) {

            throw new IllegalArgumentException(
                    "Hospital name is required"
            );
        }

        // ResourceSync supports only one hospital
        if (hospitalRepository.count() > 0) {

            throw new IllegalArgumentException(
                    "Only one hospital can be configured in ResourceSync"
            );
        }

        hospital.setActive(true);

        return hospitalRepository.save(hospital);
    }

    // Get all hospitals
    @Transactional(readOnly = true)
    public List<Hospital> getAllHospitals() {

        return hospitalRepository.findAll();
    }

    // Get hospital by ID
    @Transactional(readOnly = true)
    public Hospital getHospitalById(Long id) {

        return hospitalRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Hospital not found with ID: " + id
                        )
                );
    }

    // Get hospital by city
    @Transactional(readOnly = true)
    public List<Hospital> getHospitalsByCity(String city) {

        return hospitalRepository.findByCity(city);
    }

    // Update hospital details
    public Hospital updateHospital(
            Long id,
            Hospital updatedHospital) {

        Hospital existingHospital = getHospitalById(id);

        if (updatedHospital.getHospitalName() == null ||
                updatedHospital.getHospitalName().isBlank()) {

            throw new IllegalArgumentException(
                    "Hospital name is required"
            );
        }

        existingHospital.setHospitalName(
                updatedHospital.getHospitalName()
        );

        existingHospital.setAddress(
                updatedHospital.getAddress()
        );

        existingHospital.setCity(
                updatedHospital.getCity()
        );

        existingHospital.setState(
                updatedHospital.getState()
        );

        existingHospital.setContactNumber(
                updatedHospital.getContactNumber()
        );

        existingHospital.setEmail(
                updatedHospital.getEmail()
        );

        return hospitalRepository.save(existingHospital);
    }

    // Deactivate hospital without permanently deleting it
    public Hospital deactivateHospital(Long id) {

        Hospital hospital = getHospitalById(id);

        hospital.setActive(false);

        return hospitalRepository.save(hospital);
    }
}
