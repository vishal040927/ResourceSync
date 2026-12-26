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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase124CategoryThresholdTests {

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
    void exactlyThreeSharedCategoryThresholdsExistAndAffectAllCategoryResources() {
        var configs = categoryThresholdService.getCategoryThresholds(CategorySafetyThreshold.SCOPE_SYNTHETIC);
        assertEquals(3, configs.size());
        assertEquals(List.of(AssetClass.BED, AssetClass.OXYGEN, AssetClass.MEDICINE),
                configs.stream().map(CategorySafetyThresholdService.CategoryThresholdResponse::assetClass).toList());

        // 1. Update BED threshold from 20% to 15% -> applies to all 3 Beds resources
        categoryThresholdService.updateCategoryThreshold(
                AssetClass.BED, CategorySafetyThreshold.SCOPE_SYNTHETIC, 15.0, true);
        var afterBedUpdate = demonstrationService.computeDemonstrationSummary();
        assertTrue(afterBedUpdate.thresholdRules().stream()
                .filter(r -> "Beds".equals(r.categoryLabel()))
                .allMatch(r -> "15.0%".equals(r.thresholdValueLabel())));
        assertTrue(afterBedUpdate.demonstrationAlerts().stream()
                .filter(a -> "Beds".equals(a.categoryLabel()))
                .allMatch(a -> "15.0% min available".equals(a.thresholdLabel())));

        // 2. Update OXYGEN reserve from 50,000 to 900,000 litres_lmo -> affects DEMO-OXY-LMO-001
        categoryThresholdService.updateCategoryThreshold(
                AssetClass.OXYGEN, CategorySafetyThreshold.SCOPE_SYNTHETIC, 900000.0, true);
        var afterOxyUpdate = demonstrationService.computeDemonstrationSummary();
        assertTrue(afterOxyUpdate.demonstrationAlerts().stream()
                .anyMatch(a -> "DEMO-OXY-LMO-001".equals(a.resourceCode())
                        && "900000.0 litres_lmo reserve".equals(a.thresholdLabel())));

        // 3. Disable MEDICINE category rule -> suppresses all Medicine stockout alerts; out-of-range days rejected
        assertThrows(IllegalArgumentException.class, () ->
                categoryThresholdService.updateCategoryThreshold(
                        AssetClass.MEDICINE, CategorySafetyThreshold.SCOPE_SYNTHETIC, -5.0, true));
        categoryThresholdService.updateCategoryThreshold(
                AssetClass.MEDICINE, CategorySafetyThreshold.SCOPE_SYNTHETIC, null, false);
        var afterMedDisable = demonstrationService.computeDemonstrationSummary();
        assertTrue(afterMedDisable.demonstrationAlerts().stream()
                .noneMatch(a -> "Medicines".equals(a.categoryLabel())));
    }

    @Test
    void individualDemoResourceCannotOverrideCategoryThresholdAndOperationalStatePreserved() throws Exception {
        long alertCountBefore = alertRepository.count();
        ResourceShortageAlert alert29Before = alertRepository.findById(29L).orElseThrow();
        Resource icuBed = resourceRepository.findById(1L).orElseThrow();
        Double icuThresholdBefore = icuBed.getSafetyThresholdPercentage();

        Resource demoBed = resourceRepository.findByActiveTrue().stream()
                .filter(r -> "DEMO-GEN-BED-001".equals(r.getResourceCode()))
                .findFirst().orElseThrow();

        // Individual demonstration resource override must be rejected
        assertThrows(IllegalArgumentException.class, () ->
                resourceService.updateSafetyThreshold(demoBed.getId(), 35.0));

        // RBAC: ANALYST forbidden from updating category thresholds
        mockMvc.perform(put("/api/category-thresholds/BED")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"thresholdValue\": 18, \"enabled\": true}"))
                .andExpect(status().isForbidden());

        // RBAC: MANAGER permitted and audited
        mockMvc.perform(put("/api/category-thresholds/BED")
                        .with(auth("manager1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"thresholdValue\": 18, \"enabled\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thresholdValue").value(18.0));

        List<ObservationAuditEvent> auditEvents = auditRepository.findTop100ByOrderByOccurredAtDesc();
        assertTrue(auditEvents.stream().anyMatch(e ->
                "CATEGORY_SAFETY_THRESHOLD".equals(e.getEntityType())
                        && "CATEGORY_THRESHOLD_UPDATED".equals(e.getAction())));

        // Genuine operational configuration, Alert #29, and quarantine preserved
        assertEquals(alertCountBefore, alertRepository.count());
        ResourceShortageAlert alert29After = alertRepository.findById(29L).orElseThrow();
        assertEquals(alert29Before.getAlertStatus(), alert29After.getAlertStatus());
        assertEquals(alert29Before.getUpdatedAt(), alert29After.getUpdatedAt());

        Resource icuBedAfter = resourceRepository.findById(1L).orElseThrow();
        assertEquals(icuThresholdBefore, icuBedAfter.getSafetyThresholdPercentage());
        assertEquals(ProvenanceStatus.UNKNOWN_PROVENANCE, icuBedAfter.getProvenanceStatus());
        assertTrue(Boolean.TRUE.equals(icuBedAfter.getQuarantined()));

        // Quarantined synthetic observations remain ineligible in operational utilization
        mockMvc.perform(get("/api/intelligence/utilization")
                        .with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resources[?(@.resourceCode == 'DEMO-GEN-BED-001')].eligibleObservationCount")
                        .value(org.hamcrest.Matchers.hasItem(0)));
    }
}
