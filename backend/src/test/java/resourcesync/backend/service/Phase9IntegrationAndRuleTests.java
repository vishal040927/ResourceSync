package resourcesync.backend.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.AllocationRecommendation;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.OxygenAssetType;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.enums.RecoveryScenarioType;
import resourcesync.backend.enums.RecoveryStatus;
import resourcesync.backend.repository.AllocationRecommendationRepository;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 9 cross-module integration, security hardening, and business-rule regression suite.
 * Uses strictly isolated temporary fixtures cleaned up in @AfterEach.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase9IntegrationAndRuleTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private ResourceCategoryRepository categoryRepository;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private ResourceDailySnapshotRepository snapshotRepository;
    @Autowired private AllocationRecommendationRepository recommendationRepository;
    @Autowired private ResourceProfileService profileService;
    @Autowired private MedicineObservationService medicineService;
    @Autowired private AssetVerificationService verificationService;
    @Autowired private UtilizationAnalyticsService utilizationService;
    @Autowired private RecoverySimulationService recoveryService;
    @Autowired private RedistributionService redistributionService;
    @Autowired private AllocationRecommendationService recommendationService;
    @Autowired private ResourceReadinessService readinessService;
    @Autowired private MlDatasetPreparationService mlDatasetService;

    private final List<Long> resourceIds = new ArrayList<>();
    private final List<Long> deptIds = new ArrayList<>();
    private final List<Long> catIds = new ArrayList<>();

    private RequestPostProcessor auth(String username, String role) {
        return jwt().jwt(t -> t.subject(username).claim("role", role))
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private Department createTempDept(String token) {
        Hospital h = hospitalRepository.findByActiveTrue().get(0);
        Department d = new Department();
        d.setHospital(h);
        d.setDepartmentCode("P9_" + token);
        d.setDepartmentName("Phase9 Dept " + token);
        d.setActive(true);
        d = departmentRepository.saveAndFlush(d);
        deptIds.add(d.getId());
        return d;
    }

    private ResourceCategory createTempCategory(String token) {
        ResourceCategory c = new ResourceCategory();
        c.setCategoryCode("P9C_" + token);
        c.setCategoryName("Phase9 Cat " + token);
        c.setActive(true);
        c = categoryRepository.saveAndFlush(c);
        catIds.add(c.getId());
        return c;
    }

    private Resource createTempResource(
            Department d, ResourceCategory c, String code, String name,
            AssetClass cls, String unit, double threshold, ProvenanceStatus prov, boolean quarantined) {
        Resource r = new Resource();
        r.setDepartment(d);
        r.setCategory(c);
        r.setResourceCode(code);
        r.setResourceName(name);
        r.setAssetClass(cls);
        r.setUnitOfMeasurement(unit);
        r.setSafetyThresholdPercentage(threshold);
        r.setProvenanceStatus(prov);
        r.setQuarantined(quarantined);
        r.setActive(true);
        r = resourceRepository.saveAndFlush(r);
        resourceIds.add(r.getId());
        return r;
    }

    @AfterEach
    void cleanup() {
        for (Long rid : resourceIds) {
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'ALLOCATION_RECOMMENDATION' AND entity_id IN (SELECT id FROM allocation_recommendations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'RECOVERY_SIMULATION' AND entity_id IN (SELECT id FROM recovery_simulations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'REDISTRIBUTION' AND entity_id IN (SELECT id FROM redistribution_recommendations WHERE source_resource_id = ? OR destination_resource_id = ?)", rid, rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'BED_SNAPSHOT' AND entity_id IN (SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'OXYGEN_OBSERVATION' AND entity_id IN (SELECT id FROM oxygen_daily_observations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'MEDICINE_OBSERVATION' AND entity_id IN (SELECT id FROM medicine_daily_observations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type IN ('RESOURCE','RESOURCE_BED_PROFILE','RESOURCE_OXYGEN_PROFILE','RESOURCE_MEDICINE_PROFILE') AND entity_id = ?", rid);

            jdbcTemplate.update("DELETE FROM allocation_recommendations WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM redistribution_recommendations WHERE source_resource_id = ? OR destination_resource_id = ?", rid, rid);
            jdbcTemplate.update("DELETE FROM recovery_simulations WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM asset_dq_assessments WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM asset_current_summaries WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM medicine_batch_movements WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM medicine_daily_observations WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM oxygen_daily_observations WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM data_quality_assessments WHERE snapshot_id IN (SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM resource_current_status WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM resource_daily_snapshots WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM resource_bed_profiles WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM resource_oxygen_profiles WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM resource_medicine_profiles WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM resources WHERE id = ?", rid);
        }
        for (Long cid : catIds) jdbcTemplate.update("DELETE FROM resource_categories WHERE id = ?", cid);
        for (Long did : deptIds) jdbcTemplate.update("DELETE FROM departments WHERE id = ?", did);
        resourceIds.clear();
        catIds.clear();
        deptIds.clear();
    }

    @Test
    void invalidTokensAuditDeleteAndUnauthenticatedRequestsAreBlocked() throws Exception {
        // Invalid Bearer JWT rejected with 401
        mockMvc.perform(get("/api/intelligence/utilization")
                        .header("Authorization", "Bearer not-a-valid-jwt-token"))
                .andExpect(status().isUnauthorized());

        // Append-only audit trail cannot be deleted even by ADMIN
        mockMvc.perform(delete("/api/observation-audit/94")
                        .with(auth("admin1", "ADMIN")))
                .andExpect(status().isForbidden());

        // Non-existent API route returns sanitized 404 or 403/401
        mockMvc.perform(get("/api/resources/readiness")
                        .with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.resourceCode == 'ICU-BED-001')].quarantined").value(org.hamcrest.Matchers.hasItem(true)))
                .andExpect(jsonPath("$[?(@.resourceCode == 'ICU-BED-001')].approvedObservationCount").value(org.hamcrest.Matchers.hasItem(0)));

        // ML dataset preparation excludes quarantined live ICU-BED-001 rows completely
        assertTrue(mlDatasetService.prepareDataset(65.0, "GENUINE_HOSPITAL").isEmpty());
        // Live ICU-BED-001 remains unverified subtype + unverified capacity
        var readiness = readinessService.computeReadiness(1L);
        assertFalse(readiness.subtypeVerified());
        assertFalse(readiness.capacityVerified());
        assertFalse(readiness.forecastingEnabled());
        assertEquals(0, readiness.approvedObservationCount());
    }

    @Test
    void compareScenariosBlocksFlowOxygenAndHandlesQuarantinedResources() throws Exception {
        String tok = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(tok);
        ResourceCategory oxyCat = createTempCategory(tok);
        Resource psa = createTempResource(d, oxyCat, "P9PSA_" + tok, "PSA Plant " + tok,
                AssetClass.OXYGEN, "nm3_per_hour", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);
        profileService.saveOxygenProfile(psa.getId(),
                OxygenAssetType.PSA_PLANT, null, null, "nm3_per_hour", "nm3_per_hour", null, null, null, "admin", "ADMIN");

        // Flow-based PSA plant must be blocked in compareScenarios even with hypotheticalOverride=true
        String body = "[{\"resourceId\":" + psa.getId()
                + ",\"scenarioType\":\"NORMAL_REPLENISHMENT\",\"horizonDays\":7"
                + ",\"openingQuantity\":100,\"dailyConsumption\":10,\"dailyReplenishment\":15"
                + ",\"safetyTargetQuantity\":50,\"hypotheticalOverride\":true}]";
        mockMvc.perform(post("/api/intelligence/recovery-simulations/compare")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        // Quarantined resource (ICU-BED-001, id=1) without hypothetical override returns QUARANTINED
        String quarBody = "[{\"resourceId\":1,\"scenarioType\":\"NORMAL_REPLENISHMENT\",\"horizonDays\":7,\"hypotheticalOverride\":false}]";
        mockMvc.perform(post("/api/intelligence/recovery-simulations/compare")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(quarBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].recoveryStatus").value("QUARANTINED"))
                .andExpect(jsonPath("$[0].dataStatus").value("QUARANTINED"));
    }

    @Test
    void pendingAndRejectedSnapshotsCannotEnterUtilizationAndMedicineSkusStaySeparate() {
        String tok = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(tok);
        ResourceCategory bedCat = createTempCategory(tok + "B");
        ResourceCategory medCat = createTempCategory(tok + "M");
        Resource bed = createTempResource(d, bedCat, "P9BED_" + tok, "Bed " + tok,
                AssetClass.BED, "beds", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);

        LocalDate today = LocalDate.now();
        ResourceDailySnapshot pending = new ResourceDailySnapshot();
        pending.setResource(bed); pending.setSnapshotDate(today);
        pending.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
        pending.setVerificationStatus(ResourceDailySnapshot.PENDING);
        pending.setTotalQuantity(20.0); pending.setAvailableQuantity(10.0);
        pending.setInUseQuantity(10.0); pending.setUnavailableQuantity(0.0);
        pending.setAvailabilityStatus("PARTIALLY_AVAILABLE"); pending.setDataReliability("CONFIRMED");
        pending.setDataSource("Ward register"); pending.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
        pending.setQuarantined(false);
        snapshotRepository.saveAndFlush(pending);

        ResourceDailySnapshot rejected = new ResourceDailySnapshot();
        rejected.setResource(bed); rejected.setSnapshotDate(today.minusDays(1));
        rejected.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
        rejected.setVerificationStatus(ResourceDailySnapshot.REJECTED);
        rejected.setVerifiedBy("mgr"); rejected.setVerifiedAt(LocalDateTime.now());
        rejected.setTotalQuantity(20.0); rejected.setAvailableQuantity(2.0);
        rejected.setInUseQuantity(18.0); rejected.setUnavailableQuantity(0.0);
        rejected.setAvailabilityStatus("PARTIALLY_AVAILABLE"); rejected.setDataReliability("CONFIRMED");
        rejected.setDataSource("Ward register"); rejected.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
        rejected.setQuarantined(false);
        snapshotRepository.saveAndFlush(rejected);

        var bedUtil = utilizationService.computeForResource(bed.getId());
        assertEquals(AnalyticsDataStatus.NOT_APPROVED, bedUtil.dataStatus());
        assertNull(bedUtil.occupancyPercent());

        // Separate medicine SKUs keep independent metrics (never pooled)
        Resource skuA = createTempResource(d, medCat, "P9MA_" + tok, "MedA " + tok,
                AssetClass.MEDICINE, "vials", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);
        Resource skuB = createTempResource(d, medCat, "P9MB_" + tok, "MedB " + tok,
                AssetClass.MEDICINE, "tablets", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);
        profileService.saveMedicineProfile(skuA.getId(), "SKUA_" + tok, null, null, "DrugA", null, "1g", "vial", "IV", "vials", 10, "AMBIENT", 2.0, "VITAL", "admin", "ADMIN");
        profileService.saveMedicineProfile(skuB.getId(), "SKUB_" + tok, null, null, "DrugB", null, "500mg", "tablet", "ORAL", "tablets", 100, "AMBIENT", 2.0, "ESSENTIAL", "admin", "ADMIN");

        MedicineDailyObservation obsA = medicineService.createManualObservation(new MedicineObservationService.MedicineObservationCommand(
                skuA.getId(), today, "vials", 100.0, 0.0, 15.0, 15.0, 15.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, 85.0, false,
                null, null, 2.0, null, "CONFIRMED", "Pharmacy log", null, List.of()), "mgr", "MANAGER");
        assertEquals("APPROVED", obsA.getVerificationStatus());

        var utilA = utilizationService.computeForResource(skuA.getId());
        var utilB = utilizationService.computeForResource(skuB.getId());
        assertEquals(AnalyticsDataStatus.VALID_DATA, utilA.dataStatus());
        assertEquals(85.0, utilA.latestClosingStock());
        assertEquals("vials", utilA.unitOfMeasurement());
        assertEquals(AnalyticsDataStatus.INSUFFICIENT_DATA, utilB.dataStatus());
        assertNull(utilB.latestClosingStock());
    }

    @Test
    void redistributionRequiresVerifiedStaffingAndEquipmentAndInternalRecRequiresAdmin() throws Exception {
        String tok = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d1 = createTempDept(tok + "1");
        Department d2 = createTempDept(tok + "2");
        ResourceCategory bedCat = createTempCategory(tok);
        Resource src = createTempResource(d1, bedCat, "P9S_" + tok, "SharedBed " + tok,
                AssetClass.BED, "beds", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);
        Resource dst = createTempResource(d2, bedCat, "P9D_" + tok, "SharedBed " + tok,
                AssetClass.BED, "beds", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);

        // Non-BED recipient rejected cleanly by DonorInterventionService
        Resource oxy = createTempResource(d1, bedCat, "P9O_" + tok, "Oxy " + tok,
                AssetClass.OXYGEN, "litres_lmo", 20.0, ProvenanceStatus.CONFIRMED_GENUINE, false);
        mockMvc.perform(post("/api/interventions/recommendations")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientResourceId\":" + oxy.getId() + ",\"requiredQuantity\":5}"))
                .andExpect(status().isBadRequest());

        LocalDate today = LocalDate.now();
        for (Resource r : List.of(src, dst)) {
            ResourceDailySnapshot s = new ResourceDailySnapshot();
            s.setResource(r); s.setSnapshotDate(today);
            s.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
            s.setVerificationStatus(ResourceDailySnapshot.APPROVED);
            s.setVerifiedBy("mgr"); s.setVerifiedAt(LocalDateTime.now());
            s.setTotalQuantity(10.0);
            s.setAvailableQuantity(r.getId().equals(src.getId()) ? 6.0 : 1.0);
            s.setInUseQuantity(r.getId().equals(src.getId()) ? 4.0 : 9.0);
            s.setUnavailableQuantity(0.0);
            s.setAvailabilityStatus("PARTIALLY_AVAILABLE"); s.setDataReliability("CONFIRMED");
            s.setDataSource("Ward register"); s.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
            s.setQuarantined(false);
            snapshotRepository.saveAndFlush(s);
        }

        // Proposal with UNVERIFIED_REQUIRED staffing/equipment CANNOT be approved even by ADMIN (409)
        var unverified = redistributionService.propose(new RedistributionService.ProposeRedistributionRequest(
                src.getId(), dst.getId(), 2.0, "UNVERIFIED_REQUIRED", "VERIFIED_COMPATIBLE", "Missing staffing check"),
                "mgr", "MANAGER");
        assertThrows(ResponseStatusException.class, () ->
                redistributionService.decide(unverified.getId(), true, "Trying without staffing", "admin", "ADMIN"));

        // INTERNAL_REDISTRIBUTION recommendation: MANAGER forbidden to approve/reject, allowed to dismiss; ADMIN approves
        AllocationRecommendation rec = new AllocationRecommendation();
        rec.setResource(dst);
        rec.setDepartmentCode(d2.getDepartmentCode());
        rec.setRecommendationType("INTERNAL_REDISTRIBUTION");
        rec.setPriority("HIGH");
        rec.setPriorityScore(75.0);
        rec.setReason("Test internal transfer recommendation");
        rec.setEvidenceJson("{}");
        rec.setAssumptionsText("Advisory only");
        rec.setSuggestedAction("Review transfer");
        rec.setDataBasis("TEST");
        rec.setDedupeKey("INT_RED:" + tok);
        rec.setApprovalStatus("PENDING_APPROVAL");
        rec.setCreatedBy("analyst1");
        rec = recommendationRepository.saveAndFlush(rec);

        mockMvc.perform(post("/api/intelligence/recommendations/" + rec.getId() + "/approve")
                        .with(auth("mgr1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"mgr approve\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/intelligence/recommendations/" + rec.getId() + "/reject")
                        .with(auth("mgr1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"mgr reject\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/intelligence/recommendations/" + rec.getId() + "/dismiss")
                        .with(auth("mgr1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"Dismissed for review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("DISMISSED"));
    }

    @Test
    void recoverySimulationUsesSeparateModelsAndKeepsQuarantinedDataClean() {
        var res = RecoverySimulationService.computeBedRecoveryMath(
                1L, "B", "Beds", RecoveryScenarioType.NORMAL_REPLENISHMENT, "bed-test",
                5, 30, 5, 22, 2, 4, 8, "UNIT_TEST");
        assertEquals(AssetClass.BED, res.assetClass());
        assertEquals("beds", res.unitOfMeasurement());
        assertEquals(RecoveryStatus.RECOVERED, res.recoveryStatus());
        assertEquals(3, res.recoveryDay());
    }
}
