package resourcesync.backend.service;

import resourcesync.backend.dto.response.CsvImportResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.ResourceCurrentStatus;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.repository.ResourceCurrentStatusRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceRepository;
import resourcesync.backend.util.SecurityActorUtil;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class CsvImportService {

    private final ImportBatchRepository importBatchRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository snapshotRepository;
    private final ResourceCurrentStatusRepository statusRepository;
    private final DataQualityAssessmentService dataQualityAssessmentService;
    private final AssetDqV2Service assetDqV2Service;
    private final CsvFileStorageService csvFileStorageService;
    private final MultiAssetCsvService multiAssetCsvService;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;
    private final TransactionTemplate importTransactionTemplate;
    private final TransactionTemplate failureStatusTransactionTemplate;

    public CsvImportService(
            ImportBatchRepository importBatchRepository,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository snapshotRepository,
            ResourceCurrentStatusRepository statusRepository,
            DataQualityAssessmentService dataQualityAssessmentService,
            AssetDqV2Service assetDqV2Service,
            CsvFileStorageService csvFileStorageService,
            MultiAssetCsvService multiAssetCsvService,
            SingleHospitalGuard singleHospitalGuard,
            AuditEventService auditEventService,
            PlatformTransactionManager transactionManager
    ) {
        this.importBatchRepository = importBatchRepository;
        this.departmentRepository = departmentRepository;
        this.resourceRepository = resourceRepository;
        this.snapshotRepository = snapshotRepository;
        this.statusRepository = statusRepository;
        this.dataQualityAssessmentService = dataQualityAssessmentService;
        this.assetDqV2Service = assetDqV2Service;
        this.csvFileStorageService = csvFileStorageService;
        this.multiAssetCsvService = multiAssetCsvService;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
        this.importTransactionTemplate =
                new TransactionTemplate(transactionManager);
        this.failureStatusTransactionTemplate =
                new TransactionTemplate(transactionManager);
        this.failureStatusTransactionTemplate.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    public CsvImportResponse importCsv(Long batchId) {
        AtomicBoolean canMarkFailed = new AtomicBoolean(false);

        try {
            return importTransactionTemplate.execute(
                    status -> executeImport(batchId, canMarkFailed)
            );
        } catch (ResponseStatusException exception) {
            if (canMarkFailed.get()) {
                persistFailedStatus(
                        batchId,
                        CsvPipelineSupport.sanitizeFailureSummary(
                                "CSV import failed: ",
                                exception
                        )
                );
            }
            throw exception;
        } catch (Exception exception) {
            if (canMarkFailed.get()) {
                persistFailedStatus(
                        batchId,
                        "CSV import failed. The database transaction was rolled back."
                );
            }
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "CSV import failed. The database transaction was rolled back."
            );
        }
    }

    private CsvImportResponse executeImport(
            Long batchId,
            AtomicBoolean canMarkFailed
    ) {
        // Acquire PostgreSQL advisory lock before batch lock whenever no
        // genuine initial batch has been committed yet, so concurrent initial
        // imports serialize deterministically without cross-lock deadlocks.
        boolean previousImportExists =
                importBatchRepository.existsByDatasetModeAndStatus(
                        CsvPipelineSupport.GENUINE_HOSPITAL,
                        ImportStatus.IMPORTED
                );

        if (!previousImportExists) {
            importBatchRepository.acquireAdvisoryTransactionLock(
                    CsvPipelineSupport.INITIAL_GENUINE_IMPORT_LOCK_KEY
            );
            previousImportExists =
                    importBatchRepository.existsByDatasetModeAndStatus(
                            CsvPipelineSupport.GENUINE_HOSPITAL,
                            ImportStatus.IMPORTED
                    );
        }

        ImportBatch batch = importBatchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Import batch not found"
                ));

        if (batch.getStatus() != ImportStatus.VALIDATED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only validated CSV batches can be imported. Current status: "
                            + batch.getStatus()
            );
        }

        canMarkFailed.set(true);

        String datasetMode = CsvPipelineSupport.normalizeGenuineDatasetMode(
                batch.getDatasetMode(),
                "Only GENUINE_HOSPITAL or SYNTHETIC_EXPERIMENT imports are permitted"
        );
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        if (isSynthetic) {
            SecurityActorUtil.Actor roleCheckActor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
            String r = roleCheckActor.role() == null ? "" : roleCheckActor.role().trim().toUpperCase();
            if (!"ADMIN".equals(r) && !"MANAGER".equals(r)) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Only ADMIN or MANAGER may import SYNTHETIC_EXPERIMENT datasets"
                );
            }
        }

        Path csvPath = csvFileStorageService.verifyStoredCsvFile(
                batch.getStoragePath(),
                batch.getSha256Checksum()
        );

        singleHospitalGuard.requireSingleActiveHospital();

        if (batch.getTemplateType() != null
                && batch.getTemplateType() != CsvTemplateType.BED_SNAPSHOT_V1) {
            SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
            return multiAssetCsvService.importCsv(batch, csvPath, actor.username(), actor.role());
        }

        CsvPipelineSupport.CsvEvaluation evaluation;
        try {
            evaluation = CsvPipelineSupport.parseAndEvaluate(
                    csvPath,
                    datasetMode,
                    departmentRepository,
                    resourceRepository,
                    snapshotRepository
            );
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not read the uploaded CSV for import"
            );
        }

        if (evaluation.totalRows() == 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CSV contains no data rows"
            );
        }

        List<String> errors = new ArrayList<>(evaluation.importErrorMessages());

        if (!previousImportExists
                && evaluation.validCoveredDays()
                        < CsvPipelineSupport.INITIAL_MINIMUM_DAYS) {
            String coverageMessage =
                    "Initial historical upload must cover at least "
                            + CsvPipelineSupport.INITIAL_MINIMUM_DAYS
                            + " calendar days of valid observations. Found "
                            + evaluation.validCoveredDays() + " days.";
            if (errors.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        coverageMessage
                );
            }
            errors.add(coverageMessage);
        }

        if (!errors.isEmpty()) {
            batch.setStatus(ImportStatus.REJECTED);
            batch.setCompletedAt(LocalDateTime.now());
            batch.setTotalRows(evaluation.totalRows());
            batch.setValidRows(evaluation.validRows());
            batch.setInvalidRows(evaluation.invalidRows());
            batch.setDuplicateRows(evaluation.duplicateRows());
            batch.setValidationSummary(
                    CsvPipelineSupport.buildRejectionSummary(
                            "Import rejected. ",
                            errors
                    )
            );

            importBatchRepository.saveAndFlush(batch);

            return new CsvImportResponse(
                    batch.getId(),
                    batch.getOriginalFileName(),
                    ImportStatus.REJECTED.name(),
                    evaluation.totalRows(),
                    0,
                    evaluation.invalidRows(),
                    "Import rejected. No snapshots were saved.",
                    errors
            );
        }

        List<ResourceDailySnapshot> snapshots = new ArrayList<>(
                evaluation.validParsedRows().size()
        );
        for (CsvPipelineSupport.ParsedRow row : evaluation.validParsedRows()) {
            ResourceDailySnapshot snapshot =
                    CsvPipelineSupport.toAcceptedSnapshot(row, datasetMode);
            snapshot.setImportBatch(batch);
            snapshots.add(snapshot);
        }

        snapshotRepository.saveAll(snapshots);
        snapshotRepository.flush();

        SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
        LocalDate today = LocalDate.now();
        for (ResourceDailySnapshot snapshot : snapshots) {
            dataQualityAssessmentService.assessSnapshot(snapshot.getId());
            assetDqV2Service.assessBedSnapshot(snapshot);
            if (!isSynthetic && today.equals(snapshot.getSnapshotDate())) {
                ResourceCurrentStatus currentStatus =
                        statusRepository.findByResourceId(snapshot.getResource().getId()).orElse(null);
                if (currentStatus == null) {
                    currentStatus = new ResourceCurrentStatus();
                    currentStatus.setResource(snapshot.getResource());
                }
                currentStatus.setTotalQuantity(snapshot.getTotalQuantity());
                currentStatus.setAvailableQuantity(snapshot.getAvailableQuantity());
                currentStatus.setInUseQuantity(snapshot.getInUseQuantity());
                currentStatus.setUnavailableQuantity(snapshot.getUnavailableQuantity());
                currentStatus.setAvailabilityStatus(snapshot.getAvailabilityStatus());
                currentStatus.setDataReliability(snapshot.getDataReliability());
                currentStatus.setDataSource(snapshot.getDataSource());
                currentStatus.setRemarks(snapshot.getRemarks());
                currentStatus.setSourceSnapshotId(snapshot.getId());
                currentStatus.setAsOfDate(snapshot.getSnapshotDate());
                currentStatus.setVerifiedBy(CsvPipelineSupport.AUTO_VALIDATED_ACTOR);
                statusRepository.saveAndFlush(currentStatus);
            }
            auditEventService.recordEvent(
                    "BED_SNAPSHOT", snapshot.getId(),
                    isSynthetic ? "CSV_IMPORTED_SYNTHETIC_ACCEPTED" : "CSV_IMPORTED_ACCEPTED",
                    null, ResourceDailySnapshot.APPROVED, actor.username(), actor.role(),
                    null,
                    isSynthetic
                            ? "Imported and accepted in isolated SYNTHETIC_EXPERIMENT mode via BED_SNAPSHOT_V1"
                            : "Imported and accepted automatically via BED_SNAPSHOT_V1",
                    "{\"importBatchId\":" + batch.getId() + ",\"datasetMode\":\"" + datasetMode + "\"}"
            );
        }

        batch.setStatus(ImportStatus.IMPORTED);
        batch.setCompletedAt(LocalDateTime.now());
        batch.setTotalRows(evaluation.totalRows());
        batch.setValidRows(snapshots.size());
        batch.setInvalidRows(0);
        batch.setDuplicateRows(0);
        batch.setValidationSummary(
                "CSV imported and accepted automatically across "
                        + evaluation.earliestValidDate() + " to "
                        + evaluation.latestValidDate()
                        + "."
        );

        importBatchRepository.saveAndFlush(batch);

        return new CsvImportResponse(
                batch.getId(),
                batch.getOriginalFileName(),
                batch.getStatus().name(),
                evaluation.totalRows(),
                snapshots.size(),
                0,
                "CSV data imported and accepted automatically by backend validation.",
                List.of()
        );
    }

    private void persistFailedStatus(Long batchId, String summary) {
        failureStatusTransactionTemplate.executeWithoutResult(status -> {
            importBatchRepository.findById(batchId).ifPresent(batch -> {
                batch.setStatus(ImportStatus.FAILED);
                batch.setCompletedAt(LocalDateTime.now());
                batch.setValidationSummary(summary);
                importBatchRepository.saveAndFlush(batch);
            });
        });
    }
}
