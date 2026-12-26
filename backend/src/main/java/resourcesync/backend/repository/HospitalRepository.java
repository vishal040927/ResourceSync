package resourcesync.backend.repository;

import resourcesync.backend.entity.Hospital;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;

@Repository
public interface HospitalRepository
        extends JpaRepository<Hospital, Long> {

    Optional<Hospital> findByHospitalName(String hospitalName);

    List<Hospital> findByCity(String city);

    List<Hospital> findByActiveTrue();
}
