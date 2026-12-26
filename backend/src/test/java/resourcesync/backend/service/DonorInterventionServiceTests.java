
package resourcesync.backend.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

class DonorInterventionServiceTests {

    private DonorInterventionService service;
    private Method eligibilityMethod;

    @BeforeEach
    void setUp() throws Exception {

        service = new DonorInterventionService(
                mock(ResourceRepository.class),
                mock(ResourceDailySnapshotRepository.class),
                mock(DataQualityAssessmentRepository.class),
                mock(SingleHospitalGuard.class)
        );

        eligibilityMethod =
                DonorInterventionService.class.getDeclaredMethod(
                        "isEligibleSnapshot",
                        ResourceDailySnapshot.class
                );

        eligibilityMethod.setAccessible(true);
    }

    private boolean isEligible(String verificationStatus)
            throws Exception {

        ResourceDailySnapshot snapshot =
                mock(ResourceDailySnapshot.class);

        Resource resource = mock(Resource.class);
        Department department = mock(Department.class);

        when(snapshot.getId()).thenReturn(10L);
        when(snapshot.getResource()).thenReturn(resource);
        when(snapshot.getSnapshotDate()).thenReturn(LocalDate.now());
        when(snapshot.getDatasetMode()).thenReturn(
                ResourceDailySnapshot.GENUINE_HOSPITAL
        );
        when(snapshot.getVerificationStatus()).thenReturn(
                verificationStatus
        );
        when(snapshot.getVerifiedBy()).thenReturn("manager1");
        when(snapshot.getVerifiedAt()).thenReturn(LocalDateTime.now());
        when(snapshot.getProvenanceStatus()).thenReturn(ProvenanceStatus.CONFIRMED_GENUINE);
        when(snapshot.getQuarantined()).thenReturn(false);
        when(snapshot.getDataSource()).thenReturn(
                "HOSPITAL_MANUAL_ENTRY"
        );
        when(snapshot.getRemarks()).thenReturn(
                "Routine hospital resource entry"
        );

        when(resource.getId()).thenReturn(20L);
        when(resource.getDepartment()).thenReturn(department);
        when(resource.getAssetClass()).thenReturn(AssetClass.BED);
        when(resource.getProvenanceStatus()).thenReturn(ProvenanceStatus.CONFIRMED_GENUINE);
        when(resource.getQuarantined()).thenReturn(false);

        return (boolean) eligibilityMethod.invoke(
                service,
                snapshot
        );
    }

    @Test
    void approvedSnapshotWithoutVerifierMetadataShouldNotBeEligible() throws Exception {
        ResourceDailySnapshot snapshot = mock(ResourceDailySnapshot.class);
        Resource resource = mock(Resource.class);
        when(snapshot.getId()).thenReturn(11L);
        when(snapshot.getResource()).thenReturn(resource);
        when(snapshot.getSnapshotDate()).thenReturn(LocalDate.now());
        when(snapshot.getDatasetMode()).thenReturn(ResourceDailySnapshot.GENUINE_HOSPITAL);
        when(snapshot.getVerificationStatus()).thenReturn(ResourceDailySnapshot.APPROVED);
        when(snapshot.getVerifiedBy()).thenReturn(null);
        when(snapshot.getVerifiedAt()).thenReturn(null);
        when(resource.getId()).thenReturn(21L);
        when(resource.getDepartment()).thenReturn(mock(Department.class));
        assertFalse((boolean) eligibilityMethod.invoke(service, snapshot));
    }

    @Test
    void quarantinedApprovedSnapshotShouldNotBeEligible() throws Exception {
        ResourceDailySnapshot snapshot = mock(ResourceDailySnapshot.class);
        Resource resource = mock(Resource.class);
        when(snapshot.getId()).thenReturn(12L);
        when(snapshot.getResource()).thenReturn(resource);
        when(snapshot.getSnapshotDate()).thenReturn(LocalDate.now());
        when(snapshot.getDatasetMode()).thenReturn(ResourceDailySnapshot.GENUINE_HOSPITAL);
        when(snapshot.getVerificationStatus()).thenReturn(ResourceDailySnapshot.APPROVED);
        when(snapshot.getVerifiedBy()).thenReturn("manager1");
        when(snapshot.getVerifiedAt()).thenReturn(LocalDateTime.now());
        when(snapshot.getQuarantined()).thenReturn(true);
        when(resource.getId()).thenReturn(22L);
        when(resource.getDepartment()).thenReturn(mock(Department.class));
        assertFalse((boolean) eligibilityMethod.invoke(service, snapshot));
    }

    @Test
    void approvedSnapshotShouldBeEligible() throws Exception {

        assertTrue(
                isEligible(ResourceDailySnapshot.APPROVED)
        );
    }

    @Test
    void notRequiredSnapshotShouldNotBeEligible() throws Exception {
        // Phase 8 tightened DonorInterventionService to require explicit human APPROVED status only.
        assertFalse(
                isEligible(ResourceDailySnapshot.NOT_REQUIRED)
        );
    }

    @Test
    void pendingSnapshotShouldNotBeEligible() throws Exception {

        assertFalse(
                isEligible(ResourceDailySnapshot.PENDING)
        );
    }

    @Test
    void rejectedSnapshotShouldNotBeEligible() throws Exception {

        assertFalse(
                isEligible(ResourceDailySnapshot.REJECTED)
        );
    }

    @Test
    void nullVerificationStatusShouldNotBeEligible()
            throws Exception {

        assertFalse(
                isEligible(null)
        );
    }

    @Test
    void unknownVerificationStatusShouldNotBeEligible()
            throws Exception {

        assertFalse(
                isEligible("UNKNOWN_STATUS")
        );
    }
}
