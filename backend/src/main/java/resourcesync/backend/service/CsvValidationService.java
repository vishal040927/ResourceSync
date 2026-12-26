package resourcesync.backend.service;

import resourcesync.backend.dto.response.CsvRowValidationError;
import resourcesync.backend.dto.response.CsvValidationResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.enums.CsvTemplateType;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.DepartmentRepository;
import resourcesync.backend.repository.ImportBatchRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class CsvValidationService {

    private final ImportBatchRepository importBatchRepository;
    private final DepartmentRepository departmentRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceDailySnapshotRepository snapshotRepository;
    private final CsvFileStorageService csvFileStorageService;
    private final MultiAssetCsvService multiAssetCsvService;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AuditEventService auditEventService;
    private final TransactionTemplate validationTransactionTemplate;
    private final TransactionTemplate failureStatusTransactionTemplate;

    public CsvValidationService(
            ImportBatchRepository importBatchRepository,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            ResourceDailySnapshotRepository snapshotRepository,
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
        this.csvFileStorageService = csvFileStorageService;
        this.multiAssetCsvService = multiAssetCsvService;
        this.singleHospitalGuard = singleHospitalGuard;
        this.auditEventService = auditEventService;
        this.validationTransactionTemplate =
                new TransactionTemplate(transactionManager);
        this.failureStatusTransactionTemplate =
                new TransactionTemplate(transactionManager);
        this.failureStatusTransactionTemplate.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    public CsvValidationResponse validateCsv(Long batchId) {
        AtomicBoolean canMarkFailed = new AtomicBoolean(false);

        try {
            return validationTransactionTemplate.execute(
                    status -> executeValidation(batchId, canMarkFailed)
            );
        } catch (ResponseStatusException exception) {
            if (canMarkFailed.get()) {
                persistFailedStatus(
                        batchId,
                        CsvPipelineSupport.sanitizeFailureSummary(
                                "CSV validation failed: ",
                                exception
                        )
                );
            }
            throw exception;
        } catch (Exception exception) {
            if (canMarkFailed.get()) {
                persistFailedStatus(
                        batchId,
                        "CSV validation failed due to an internal processing error."
                );
            }
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not validate the uploaded CSV"
            );
        }
    }

    private CsvValidationResponse executeValidation(
            Long batchId,
            AtomicBoolean canMarkFailed
    ) {
        ImportBatch batch = importBatchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Import batch not found"
                ));

        if (batch.getStatus() == ImportStatus.IMPORTED
                || batch.getStatus() == ImportStatus.VALIDATING
                || batch.getStatus() == ImportStatus.VALIDATED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This batch cannot be validated in its current status"
            );
        }

        canMarkFailed.set(true);

        String datasetMode = CsvPipelineSupport.normalizeGenuineDatasetMode(
                batch.getDatasetMode(),
                "Invalid dataset mode in import batch"
        );

        batch.setStatus(ImportStatus.VALIDATING);

        singleHospitalGuard.requireSingleActiveHospital();

        Path csvPath = csvFileStorageService.verifyStoredCsvFile(
                batch.getStoragePath(),
                batch.getSha256Checksum()
        );

        if (batch.getTemplateType() != null
                && batch.getTemplateType() != CsvTemplateType.BED_SNAPSHOT_V1) {
            SecurityActorUtil.Actor actor = SecurityActorUtil.currentOrFallback("system", "SYSTEM");
            return multiAssetCsvService.validate(batch, csvPath, actor.username(), actor.role());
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
                    "Could not read the uploaded CSV for validation"
            );
        }

        if (evaluation.totalRows() == 0) {
            batch.setStatus(ImportStatus.REJECTED);
            batch.setTotalRows(0);
            batch.setValidRows(0);
            batch.setInvalidRows(0);
            batch.setDuplicateRows(0);
            batch.setValidationSummary("CSV contains no data rows");

            importBatchRepository.saveAndFlush(batch);

            return new CsvValidationResponse(
                    batch.getId(),
                    batch.getOriginalFileName(),
                    batch.getStatus().name(),
                    0, 0, 0, 0,
                    batch.getValidationSummary(),
                    List.of(),
                    List.of()
            );
        }

        List<CsvRowValidationError> errors =
                new ArrayList<>(evaluation.rowErrors());

        boolean previousImportExists =
                importBatchRepository.existsByDatasetModeAndStatus(
                        CsvPipelineSupport.GENUINE_HOSPITAL,
                        ImportStatus.IMPORTED
                );

        if (!previousImportExists
                && evaluation.validCoveredDays()
                        < CsvPipelineSupport.INITIAL_MINIMUM_DAYS) {
            errors.add(new CsvRowValidationError(
                    0,
                    "",
                    "Initial historical upload must cover at least "
                            + CsvPipelineSupport.INITIAL_MINIMUM_DAYS
                            + " calendar days of valid observations. Found "
                            + evaluation.validCoveredDays() + " days."
            ));
        }

        List<String> warnings = evaluation.warnings();
        String summary;

        if (errors.isEmpty()) {
            summary = "CSV validation successful. "
                    + evaluation.validRows() + " valid row(s) across "
                    + evaluation.earliestValidDate() + " to "
                    + evaluation.latestValidDate() + ".";
            batch.setStatus(ImportStatus.VALIDATED);
        } else {
            summary = "CSV validation completed with "
                    + errors.size() + " validation error(s).";
            batch.setStatus(ImportStatus.REJECTED);
        }

        if (!warnings.isEmpty()) {
            summary += " " + warnings.size() + " missing-date warning(s).";
        }

        batch.setTotalRows(evaluation.totalRows());
        batch.setValidRows(evaluation.validRows());
        batch.setInvalidRows(evaluation.invalidRows());
        batch.setDuplicateRows(evaluation.duplicateRows());
        batch.setValidationSummary(summary);

        importBatchRepository.saveAndFlush(batch);

        return new CsvValidationResponse(
                batch.getId(),
                batch.getOriginalFileName(),
                batch.getStatus().name(),
                evaluation.totalRows(),
                evaluation.validRows(),
                evaluation.invalidRows(),
                evaluation.duplicateRows(),
                summary,
                errors,
                warnings
        );
    }

    private void persistFailedStatus(Long batchId, String summary) {
        failureStatusTransactionTemplate.executeWithoutResult(status -> {
            importBatchRepository.findById(batchId).ifPresent(batch -> {
                batch.setStatus(ImportStatus.FAILED);
                batch.setValidationSummary(summary);
                importBatchRepository.saveAndFlush(batch);
            });
        });
    }
}
