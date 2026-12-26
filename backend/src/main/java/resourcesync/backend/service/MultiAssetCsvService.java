package resourcesync.backend.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.dto.response.CsvImportResponse;
import resourcesync.backend.dto.response.CsvRowValidationError;
import resourcesync.backend.dto.response.CsvValidationResponse;
import resourcesync.backend.entity.Department;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.MedicineBatchMovement;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceBedProfile;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.enums.MedicineMovementType;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.MedicineBatchMovementRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceBedProfileRepository;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Handles validation and atomic PENDING import for Phase 7 extended CSV templates:
 * BED_SNAPSHOT_V2, OXYGEN_DAILY_V1, MEDICINE_DAILY_V1, and MEDICINE_BATCH_V1.
 * BED_SNAPSHOT_V1 continues to flow through CsvPipelineSupport unchanged.
 */
@Service
public class MultiAssetCsvService {

    private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern TIME_HHMM = Pattern.compile("^\\d{2}:\\d{2}(:\\d{2})?$");

    private final SingleHospitalGuard singleHospitalGuard;
    private final DepartmentRepository departmentRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceBedProfileRepository bedProfileRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;
    private final ResourceMedicineProfileRepository medicineProfileRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final ResourceCurrentStatusRepository statusRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final MedicineBatchMovementRepository batchMovementRepository;
    private final ImportBatchRepository importBatchRepository;
    private final DataQualityAssessmentService legacyDqService;
    private final AssetDqV2Service dqV2Service;
    private final OxygenObservationService oxygenService;
    private final MedicineObservationService medicineService;
    private final AuditEventService auditEventService;

    public MultiAssetCsvService(
            SingleHospitalGuard singleHospitalGuard,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            ResourceBedProfileRepository bedProfileRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository,
            ResourceMedicineProfileRepository medicineProfileRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            ResourceCurrentStatusRepository statusRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            MedicineBatchMovementRepository batchMovementRepository,
            ImportBatchRepository importBatchRepository,
            DataQualityAssessmentService legacyDqService,
            AssetDqV2Service dqV2Service,
            OxygenObservationService oxygenService,
            MedicineObservationService medicineService,
            AuditEventService auditEventService
    ) {
        this.singleHospitalGuard = singleHospitalGuard;
        this.departmentRepository = departmentRepository;
        this.resourceRepository = resourceRepository;
        this.bedProfileRepository = bedProfileRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
        this.medicineProfileRepository = medicineProfileRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.statusRepository = statusRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.batchMovementRepository = batchMovementRepository;
        this.importBatchRepository = importBatchRepository;
        this.legacyDqService = legacyDqService;
        this.dqV2Service = dqV2Service;
        this.oxygenService = oxygenService;
        this.medicineService = medicineService;
        this.auditEventService = auditEventService;
    }

    public CsvValidationResponse validate(ImportBatch batch, Path csvPath, String actor, String role) {
        CsvTemplateType type = batch.getTemplateType();
        String datasetMode = CsvPipelineSupport.normalizeGenuineDatasetMode(
                batch.getDatasetMode(),
                "Only GENUINE_HOSPITAL or SYNTHETIC_EXPERIMENT validation is permitted"
        );
        Outcome<?> outcome = evaluate(type, csvPath, datasetMode);
        return persistValidationOutcome(batch, type, outcome, actor, role);
    }

    public CsvImportResponse importCsv(ImportBatch batch, Path csvPath, String actor, String role) {
        CsvTemplateType type = batch.getTemplateType();
        String datasetMode = CsvPipelineSupport.normalizeGenuineDatasetMode(
                batch.getDatasetMode(),
                "Only GENUINE_HOSPITAL or SYNTHETIC_EXPERIMENT imports are permitted"
        );
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        if (isSynthetic) {
            String r = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
            if (!"ADMIN".equals(r) && !"MANAGER".equals(r)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only ADMIN or MANAGER may import SYNTHETIC_EXPERIMENT datasets");
            }
        }
        Outcome<?> outcome = evaluate(type, csvPath, datasetMode);

        if (outcome.totalRows == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CSV contains no data rows");
        }
        if (!outcome.rowErrors.isEmpty()) {
            batch.setStatus(ImportStatus.REJECTED);
            batch.setCompletedAt(LocalDateTime.now());
            batch.setTotalRows(outcome.totalRows);
            batch.setValidRows(outcome.validCount);
            batch.setInvalidRows(outcome.invalidCount);
            batch.setDuplicateRows(outcome.duplicateCount);
            List<String> msgs = outcome.rowErrors.stream()
                    .map(e -> "Row " + e.getRowNumber() + ": " + e.getErrorMessage())
                    .toList();
            batch.setValidationSummary(CsvPipelineSupport.buildRejectionSummary("Import rejected. ", msgs));
            importBatchRepository.saveAndFlush(batch);
            auditEventService.recordEvent("IMPORT_BATCH", batch.getId(), "IMPORT_REJECTED",
                    "VALIDATED", "REJECTED", actor, role, null, batch.getValidationSummary(), null);
            return new CsvImportResponse(batch.getId(), batch.getOriginalFileName(),
                    ImportStatus.REJECTED.name(), outcome.totalRows, 0, outcome.invalidCount,
                    "Import rejected. No observations were saved.", msgs);
        }

        int imported = switch (type) {
            case BED_SNAPSHOT_V2 -> persistBedsV2(batch, (List<BedV2Row>) outcome.validRows, actor, role);
            case OXYGEN_DAILY_V1 -> persistOxygen(batch, (List<OxygenObservationService.OxygenObservationCommand>) outcome.validRows, actor, role);
            case MEDICINE_DAILY_V1 -> persistMedicines(batch, (List<MedicineObservationService.MedicineObservationCommand>) outcome.validRows, actor, role);
            case MEDICINE_BATCH_V1 -> persistBatches(batch, (List<BatchRow>) outcome.validRows);
            case BED_SNAPSHOT_V1 -> throw new IllegalStateException("BED_SNAPSHOT_V1 handled by CsvPipelineSupport");
        };

        batch.setStatus(ImportStatus.IMPORTED);
        batch.setCompletedAt(LocalDateTime.now());
        batch.setTotalRows(outcome.totalRows);
        batch.setValidRows(imported);
        batch.setInvalidRows(0);
        batch.setDuplicateRows(0);
        batch.setValidationSummary("Imported " + imported + " " + type + " record(s) — accepted automatically by backend validation.");
        importBatchRepository.saveAndFlush(batch);

        auditEventService.recordEvent("IMPORT_BATCH", batch.getId(), "IMPORTED",
                "VALIDATED", "IMPORTED", actor, role, null, batch.getValidationSummary(),
                "{\"templateType\":\"" + type + "\",\"importedRows\":" + imported + "}");

        return new CsvImportResponse(batch.getId(), batch.getOriginalFileName(),
                ImportStatus.IMPORTED.name(), outcome.totalRows, imported, 0,
                "CSV data imported and accepted automatically by backend validation.", List.of());
    }

    private CsvValidationResponse persistValidationOutcome(
            ImportBatch batch, CsvTemplateType type, Outcome<?> outcome, String actor, String role) {
        if (outcome.totalRows == 0) {
            batch.setStatus(ImportStatus.REJECTED);
            batch.setTotalRows(0);
            batch.setValidRows(0);
            batch.setInvalidRows(0);
            batch.setDuplicateRows(0);
            batch.setValidationSummary("CSV contains no data rows");
            importBatchRepository.saveAndFlush(batch);
            auditEventService.recordEvent("IMPORT_BATCH", batch.getId(), "VALIDATION_REJECTED",
                    "UPLOADED", "REJECTED", actor, role, null, batch.getValidationSummary(), null);
            return new CsvValidationResponse(batch.getId(), batch.getOriginalFileName(),
                    ImportStatus.REJECTED.name(), 0, 0, 0, 0,
                    batch.getValidationSummary(), List.of(), List.of());
        }

        batch.setTotalRows(outcome.totalRows);
        batch.setValidRows(outcome.validCount);
        batch.setInvalidRows(outcome.invalidCount);
        batch.setDuplicateRows(outcome.duplicateCount);

        if (outcome.rowErrors.isEmpty()) {
            batch.setStatus(ImportStatus.VALIDATED);
            batch.setValidationSummary("Validation passed for " + type + " (" + outcome.validCount + " valid row(s)).");
        } else {
            batch.setStatus(ImportStatus.REJECTED);
            List<String> msgs = outcome.rowErrors.stream()
                    .map(e -> "Row " + e.getRowNumber() + ": " + e.getErrorMessage())
                    .toList();
            batch.setValidationSummary(CsvPipelineSupport.buildRejectionSummary("Validation rejected. ", msgs));
        }
        importBatchRepository.saveAndFlush(batch);

        auditEventService.recordEvent("IMPORT_BATCH", batch.getId(),
                outcome.rowErrors.isEmpty() ? "VALIDATED" : "VALIDATION_REJECTED",
                "VALIDATING", batch.getStatus().name(), actor, role, null, batch.getValidationSummary(),
                "{\"templateType\":\"" + type + "\"}");

        return new CsvValidationResponse(
                batch.getId(), batch.getOriginalFileName(), batch.getStatus().name(),
                outcome.totalRows, outcome.validCount, outcome.invalidCount, outcome.duplicateCount,
                batch.getValidationSummary(), outcome.rowErrors, outcome.warnings
        );
    }

    private int persistBedsV2(ImportBatch batch, List<BedV2Row> rows, String actor, String role) {
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(batch.getDatasetMode());
        String datasetMode = isSynthetic ? CsvPipelineSupport.SYNTHETIC_EXPERIMENT : ResourceDailySnapshot.GENUINE_HOSPITAL;
        List<ResourceDailySnapshot> savedList = new ArrayList<>(rows.size());
        LocalDateTime now = LocalDateTime.now();
        for (BedV2Row row : rows) {
            ResourceDailySnapshot s = new ResourceDailySnapshot();
            s.setResource(row.resource);
            s.setSnapshotDate(row.date);
            s.setDatasetMode(datasetMode);
            s.setVerificationStatus(ResourceDailySnapshot.APPROVED);
            s.setVerifiedBy(isSynthetic ? CsvPipelineSupport.AUTO_VALIDATED_SYNTHETIC_ACTOR : CsvPipelineSupport.AUTO_VALIDATED_ACTOR);
            s.setVerifiedAt(now);
            s.setVerificationRemarks(isSynthetic
                    ? "Accepted automatically in isolated SYNTHETIC_EXPERIMENT mode"
                    : "Accepted automatically by backend CSV validation");
            if (isSynthetic) {
                s.setProvenanceStatus(ProvenanceStatus.CONFIRMED_SYNTHETIC);
                s.setQuarantined(true);
                s.setProvenanceNotes("Synthetic experiment observation — excluded from genuine hospital operations");
            }
            s.setCensusCutoffTime(row.cutoffTime);
            s.setTotalQuantity(row.total);
            s.setAvailableQuantity(row.available);
            s.setInUseQuantity(row.inUse);
            s.setUnavailableQuantity(row.unavailable);
            s.setAvailabilityStatus(row.availabilityStatus);
            s.setDataReliability(row.reliability);
            s.setDataSource(row.dataSource);
            s.setRemarks(row.remarks);
            s.setImportBatch(batch);
            savedList.add(s);
        }
        bedSnapshotRepository.saveAll(savedList);
        bedSnapshotRepository.flush();
        LocalDate today = LocalDate.now();
        for (ResourceDailySnapshot s : savedList) {
            legacyDqService.assessSnapshot(s.getId());
            dqV2Service.assessBedSnapshot(s);
            if (!isSynthetic && today.equals(s.getSnapshotDate())) {
                ResourceCurrentStatus currentStatus =
                        statusRepository.findByResourceId(s.getResource().getId()).orElse(null);
                if (currentStatus == null) {
                    currentStatus = new ResourceCurrentStatus();
                    currentStatus.setResource(s.getResource());
                }
                currentStatus.setTotalQuantity(s.getTotalQuantity());
                currentStatus.setAvailableQuantity(s.getAvailableQuantity());
                currentStatus.setInUseQuantity(s.getInUseQuantity());
                currentStatus.setUnavailableQuantity(s.getUnavailableQuantity());
                currentStatus.setAvailabilityStatus(s.getAvailabilityStatus());
                currentStatus.setDataReliability(s.getDataReliability());
                currentStatus.setDataSource(s.getDataSource());
                currentStatus.setRemarks(s.getRemarks());
                currentStatus.setSourceSnapshotId(s.getId());
                currentStatus.setAsOfDate(s.getSnapshotDate());
                currentStatus.setVerifiedBy(CsvPipelineSupport.AUTO_VALIDATED_ACTOR);
                statusRepository.saveAndFlush(currentStatus);
            }
            auditEventService.recordEvent("BED_SNAPSHOT", s.getId(),
                    isSynthetic ? "CSV_IMPORTED_SYNTHETIC_ACCEPTED" : "CSV_IMPORTED_ACCEPTED",
                    null, "APPROVED", actor, role, null,
                    isSynthetic ? "Imported in isolated SYNTHETIC_EXPERIMENT mode via BED_SNAPSHOT_V2" : "Imported and accepted automatically via BED_SNAPSHOT_V2",
                    "{\"importBatchId\":" + batch.getId() + ",\"datasetMode\":\"" + datasetMode + "\"}");
        }
        return savedList.size();
    }

    private int persistOxygen(ImportBatch batch, List<OxygenObservationService.OxygenObservationCommand> rows, String actor, String role) {
        for (var cmd : rows) {
            oxygenService.createImportedObservation(cmd, batch, actor, role);
        }
        return rows.size();
    }

    private int persistMedicines(ImportBatch batch, List<MedicineObservationService.MedicineObservationCommand> rows, String actor, String role) {
        for (var cmd : rows) {
            medicineService.createImportedObservation(cmd, batch, actor, role);
        }
        return rows.size();
    }

    private int persistBatches(ImportBatch batch, List<BatchRow> rows) {
        for (BatchRow row : rows) {
            MedicineBatchMovement bm = new MedicineBatchMovement();
            bm.setMedicineObservation(row.parentObs);
            bm.setResource(row.resource);
            bm.setObservationDate(row.date);
            bm.setBatchNumber(row.batchNumber);
            bm.setExpiryDate(row.expiryDate);
            bm.setSupplierName(row.supplierName);
            bm.setMovementType(row.movementType);
            bm.setQuantity(row.quantity);
            bm.setUnitOfMeasurement(row.resource.getUnitOfMeasurement().trim());
            bm.setActualLeadTimeDays(row.actualLeadTimeDays);
            bm.setDataReliability(row.reliability);
            bm.setDataSource(row.dataSource);
            bm.setRemarks(row.remarks);
            bm.setImportBatch(batch);
            bm.setVerificationStatus("APPROVED");
            batchMovementRepository.saveAndFlush(bm);
        }
        return rows.size();
    }

    private Outcome<?> evaluate(CsvTemplateType type, Path csvPath, String datasetMode) {
        var hospital = singleHospitalGuard.requireSingleActiveHospital();
        CsvTemplateRegistry.CsvTemplateSpec spec = CsvTemplateRegistry.getSpec(type);
        try (Reader reader = openUtf8Reader(csvPath);
             CSVParser parser = CSVFormat.DEFAULT.builder()
                     .setHeader().setSkipHeaderRecord(true).setTrim(true).build().parse(reader)) {
            Set<String> headers = new HashSet<>(parser.getHeaderMap().keySet());
            if (!headers.containsAll(spec.requiredHeaders())) {
                Set<String> missing = new HashSet<>(spec.requiredHeaders());
                missing.removeAll(headers);
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "CSV is missing required headers for " + type + ": " + missing);
            }
            List<CSVRecord> records = parser.getRecords();
            if (records.isEmpty()) {
                return Outcome.empty();
            }

            Map<String, Department> depts = new HashMap<>();
            for (Department d : departmentRepository.findByHospitalIdAndActiveTrue(hospital.getId())) {
                if (d.getDepartmentCode() != null) {
                    depts.put(norm(d.getDepartmentCode()), d);
                }
            }
            Map<String, Resource> resources = new HashMap<>();
            for (Resource r : resourceRepository.findByActiveTrue()) {
                if (r.getDepartment() != null && r.getDepartment().getHospital() != null
                        && hospital.getId().equals(r.getDepartment().getHospital().getId())) {
                    resources.put(norm(r.getDepartment().getDepartmentCode()) + "|" + norm(r.getResourceCode()), r);
                }
            }

            return switch (type) {
                case BED_SNAPSHOT_V2 -> evalBedsV2(records, depts, resources, datasetMode);
                case OXYGEN_DAILY_V1 -> evalOxygen(records, depts, resources, datasetMode);
                case MEDICINE_DAILY_V1 -> evalMedicines(records, depts, resources, datasetMode);
                case MEDICINE_BATCH_V1 -> evalBatches(records, depts, resources, datasetMode);
                case BED_SNAPSHOT_V1 -> throw new IllegalStateException("Handled by CsvPipelineSupport");
            };
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not read CSV file");
        }
    }

    private Outcome<BedV2Row> evalBedsV2(List<CSVRecord> records, Map<String, Department> depts, Map<String, Resource> resources, String datasetMode) {
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        List<BedV2Row> valid = new ArrayList<>();
        List<CsvRowValidationError> rowErrors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int dupCount = 0;

        for (CSVRecord rec : records) {
            int rowNum = (int) rec.getRecordNumber() + 1;
            List<String> errs = new ArrayList<>();
            boolean isDup = false;
            String deptCode = req(rec, "departmentCode");
            String resCode = req(rec, "resourceCode");
            LocalDate date = parseDate(req(rec, "snapshotDate"), errs);
            if (date != null && date.isAfter(LocalDate.now())) errs.add("Future dates not allowed");

            Resource resource = resolveResource(deptCode, resCode, AssetClass.BED, depts, resources, errs, isSynthetic);
            String unit = req(rec, "unitOfMeasurement");
            if (resource != null && !unit.equalsIgnoreCase(resource.getUnitOfMeasurement().trim())) {
                errs.add("Unit mismatch; expected " + resource.getUnitOfMeasurement());
            }
            String bedSubtype = req(rec, "bedSubtype");
            if (bedSubtype.isBlank()) {
                errs.add("bedSubtype is required");
            } else if (resource != null) {
                ResourceBedProfile profile = bedProfileRepository.findById(resource.getId()).orElse(null);
                if (profile != null && !bedSubtype.equalsIgnoreCase(profile.getBedSubtype())) {
                    errs.add("bedSubtype does not match registered profile: " + profile.getBedSubtype());
                }
            }
            LocalTime cutoff = parseTime(opt(rec, "censusCutoffTime"), errs);
            Double total = parseNum(req(rec, "totalQuantity"), "totalQuantity", true, errs);
            Double avail = parseNum(req(rec, "availableQuantity"), "availableQuantity", true, errs);
            Double inUse = parseNum(req(rec, "inUseQuantity"), "inUseQuantity", true, errs);
            Double unavail = parseNum(req(rec, "unavailableQuantity"), "unavailableQuantity", true, errs);
            if (total != null && avail != null && inUse != null && unavail != null) {
                if (Math.abs(total - (avail + inUse + unavail)) > ObservationSourceValidator.COUNT_TOLERANCE) {
                    errs.add("totalQuantity must equal available + inUse + unavailable");
                }
            }
            String status = ObservationSourceValidator.normalizeUpper(req(rec, "availabilityStatus"));
            if (!ObservationSourceValidator.isValidBedAvailabilityStatus(status)) errs.add("Invalid availabilityStatus");
            String reliability = ObservationSourceValidator.normalizeUpper(req(rec, "dataReliability"));
            if (!ObservationSourceValidator.isValidReliability(reliability)) errs.add("Invalid dataReliability");
            String source = opt(rec, "dataSource");
            String remarks = opt(rec, "remarks");
            if (!isSynthetic && ObservationSourceValidator.isInvalidOrSyntheticSource(source, remarks)) {
                errs.add("A genuine non-test dataSource is required");
            } else if (isSynthetic && (source == null || source.isBlank())) {
                errs.add("dataSource is required");
            }
            if (resource != null && date != null) {
                String key = resource.getId() + "|" + date;
                if (!seen.add(key)) {
                    errs.add("Duplicate resource and date within CSV");
                    isDup = true;
                } else if (bedSnapshotRepository.existsByResourceIdAndSnapshotDateAndDatasetMode(
                        resource.getId(), date, datasetMode)) {
                    errs.add("Snapshot already exists in database for this date");
                    isDup = true;
                }
            }
            if (errs.isEmpty()) {
                valid.add(new BedV2Row(resource, date, cutoff, total, avail, inUse, unavail, status, reliability, source, remarks));
            } else {
                if (isDup) dupCount++;
                rowErrors.add(new CsvRowValidationError(rowNum, resCode, String.join("; ", errs)));
            }
        }
        return new Outcome<>(records.size(), valid.size(), rowErrors.size(), dupCount, valid, rowErrors, List.of());
    }

    private Outcome<OxygenObservationService.OxygenObservationCommand> evalOxygen(
            List<CSVRecord> records, Map<String, Department> depts, Map<String, Resource> resources, String datasetMode) {
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        List<OxygenObservationService.OxygenObservationCommand> valid = new ArrayList<>();
        List<CsvRowValidationError> rowErrors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int dupCount = 0;

        for (CSVRecord rec : records) {
            int rowNum = (int) rec.getRecordNumber() + 1;
            List<String> errs = new ArrayList<>();
            boolean isDup = false;
            String deptCode = req(rec, "departmentCode");
            String resCode = req(rec, "resourceCode");
            LocalDate date = parseDate(req(rec, "observationDate"), errs);
            Resource resource = resolveResource(deptCode, resCode, AssetClass.OXYGEN, depts, resources, errs, isSynthetic);
            ResourceOxygenProfile profile = resource == null ? null : oxygenProfileRepository.findById(resource.getId()).orElse(null);

            String assetTypeRaw = req(rec, "oxygenAssetType");
            if (profile != null && !assetTypeRaw.equalsIgnoreCase(profile.getOxygenAssetType().name())) {
                errs.add("oxygenAssetType does not match registered profile: " + profile.getOxygenAssetType());
            }
            String cylCode = opt(rec, "cylinderSizeCode");
            if (profile != null && profile.getCylinderSizeCode() != null && cylCode != null
                    && !cylCode.equalsIgnoreCase(profile.getCylinderSizeCode())) {
                errs.add("cylinderSizeCode does not match registered profile: " + profile.getCylinderSizeCode());
            }

            Double emptyCylD = parseOptNum(opt(rec, "emptyCylindersOnHand"), "emptyCylindersOnHand", errs);
            Integer emptyCyl = emptyCylD == null ? null : (int) Math.rint(emptyCylD);
            var cmd = new OxygenObservationService.OxygenObservationCommand(
                    resource == null ? null : resource.getId(),
                    date,
                    req(rec, "unitOfMeasurement"),
                    parseOptNum(opt(rec, "openingStock"), "openingStock", errs),
                    parseOptNum(opt(rec, "replenishmentReceived"), "replenishmentReceived", errs),
                    parseOptNum(opt(rec, "consumptionQuantity"), "consumptionQuantity", errs),
                    parseOptNum(opt(rec, "demandQuantity"), "demandQuantity", errs),
                    parseOptNum(opt(rec, "unmetDemandQuantity"), "unmetDemandQuantity", errs),
                    parseOptNum(opt(rec, "lossQuantity"), "lossQuantity", errs),
                    parseOptNum(opt(rec, "auditAdjustmentSigned"), "auditAdjustmentSigned", errs),
                    parseOptNum(opt(rec, "closingStock"), "closingStock", errs),
                    emptyCyl,
                    opt(rec, "flowUnit"),
                    parseOptNum(opt(rec, "avgFlowRate"), "avgFlowRate", errs),
                    parseOptNum(opt(rec, "peakFlowRate"), "peakFlowRate", errs),
                    parseOptNum(opt(rec, "uptimeHours"), "uptimeHours", errs),
                    parseOptNum(opt(rec, "supplierOrderPlacedQty"), "supplierOrderPlacedQty", errs),
                    optDate(opt(rec, "expectedDeliveryDate"), errs),
                    parseOptNum(opt(rec, "actualLeadTimeDays"), "actualLeadTimeDays", errs),
                    req(rec, "dataReliability"),
                    opt(rec, "dataSource"),
                    opt(rec, "remarks")
            );
            if (resource != null) {
                errs.addAll(oxygenService.validateCommand(cmd, resource, profile, isSynthetic));
            }
            if (resource != null && date != null) {
                String key = resource.getId() + "|" + date;
                if (!seen.add(key)) {
                    errs.add("Duplicate oxygen resource and date within CSV");
                    isDup = true;
                } else if (oxygenRepository.existsByResourceIdAndObservationDateAndDatasetMode(
                        resource.getId(), date, datasetMode)) {
                    errs.add("Oxygen observation already exists in database for this date");
                    isDup = true;
                }
            }
            if (errs.isEmpty()) {
                valid.add(cmd);
            } else {
                if (isDup) dupCount++;
                rowErrors.add(new CsvRowValidationError(rowNum, resCode, String.join("; ", errs)));
            }
        }
        return new Outcome<>(records.size(), valid.size(), rowErrors.size(), dupCount, valid, rowErrors, List.of());
    }

    private Outcome<MedicineObservationService.MedicineObservationCommand> evalMedicines(
            List<CSVRecord> records, Map<String, Department> depts, Map<String, Resource> resources, String datasetMode) {
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        List<MedicineObservationService.MedicineObservationCommand> valid = new ArrayList<>();
        List<CsvRowValidationError> rowErrors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int dupCount = 0;

        for (CSVRecord rec : records) {
            int rowNum = (int) rec.getRecordNumber() + 1;
            List<String> errs = new ArrayList<>();
            boolean isDup = false;
            String deptCode = req(rec, "departmentCode");
            String resCode = req(rec, "resourceCode");
            LocalDate date = parseDate(req(rec, "observationDate"), errs);
            Resource resource = resolveResource(deptCode, resCode, AssetClass.MEDICINE, depts, resources, errs, isSynthetic);
            ResourceMedicineProfile profile = resource == null ? null : medicineProfileRepository.findById(resource.getId()).orElse(null);

            if (profile != null) {
                if (!req(rec, "medicineCode").equalsIgnoreCase(profile.getMedicineCode())) {
                    errs.add("medicineCode does not match registered profile: " + profile.getMedicineCode());
                }
                if (!req(rec, "strength").equalsIgnoreCase(profile.getStrength())) {
                    errs.add("strength does not match registered profile: " + profile.getStrength());
                }
                if (!req(rec, "formulation").equalsIgnoreCase(profile.getFormulation())) {
                    errs.add("formulation does not match registered profile: " + profile.getFormulation());
                }
            }
            Boolean stockout = parseBool(req(rec, "stockoutFlag"), errs);
            var cmd = new MedicineObservationService.MedicineObservationCommand(
                    resource == null ? null : resource.getId(),
                    date,
                    req(rec, "unitOfMeasurement"),
                    parseOptNum(opt(rec, "openingStock"), "openingStock", errs),
                    parseOptNum(opt(rec, "replenishmentReceived"), "replenishmentReceived", errs),
                    parseOptNum(opt(rec, "quantityIssuedDispensed"), "quantityIssuedDispensed", errs),
                    parseOptNum(opt(rec, "consumptionQuantity"), "consumptionQuantity", errs),
                    parseOptNum(opt(rec, "demandQuantity"), "demandQuantity", errs),
                    parseOptNum(opt(rec, "unmetDemandQuantity"), "unmetDemandQuantity", errs),
                    parseOptNum(opt(rec, "returnToStockQuantity"), "returnToStockQuantity", errs),
                    parseOptNum(opt(rec, "expiredQuantity"), "expiredQuantity", errs),
                    parseOptNum(opt(rec, "writeOffDamagedQuantity"), "writeOffDamagedQuantity", errs),
                    parseOptNum(opt(rec, "auditAdjustmentSigned"), "auditAdjustmentSigned", errs),
                    opt(rec, "adjustmentRemarks"),
                    parseOptNum(opt(rec, "closingStock"), "closingStock", errs),
                    stockout,
                    parseOptNum(opt(rec, "supplierOrderPlacedQty"), "supplierOrderPlacedQty", errs),
                    optDate(opt(rec, "expectedDeliveryDate"), errs),
                    parseOptNum(opt(rec, "actualLeadTimeDays"), "actualLeadTimeDays", errs),
                    opt(rec, "primaryBatchReference"),
                    req(rec, "dataReliability"),
                    opt(rec, "dataSource"),
                    opt(rec, "remarks"),
                    List.of()
            );
            if (resource != null) {
                errs.addAll(medicineService.validateCommand(cmd, resource, profile, isSynthetic));
            }
            if (resource != null && date != null) {
                String key = resource.getId() + "|" + date;
                if (!seen.add(key)) {
                    errs.add("Duplicate medicine SKU and date within CSV");
                    isDup = true;
                } else if (medicineRepository.existsByResourceIdAndObservationDateAndDatasetMode(
                        resource.getId(), date, datasetMode)) {
                    errs.add("Medicine observation already exists in database for this date");
                    isDup = true;
                }
            }
            if (errs.isEmpty()) {
                valid.add(cmd);
            } else {
                if (isDup) dupCount++;
                rowErrors.add(new CsvRowValidationError(rowNum, resCode, String.join("; ", errs)));
            }
        }
        return new Outcome<>(records.size(), valid.size(), rowErrors.size(), dupCount, valid, rowErrors, List.of());
    }

    private Outcome<BatchRow> evalBatches(
            List<CSVRecord> records, Map<String, Department> depts, Map<String, Resource> resources, String datasetMode) {
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        List<BatchRow> valid = new ArrayList<>();
        List<CsvRowValidationError> rowErrors = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int dupCount = 0;

        for (CSVRecord rec : records) {
            int rowNum = (int) rec.getRecordNumber() + 1;
            List<String> errs = new ArrayList<>();
            boolean isDup = false;
            String deptCode = req(rec, "departmentCode");
            String resCode = req(rec, "resourceCode");
            LocalDate date = parseDate(req(rec, "observationDate"), errs);
            Resource resource = resolveResource(deptCode, resCode, AssetClass.MEDICINE, depts, resources, errs, isSynthetic);
            ResourceMedicineProfile profile = resource == null ? null : medicineProfileRepository.findById(resource.getId()).orElse(null);
            if (profile != null && !req(rec, "medicineCode").equalsIgnoreCase(profile.getMedicineCode())) {
                errs.add("medicineCode does not match registered profile: " + profile.getMedicineCode());
            }
            String unit = req(rec, "unitOfMeasurement");
            if (resource != null && !unit.equalsIgnoreCase(resource.getUnitOfMeasurement().trim())) {
                errs.add("Unit mismatch; expected " + resource.getUnitOfMeasurement());
            }
            String batchNum = req(rec, "batchNumber");
            if (batchNum.isBlank()) errs.add("batchNumber is required");
            MedicineMovementType movementType = null;
            try {
                movementType = MedicineMovementType.valueOf(ObservationSourceValidator.normalizeUpper(req(rec, "movementType")));
            } catch (Exception e) {
                errs.add("Invalid movementType");
            }
            Double qty = parseNum(req(rec, "quantity"), "quantity", true, errs);
            String reliability = ObservationSourceValidator.normalizeUpper(req(rec, "dataReliability"));
            if (!ObservationSourceValidator.isValidReliability(reliability)) errs.add("Invalid dataReliability");
            String source = opt(rec, "dataSource");
            String remarks = opt(rec, "remarks");
            if (!isSynthetic && ObservationSourceValidator.isInvalidOrSyntheticSource(source, remarks)) {
                errs.add("A genuine non-test dataSource is required");
            } else if (isSynthetic && (source == null || source.isBlank())) {
                errs.add("dataSource is required");
            }
            MedicineDailyObservation parent = null;
            if (resource != null && date != null && movementType != null && !batchNum.isBlank()) {
                parent = medicineRepository.findByResourceIdAndObservationDateAndDatasetMode(
                        resource.getId(), date, datasetMode).orElse(null);
                String key = resource.getId() + "|" + date + "|" + norm(batchNum) + "|" + movementType;
                if (!seen.add(key)) {
                    errs.add("Duplicate batch movement in CSV");
                    isDup = true;
                } else if (batchMovementRepository.existsByResourceIdAndObservationDateAndBatchNumberAndMovementType(
                        resource.getId(), date, batchNum, movementType)) {
                    errs.add("Batch movement already exists in database");
                    isDup = true;
                }
            }
            LocalDate expiryDate = optDate(opt(rec, "expiryDate"), errs);
            Double leadTimeDays = parseOptNum(opt(rec, "actualLeadTimeDays"), "actualLeadTimeDays", errs);
            if (leadTimeDays != null && !ObservationSourceValidator.isFiniteNonNegative(leadTimeDays)) {
                errs.add("actualLeadTimeDays cannot be negative");
            }
            String supplierName = opt(rec, "supplierName");
            if (errs.isEmpty()) {
                valid.add(new BatchRow(parent, resource, date, batchNum, expiryDate,
                        supplierName, movementType, qty, leadTimeDays,
                        reliability, source, remarks));
            } else {
                if (isDup) dupCount++;
                rowErrors.add(new CsvRowValidationError(rowNum, resCode, String.join("; ", errs)));
            }
        }
        return new Outcome<>(records.size(), valid.size(), rowErrors.size(), dupCount, valid, rowErrors, List.of());
    }

    private Resource resolveResource(
            String deptCode, String resCode, AssetClass expectedClass,
            Map<String, Department> depts, Map<String, Resource> resources, List<String> errs, boolean isSynthetic) {
        if (deptCode.isBlank()) errs.add("departmentCode is required");
        if (resCode.isBlank()) errs.add("resourceCode is required");
        if (deptCode.isBlank() || resCode.isBlank()) return null;
        if (!depts.containsKey(norm(deptCode))) {
            errs.add("Active department not found in partner hospital: " + deptCode);
            return null;
        }
        Resource r = resources.get(norm(deptCode) + "|" + norm(resCode));
        if (r == null) {
            errs.add("Active resource not found: " + resCode);
            return null;
        }
        if (r.getAssetClass() != expectedClass) {
            errs.add("Resource asset class mismatch; expected " + expectedClass + ", found " + r.getAssetClass());
            return null;
        }
        if (isSynthetic) {
            if (r.getProvenanceStatus() != ProvenanceStatus.CONFIRMED_SYNTHETIC) {
                errs.add("SYNTHETIC_EXPERIMENT requires a resource with CONFIRMED_SYNTHETIC provenance: " + resCode);
                return null;
            }
        } else if (Boolean.TRUE.equals(r.getQuarantined())
                || r.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || r.getProvenanceStatus() == ProvenanceStatus.UNKNOWN_PROVENANCE) {
            errs.add("Resource is quarantined / ineligible for genuine operational CSV import: " + resCode);
            return null;
        }
        return r;
    }

    private Reader openUtf8Reader(Path csvPath) throws IOException {
        BufferedReader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8);
        reader.mark(1);
        if (reader.read() != '\uFEFF') reader.reset();
        return reader;
    }

    private LocalDate parseDate(String raw, List<String> errs) {
        if (raw.isBlank() || !ISO_DATE.matcher(raw).matches()) {
            errs.add("Date must use yyyy-MM-dd format");
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            errs.add("Invalid ISO date: " + raw);
            return null;
        }
    }

    private LocalDate optDate(String raw, List<String> errs) {
        if (raw == null || raw.isBlank()) return null;
        return parseDate(raw, errs);
    }

    private LocalTime parseTime(String raw, List<String> errs) {
        if (raw == null || raw.isBlank()) return null;
        if (!TIME_HHMM.matcher(raw).matches()) {
            errs.add("censusCutoffTime must use HH:mm or HH:mm:ss");
            return null;
        }
        try {
            return LocalTime.parse(raw);
        } catch (DateTimeParseException e) {
            errs.add("Invalid time: " + raw);
            return null;
        }
    }

    private Double parseNum(String raw, String field, boolean nonNeg, List<String> errs) {
        if (raw == null || raw.isBlank()) {
            errs.add(field + " is required");
            return null;
        }
        try {
            double v = Double.parseDouble(raw);
            if (!Double.isFinite(v) || (nonNeg && v < 0)) {
                errs.add(field + " must be a finite " + (nonNeg ? "non-negative " : "") + "number");
                return null;
            }
            return v;
        } catch (NumberFormatException e) {
            errs.add(field + " must be numeric");
            return null;
        }
    }

    private Double parseOptNum(String raw, String field, List<String> errs) {
        if (raw == null || raw.isBlank()) return null;
        return parseNum(raw, field, false, errs);
    }

    private Boolean parseBool(String raw, List<String> errs) {
        if ("true".equalsIgnoreCase(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw)) return Boolean.FALSE;
        errs.add("stockoutFlag must be true or false");
        return null;
    }

    private String req(CSVRecord rec, String col) {
        if (!rec.isMapped(col) || !rec.isSet(col)) return "";
        String v = rec.get(col);
        return v == null ? "" : v.trim();
    }

    private String opt(CSVRecord rec, String col) {
        String v = req(rec, col);
        return v.isBlank() ? null : v;
    }

    private String norm(String v) {
        return v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    }

    private record BedV2Row(Resource resource, LocalDate date, LocalTime cutoffTime,
                            Double total, Double available, Double inUse, Double unavailable,
                            String availabilityStatus, String reliability, String dataSource, String remarks) {}

    private record BatchRow(MedicineDailyObservation parentObs, Resource resource, LocalDate date,
                            String batchNumber, LocalDate expiryDate, String supplierName,
                            MedicineMovementType movementType, Double quantity, Double actualLeadTimeDays,
                            String reliability, String dataSource, String remarks) {}

    private record Outcome<T>(int totalRows, int validCount, int invalidCount, int duplicateCount,
                              List<T> validRows, List<CsvRowValidationError> rowErrors, List<String> warnings) {
        static Outcome<Object> empty() {
            return new Outcome<>(0, 0, 0, 0, List.of(), List.of(), List.of());
        }
    }
}
