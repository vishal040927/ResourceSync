package resourcesync.backend.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import resourcesync.backend.entity.AssetCurrentSummary;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.ProvenanceStatus;
import resourcesync.backend.repository.AssetCurrentSummaryRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;
import resourcesync.backend.repository.ResourceRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OxygenObservationService {

    private static final String AUTO_VALIDATED_ACTOR = "AUTO_BACKEND_VALIDATION";

    public record OxygenObservationCommand(
            Long resourceId,
            LocalDate observationDate,
            String unitOfMeasurement,
            Double openingStock,
            Double replenishmentReceived,
            Double consumptionQuantity,
            Double demandQuantity,
            Double unmetDemandQuantity,
            Double lossQuantity,
            Double auditAdjustmentSigned,
            Double closingStock,
            Integer emptyCylindersOnHand,
            String flowUnit,
            Double avgFlowRate,
            Double peakFlowRate,
            Double uptimeHours,
            Double supplierOrderPlacedQty,
            LocalDate expectedDeliveryDate,
            Double actualLeadTimeDays,
            String dataReliability,
            String dataSource,
            String remarks
    ) {
    }

    private final OxygenDailyObservationRepository observationRepository;
    private final ResourceRepository resourceRepository;
    private final ResourceOxygenProfileRepository profileRepository;
    private final AssetCurrentSummaryRepository assetSummaryRepository;
    private final SingleHospitalGuard singleHospitalGuard;
    private final AssetDqV2Service dqV2Service;
    private final AuditEventService auditEventService;

    public OxygenObservationService(
            OxygenDailyObservationRepository observationRepository,
            ResourceRepository resourceRepository,
            ResourceOxygenProfileRepository profileRepository,
            AssetCurrentSummaryRepository assetSummaryRepository,
            SingleHospitalGuard singleHospitalGuard,
            AssetDqV2Service dqV2Service,
            AuditEventService auditEventService
    ) {
        this.observationRepository = observationRepository;
        this.resourceRepository = resourceRepository;
        this.profileRepository = profileRepository;
        this.assetSummaryRepository = assetSummaryRepository;
        this.singleHospitalGuard = singleHospitalGuard;
        this.dqV2Service = dqV2Service;
        this.auditEventService = auditEventService;
    }

    @Transactional
    public OxygenDailyObservation createManualObservation(
            OxygenObservationCommand cmd,
            String actorUsername,
            String actorRole
    ) {
        OxygenDailyObservation saved = createPendingInternal(cmd, null, OxygenDailyObservation.GENUINE_HOSPITAL, actorUsername, actorRole, "AUTO_VALIDATED_ACCEPTED");
        return saved;
    }

    @Transactional
    public OxygenDailyObservation createImportedObservation(
            OxygenObservationCommand cmd,
            ImportBatch batch,
            String actorUsername,
            String actorRole
    ) {
        String mode = batch != null && CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(batch.getDatasetMode())
                ? CsvPipelineSupport.SYNTHETIC_EXPERIMENT
                : OxygenDailyObservation.GENUINE_HOSPITAL;
        String action = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equals(mode)
                ? "CSV_IMPORTED_SYNTHETIC_ACCEPTED"
                : "CSV_IMPORTED_ACCEPTED";
        return createPendingInternal(cmd, batch, mode, actorUsername, actorRole, action);
    }

    public List<String> validateCommand(OxygenObservationCommand cmd, Resource resource, ResourceOxygenProfile profile) {
        return validateCommand(cmd, resource, profile, false);
    }

    public List<String> validateCommand(OxygenObservationCommand cmd, Resource resource, ResourceOxygenProfile profile, boolean syntheticExperiment) {
        List<String> errors = new java.util.ArrayList<>();
        if (cmd.observationDate() == null) {
            errors.add("Observation date is required");
        } else if (cmd.observationDate().isAfter(LocalDate.now())) {
            errors.add("Future observation dates are not allowed");
        }
        if (resource.getAssetClass() != AssetClass.OXYGEN) {
            errors.add("Resource is not classified as OXYGEN");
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
        if (cmd.expectedDeliveryDate() != null && cmd.observationDate() != null
                && cmd.expectedDeliveryDate().isBefore(cmd.observationDate())) {
            errors.add("expectedDeliveryDate cannot be before observationDate");
        }
        if (cmd.actualLeadTimeDays() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.actualLeadTimeDays())) {
            errors.add("actualLeadTimeDays must be non-negative");
        }
        if (cmd.supplierOrderPlacedQty() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.supplierOrderPlacedQty())) {
            errors.add("supplierOrderPlacedQty must be non-negative");
        }

        if (profile == null) {
            errors.add("Oxygen asset profile must be configured before recording observations");
            return errors;
        }

        if (profile.getOxygenAssetType().isStockBearing()) {
            if (cmd.openingStock() == null || cmd.replenishmentReceived() == null
                    || cmd.consumptionQuantity() == null || cmd.closingStock() == null) {
                errors.add("Stock-bearing oxygen assets require openingStock, replenishmentReceived, consumptionQuantity, and closingStock");
            } else {
                if (!ObservationSourceValidator.isFiniteNonNegative(cmd.openingStock())
                        || !ObservationSourceValidator.isFiniteNonNegative(cmd.replenishmentReceived())
                        || !ObservationSourceValidator.isFiniteNonNegative(cmd.consumptionQuantity())
                        || !ObservationSourceValidator.isFiniteNonNegative(cmd.closingStock())) {
                    errors.add("Oxygen stock quantities must be finite non-negative numbers");
                } else {
                    double loss = cmd.lossQuantity() == null ? 0.0 : cmd.lossQuantity();
                    double adj = cmd.auditAdjustmentSigned() == null ? 0.0 : cmd.auditAdjustmentSigned();
                    if (cmd.lossQuantity() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.lossQuantity())) {
                        errors.add("lossQuantity must be non-negative");
                    }
                    if (cmd.auditAdjustmentSigned() != null && !Double.isFinite(cmd.auditAdjustmentSigned())) {
                        errors.add("auditAdjustmentSigned must be finite");
                    }
                    if (cmd.auditAdjustmentSigned() != null && Math.abs(cmd.auditAdjustmentSigned()) > ObservationSourceValidator.VOLUME_TOLERANCE
                            && (cmd.remarks() == null || cmd.remarks().isBlank())) {
                        errors.add("remarks are required when auditAdjustmentSigned is non-zero");
                    }
                    double expected = cmd.openingStock() + cmd.replenishmentReceived()
                            - cmd.consumptionQuantity() - loss + adj;
                    if (Math.abs(cmd.closingStock() - expected) > ObservationSourceValidator.VOLUME_TOLERANCE) {
                        errors.add("Oxygen stock reconciliation failed: closingStock must equal openingStock + replenishmentReceived - consumptionQuantity - lossQuantity + auditAdjustmentSigned");
                    }
                }
            }
            if (cmd.demandQuantity() != null && cmd.consumptionQuantity() != null
                    && cmd.demandQuantity() + ObservationSourceValidator.VOLUME_TOLERANCE < cmd.consumptionQuantity()) {
                errors.add("demandQuantity cannot be less than consumptionQuantity");
            }
            if (cmd.unmetDemandQuantity() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.unmetDemandQuantity())) {
                errors.add("unmetDemandQuantity must be non-negative");
            }
            if (cmd.unmetDemandQuantity() != null && cmd.demandQuantity() != null
                    && cmd.unmetDemandQuantity() > cmd.demandQuantity() + ObservationSourceValidator.VOLUME_TOLERANCE) {
                errors.add("unmetDemandQuantity cannot exceed demandQuantity");
            }
            if (cmd.emptyCylindersOnHand() != null && cmd.emptyCylindersOnHand() < 0) {
                errors.add("emptyCylindersOnHand cannot be negative");
            }
        } else {
            // Flow-based assets: do NOT force opening/closing stock!
            if (cmd.flowUnit() == null || cmd.flowUnit().isBlank()) {
                errors.add("flowUnit is required for flow-based oxygen assets");
            } else if (profile.getFlowUnit() != null && !cmd.flowUnit().trim().equalsIgnoreCase(profile.getFlowUnit().trim())) {
                errors.add("flowUnit does not match configured profile flowUnit: " + profile.getFlowUnit());
            }
            if (cmd.avgFlowRate() == null || !ObservationSourceValidator.isFiniteNonNegative(cmd.avgFlowRate())) {
                errors.add("avgFlowRate is required and must be non-negative for flow-based oxygen assets");
            }
            if (cmd.peakFlowRate() != null && !ObservationSourceValidator.isFiniteNonNegative(cmd.peakFlowRate())) {
                errors.add("peakFlowRate must be non-negative");
            }
            if (cmd.peakFlowRate() != null && cmd.avgFlowRate() != null
                    && cmd.peakFlowRate() + ObservationSourceValidator.VOLUME_TOLERANCE < cmd.avgFlowRate()) {
                errors.add("peakFlowRate cannot be less than avgFlowRate");
            }
            if (cmd.uptimeHours() == null || !Double.isFinite(cmd.uptimeHours())
                    || cmd.uptimeHours() < 0 || cmd.uptimeHours() > 24) {
                errors.add("uptimeHours is required and must be between 0 and 24 for flow-based oxygen assets");
            }
        }
        return errors;
    }

    private OxygenDailyObservation createPendingInternal(
            OxygenObservationCommand cmd,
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
        ResourceOxygenProfile profile = profileRepository.findById(resource.getId()).orElse(null);

        List<String> errors = validateCommand(cmd, resource, profile, isSynthetic);
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        }

        if (observationRepository.existsByResourceIdAndObservationDateAndDatasetMode(
                resource.getId(), cmd.observationDate(), datasetMode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An oxygen observation already exists for this resource on " + cmd.observationDate());
        }

        OxygenDailyObservation obs = new OxygenDailyObservation();
        obs.setResource(resource);
        obs.setObservationDate(cmd.observationDate());
        obs.setDatasetMode(datasetMode);
        obs.setUnitOfMeasurement(resource.getUnitOfMeasurement().trim());
        obs.setOpeningStock(cmd.openingStock());
        obs.setReplenishmentReceived(cmd.replenishmentReceived());
        obs.setConsumptionQuantity(cmd.consumptionQuantity());
        obs.setDemandQuantity(cmd.demandQuantity());
        obs.setUnmetDemandQuantity(cmd.unmetDemandQuantity());
        obs.setLossQuantity(cmd.lossQuantity());
        obs.setAuditAdjustmentSigned(cmd.auditAdjustmentSigned());
        obs.setClosingStock(cmd.closingStock());
        obs.setEmptyCylindersOnHand(cmd.emptyCylindersOnHand());
        obs.setFlowUnit(cmd.flowUnit() == null || cmd.flowUnit().isBlank() ? null : cmd.flowUnit().trim().toLowerCase());
        obs.setAvgFlowRate(cmd.avgFlowRate());
        obs.setPeakFlowRate(cmd.peakFlowRate());
        obs.setUptimeHours(cmd.uptimeHours());
        obs.setSupplierOrderPlacedQty(cmd.supplierOrderPlacedQty());
        obs.setExpectedDeliveryDate(cmd.expectedDeliveryDate());
        obs.setActualLeadTimeDays(cmd.actualLeadTimeDays());
        obs.setDataReliability(ObservationSourceValidator.normalizeUpper(cmd.dataReliability()));
        obs.setDataSource(cmd.dataSource().trim());
        obs.setRemarks(cmd.remarks() == null || cmd.remarks().isBlank() ? null : cmd.remarks().trim());
        obs.setImportBatch(batch);
        obs.setVerificationStatus(OxygenDailyObservation.APPROVED);
        obs.setVerifiedBy(isSynthetic ? "AUTO_BACKEND_VALIDATION_SYNTHETIC" : AUTO_VALIDATED_ACTOR);
        obs.setVerifiedAt(LocalDateTime.now());
        obs.setVerificationRemarks(isSynthetic
                ? "Accepted automatically in isolated SYNTHETIC_EXPERIMENT mode"
                : "Accepted automatically by backend validation");

        OxygenDailyObservation saved = observationRepository.saveAndFlush(obs);
        dqV2Service.assessOxygenObservation(saved);

        if (!isSynthetic && LocalDate.now().equals(saved.getObservationDate())) {
            AssetCurrentSummary summary = assetSummaryRepository.findById(saved.getResource().getId())
                    .orElseGet(AssetCurrentSummary::new);
            summary.setResourceId(saved.getResource().getId());
            summary.setAssetClass(AssetClass.OXYGEN);
            summary.setUnitOfMeasurement(saved.getUnitOfMeasurement());
            summary.setAsOfDate(saved.getObservationDate());
            summary.setSourceObservationId(saved.getId());
            summary.setVerifiedBy(AUTO_VALIDATED_ACTOR);
            summary.setClosingStock(saved.getClosingStock());
            summary.setLatestFlowRate(saved.getAvgFlowRate());
            summary.setFlowUnit(saved.getFlowUnit());
            summary.setUptimeHours(saved.getUptimeHours());
            summary.setStockoutFlag(saved.getClosingStock() != null && saved.getClosingStock() <= 0.0);
            summary.setDataReliability(saved.getDataReliability());
            summary.setDataSource(saved.getDataSource());
            assetSummaryRepository.saveAndFlush(summary);
        }

        auditEventService.recordEvent(
                "OXYGEN_OBSERVATION", saved.getId(), auditAction,
                null, OxygenDailyObservation.APPROVED, actorUsername, actorRole, null,
                "Accepted oxygen observation for " + resource.getResourceCode() + " on " + cmd.observationDate(),
                batch == null ? null : "{\"importBatchId\":" + batch.getId() + "}"
        );
        return saved;
    }

    @Transactional(readOnly = true)
    public List<OxygenDailyObservation> getObservations(Long resourceId, LocalDate startDate, LocalDate endDate, String status) {
        return getObservations(resourceId, startDate, endDate, status, OxygenDailyObservation.GENUINE_HOSPITAL);
    }

    @Transactional(readOnly = true)
    public List<OxygenDailyObservation> getObservations(Long resourceId, LocalDate startDate, LocalDate endDate, String status, String datasetMode) {
        singleHospitalGuard.requireSingleActiveHospital();
        String mode = CsvPipelineSupport.SYNTHETIC_EXPERIMENT.equalsIgnoreCase(datasetMode == null ? "" : datasetMode.trim())
                ? CsvPipelineSupport.SYNTHETIC_EXPERIMENT
                : OxygenDailyObservation.GENUINE_HOSPITAL;
        List<OxygenDailyObservation> base;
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
}
