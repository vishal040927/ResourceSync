package resourcesync.backend.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.dto.request.SnapshotVerificationRequest;
import resourcesync.backend.entity.AssetCurrentSummary;
import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.Hospital;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceCategory;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceResearchMapping;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.DataQualityLevel;
import resourcesync.backend.enums.OxygenAssetType;
import resourcesync.backend.enums.ReadinessState;
import resourcesync.backend.enums.RejectionReasonCode;
import resourcesync.backend.repository.AssetCurrentSummaryRepository;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.HospitalRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.MlModelRegistryRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceCategoryRepository;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.repository.ResourceResearchMappingRepository;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class Phase7FoundationTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PlatformTransactionManager txManager;
    @Autowired private HospitalRepository hospitalRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private ResourceCategoryRepository categoryRepository;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private ResourceDailySnapshotRepository snapshotRepository;
    @Autowired private ResourceCurrentStatusRepository currentStatusRepository;
    @Autowired private OxygenDailyObservationRepository oxygenRepository;
    @Autowired private MedicineDailyObservationRepository medicineRepository;
    @Autowired private AssetCurrentSummaryRepository assetSummaryRepository;
    @Autowired private AssetDqAssessmentRepository dqV2Repository;
    @Autowired private ResourceResearchMappingRepository mappingRepository;
    @Autowired private MlModelRegistryRepository modelRegistryRepository;
    @Autowired private ImportBatchRepository importBatchRepository;

    @Autowired private ResourceProfileService profileService;
    @Autowired private OxygenObservationService oxygenService;
    @Autowired private MedicineObservationService medicineService;
    @Autowired private AssetVerificationService verificationService;
    @Autowired private SnapshotVerificationService snapshotVerificationService;
    @Autowired private ResourceReadinessService readinessService;
    @Autowired private MlDatasetPreparationService mlDatasetPreparationService;
    @Autowired private ResearchMappingService mappingService;
    @Autowired private CsvUploadService csvUploadService;
    @Autowired private CsvValidationService csvValidationService;
    @Autowired private CsvImportService csvImportService;
    @Autowired private MlIntegrationService mlIntegrationService;

    private final List<Long> resourceIds = new ArrayList<>();
    private final List<Long> deptIds = new ArrayList<>();
    private final List<Long> catIds = new ArrayList<>();
    private final List<Long> batchIds = new ArrayList<>();
    private final List<Path> uploadedFiles = new ArrayList<>();

    private RequestPostProcessor auth(String username, String role) {
        return jwt().jwt(t -> t.subject(username).claim("role", role))
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private Department createTempDept(String token) {
        Hospital h = hospitalRepository.findByActiveTrue().get(0);
        Department d = new Department();
        d.setHospital(h);
        d.setDepartmentCode("P7_" + token);
        d.setDepartmentName("Phase7 Dept " + token);
        d.setActive(true);
        d = departmentRepository.saveAndFlush(d);
        deptIds.add(d.getId());
        return d;
    }

    private ResourceCategory createTempCat(String token) {
        ResourceCategory c = new ResourceCategory();
        c.setCategoryCode("P7C_" + token);
        c.setCategoryName("Phase7 Cat " + token);
        c.setActive(true);
        c = categoryRepository.saveAndFlush(c);
        catIds.add(c.getId());
        return c;
    }

    private Resource createTempResource(Department d, ResourceCategory c, String code, String unit, AssetClass assetClass) {
        Resource r = new Resource();
        r.setDepartment(d);
        r.setCategory(c);
        r.setResourceCode(code);
        r.setResourceName("Res " + code);
        r.setUnitOfMeasurement(unit);
        r.setAssetClass(assetClass);
        r.setSafetyThresholdPercentage(20.0);
        r.setActive(true);
        r = resourceRepository.saveAndFlush(r);
        resourceIds.add(r.getId());
        return r;
    }

    @AfterEach
    void cleanup() {
        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.executeWithoutResult(status -> {
            for (Long resId : resourceIds) {
                jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type IN ('RESOURCE','RESOURCE_BED_PROFILE','RESOURCE_OXYGEN_PROFILE','RESOURCE_MEDICINE_PROFILE') AND entity_id = ?", resId);
                jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'BED_SNAPSHOT' AND entity_id IN (SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)", resId);
                jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'OXYGEN_OBSERVATION' AND entity_id IN (SELECT id FROM oxygen_daily_observations WHERE resource_id = ?)", resId);
                jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'MEDICINE_OBSERVATION' AND entity_id IN (SELECT id FROM medicine_daily_observations WHERE resource_id = ?)", resId);
                jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'RESEARCH_MAPPING' AND entity_id IN (SELECT id FROM resource_research_mappings WHERE resource_id = ?)", resId);
                jdbcTemplate.update("DELETE FROM asset_dq_assessments WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM asset_current_summaries WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM medicine_batch_movements WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM medicine_daily_observations WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM oxygen_daily_observations WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM data_quality_assessments WHERE snapshot_id IN (SELECT id FROM resource_daily_snapshots WHERE resource_id = ?)", resId);
                jdbcTemplate.update("DELETE FROM resource_current_status WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM resource_daily_snapshots WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM resource_research_mappings WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM resource_bed_profiles WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM resource_oxygen_profiles WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM resource_medicine_profiles WHERE resource_id = ?", resId);
                jdbcTemplate.update("DELETE FROM resources WHERE id = ?", resId);
            }
            for (Long batchId : batchIds) {
                jdbcTemplate.update("DELETE FROM observation_audit_events WHERE entity_type = 'IMPORT_BATCH' AND entity_id = ?", batchId);
                jdbcTemplate.update("DELETE FROM import_batches WHERE id = ?", batchId);
            }
            for (Long deptId : deptIds) {
                jdbcTemplate.update("DELETE FROM departments WHERE id = ?", deptId);
            }
            for (Long catId : catIds) {
                jdbcTemplate.update("DELETE FROM resource_categories WHERE id = ?", catId);
            }
        });
        for (Path p : uploadedFiles) {
            try { Files.deleteIfExists(p); } catch (Exception ignored) {}
        }
        resourceIds.clear();
        deptIds.clear();
        catIds.clear();
        batchIds.clear();
        uploadedFiles.clear();
    }

    @Test
    void snapshotEntityDefaultsToPendingNotRequired() {
        String token = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(token);
        ResourceCategory c = createTempCat(token);
        Resource bed = createTempResource(d, c, "BED_" + token, "beds", AssetClass.BED);

        ResourceDailySnapshot nullStatus = new ResourceDailySnapshot();
        nullStatus.setResource(bed);
        nullStatus.setSnapshotDate(LocalDate.now());
        nullStatus.setTotalQuantity(10.0);
        nullStatus.setAvailableQuantity(4.0);
        nullStatus.setInUseQuantity(5.0);
        nullStatus.setUnavailableQuantity(1.0);
        nullStatus.setAvailabilityStatus("PARTIALLY_AVAILABLE");
        nullStatus.setDataReliability("CONFIRMED");
        nullStatus.setDataSource("HOSPITAL_BED_REGISTER");
        nullStatus = snapshotRepository.saveAndFlush(nullStatus);
        assertEquals(ResourceDailySnapshot.PENDING, nullStatus.getVerificationStatus());

        ResourceDailySnapshot blankStatus = new ResourceDailySnapshot();
        blankStatus.setResource(bed);
        blankStatus.setSnapshotDate(LocalDate.now().minusDays(1));
        blankStatus.setVerificationStatus("   ");
        blankStatus.setTotalQuantity(10.0);
        blankStatus.setAvailableQuantity(5.0);
        blankStatus.setInUseQuantity(4.0);
        blankStatus.setUnavailableQuantity(1.0);
        blankStatus.setAvailabilityStatus("PARTIALLY_AVAILABLE");
        blankStatus.setDataReliability("CONFIRMED");
        blankStatus.setDataSource("HOSPITAL_BED_REGISTER");
        blankStatus = snapshotRepository.saveAndFlush(blankStatus);
        assertEquals(ResourceDailySnapshot.PENDING, blankStatus.getVerificationStatus());
    }

    @Test
    void singleHospitalGuardRejectsZeroOrMultipleActiveHospitals() {
        HospitalRepository repo = mock(HospitalRepository.class);
        SingleHospitalGuard guard = new SingleHospitalGuard(repo);

        when(repo.findByActiveTrue()).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, guard::requireSingleActiveHospital);

        Hospital h1 = new Hospital();
        Hospital h2 = new Hospital();
        when(repo.findByActiveTrue()).thenReturn(List.of(h1, h2));
        assertThrows(ResponseStatusException.class, guard::requireSingleActiveHospital);
    }

    @Test
    void existingIcuBed001ReadinessAndFrozenModelRegistryAreHonest() {
        Resource icu = resourceRepository.findAll().stream()
                .filter(r -> "ICU-BED-001".equals(r.getResourceCode()))
                .findFirst().orElseThrow();

        assertEquals(20.0, icu.getSafetyThresholdPercentage());
        assertEquals(resourcesync.backend.enums.ProvenanceStatus.UNKNOWN_PROVENANCE, icu.getProvenanceStatus());
        assertTrue(Boolean.TRUE.equals(icu.getQuarantined()));

        ResourceReadinessService.ResourceReadinessSummary summary = readinessService.computeReadiness(icu.getId());
        assertEquals(ReadinessState.COLLECTING_INITIAL_DATA, summary.readinessState());
        assertEquals("UNKNOWN_PROVENANCE", summary.provenanceStatus());
        assertTrue(summary.quarantined());
        assertFalse(summary.subtypeVerified());
        assertFalse(summary.capacityVerified());
        assertEquals(0, summary.approvedObservationCount());
        assertEquals("UNMAPPED", summary.researchMappingStatus());
        assertFalse(summary.compatibleApprovedModelAvailable());
        assertFalse(summary.forecastingEnabled());
        assertTrue(summary.blockingReasons().stream().anyMatch(r -> r.contains("subtype")));
        assertTrue(summary.blockingReasons().stream().anyMatch(r -> r.contains("capacity")));
        assertTrue(summary.blockingReasons().stream().anyMatch(r -> r.contains("quarantined")));

        assertEquals(4, modelRegistryRepository.count());
        assertTrue(modelRegistryRepository.findAll().stream().noneMatch(m -> Boolean.TRUE.equals(m.getApprovedForOperationalUse())));

        // Verify quarantined and UNKNOWN_PROVENANCE / CONFIRMED_SYNTHETIC records cannot enter genuine ML dataset.
        assertTrue(mlDatasetPreparationService.prepareDataset(65.0, "GENUINE_HOSPITAL").isEmpty());
        var mlSummary = mlDatasetPreparationService.getDatasetSummary(65.0, "GENUINE_HOSPITAL");
        assertEquals(0L, mlSummary.getIncludedObservations());
        assertTrue(mlSummary.getExcludedOtherSourceRecords() >= 3L);
    }

    @Test
    void quarantinedAndSyntheticRecordsCannotEnterGenuineReadinessOrDataset() {
        String token = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(token);
        ResourceCategory c = createTempCat(token);

        Resource res = createTempResource(d, c, "PROV_" + token, "beds", AssetClass.BED);
        ResourceDailySnapshot syn = new ResourceDailySnapshot();
        syn.setResource(res);
        syn.setSnapshotDate(LocalDate.now().minusDays(2));
        syn.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
        syn.setVerificationStatus(ResourceDailySnapshot.APPROVED);
        syn.setVerifiedBy("reviewer");
        syn.setVerifiedAt(LocalDateTime.now());
        syn.setTotalQuantity(20.0);
        syn.setAvailableQuantity(10.0);
        syn.setInUseQuantity(8.0);
        syn.setUnavailableQuantity(2.0);
        syn.setAvailabilityStatus("PARTIALLY_AVAILABLE");
        syn.setDataReliability("CONFIRMED");
        syn.setDataSource("HOSPITAL_REGISTER");
        syn.setProvenanceStatus(resourcesync.backend.enums.ProvenanceStatus.CONFIRMED_SYNTHETIC);
        syn.setQuarantined(true);
        syn = snapshotRepository.saveAndFlush(syn);

        ResourceDailySnapshot pendingQuarantined = new ResourceDailySnapshot();
        pendingQuarantined.setResource(res);
        pendingQuarantined.setSnapshotDate(LocalDate.now().minusDays(1));
        pendingQuarantined.setDatasetMode(ResourceDailySnapshot.GENUINE_HOSPITAL);
        pendingQuarantined.setVerificationStatus(ResourceDailySnapshot.PENDING);
        pendingQuarantined.setTotalQuantity(20.0);
        pendingQuarantined.setAvailableQuantity(10.0);
        pendingQuarantined.setInUseQuantity(8.0);
        pendingQuarantined.setUnavailableQuantity(2.0);
        pendingQuarantined.setAvailabilityStatus("PARTIALLY_AVAILABLE");
        pendingQuarantined.setDataReliability("CONFIRMED");
        pendingQuarantined.setDataSource("HOSPITAL_REGISTER");
        pendingQuarantined.setProvenanceStatus(resourcesync.backend.enums.ProvenanceStatus.UNKNOWN_PROVENANCE);
        pendingQuarantined.setQuarantined(true);
        pendingQuarantined = snapshotRepository.saveAndFlush(pendingQuarantined);

        try {
            assertEquals(0, readinessService.computeReadiness(res.getId()).approvedObservationCount());
            assertTrue(mlDatasetPreparationService.prepareDataset(0.0, "GENUINE_HOSPITAL").stream()
                    .noneMatch(o -> o.getResourceId().equals(res.getId())));
            final Long pendingId = pendingQuarantined.getId();
            ResponseStatusException approveEx = assertThrows(ResponseStatusException.class,
                    () -> verificationService.approve(AssetClass.BED, pendingId, "attempt", "admin", "ADMIN"));
            assertTrue(approveEx.getReason() != null && approveEx.getReason().contains("quarantined"));
            SnapshotVerificationRequest req = new SnapshotVerificationRequest();
            req.setVerificationRemarks("attempt");
            IllegalArgumentException legacyEx = assertThrows(IllegalArgumentException.class,
                    () -> snapshotVerificationService.approveSnapshot(pendingId, req, "admin", "ADMIN"));
            assertTrue(legacyEx.getMessage().contains("quarantined"));
        } finally {
            snapshotRepository.deleteById(pendingQuarantined.getId());
            snapshotRepository.deleteById(syn.getId());
            resourceRepository.deleteById(res.getId());
            departmentRepository.deleteById(d.getId());
            categoryRepository.deleteById(c.getId());
        }
    }

    @Test
    void oxygenStockAndFlowObservationsPreserveNullsAndComputeDqV2() {
        String token = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(token);
        ResourceCategory c = createTempCat(token);

        Resource stockRes = createTempResource(d, c, "OXYS_" + token, "cylinders", AssetClass.OXYGEN);
        profileService.saveOxygenProfile(stockRes.getId(), OxygenAssetType.CYLINDER_POOL, "TYPE_D_46_7L_WC",
                null, "cylinders", null, "VendorA", 2.0, 10.0, "admin", "ADMIN");

        // Invalid reconciliation rejected
        assertThrows(ResponseStatusException.class, () -> oxygenService.createManualObservation(
                new OxygenObservationService.OxygenObservationCommand(
                        stockRes.getId(), LocalDate.now(), "cylinders",
                        50.0, 10.0, 15.0, null, null, 0.0, null, 99.0,
                        null, null, null, null, null, null, null, null,
                        "CONFIRMED", "STORE_LEDGER", null
                ), "analyst", "ANALYST"));

        // Valid stock observation with NULL optional demand/unmetDemand
        OxygenDailyObservation savedStock = oxygenService.createManualObservation(
                new OxygenObservationService.OxygenObservationCommand(
                        stockRes.getId(), LocalDate.now(), "cylinders",
                        50.0, 10.0, 15.0, null, null, 1.0, null, 44.0,
                        null, null, null, null, null, null, null, null,
                        "CONFIRMED", "STORE_LEDGER", null
                ), "analyst", "ANALYST");
        assertEquals(OxygenDailyObservation.APPROVED, savedStock.getVerificationStatus());
        assertEquals("AUTO_BACKEND_VALIDATION", savedStock.getVerifiedBy());
        assertNull(savedStock.getDemandQuantity());
        AssetDqAssessment stockDq = dqV2Repository.findByObservationTypeAndObservationId(AssetClass.OXYGEN, savedStock.getId()).orElseThrow();
        assertEquals(DataQualityLevel.HIGH, stockDq.getQualityLevel());
        assertEquals(100.0, stockDq.getCompletenessScore());

        // Unit immutability after observation exists
        assertThrows(ResponseStatusException.class, () ->
                profileService.saveOxygenProfile(stockRes.getId(), OxygenAssetType.CYLINDER_POOL, "TYPE_D_46_7L_WC",
                        null, "litres_lmo", null, "VendorA", 2.0, 10.0, "admin", "ADMIN"));

        // OXYGEN_DAILY_V1 CSV import (flow-based asset, legitimate blank stock cols -> NULL)
        Resource csvFlowRes = createTempResource(d, c, "OXCF_" + token, "lpm", AssetClass.OXYGEN);
        profileService.saveOxygenProfile(csvFlowRes.getId(), OxygenAssetType.PSA_PLANT, null,
                null, "lpm", "lpm", null, null, null, "admin", "ADMIN");
        String oxyCsv = "observationDate,departmentCode,resourceCode,oxygenAssetType,cylinderSizeCode,unitOfMeasurement,openingStock,replenishmentReceived,consumptionQuantity,demandQuantity,unmetDemandQuantity,lossQuantity,auditAdjustmentSigned,closingStock,emptyCylindersOnHand,flowUnit,avgFlowRate,peakFlowRate,uptimeHours,supplierOrderPlacedQty,expectedDeliveryDate,actualLeadTimeDays,dataReliability,dataSource,remarks\n"
                + LocalDate.now() + "," + d.getDepartmentCode() + "," + csvFlowRes.getResourceCode()
                + ",PSA_PLANT,,lpm,,,,,,,,,,lpm,350,420,24,,,,CONFIRMED,BIOMED_METER,OK\n";
        var oup = csvUploadService.uploadCsv(
                new MockMultipartFile("file", "oxy_" + token + ".csv", "text/csv", oxyCsv.getBytes(StandardCharsets.UTF_8)),
                "GENUINE_HOSPITAL", CsvTemplateType.OXYGEN_DAILY_V1, "analyst-jwt", "ANALYST");
        batchIds.add(oup.getImportBatchId());
        uploadedFiles.add(Path.of(importBatchRepository.findById(oup.getImportBatchId()).orElseThrow().getStoragePath()));
        assertEquals("VALIDATED", csvValidationService.validateCsv(oup.getImportBatchId()).getStatus());
        assertEquals("IMPORTED", csvImportService.importCsv(oup.getImportBatchId()).getStatus());
        OxygenDailyObservation importedOxy = oxygenRepository
                .findByResourceIdAndDatasetModeOrderByObservationDateDesc(csvFlowRes.getId(), "GENUINE_HOSPITAL").get(0);
        assertEquals(oup.getImportBatchId(), importedOxy.getImportBatch().getId());
        assertNull(importedOxy.getOpeningStock());
        assertEquals("APPROVED", importedOxy.getVerificationStatus());
        assertEquals("AUTO_BACKEND_VALIDATION", importedOxy.getVerifiedBy());

        // Flow-based asset: legitimate NULL stock fields are NOT penalized
        Resource flowRes = createTempResource(d, c, "OXYF_" + token, "lpm", AssetClass.OXYGEN);
        profileService.saveOxygenProfile(flowRes.getId(), OxygenAssetType.PSA_PLANT, null,
                null, "lpm", "lpm", null, null, null, "admin", "ADMIN");
        OxygenDailyObservation savedFlow = oxygenService.createManualObservation(
                new OxygenObservationService.OxygenObservationCommand(
                        flowRes.getId(), LocalDate.now(), "lpm",
                        null, null, null, null, null, null, null, null,
                        null, "lpm", 400.0, 500.0, 22.0, null, null, null,
                        "CONFIRMED", "BIOMED_METER", null
                ), "analyst", "ANALYST");
        assertNull(savedFlow.getOpeningStock());
        assertNull(savedFlow.getClosingStock());
        AssetDqAssessment flowDq = dqV2Repository.findByObservationTypeAndObservationId(AssetClass.OXYGEN, savedFlow.getId()).orElseThrow();
        assertEquals(100.0, flowDq.getCompletenessScore());
        assertEquals(DataQualityLevel.HIGH, flowDq.getQualityLevel());

        // Auto-accepted flow observation dated today -> updates asset_current_summaries automatically
        assertEquals("APPROVED", savedFlow.getVerificationStatus());
        assertEquals("AUTO_BACKEND_VALIDATION", savedFlow.getVerifiedBy());
        AssetCurrentSummary summary = assetSummaryRepository.findById(flowRes.getId()).orElseThrow();
        assertEquals("AUTO_BACKEND_VALIDATION", summary.getVerifiedBy());
        assertEquals(400.0, summary.getLatestFlowRate());
        assertNull(summary.getClosingStock());
    }

    @Test
    void medicineReconciliationTemplatesAndProvenanceWork() {
        String token = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(token);
        ResourceCategory c = createTempCat(token);
        Resource med = createTempResource(d, c, "MED_" + token, "vials", AssetClass.MEDICINE);
        profileService.saveMedicineProfile(med.getId(), "MC_" + token, null, null,
                "Ceftriaxone", null, "1g", "vial", "IV", "vials", 10,
                "AMBIENT", 3.0, "ESSENTIAL", "admin", "ADMIN");

        // Missing adjustment remarks when adjustment non-zero
        assertThrows(ResponseStatusException.class, () -> medicineService.createManualObservation(
                new MedicineObservationService.MedicineObservationCommand(
                        med.getId(), LocalDate.now(), "vials",
                        100.0, 20.0, 30.0, null, null, null, 0.0, 2.0, 1.0,
                        3.0, null, 90.0, false, null, null, null, null,
                        "CONFIRMED", "PHARMACY_ERP", null, List.of()
                ), "analyst", "ANALYST"));

        // Upload MEDICINE_DAILY_V1 CSV
        String medCsv = String.join(",",
                "observationDate","departmentCode","resourceCode","medicineCode",
                "strength","formulation","unitOfMeasurement","openingStock",
                "replenishmentReceived","quantityIssuedDispensed","consumptionQuantity",
                "demandQuantity","unmetDemandQuantity","returnToStockQuantity",
                "expiredQuantity","writeOffDamagedQuantity","auditAdjustmentSigned",
                "adjustmentRemarks","closingStock","stockoutFlag","supplierOrderPlacedQty",
                "expectedDeliveryDate","actualLeadTimeDays","primaryBatchReference",
                "dataReliability","dataSource","remarks") + "\n"
                + String.join(",",
                LocalDate.now().toString(), d.getDepartmentCode(), med.getResourceCode(), "MC_" + token,
                "1g", "vial", "vials", "100", "20", "30", "", "", "", "5", "2", "1", "0", "",
                "92", "false", "", "", "", "BATCH1", "CONFIRMED", "PHARMACY_ERP", "OK") + "\n";

        var up = csvUploadService.uploadCsv(
                new MockMultipartFile("file", "med_" + token + ".csv", "text/csv", medCsv.getBytes(StandardCharsets.UTF_8)),
                "GENUINE_HOSPITAL", CsvTemplateType.MEDICINE_DAILY_V1, "analyst-1", "ANALYST");
        batchIds.add(up.getImportBatchId());
        var b = importBatchRepository.findById(up.getImportBatchId()).orElseThrow();
        uploadedFiles.add(Path.of(b.getStoragePath()));
        assertEquals(CsvTemplateType.MEDICINE_DAILY_V1, b.getTemplateType());
        assertEquals("analyst-1", b.getUploadedBy());

        var val = csvValidationService.validateCsv(up.getImportBatchId());
        assertEquals("VALIDATED", val.getStatus());

        var imp = csvImportService.importCsv(up.getImportBatchId());
        assertEquals("IMPORTED", imp.getStatus());
        assertEquals(1, imp.getImportedRows());

        MedicineDailyObservation imported = medicineRepository
                .findByResourceIdAndDatasetModeOrderByObservationDateDesc(med.getId(), "GENUINE_HOSPITAL").get(0);
        assertEquals(up.getImportBatchId(), imported.getImportBatch().getId());
        assertEquals("APPROVED", imported.getVerificationStatus());
        assertEquals("AUTO_BACKEND_VALIDATION", imported.getVerifiedBy());
        assertNull(imported.getConsumptionQuantity());

        // Upload linked MEDICINE_BATCH_V1 CSV
        String batchCsv = "observationDate,departmentCode,resourceCode,medicineCode,batchNumber,expiryDate,supplierName,movementType,quantity,unitOfMeasurement,actualLeadTimeDays,dataReliability,dataSource,remarks\n"
                + LocalDate.now() + "," + d.getDepartmentCode() + "," + med.getResourceCode() + ",MC_" + token
                + ",LOT-" + token + "," + LocalDate.now().plusYears(1) + ",SupA,RECEIPT,20,vials,2,CONFIRMED,PHARMACY_ERP,Lot\n";
        var bup = csvUploadService.uploadCsv(
                new MockMultipartFile("file", "mb_" + token + ".csv", "text/csv", batchCsv.getBytes(StandardCharsets.UTF_8)),
                "GENUINE_HOSPITAL", CsvTemplateType.MEDICINE_BATCH_V1, "analyst-1", "ANALYST");
        batchIds.add(bup.getImportBatchId());
        uploadedFiles.add(Path.of(importBatchRepository.findById(bup.getImportBatchId()).orElseThrow().getStoragePath()));
        assertEquals("VALIDATED", csvValidationService.validateCsv(bup.getImportBatchId()).getStatus());
        assertEquals("IMPORTED", csvImportService.importCsv(bup.getImportBatchId()).getStatus());
    }

    @Test
    void bedV2CsvAndJwtDerivedVerificationAndResearchMappingGateWork() throws Exception {
        String token = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Department d = createTempDept(token);
        ResourceCategory c = createTempCat(token);
        Resource bed = createTempResource(d, c, "BV2_" + token, "beds", AssetClass.BED);
        profileService.saveBedProfile(bed.getId(), "ICU_ADULT", "LEVEL_3", true, 5, "admin", "ADMIN");
        profileService.attestCapacity(bed.getId(), 12.0, null, "Signed bed register", "admin", "ADMIN");

        String bedV2Csv = "snapshotDate,departmentCode,resourceCode,bedSubtype,unitOfMeasurement,censusCutoffTime,totalQuantity,availableQuantity,inUseQuantity,unavailableQuantity,availabilityStatus,dataReliability,dataSource,remarks\n"
                + LocalDate.now() + "," + d.getDepartmentCode() + "," + bed.getResourceCode()
                + ",ICU_ADULT,beds,08:00,12,4,7,1,PARTIALLY_AVAILABLE,CONFIRMED,HOSPITAL_BED_REGISTER,Morning\n";
        var up = csvUploadService.uploadCsv(
                new MockMultipartFile("file", "bedv2_" + token + ".csv", "text/csv", bedV2Csv.getBytes(StandardCharsets.UTF_8)),
                "GENUINE_HOSPITAL", CsvTemplateType.BED_SNAPSHOT_V2, "analyst-jwt", "ANALYST");
        batchIds.add(up.getImportBatchId());
        uploadedFiles.add(Path.of(importBatchRepository.findById(up.getImportBatchId()).orElseThrow().getStoragePath()));
        assertEquals("VALIDATED", csvValidationService.validateCsv(up.getImportBatchId()).getStatus());
        assertEquals("IMPORTED", csvImportService.importCsv(up.getImportBatchId()).getStatus());

        ResourceDailySnapshot snap = snapshotRepository
                .findByResourceIdAndDatasetMode(bed.getId(), "GENUINE_HOSPITAL").get(0);
        assertEquals(up.getImportBatchId(), snap.getImportBatch().getId());
        assertEquals(ResourceDailySnapshot.APPROVED, snap.getVerificationStatus());
        assertEquals("AUTO_BACKEND_VALIDATION", snap.getVerifiedBy());

        // Manual verification endpoint is retired (403 Forbidden)
        mockMvc.perform(post("/api/snapshot-verification/" + snap.getId() + "/approve")
                        .with(auth("real-manager", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verifiedBy\":\"spoofed-admin\",\"verificationRemarks\":\"OK\"}"))
                .andExpect(status().isForbidden());

        ResourceCurrentStatus statusRow = currentStatusRepository.findByResourceId(bed.getId()).orElseThrow();
        assertEquals(snap.getId(), statusRow.getSourceSnapshotId());
        assertEquals(LocalDate.now(), statusRow.getAsOfDate());
        assertEquals("AUTO_BACKEND_VALIDATION", statusRow.getVerifiedBy());

        // Audit immutability: no DELETE endpoint allowed
        mockMvc.perform(delete("/api/observation-audit/BED_SNAPSHOT/" + snap.getId())
                        .with(auth("admin", "ADMIN")))
                .andExpect(status().isForbidden());

        // Rejection requires structured rejectionReasonCode + remarks
        ResourceDailySnapshot toReject = new ResourceDailySnapshot();
        toReject.setResource(bed);
        toReject.setSnapshotDate(LocalDate.now().minusDays(2));
        toReject.setTotalQuantity(12.0);
        toReject.setAvailableQuantity(6.0);
        toReject.setInUseQuantity(5.0);
        toReject.setUnavailableQuantity(1.0);
        toReject.setAvailabilityStatus("PARTIALLY_AVAILABLE");
        toReject.setDataReliability("ESTIMATED");
        toReject.setDataSource("HOSPITAL_BED_REGISTER");
        toReject = snapshotRepository.saveAndFlush(toReject);
        final Long rejectId = toReject.getId();
        assertThrows(ResponseStatusException.class, () ->
                verificationService.reject(AssetClass.BED, rejectId, null, "bad", "manager", "MANAGER"));
        verificationService.reject(AssetClass.BED, rejectId, RejectionReasonCode.IMPLAUSIBLE_VALUE,
                "Implausible jump", "manager", "MANAGER");
        assertEquals("REJECTED", snapshotRepository.findById(rejectId).orElseThrow().getVerificationStatus());
        assertEquals("IMPLAUSIBLE_VALUE", snapshotRepository.findById(rejectId).orElseThrow().getRejectionReasonCode());

        // Research mapping requires clinical attestation before ADMIN approval
        ResourceResearchMapping proposed = mappingService.proposeMapping(
                bed.getId(), "ADULT_CRITICAL_CARE", "Matched definition",
                LocalDate.now().plusMonths(6), "admin", "ADMIN");
        assertThrows(ResponseStatusException.class, () ->
                mappingService.approveByAdmin(proposed.getId(), "Premature", "admin", "ADMIN"));
        mappingService.attestClinically(proposed.getId(), "Clinically verified", "manager", "MANAGER");
        ResourceResearchMapping approved = mappingService.approveByAdmin(
                proposed.getId(), "Approved with review date", "admin", "ADMIN");
        assertTrue(approved.getActive());

        // Templates endpoint lists all 5 templates
        mockMvc.perform(get("/api/import-batches/templates").with(auth("analyst", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));

        // Service-layer training/evaluation permanently denied
        assertThrows(ResponseStatusException.class, () ->
                mlIntegrationService.trainForecastModels(65.0, "SYNTHETIC_EXPERIMENT"));
        assertThrows(ResponseStatusException.class, () ->
                mlIntegrationService.evaluateForecast(65.0, "GENUINE_HOSPITAL"));
    }
}
