package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.AssetCurrentSummary;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.MedicineBatchMovement;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceMedicineProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.MedicineMovementType;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.AssetCurrentSummaryRepository;
import resourcesync.backend.repository.MedicineBatchMovementRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.ResourceMedicineProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class MedicineObservationService {

    private static final String AUTO_VALIDATED_ACTOR = "AUTO_BACKEND_VALIDATION";

    public record MedicineBatchMovementCommand(
            String batchNumber,
            LocalDate expiryDate,
            String supplierName,
            MedicineMovementType movementType,
            Double quantity,
            Double actualLeadTimeDays,
            String remarks
    ) {
    }

    public record MedicineObservationCommand(
            Long resourceId,
            LocalDate observationDate,
            String unitOfMeasurement,
            Double openingStock,
            Double replenishmentReceived,
            Double quantityIssuedDispensed,
            Double consumptionQuantity,
            Double demandQuantity,
            Double unmetDemandQuantity,
            Double returnToStockQuantity,
            Double expiredQuantity,
            Double writeOffDamagedQuantity,
            Double auditAdjustmentSigned,
            String adjustmentRemarks,
            Double closingStock,
            Boolean stockoutFlag,
            Double supplierOrderPlacedQty,
            LocalDate expectedDeliveryDate,
            Double actualLeadTimeDays,
            String primaryBatchReference,
            String dataReliability,
            String dataSource,
            String remarks,
            List<MedicineBatchMovementCommand> batchMovements
    ) {
    }

    private final MedicineDailyObservationRepository observationRepository;
    private final MedicineBatchMovementRepository batchMovementRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceMedicineProfileRepository profileRepository;
    private final AssetCurrentSummaryRepository assetSummaryRepository;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AssetDqV2Service dqV2Service;
    private final AuditEventService auditEventService;

    public MedicineObservationService(
            MedicineDailyObservationRepository observationRepository,
            MedicineBatchMovementRepository batchMovementRepository,
            ResourceRepository resourceRepository,
            ResourceMedicineProfileRepository profileRepository,
            AssetCurrentSummaryRepository assetSummaryRepository,
            SingleHospitalGuard singleHospitalGuard,
            AssetDqV2Service dqV2Service,
            AuditEventService auditEventService
    ) {
        this.observationRepository = observationRepository;
        this.batchMovementRepository = batchMovementRepository;
        this.resourceRepository = resourceRepository;
        this.profileRepository = profileRepository;
        this.assetSummaryRepository = assetSummaryRepository;
        this.singleHospitalGuard = singleHospitalGuard;
        this.dqV2Service = dqV2Service;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public MedicineDailyObservation createManualObservation(
            MedicineObservationCommand cmd,
            String actorUsername,
            String actorRole
    ) {
        return createPendingInternal(cmd, null, MedicineDailyObservation.GENUINE_HOSPITAL, actorUsername, actorRole, "AUTO_VALIDATED_ACCEPTED");
    }

    @Transactional
    public MedicineDailyObservation createImportedObservation(
            MedicineObservationCommand cmd,
            ImportBatch batch,
            String actorUsername,
            String actorRole
    ) {
        String mode = batch != null && CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(batch.getDatasetMode())
                ? CsvPipelineSupport.SYNTHETIC_EXPERIMENT
                : MedicineDailyObservation.GENUINE_HOSPITAL;
        String action = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(mode)
                ? "CSV_IMPORTED_SYNTHETIC_ACCEPTED"
                : "CSV_IMPORTED_ACCEPTED";
        return createPendingInternal(cmd, batch, mode, actorUsername, actorRole, action);
    }

    public List<String> validateCommand(
            MedicineObservationCommand cmd,
            Resource resource,
            ResourceMedicineProfile profile
    ) {
        return validateCommand(cmd, resource, profile, false);
    }

    public List<String> validateCommand(
            MedicineObservationCommand cmd,
            Resource resource,
            ResourceMedicineProfile profile,
            boolean syntheticExperiment
    ) {
        List<String> errors = new ArrayList<>();
        if (cmd.observationDate() == null) {
            errors.add("Observation date is required");
        } else if (cmd.observationDate().isAfter(LocalDate.now())) {
            errors.add("Future observation dates are not allowed");
        }
        if (resource.getAssetClass() != AssetClass.MEDICINE) {
            errors.add("Resource is not classified as MEDICINE");
        }
        if (profile == null) {
            errors.add("Medicine SKU profile must be configured before recording observations");
        }
        if (cmd.unitOfMeasurement() == null || cmd.unitOfMeasurement().isBlank()) {
            errors.add("Unit of measurement is required");
        } else if (!cmd.unitOfMeasurement().trim().equalsIgnoreCase(resource.getUnitOfMeasurement().trim())) {
            errors.add("Unit does not match resource canonical unit: " + resource.getUnitOfMeasurement());
        }
        if (!syntheticExperiment && ObservationSourceValidator.isInvalidOrSyntheticSource(cmd.dataSource(), cmd.remarks())) {
            errors.add("A genuine non-test dataSource is required");
        } else if (syntheticExperiment && (cmd.dataSource() == null || cmd.dataSource().isBlank())) {
            errors.add("dataSource is required");
        }
        if (!ObservationSourceValidator.isValidReliability(cmd.dataReliability())) {
            errors.add("Invalid dataReliability (CONFIRMED, ESTIMATED, UNKNOWN)");
        }
        if (cmd.openingStock() == null || cmd.replenishmentReceived() == null
                || cmd.quantityIssuedDispensed() == null || cmd.expiredQuantity() == null
                || cmd.writeOffDamagedQuantity() == null || cmd.closingStock() == null
                || cmd.stockoutFlag() == null) {
            errors.add("Mandatory medicine fields missing: openingStock, replenishmentReceived, quantityIssuedDispensed, expiredQuantity, writeOffDamagedQuantity, closingStock, stockoutFlag");
            return errors;
        }
        if (!ObservationSourceValidator.isFiniteNonNegative(cmd.openingStock())
                || !ObservationSourceValidator.isFiniteNonNegative(cmd.replenishmentReceived())
                || !ObservationSourceValidator.isFiniteNonNegative(cmd.quantityIssuedDispensed())
                || !ObservationSourceValidator.isFiniteNonNegative(cmd.expiredQuantity())
                || !ObservationSourceValidator.isFiniteNonNegative(cmd.writeOffDamagedQuantity())
                || !ObservationSourceValidator.isFiniteNonNegative(cmd.closingStock())) {
            errors.add("Mandatory medicine quantities must be finite non-negative numbers");
        }
        if (cmd.returnToStockQuantity() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.returnToStockQuantity())) {
            errors.add("returnToStockQuantity must be non-negative");
        }
        if (cmd.consumptionQuantity() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.consumptionQuantity())) {
            errors.add("consumptionQuantity must be non-negative");
        }
        if (cmd.demandQuantity() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.demandQuantity())) {
            errors.add("demandQuantity must be non-negative");
        }
        if (cmd.unmetDemandQuantity() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.unmetDemandQuantity())) {
            errors.add("unmetDemandQuantity must be non-negative");
        }
        if (cmd.unmetDemandQuantity() != null && cmd.demandQuantity() != null
                && cmd.unmetDemandQuantity() > cmd.demandQuantity() + ObservationSourceValidator.VOLUME_TOLERANCE) {
            errors.add("unmetDemandQuantity cannot exceed demandQuantity");
        }
        if (cmd.auditAdjustmentSigned() != null && !Double.isFinite(cmd.auditAdjustmentSigned())) {
            errors.add("auditAdjustmentSigned must be finite");
        }
        if (cmd.auditAdjustmentSigned() != null
                && Math.abs(cmd.auditAdjustmentSigned()) > ObservationSourceValidator.VOLUME_TOLERANCE
                && (cmd.adjustmentRemarks() == null || cmd.adjustmentRemarks().isBlank())) {
            errors.add("adjustmentRemarks are required when auditAdjustmentSigned is non-zero");
        }
        if (cmd.expectedDeliveryDate() != null && cmd.observationDate() != null
                && cmd.expectedDeliveryDate().isBefore(cmd.observationDate())) {
            errors.add("expectedDeliveryDate cannot be before observationDate");
        }

        double returns = cmd.returnToStockQuantity() == null ? 0.0 : cmd.returnToStockQuantity();
        double adj = cmd.auditAdjustmentSigned() == null ? 0.0 : cmd.auditAdjustmentSigned();
        double expected = cmd.openingStock() + cmd.replenishmentReceived() + returns
                - cmd.quantityIssuedDispensed() - cmd.expiredQuantity()
                - cmd.writeOffDamagedQuantity() + adj;
        if (Math.abs(cmd.closingStock() - expected) > ObservationSourceValidator.VOLUME_TOLERANCE) {
            errors.add("Medicine reconciliation failed: closingStock must equal openingStock + replenishmentReceived + returnToStock - quantityIssuedDispensed - expired - writeOffDamaged + approvedAdjustment");
        }
        if (Boolean.FALSE.equals(cmd.stockoutFlag()) && cmd.closingStock() <= ObservationSourceValidator.COUNT_TOLERANCE) {
            errors.add("stockoutFlag must be true when closingStock is 0");
        }
        return errors;
    }

    private MedicineDailyObservation createPendingInternal(
            MedicineObservationCommand cmd,
            ImportBatch batch,
            String datasetMode,
            String actorUsername,
            String actorRole,
            String auditAction
    ) {
        boolean isSynthetic = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(datasetMode);
        if (cmd.resourceId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resource ID is required");
        }
        Resource resource = resourceRepository.findById(cmd.resourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
        singleHospitalGuard.verifyResourceBelongsToActiveHospital(resource);
        if (!Boolean.TRUE.equals(resource.getActive())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot record observations for an inactive resource");
        }
        if (isSynthetic) {
            if (resource.getProvenanceStatus() != ProvenanceStatus.CONFIRMED_SYNTHETIC) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "SYNTHETIC_EXPERIMENT observations require a resource with CONFIRMED_SYNTHETIC provenance");
            }
        } else if (Boolean.TRUE.equals(resource.getQuarantined())
                || resource.getProvenanceStatus() == ProvenanceStatus.CONFIRMED_SYNTHETIC
                || resource.getProvenanceStatus() == ProvenanceStatus.UNKNOWN_PROVENANCE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot record genuine operational observations for a quarantined resource pending provenance verification");
        }
        ResourceMedicineProfile profile = profileRepository.findById(resource.getId()).orElse(null);

        List<String> errors = validateCommand(cmd, resource, profile, isSynthetic);
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        }

        if (observationRepository.existsByResourceIdAndObservationDateAndDatasetMode(
                resource.getId(), cmd.observationDate(), datasetMode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A medicine observation already exists for this SKU on " + cmd.observationDate());
        }

        MedicineDailyObservation obs = new MedicineDailyObservation();
        obs.setResource(resource);
        obs.setObservationDate(cmd.observationDate());
        obs.setDatasetMode(datasetMode);
        obs.setUnitOfMeasurement(resource.getUnitOfMeasurement().trim());
        obs.setOpeningStock(cmd.openingStock());
        obs.setReplenishmentReceived(cmd.replenishmentReceived());
        obs.setQuantityIssuedDispensed(cmd.quantityIssuedDispensed());
        obs.setConsumptionQuantity(cmd.consumptionQuantity());
        obs.setDemandQuantity(cmd.demandQuantity());
        obs.setUnmetDemandQuantity(cmd.unmetDemandQuantity());
        obs.setReturnToStockQuantity(cmd.returnToStockQuantity());
        obs.setExpiredQuantity(cmd.expiredQuantity());
        obs.setWriteOffDamagedQuantity(cmd.writeOffDamagedQuantity());
        obs.setAuditAdjustmentSigned(cmd.auditAdjustmentSigned());
        obs.setAdjustmentRemarks(blankToNull(cmd.adjustmentRemarks()));
        obs.setClosingStock(cmd.closingStock());
        obs.setStockoutFlag(cmd.stockoutFlag());
        obs.setSupplierOrderPlacedQty(cmd.supplierOrderPlacedQty());
        obs.setExpectedDeliveryDate(cmd.expectedDeliveryDate());
        obs.setActualLeadTimeDays(cmd.actualLeadTimeDays());
        obs.setPrimaryBatchReference(blankToNull(cmd.primaryBatchReference()));
        obs.setDataReliability(ObservationSourceValidator.normalizeUpper(cmd.dataReliability()));
        obs.setDataSource(cmd.dataSource().trim());
        obs.setRemarks(blankToNull(cmd.remarks()));
        obs.setImportBatch(batch);
        obs.setVerificationStatus(MedicineDailyObservation.APPROVED);
        obs.setVerifiedBy(isSynthetic ? "AUTO_BACKEND_VALIDATION_SYNTHETIC" : AUTO_VALIDATED_ACTOR);
        obs.setVerifiedAt(LocalDateTime.now());
        obs.setVerificationRemarks(isSynthetic
                ? "Accepted automatically in isolated SYNTHETIC_EXPERIMENT mode"
                : "Accepted automatically by backend validation");

        MedicineDailyObservation saved = observationRepository.saveAndFlush(obs);

        if (cmd.batchMovements() != null) {
            for (MedicineBatchMovementCommand bm : cmd.batchMovements()) {
                if (bm.batchNumber() == null || bm.batchNumber().isBlank()
                        || bm.movementType() == null
                        || !ObservationSourceValidator.isFiniteNonNegative(bm.quantity())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Each batch movement requires batchNumber, movementType, and non-negative quantity");
                }
                MedicineBatchMovement entity = new MedicineBatchMovement();
                entity.setMedicineObservation(saved);
                entity.setResource(resource);
                entity.setObservationDate(cmd.observationDate());
                entity.setBatchNumber(bm.batchNumber().trim());
                entity.setExpiryDate(bm.expiryDate());
                entity.setSupplierName(blankToNull(bm.supplierName()));
                entity.setMovementType(bm.movementType());
                entity.setQuantity(bm.quantity());
                entity.setUnitOfMeasurement(resource.getUnitOfMeasurement().trim());
                entity.setActualLeadTimeDays(bm.actualLeadTimeDays());
                entity.setDataReliability(saved.getDataReliability());
                entity.setDataSource(saved.getDataSource());
                entity.setRemarks(blankToNull(bm.remarks()));
                entity.setImportBatch(batch);
                entity.setVerificationStatus("APPROVED");
                batchMovementRepository.saveAndFlush(entity);
            }
        }

        dqV2Service.assessMedicineObservation(saved);
        if (!isSynthetic && LocalDate.now().equals(saved.getObservationDate())) {
            AssetCurrentSummary summary = assetSummaryRepository.findById(saved.getResource().getId())
                    .orElseGet(AssetCurrentSummary::new);
            summary.setResourceId(saved.getResource().getId());
            summary.setAssetClass(AssetClass.MEDICINE);
            summary.setUnitOfMeasurement(saved.getUnitOfMeasurement());
            summary.setAsOfDate(saved.getObservationDate());
            summary.setSourceObservationId(saved.getId());
            summary.setVerifiedBy(AUTO_VALIDATED_ACTOR);
            summary.setClosingStock(saved.getClosingStock());
            summary.setLatestFlowRate(null);
            summary.setFlowUnit(null);
            summary.setUptimeHours(null);
            summary.setStockoutFlag(saved.getStockoutFlag());
            summary.setDataReliability(saved.getDataReliability());
            summary.setDataSource(saved.getDataSource());
            assetSummaryRepository.saveAndFlush(summary);
        }

        auditEventService.recordEvent(
                "MEDICINE_OBSERVATION", saved.getId(), auditAction,
                null, MedicineDailyObservation.APPROVED, actorUsername, actorRole, null,
                "Accepted medicine observation for " + resource.getResourceCode() + " on " + cmd.observationDate(),
                batch == null ? null : "{\"importBatchId\":" + batch.getId() + "}"
        );
        return saved;
    }

    @Transactional(readOnly = true)
    public List<MedicineDailyObservation> getObservations(Long resourceId, LocalDate startDate, LocalDate endDate, String status) {
        return getObservations(resourceId, startDate, endDate, status, MedicineDailyObservation.GENUINE_HOSPITAL);
    }

    @Transactional(readOnly = true)
    public List<MedicineDailyObservation> getObservations(Long resourceId, LocalDate startDate, LocalDate endDate, String status, String datasetMode) {
        singleHospitalGuard.requireSingleActiveHospital();
        String mode = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equalsIgnoreCase(datasetMode == null ? "" : datasetMode.trim())
                ? CsvPipelineSupport.SYNTHETIC_EXPERIMENT
                : MedicineDailyObservation.GENUINE_HOSPITAL;
        List<MedicineDailyObservation> base;
        if (resourceId != null && startDate != null && endDate != null) {
            base = observationRepository.findByResourceIdAndDatasetModeAndObservationDateBetweenOrderByObservationDateAsc(
                    resourceId, mode, startDate, endDate);
        } else if (resourceId != null) {
            base = observationRepository.findByResourceIdAndDatasetModeOrderByObservationDateDesc(
                    resourceId, mode);
        } else {
            base = observationRepository.findByDatasetModeOrderByObservationDateDesc(mode);
        }
        return base.stream()
                .filter(o -> startDate == null || !o.getObservationDate().isBefore(startDate))
                .filter(o -> endDate == null || !o.getObservationDate().isAfter(endDate))
                .filter(o -> status == null || status.isBlank() || o.getVerificationStatus().equalsIgnoreCase(status.trim()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MedicineBatchMovement> getBatchesForObservation(Long observationId) {
        return batchMovementRepository.findByMedicineObservationIdOrderByRecordedAtAsc(observationId);
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
