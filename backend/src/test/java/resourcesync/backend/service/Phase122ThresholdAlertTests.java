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

import resourcesync.backend.dto.request.AlertActionRequest;
import resourcesync.backend.entity.AppUser;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.ObservationAuditEvent;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceShortageAlert;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.enums.Role;
import resourcesync.backend.repository.AppUserRepository;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ObservationAuditEventRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceShortageAlertRepository;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase122ThresholdAlertTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private ResourceService resourceService;
    @Autowired private OperationalThresholdAlertService operationalThresholdAlertService;
    @Autowired private ResourceShortageAlertService alertService;
    @Autowired private DemonstrationAnalyticsService demonstrationAnalyticsService;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private ResourceCategoryRepository categoryRepository;
    @Autowired private ResourceDailySnapshotRepository snapshotRepository;
    @Autowired private ResourceShortageAlertRepository alertRepository;
    @Autowired private ObservationAuditEventRepository auditRepository;
    @Autowired private AppUserRepository appUserRepository;

    private RequestPostProcessor auth(String username, String role) {
        return jwt()
                .jwt(j -> j.subject(username).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private Resource createEligibleBedResource(String code, double thresholdPct) {
        Department dept = departmentRepository.findAll().stream().findFirst().orElseThrow();
        ResourceCategory bedCat = categoryRepository.findAll().stream()
                .filter(c -> "GENERAL_BED".equals(c.getCategoryCode()) || "ICU_BED".equals(c.getCategoryCode()))
                .findFirst().orElseThrow();

        Resource r = new Resource();
        r.setResourceCode(code);
        r.setResourceName("Test Genuine Bed " + code);
        r.setDescription("Phase 12.2 test resource");
        r.setUnitOfMeasurement("beds");
        r.setDepartment(dept);
        r.setCategory(bedCat);
        r.setAssetClass(AssetClass.BED);
        r.setSafetyThresholdPercentage(thresholdPct);
        r.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
        r.setQuarantined(false);
        r.setActive(true);
        return resourceRepository.save(r);
    }

    private void addBedSnapshot(Resource r, LocalDate date, double total, double available, String verificationStatus) {
        ResourceDailySnapshot s = new ResourceDailySnapshot();
        s.setResource(r);
        s.setSnapshotDate(date);
        s.setTotalQuantity(total);
        s.setAvailableQuantity(available);
        s.setInUseQuantity(total - available);
        s.setUnavailableQuantity(0.0);
        s.setDatasetMode(ResourceShortageAlert.GENUINE_HOSPITAL);
        s.setVerificationStatus(verificationStatus);
        s.setQuarantined(false);
        s.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
        s.setDataSource("HOSPITAL_MANUAL_ENTRY");
        s.setDataReliability("VERIFIED");
        s.setAvailabilityStatus("CRITICAL");
        snapshotRepository.save(s);
    }

    @Test
    void thresholdConfigurationValidationAndAuditWork() {
        Resource r = createEligibleBedResource("TEST-GEN-BED-01", 20.0);
        Resource updated = resourceService.updateSafetyThreshold(r.getId(), 25.0);
        assertEquals(25.0, updated.getSafetyThresholdPercentage());

        List<ObservationAuditEvent> events = auditRepository.findByEntityTypeAndEntityIdOrderByOccurredAtDesc("RESOURCE", r.getId());
        assertTrue(events.stream().anyMatch(e -> "THRESHOLD_UPDATED".equals(e.getAction()) && "25.0".equals(e.getNewStatus())));

        assertThrows(IllegalArgumentException.class, () -> resourceService.updateSafetyThreshold(r.getId(), -1.0));
        assertThrows(IllegalArgumentException.class, () -> resourceService.updateSafetyThreshold(r.getId(), 105.0));
    }

    @Test
    void operationalEvaluationGeneratesAlertSuppressesDuplicatesAndAuditsLifecycle() {
        long initialAlerts = alertRepository.count();
        Resource r = createEligibleBedResource("TEST-GEN-BED-02", 25.0);

        // 1. Rejected observation must NOT trigger alert
        addBedSnapshot(r, LocalDate.of(2026, 12, 20), 40.0, 2.0, ResourceDailySnapshot.REJECTED);
        var resAfterRejected = operationalThresholdAlertService.evaluateOperationalThresholds();
        assertEquals(0, resAfterRejected.alertsCreated());

        // 2. Approved observation below 25% (4/40 = 10% < 25%) MUST trigger CRITICAL alert
        addBedSnapshot(r, LocalDate.of(2026, 12, 21), 40.0, 4.0, ResourceDailySnapshot.APPROVED);
        var res1 = operationalThresholdAlertService.evaluateOperationalThresholds();
        assertEquals(1, res1.alertsCreated());
        assertEquals(initialAlerts + 1, alertRepository.count());

        Long createdAlertId = res1.createdAlertIds().get(0);
        ResourceShortageAlert createdAlert = alertRepository.findById(createdAlertId).orElseThrow();
        assertEquals("CRITICAL", createdAlert.getSeverity());
        assertEquals(ResourceShortageAlert.NEW, createdAlert.getAlertStatus());
        assertFalse(Boolean.TRUE.equals(createdAlert.getQuarantined()));

        // 3. Duplicate suppression on second evaluation while unresolved
        var res2 = operationalThresholdAlertService.evaluateOperationalThresholds();
        assertEquals(0, res2.alertsCreated());
        assertTrue(res2.skippedDuplicates() >= 1);

        // 4. Full lifecycle: NEW -> VIEWED -> IN_PROGRESS -> RESOLVED with audit events
        AppUser adminUser = appUserRepository.findByUsernameIgnoreCase("admin").orElseThrow();
        alertService.markAlertAsViewed(createdAlertId, adminUser.getUsername());

        AlertActionRequest actionReq = new AlertActionRequest();
        actionReq.setRemarks("Activated surge beds");
        alertService.recordAction(createdAlertId, actionReq, adminUser.getUsername());

        AlertActionRequest resolveReq = new AlertActionRequest();
        resolveReq.setRemarks("Capacity restored above threshold");
        var resolvedResp = alertService.resolveAlert(createdAlertId, resolveReq, adminUser.getUsername());
        assertEquals(ResourceShortageAlert.RESOLVED, resolvedResp.getAlertStatus());

        List<ObservationAuditEvent> alertEvents = auditRepository.findByEntityTypeAndEntityIdOrderByOccurredAtDesc("SHORTAGE_ALERT", createdAlertId);
        assertTrue(alertEvents.stream().anyMatch(e -> "ALERT_CREATED".equals(e.getAction())));
        assertTrue(alertEvents.stream().anyMatch(e -> "ALERT_VIEWED".equals(e.getAction())));
        assertTrue(alertEvents.stream().anyMatch(e -> "ALERT_ACTION_RECORDED".equals(e.getAction())));
        assertTrue(alertEvents.stream().anyMatch(e -> "ALERT_RESOLVED".equals(e.getAction())));
    }

    @Test
    void rbacProtectsThresholdAndOperationalEvaluationEndpoints() throws Exception {
        Resource r = createEligibleBedResource("TEST-GEN-BED-03", 20.0);

        mockMvc.perform(patch("/api/resources/" + r.getId() + "/safety-threshold")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"safetyThresholdPercentage\": 30}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/shortage-alerts/evaluate-operational")
                        .with(auth("analyst1", "ANALYST")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/shortage-alerts/evaluate-operational")
                        .with(auth("manager1", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligibleResourcesEvaluated").isNumber());
    }

    @Test
    void demonstrationThresholdEvaluationRemainsIsolatedAndPreservesAlert29() {
        long alertCountBefore = alertRepository.count();
        ResourceShortageAlert alert29Before = alertRepository.findById(29L).orElseThrow();

        var demo = demonstrationAnalyticsService.computeDemonstrationSummary();
        assertEquals(8, demo.thresholdRules().size());
        assertFalse(demo.demonstrationAlerts().isEmpty());
        assertTrue(demo.demonstrationAlerts().stream().anyMatch(a -> "DEMO-MED-CEF-1G".equals(a.resourceCode())));

        // Verify zero writes to resource_shortage_alerts and Alert #29 preserved
        assertEquals(alertCountBefore, alertRepository.count());
        ResourceShortageAlert alert29After = alertRepository.findById(29L).orElseThrow();
        assertEquals(alert29Before.getAlertStatus(), alert29After.getAlertStatus());
        assertEquals(alert29Before.getUpdatedAt(), alert29After.getUpdatedAt());
    }

    @Test
    void demonstrationEvaluationReviewWorkflowIsRoleProtectedAndIsolatedFromOperationalAlerts() throws Exception {
        long alertCountBefore = alertRepository.count();
        var demo = demonstrationAnalyticsService.computeDemonstrationSummary();
        Long demoBedId = demo.demonstrationAlerts().stream()
                .filter(a -> "DEMO-ADULT-ICU-001".equals(a.resourceCode()))
                .findFirst().orElseThrow().resourceId();

        // ANALYST forbidden
        mockMvc.perform(post("/api/intelligence/demonstration/evaluations/" + demoBedId + "/review")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"REVIEW\"}"))
                .andExpect(status().isForbidden());

        // ADMIN REVIEW -> ACTION -> RESOLVE
        mockMvc.perform(post("/api/intelligence/demonstration/evaluations/" + demoBedId + "/review")
                        .with(auth("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"REVIEW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REVIEWED"));

        mockMvc.perform(post("/api/intelligence/demonstration/evaluations/" + demoBedId + "/review")
                        .with(auth("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"ACTION\",\"remarks\":\"Checked ICU surge plan\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("ACTION_RECORDED"));

        mockMvc.perform(post("/api/intelligence/demonstration/evaluations/" + demoBedId + "/review")
                        .with(auth("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"RESOLVE\",\"remarks\":\"Demonstration review completed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("RESOLVED"))
                .andExpect(jsonPath("$.reviewHistory.length()").value(3));

        // Zero writes to resource_shortage_alerts
        assertEquals(alertCountBefore, alertRepository.count());
    }
}
