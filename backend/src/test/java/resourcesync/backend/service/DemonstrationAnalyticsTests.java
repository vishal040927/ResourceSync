package resourcesync.backend.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DemonstrationAnalyticsTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DemonstrationAnalyticsService demonstrationService;

    @Autowired
    private UtilizationAnalyticsService utilizationService;

    private RequestPostProcessor auth(String username, String role) {
        return jwt()
                .jwt(j -> j.subject(username).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void demonstrationSummaryIsReadOnlyAndStrictlyIsolatedFromOperationalAnalytics() throws Exception {
        var demo = demonstrationService.computeDemonstrationSummary();
        assertFalse(demo.isMlForecast());
        assertEquals(DemonstrationAnalyticsService.METHOD_LABEL, demo.calculationMethod());
        // ICU-BED-001 (UNKNOWN_PROVENANCE) must never appear in demonstration insights
        assertTrue(demo.resources().stream().noneMatch(r -> "ICU-BED-001".equals(r.resourceCode())));

        // Genuine operational utilization must continue to quarantine CONFIRMED_SYNTHETIC resources with 0 eligible observations
        mockMvc.perform(get("/api/intelligence/utilization")
                        .with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resources[?(@.resourceCode == 'DEMO-GEN-BED-001')].dataStatus").value(org.hamcrest.Matchers.hasItem("QUARANTINED")))
                .andExpect(jsonPath("$.resources[?(@.resourceCode == 'DEMO-GEN-BED-001')].eligibleObservationCount").value(org.hamcrest.Matchers.hasItem(0)));

        mockMvc.perform(get("/api/intelligence/demonstration")
                        .with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isMlForecast").value(false))
                .andExpect(jsonPath("$.calculationMethod").value(DemonstrationAnalyticsService.METHOD_LABEL));
    }
}
