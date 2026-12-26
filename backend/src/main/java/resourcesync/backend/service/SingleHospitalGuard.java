package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.repository.HospitalRepository;

import java.util.List;

@Service
public class SingleHospitalGuard {

    private final HospitalRepository hospitalRepository;

    public SingleHospitalGuard(HospitalRepository hospitalRepository) {
        this.hospitalRepository = hospitalRepository;
    }

    public Hospital requireSingleActiveHospital() {
        List<Hospital> activeHospitals = hospitalRepository.findByActiveTrue();
        if (activeHospitals.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "No active partner hospital is configured for this deployment."
            );
        }
        if (activeHospitals.size() > 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ambiguous hospital configuration: exactly one active partner hospital is permitted."
            );
        }
        return activeHospitals.get(0);
    }

    public Hospital verifyHospitalMatchesActive(Hospital hospital) {
        Hospital active = requireSingleActiveHospital();
        if (hospital == null || hospital.getId() == null || !active.getId().equals(hospital.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Cross-hospital or inactive-hospital operation is not permitted."
            );
        }
        return active;
    }

    public Hospital verifyDepartmentBelongsToActiveHospital(Department department) {
        if (department == null || department.getHospital() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Department must belong to the active partner hospital."
            );
        }
        return verifyHospitalMatchesActive(department.getHospital());
    }

    public Hospital verifyResourceBelongsToActiveHospital(Resource resource) {
        if (resource == null || resource.getDepartment() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Resource must belong to an active department of the partner hospital."
            );
        }
        return verifyDepartmentBelongsToActiveHospital(resource.getDepartment());
    }
}
