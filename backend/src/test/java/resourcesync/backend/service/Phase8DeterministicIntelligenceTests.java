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

import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceDependency;
import resourcesync.backend.enums.AnalyticsDataStatus;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.MedicineMovementType;
import resourcesync.backend.enums.OxygenAssetType;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.enums.RecoveryScenarioType;
import resourcesync.backend.enums.RecoveryStatus;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class Phase8DeterministicIntelligenceTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private ResourceCategoryRepository categoryRepository;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private ResourceDailySnapshotRepository snapshotRepository;
    @Autowired private ResourceProfileService profileService;
    @Autowired private OxygenObservationService oxygenService;
    @Autowired private MedicineObservationService medicineService;
    @Autowired private AssetVerificationService verificationService;
    @Autowired private DeterministicDataEligibilityService eligibilityService;
    @Autowired private BottleneckIntelligenceService bottleneckService;
    @Autowired private RecoverySimulationService recoveryService;
    @Autowired private RedistributionService redistributionService;
    @Autowired private AllocationRecommendationService recommendationService;
    @Autowired private UtilizationAnalyticsService utilizationService;
    @Autowired private CrisisPreventionService crisisService;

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
        d.setDepartmentCode("P8_" + token);
        d.setDepartmentName("Phase8 Dept " + token);
        d.setActive(true);
        d = departmentRepository.saveAndFlush(d);
        deptIds.add(d.getId());
        return d;
    }

    private ResourceCategory createTempCategory(String token) {
        ResourceCategory c = new ResourceCategory();
        c.setCategoryCode("P8C_" + token);
        c.setCategoryName("Phase8 Cat " + token);
        c.setActive(true);
        c = categoryRepository.saveAndFlush(c);
        catIds.add(c.getId());
        return c;
    }

    private Resource createTempResource(Department d, ResourceCategory c, String code, String name, AssetClass cls, String unit, double threshold) {
        Resource r = new Resource();
        r.setDepartment(d);
        r.setCategory(c);
        r.setResourceCode(code);
        r.setResourceName(name);
        r.setAssetClass(cls);
        r.setUnitOfMeasurement(unit);
        r.setSafetyThresholdPercentage(threshold);
        r.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE);
        r.setQuarantined(false);
        r.setActive(true);
        r = resourceRepository.saveAndFlush(r);
        resourceIds.add(r.getId());
        return r;
    }

    @AfterEach
    void cleanup() {
        for (Long rid : resourceIds) {
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type IN ('RESOURCE_DEPENDENCY','RECOVERY_SIMULATION','REDISTRIBUTION','ALLOCATION_RECOMMENDATION') AND entity_id IN (SELECT id FROM allocation_recommendations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'RECOVERY_SIMULATION' AND entity_id IN (SELECT id FROM recovery_simulations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'REDISTRIBUTION' AND entity_id IN (SELECT id FROM redistribution_recommendations WHERE source_resource_id = ? OR destination_resource_id = ?)", rid, rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'RESOURCE_DEPENDENCY' AND entity_id IN (SELECT id FROM resource_dependencies WHERE source_resource_id = ? OR required_resource_id = ?)", rid, rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'BED_SNAPSHOT' AND entity_id IN (SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'OXYGEN_OBSERVATION' AND entity_id IN (SELECT id FROM oxygen_daily_observations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'MEDICINE_OBSERVATION' AND entity_id IN (SELECT id FROM medicine_daily_observations WHERE resource_id = ?)", rid);
            jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type IN ('RESOURCE','RESOURCE_BED_PROFILE','RESOURCE_OXYGEN_PROFILE','RESOURCE_MEDICINE_PROFILE') AND entity_id = ?", rid);

            jdbcTemplate.update("DELETE FROM allocation_recommendations WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM redistribution_recommendations WHERE source_resource_id = ? OR destination_resource_id = ?", rid, rid);
            jdbcTemplate.update("DELETE FROM recovery_simulations WHERE resource_id = ?", rid);
            jdbcTemplate.update("DELETE FROM resource_dependencies WHERE source_resource_id = ? OR required_resource_id = ?", rid, rid);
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
    void stockAndBedRecoveryMathematicsCoverAllScenariosAndInvalidInputs() {
        // Normal replenishment recovers from 40 to >= 100 at net +20/day -> day 3 (40->60->80->100)
        var normal = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.MEDICINE, "vials",
                RecoveryScenarioType.NORMAL_REPLENISHMENT, "normal", 10,
                40, 30, 50, 0, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.RECOVERED, normal.recoveryStatus());
        assertEquals(3, normal.recoveryDay());

        // Zero replenishment -> unachievable
        var zero = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.MEDICINE, "vials",
                RecoveryScenarioType.ZERO_REPLENISHMENT, "zero", 10,
                40, 10, 50, 0, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.UNACHIEVABLE, zero.recoveryStatus());
        assertNull(zero.recoveryDay());

        // Delayed replenishment (delay=2): d1=30, d2=20, d3=40, d4=60, d5=80, d6=100 -> recovered day 6
        var delayed = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.MEDICINE, "vials",
                RecoveryScenarioType.DELAYED_REPLENISHMENT, "delayed", 10,
                40, 10, 30, 2, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.RECOVERED, delayed.recoveryStatus());
        assertEquals(6, delayed.recoveryDay());

        // Increased consumption turns net flow negative -> unachievable (cons=40*1.25=50 > rep=45)
        var incCons = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.MEDICINE, "vials",
                RecoveryScenarioType.INCREASED_CONSUMPTION, "inc-cons", 10,
                40, 40, 45, 0, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.UNACHIEVABLE, incCons.recoveryStatus());

        // Positive net recovery exceeding horizon -> NOT_RECOVERED_WITHIN_HORIZON
        var slow = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.MEDICINE, "vials",
                RecoveryScenarioType.CUSTOM, "slow", 5,
                40, 10, 12, 0, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.NOT_RECOVERED_WITHIN_HORIZON, slow.recoveryStatus());

        // Increased replenishment (rep=20*1.5=30, cons=10 -> +20/day -> 40->60->80->100 day 3)
        var incRep = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.OXYGEN, "litres_lmo",
                RecoveryScenarioType.INCREASED_REPLENISHMENT, "inc-rep", 10,
                40, 10, 20, 0, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.RECOVERED, incRep.recoveryStatus());
        assertEquals(3, incRep.recoveryDay());

        // Already above target
        var ok = RecoverySimulationService.computeStockSimulationMath(
                1L, "X", "X", AssetClass.MEDICINE, "vials",
                RecoveryScenarioType.NORMAL_REPLENISHMENT, "ok", 5,
                200, 10, 15, 0, 100, 1.5, 1.25, "UNIT_TEST");
        assertEquals(RecoveryStatus.ALREADY_ABOVE_TARGET, ok.recoveryStatus());

        // Separate bed occupancy recovery model: usable=38 (40-2), occ=36 (avail=2), adm=3, dis=6 -> net +3 avail/day
        // Target avail=10 -> d0=2, d1=5, d2=8, d3=11 -> day 3
        var bedRec = RecoverySimulationService.computeBedRecoveryMath(
                1L, "B1", "Beds", RecoveryScenarioType.NORMAL_REPLENISHMENT, "bed",
                10, 40, 2, 36, 3, 6, 10, "UNIT_TEST");
        assertEquals(RecoveryStatus.RECOVERED, bedRec.recoveryStatus());
        assertEquals(3, bedRec.recoveryDay());

        // Bed unachievable when admissions >= discharges
        var bedFail = RecoverySimulationService.computeBedRecoveryMath(
                1L, "B1", "Beds", RecoveryScenarioType.NORMAL_REPLENISHMENT, "bed-fail",
                10, 40, 2, 36, 5, 5, 10, "UNIT_TEST");
        assertEquals(RecoveryStatus.UNACHIEVABLE, bedFail.recoveryStatus());

        // Invalid negative input rejected
        assertThrows(ResponseStatusException.class, () ->
                RecoverySimulationService.computeStockSimulationMath(
                        1L, "X", "X", AssetClass.MEDICINE, "vials",
                        RecoveryScenarioType.CUSTOM, "bad", 5,
                        -1, 10, 10, 0, 50, 1.5, 1.25, "UNIT_TEST"));
    }

    @Test
    void outlierDetectionCompletenessAndDemoSourceRejectionWork() {
        var outliers = eligibilityService.detectOutliersIqr(List.of(10.0, 11.0, 12.0, 11.0, 10.0, 12.0, 100.0));
        assertEquals("OUTLIERS_DETECTED", outliers.status());
        assertTrue(outliers.outlierValues().contains(100.0));

        var shortSeries = eligibilityService.detectOutliersIqr(List.of(1.0, 2.0));
        assertEquals("INSUFFICIENT_POINTS", shortSeries.status());

        var comp = eligibilityService.computeSeriesCompleteness(List.of(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 5)
        ));
        assertEquals(5, comp.expectedCalendarDays());
        assertEquals(3, comp.observedDays());
        assertEquals(2, comp.missingDays());
        assertEquals(2, comp.maxGapDays());

        assertTrue(ObservationSourceValidator.isInvalidOrSyntheticSource("DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD", null));
        assertTrue(ObservationSourceValidator.isInvalidOrSyntheticSource("hospital_register", "ILLUSTRATIVE_SYNTHETIC_DEMO"));
        assertFalse(ObservationSourceValidator.isInvalidOrSyntheticSource("Hospital pharmacy register", "Daily verified log"));
    }

    @Test
    void quarantinedIcuBedRemainsExcludedAcrossAllPhase8Engines() throws Exception {
        // Live ICU-BED-001 (id=1) is quarantined UNKNOWN_PROVENANCE
        mockMvc.perform(get("/api/intelligence/utilization/1").with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataStatus").value("QUARANTINED"))
                .andExpect(jsonPath("$.occupancyPercent").doesNotExist());

        mockMvc.perform(get("/api/intelligence/crisis-windows/1").with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataStatus").value("QUARANTINED"))
                .andExpect(jsonPath("$.isMlForecast").value(false));

        mockMvc.perform(get("/api/asset-dq/resource/1").with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quarantined").value(true));

        // Donor recommendations refuse quarantined recipient
        mockMvc.perform(post("/api/interventions/recommendations")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientResourceId\":1,\"requiredQuantity\":5}"))
                .andExpect(status().isConflict());
    }

    @Test
    void fullChainUtilizationBottleneckCrisisRedistributionRecommendationsAndRbac() throws Exception {
        String tok = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d1 = createTempDept(tok + "A");
        Department d2 = createTempDept(tok + "B");
        ResourceCategory bedCat = createTempCategory(tok + "B");
        ResourceCategory oxyCat = createTempCategory(tok + "O");
        ResourceCategory medCat = createTempCategory(tok + "M");

        Resource bedSrc = createTempResource(d1, bedCat, "BED_A_" + tok, "Ward Bed " + tok, AssetClass.BED, "beds", 20.0);
        Resource bedDst = createTempResource(d2, bedCat, "BED_B_" + tok, "Ward Bed " + tok, AssetClass.BED, "beds", 20.0);
        Resource oxyLmo = createTempResource(d1, oxyCat, "LMO_" + tok, "LMO Tank " + tok, AssetClass.OXYGEN, "litres_lmo", 20.0);
        Resource oxyPsa = createTempResource(d1, oxyCat, "PSA_" + tok, "PSA Plant " + tok, AssetClass.OXYGEN, "nm3_per_hour", 20.0);
        Resource medSku = createTempResource(d1, medCat, "MED_" + tok, "Drug Vial " + tok, AssetClass.MEDICINE, "vials", 20.0);

        profileService.saveOxygenProfile(oxyLmo.getId(),
                OxygenAssetType.LMO_TANK, null, null, "litres_lmo", null, "VendorA", 2.0, 400.0, "admin", "ADMIN");
        profileService.saveOxygenProfile(oxyPsa.getId(),
                OxygenAssetType.PSA_PLANT, null, null, "nm3_per_hour", "nm3_per_hour", null, null, null, "admin", "ADMIN");
        profileService.saveMedicineProfile(medSku.getId(),
                "SKU_" + tok, null, null, "DrugX", null, "1g", "vial", "IV", "vials", 10, "AMBIENT", 3.0, "VITAL", "admin", "ADMIN");

        LocalDate today = LocalDate.now();
        // Beds: src has 10 total / 6 avail (reserve 2 -> surplus 4), dst has 10 total / 1 avail (reserve 2 -> shortage)
        for (int i = 2; i >= 0; i--) {
            ResourceDailySnapshot sA = new ResourceDailySnapshot();
            sA.setResource(bedSrc); sA.setSnapshotDate(today.minusDays(i));
            sA.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
            sA.setVerificationStatus(ResourceDailySnapshot.APPROVED);
            sA.setVerifiedBy("mgr"); sA.setVerifiedAt(LocalDateTime.now());
            sA.setTotalQuantity(10.0); sA.setAvailableQuantity(6.0); sA.setInUseQuantity(4.0); sA.setUnavailableQuantity(0.0);
            sA.setAvailabilityStatus("PARTIALLY_AVAILABLE"); sA.setDataReliability("CONFIRMED");
            sA.setDataSource("Ward register"); sA.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE); sA.setQuarantined(false);
            snapshotRepository.saveAndFlush(sA);

            ResourceDailySnapshot sB = new ResourceDailySnapshot();
            sB.setResource(bedDst); sB.setSnapshotDate(today.minusDays(i));
            sB.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
            sB.setVerificationStatus(ResourceDailySnapshot.APPROVED);
            sB.setVerifiedBy("mgr"); sB.setVerifiedAt(LocalDateTime.now());
            sB.setTotalQuantity(10.0); sB.setAvailableQuantity(1.0); sB.setInUseQuantity(9.0); sB.setUnavailableQuantity(0.0);
            sB.setAvailabilityStatus("PARTIALLY_AVAILABLE"); sB.setDataReliability("CONFIRMED");
            sB.setDataSource("Ward register"); sB.setProvenanceStatus(ProvenanceStatus.CONFIRMED_GENUINE); sB.setQuarantined(false);
            snapshotRepository.saveAndFlush(sB);
        }

        // LMO oxygen: 3 auto-accepted days (closing 600 -> 500 -> 450, cons 100/day, reserve 400 -> 0.5 days remaining!)
        for (int i = 2; i >= 0; i--) {
            double op = i == 2 ? 700 : (i == 1 ? 600 : 500);
            double cl = op - 100;
            OxygenDailyObservation o = oxygenService.createManualObservation(new OxygenObservationService.OxygenObservationCommand(
                    oxyLmo.getId(), today.minusDays(i), "litres_lmo",
                    op, 0.0, 100.0, 100.0, 0.0, 0.0, 0.0, cl, null,
                    null, null, null, null, null, null, 2.0, "CONFIRMED", "LMO telemetry", null), "mgr", "MANAGER");
            assertEquals("APPROVED", o.getVerificationStatus());
        }

        // PSA oxygen (flow-based — MUST NOT run stock tank simulation!)
        OxygenDailyObservation psaObs = oxygenService.createManualObservation(new OxygenObservationService.OxygenObservationCommand(
                oxyPsa.getId(), today, "nm3_per_hour",
                null, null, null, null, null, null, null, null, null,
                "nm3_per_hour", 12.0, 15.0, 22.0, null, null, null, "CONFIRMED", "PSA meter", null), "mgr", "MANAGER");
        assertEquals("APPROVED", psaObs.getVerificationStatus());

        // Medicine SKU with batch movement
        MedicineDailyObservation mObs = medicineService.createManualObservation(new MedicineObservationService.MedicineObservationCommand(
                medSku.getId(), today, "vials",
                100.0, 20.0, 30.0, 30.0, 30.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, 90.0, false,
                null, null, 3.0, "LOT-1", "CONFIRMED", "Pharmacy ledger", null,
                List.of(new MedicineObservationService.MedicineBatchMovementCommand(
                        "LOT-1", today.plusMonths(12), "PharmaCo", MedicineMovementType.RECEIPT, 20.0, 3.0, null))), "mgr", "MANAGER");
        assertEquals("APPROVED", mObs.getVerificationStatus());

        // Verify utilization analytics
        var bedUtil = utilizationService.computeForResource(bedSrc.getId());
        assertEquals(AnalyticsDataStatus.VALID_DATA, bedUtil.dataStatus());
        assertEquals(40.0, bedUtil.occupancyPercent());
        var psaUtil = utilizationService.computeForResource(oxyPsa.getId());
        assertEquals(AnalyticsDataStatus.VALID_DATA, psaUtil.dataStatus());
        assertEquals(12.0, psaUtil.avgDailyFlowRate());
        assertNull(psaUtil.latestClosingStock());

        // PSA tank stock simulation MUST be rejected!
        assertThrows(ResponseStatusException.class, () -> recoveryService.simulateAndPersist(
                new RecoverySimulationService.SimulationRequest(
                        oxyPsa.getId(), RecoveryScenarioType.NORMAL_REPLENISHMENT, "bad-psa", 7,
                        100.0, 10.0, 5.0, 0, 50.0, null, null, null, null, null, null, true), "admin", "ADMIN"));

        // Verify crisis window for LMO (400 closing, 400 reserve -> CRITICAL, NOT ML!)
        var lmoCrisis = crisisService.computeForResource(oxyLmo.getId());
        assertEquals("CRITICAL", lmoCrisis.riskLevel());
        assertFalse(lmoCrisis.isMlForecast());
        assertEquals(CrisisPreventionService.PROJECTION_METHOD, lmoCrisis.projectionMethod());
        // Flow asset crisis window is NOT_APPLICABLE_FLOW_ASSET
        assertEquals("NOT_APPLICABLE_FLOW_ASSET", crisisService.computeForResource(oxyPsa.getId()).riskLevel());

        // Medicine batch read API returns LOT-1
        mockMvc.perform(get("/api/medicine-observations/resource/" + medSku.getId() + "/batches")
                        .with(auth("analyst1", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].batchNumber").value("LOT-1"));

        // RBAC + Bottleneck workflow: ANALYST cannot create dependency (403); MANAGER cannot create (403); ADMIN creates (201)
        String depJson = "{\"sourceResourceId\":" + bedDst.getId() + ",\"requiredResourceId\":" + oxyLmo.getId()
                + ",\"dependencyType\":\"OXYGEN_SUPPLY\"}";
        mockMvc.perform(post("/api/intelligence/dependencies").with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(depJson))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/intelligence/dependencies").with(auth("mgr1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON).content(depJson))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/intelligence/dependencies").with(auth("admin1", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(depJson))
                .andExpect(status().isCreated());

        ResourceDependency dep = bottleneckService.listAllDependencies().stream()
                .filter(d -> d.getSourceResource().getId().equals(bedDst.getId())).findFirst().orElseThrow();
        // Unverified ratio returns INSUFFICIENT_DATA (never invents ratio!)
        assertEquals(AnalyticsDataStatus.INSUFFICIENT_DATA,
                bottleneckService.evaluateForResource(bedDst.getId()).get(0).dataStatus());

        // Verify ratio (100 litres_lmo per occupied bed -> 400 / 100 = 4 supportable vs 9 occupied -> CRITICAL!)
        bottleneckService.verifyDependencyRatio(dep.getId(),
                new BottleneckIntelligenceService.VerifyRatioRequest(100.0, "litres_lmo per occupied bed", "Test protocol"),
                "mgr1", "MANAGER");
        var eval = bottleneckService.evaluateForResource(bedDst.getId()).get(0);
        assertEquals(AnalyticsDataStatus.VALID_DATA, eval.dataStatus());
        assertEquals("CRITICAL", eval.bottleneckSeverity());
        assertEquals(4.0, eval.supportableSourceUnits());

        // Generate unified recommendations (creates deduplicated PENDING_APPROVAL records)
        var generated = recommendationService.generateDeterministicRecommendations("analyst1", "ANALYST");
        assertTrue(generated.size() >= 2);
        assertTrue(recommendationService.generateDeterministicRecommendations("analyst1", "ANALYST").isEmpty());

        // ANALYST cannot approve recommendation (403); MANAGER approves REPLENISHMENT_REQUIRED (200)
        Long recId = generated.get(0).getId();
        mockMvc.perform(post("/api/intelligence/recommendations/" + recId + "/approve")
                        .with(auth("analyst1", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"try\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/intelligence/recommendations/" + recId + "/approve")
                        .with(auth("mgr1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"Approved for review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedBy").value("mgr1"))
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"));

        // Intra-hospital redistribution: ADMIN-only approval!
        var red = redistributionService.propose(new RedistributionService.ProposeRedistributionRequest(
                bedSrc.getId(), bedDst.getId(), 2.0, "VERIFIED_COMPATIBLE", "VERIFIED_COMPATIBLE", "Relieve Ward B"),
                "mgr1", "MANAGER");
        mockMvc.perform(post("/api/intelligence/redistributions/" + red.getId() + "/approve")
                        .with(auth("mgr1", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"mgr try\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/intelligence/redistributions/" + red.getId() + "/approve")
                        .with(auth("admin1", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"Admin approved\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedBy").value("admin1"))
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"));

        // Unauthenticated request denied (401)
        mockMvc.perform(get("/api/intelligence/utilization")).andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/intelligence/dependencies/" + dep.getId() + "/active")
                        .with(auth("admin1", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }
}
