package resourcesync.backend.service;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import resourcesync.backend.dto.request.SnapshotVerificationRequest;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

class SnapshotVerificationServiceTests {

    private ResourceDailySnapshotRepository snapshotRepository;
    private ResourceCurrentStatusRepository statusRepository;
    private DataQualityAssessmentService qualityService;
    private SnapshotVerificationService service;

    @BeforeEach
    void setUp() {
        snapshotRepository = mock(ResourceDailySnapshotRepository.class);
        statusRepository = mock(ResourceCurrentStatusRepository.class);
        qualityService = mock(DataQualityAssessmentService.class);

        service = new SnapshotVerificationService(
                snapshotRepository,
                statusRepository,
                qualityService
        );
    }

    private SnapshotVerificationRequest validRequest() {
        SnapshotVerificationRequest request =
                new SnapshotVerificationRequest();

        request.setVerifiedBy("Admin");
        request.setVerificationRemarks("Checked against hospital record");

        return request;
    }

    private ResourceDailySnapshot pendingSnapshot(LocalDate date) {
        Resource resource = mock(Resource.class);
        when(resource.getId()).thenReturn(25L);

        ResourceDailySnapshot snapshot =
                mock(ResourceDailySnapshot.class);

        when(snapshot.getId()).thenReturn(100L);
        when(snapshot.getResource()).thenReturn(resource);
        when(snapshot.getSnapshotDate()).thenReturn(date);
        when(snapshot.getDatasetMode()).thenReturn(
                ResourceDailySnapshot.GENUINE_HOSPITAL
        );
        when(snapshot.getVerificationStatus()).thenReturn(
                ResourceDailySnapshot.PENDING
        );
        when(snapshot.getRecordedAt()).thenReturn(
                LocalDateTime.now().minusMinutes(2)
        );

        when(snapshot.getTotalQuantity()).thenReturn(40.0);
        when(snapshot.getAvailableQuantity()).thenReturn(15.0);
        when(snapshot.getInUseQuantity()).thenReturn(20.0);
        when(snapshot.getUnavailableQuantity()).thenReturn(5.0);
        when(snapshot.getAvailabilityStatus()).thenReturn(
                "PARTIALLY_AVAILABLE"
        );
        when(snapshot.getDataReliability()).thenReturn("CONFIRMED");
        when(snapshot.getDataSource()).thenReturn(
                "HOSPITAL_MANUAL_ENTRY"
        );
        when(snapshot.getRemarks()).thenReturn("Verified observation");

        when(snapshotRepository.findForVerification(
                100L,
                ResourceDailySnapshot.GENUINE_HOSPITAL
        )).thenReturn(Optional.of(snapshot));

        when(snapshotRepository.saveAndFlush(snapshot))
                .thenReturn(snapshot);

        return snapshot;
    }

    @Test
    void approvingTodaysObservationShouldUpdateCurrentStatus() {
        ResourceDailySnapshot snapshot =
                pendingSnapshot(LocalDate.now());

        when(statusRepository.findByResourceId(25L))
                .thenReturn(Optional.empty());

        ResourceDailySnapshot result =
                service.approveSnapshot(100L, validRequest());

        assertSame(snapshot, result);

        verify(snapshot).setVerificationStatus(
                ResourceDailySnapshot.APPROVED
        );
        verify(snapshot).setDataReliability("CONFIRMED");

        verify(statusRepository).saveAndFlush(
                any(ResourceCurrentStatus.class)
        );
    }

    @Test
    void approvingHistoricalObservationShouldNotUpdateCurrentStatus() {
        ResourceDailySnapshot snapshot =
                pendingSnapshot(LocalDate.now().minusDays(1));

        service.approveSnapshot(100L, validRequest());

        verify(snapshot).setVerificationStatus(
                ResourceDailySnapshot.APPROVED
        );
        verify(statusRepository, never()).saveAndFlush(
                any(ResourceCurrentStatus.class)
        );
    }

    @Test
    void rejectingObservationShouldNeverUpdateCurrentStatus() {
        ResourceDailySnapshot snapshot =
                pendingSnapshot(LocalDate.now());

        SnapshotVerificationRequest request = validRequest();
        request.setVerificationRemarks("Incorrect quantity");

        service.rejectSnapshot(100L, request);

        verify(snapshot).setVerificationStatus(
                ResourceDailySnapshot.REJECTED
        );
        verify(snapshot, never()).setDataReliability("CONFIRMED");

        verify(statusRepository, never()).saveAndFlush(
                any(ResourceCurrentStatus.class)
        );
    }

    @Test
    void approvalShouldNotOverwriteStatusUpdatedAfterSubmission() {
        ResourceDailySnapshot snapshot =
                pendingSnapshot(LocalDate.now());

        ResourceCurrentStatus currentStatus =
                mock(ResourceCurrentStatus.class);

        when(currentStatus.getLastUpdatedAt()).thenReturn(
                LocalDateTime.now()
                        .plusMinutes(1)
        );

        when(statusRepository.findByResourceId(25L))
                .thenReturn(Optional.of(currentStatus));

        service.approveSnapshot(100L, validRequest());

        verify(statusRepository, never()).saveAndFlush(
                any(ResourceCurrentStatus.class)
        );
    }
}