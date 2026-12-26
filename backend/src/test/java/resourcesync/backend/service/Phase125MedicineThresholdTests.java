package resourcesync.backend.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.CategorySafetyThreshold;
import resourcesync.backend.entity.ObservationAuditEvent;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceShortageAlert;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.ObservationAuditEventRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceShortageAlertRepository;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase125MedicineThresholdTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private CategorySafetyThresholdService categoryThresholdService;
    @Autowired private DemonstrationAnalyticsService demonstrationService;
    @Autowired private ResourceService resourceService;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private ResourceShortageAlertRepository alertRepository;
    @Autowired private ObservationAuditEventRepository auditRepository;

    private RequestPostProcessor auth(String username, String role) {
        return jwt()
                .jwt(j -> j.subject(username).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void medicineCategoryHasNumericDaysThresholdAndPropagatesAcrossAllSkus() throws Exception {
        var configs = categoryThresholdService.getCategoryThresholds(CategorySafetyThreshold.SCOPE_SYNTHETIC);
        assertEquals(3, configs.size());

        var medCfg = configs.stream()
                .filter(c -> c.assetClass() == AssetClass.MEDICINE)
                .findFirst().orElseThrow();
        assertNotNull(medCfg.thresholdValue());
        assertEquals(7.0, medCfg.thresholdValue());
        assertEquals("days", medCfg.measurementUnit());
        assertTrue(medCfg.numericEditable());

        // Validation rejects out-of-range days
        assertThrows(IllegalArgumentException.class, () ->
                categoryThresholdService.updateCategoryThreshold(
                        AssetClass.MEDICINE, CategorySafetyThreshold.SCOPE_SYNTHETIC, -1.0, true));
        assertThrows(IllegalArgumentException.class, () ->
                categoryThresholdService.updateCategoryThreshold(
                        AssetClass.MEDICINE, CategorySafetyThreshold.SCOPE_SYNTHETIC, 400.0, true));

        // RBAC: ANALYST forbidden
        mockMvc.perform(put("/api/category-thresholds/MEDICINE")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"thresholdValue\": 50, \"enabled\": true}"))
                .andExpect(status().isForbidden());

        // RBAC: MANAGER/ADMIN permitted -> 50 days triggers DEMO-MED-INS-100 (47 days cover < 50)
        // while DEMO-MED-CEF-1G remains triggered via stockout/unmet-demand safety rule
        mockMvc.perform(put("/api/category-thresholds/MEDICINE")
                        .with(auth("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"thresholdValue\": 50, \"enabled\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thresholdValue").value(50.0))
                .andExpect(jsonPath("$.measurementUnit").value("days"));

        var demo = demonstrationService.computeDemonstrationSummary();
        assertTrue(demo.demonstrationAlerts().stream()
                .anyMatch(a -> "DEMO-MED-INS-100".equals(a.resourceCode())
                        && a.conditionLabel().contains("50.0 days")));
        assertTrue(demo.demonstrationAlerts().stream()
                .anyMatch(a -> "DEMO-MED-CEF-1G".equals(a.resourceCode())));

        // Audit event created
        List<ObservationAuditEvent> auditEvents = auditRepository.findTop100ByOrderByOccurredAtDesc();
        assertTrue(auditEvents.stream().anyMatch(e ->
                "CATEGORY_SAFETY_THRESHOLD".equals(e.getEntityType())
                        && "CATEGORY_THRESHOLD_UPDATED".equals(e.getAction())
                        && e.getNewStatus().contains("50.0 days")));
    }

    @Test
    void individualMedicineOverrideRejectedAndOperationalStatePreserved() {
        long alertCountBefore = alertRepository.count();
        ResourceShortageAlert alert29Before = alertRepository.findById(29L).orElseThrow();
        Resource icuBed = resourceRepository.findById(1L).orElseThrow();

        Resource demoMed = resourceRepository.findByActiveTrue().stream()
                .filter(r -> "DEMO-MED-CEF-1G".equals(r.getResourceCode()))
                .findFirst().orElseThrow();

        assertThrows(IllegalArgumentException.class, () ->
                resourceService.updateSafetyThreshold(demoMed.getId(), 15.0));

        assertEquals(alertCountBefore, alertRepository.count());
        ResourceShortageAlert alert29After = alertRepository.findById(29L).orElseThrow();
        assertEquals(alert29Before.getAlertStatus(), alert29After.getAlertStatus());
        assertEquals(alert29Before.getUpdatedAt(), alert29After.getUpdatedAt());
        assertEquals(ProvenanceStatus.UNKNOWN_PROVENANCE, icuBed.getProvenanceStatus());
        assertTrue(Boolean.TRUE.equals(icuBed.getQuarantined()));
    }
}
