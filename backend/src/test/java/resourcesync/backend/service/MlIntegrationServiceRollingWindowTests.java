
package resourcesync.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import resourcesync.backend.dto.response.MlTrainingObservationResponse;

class MlIntegrationServiceRollingWindowTests {

    private MlIntegrationService service;
    private Method rollingWindowMethod;

    @BeforeEach
    void setUp() throws Exception {
        service = new MlIntegrationService(
                new ObjectMapper(),
                mock(MlDatasetPreparationService.class)
        );

        rollingWindowMethod =
                MlIntegrationService.class.getDeclaredMethod(
                        "applyGenuineRollingWindow",
                        List.class,
                        String.class
                );

        rollingWindowMethod.setAccessible(true);
    }

    @SuppressWarnings("unchecked")
    private List<MlTrainingObservationResponse> applyWindow(
            List<MlTrainingObservationResponse> history,
            String mode
    ) throws Exception {

        return (List<MlTrainingObservationResponse>)
                rollingWindowMethod.invoke(service, history, mode);
    }

    private MlTrainingObservationResponse observation(LocalDate date) {
        MlTrainingObservationResponse item =
                mock(MlTrainingObservationResponse.class);

        when(item.getSnapshotDate()).thenReturn(date);

        return item;
    }

    @Test
    void genuineHistoryShouldIncludeCutoffDateAndExcludeOlderRecords()
            throws Exception {

        LocalDate latestDate = LocalDate.of(2026, 11, 10);

        MlTrainingObservationResponse older =
                observation(LocalDate.of(2026, 5, 9));

        MlTrainingObservationResponse cutoff =
                observation(LocalDate.of(2026, 5, 10));

        MlTrainingObservationResponse recent =
                observation(LocalDate.of(2026, 8, 15));

        MlTrainingObservationResponse latest =
                observation(latestDate);

        List<MlTrainingObservationResponse> history =
                List.of(older, cutoff, recent, latest);

        List<MlTrainingObservationResponse> result =
                applyWindow(history, "GENUINE_HOSPITAL");

        assertEquals(3, result.size());
        assertEquals(
                List.of(cutoff, recent, latest),
                result
        );
    }

    @Test
    void syntheticHistoryShouldRemainUnrestricted()
            throws Exception {

        List<MlTrainingObservationResponse> history = List.of(
                observation(LocalDate.of(2025, 1, 1)),
                observation(LocalDate.of(2026, 11, 10))
        );

        List<MlTrainingObservationResponse> result =
                applyWindow(history, "SYNTHETIC_EXPERIMENT");

        assertSame(history, result);
        assertEquals(2, result.size());
    }

    @Test
    void genuineHistoryShouldUseLatestObservationAsWindowAnchor()
            throws Exception {

        MlTrainingObservationResponse first =
                observation(LocalDate.of(2026, 4, 1));

        MlTrainingObservationResponse second =
                observation(LocalDate.of(2026, 6, 1));

        MlTrainingObservationResponse latest =
                observation(LocalDate.of(2026, 11, 10));

        List<MlTrainingObservationResponse> history =
                List.of(first, second, latest);

        List<MlTrainingObservationResponse> result =
                applyWindow(history, "GENUINE_HOSPITAL");

        assertEquals(2, result.size());
        assertEquals(List.of(second, latest), result);
    }
}
