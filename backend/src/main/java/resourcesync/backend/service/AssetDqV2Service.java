package resourcesync.backend.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import resourcesync.backend.entity.AssetDqAssessment;
import resourcesync.backend.entity.MedicineDailyObservation;
import resourcesync.backend.entity.OxygenDailyObservation;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.entity.ResourceOxygenProfile;
import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.DataQualityLevel;
import resourcesync.backend.enums.OxygenAssetType;
import resourcesync.backend.repository.AssetDqAssessmentRepository;
import resourcesync.backend.repository.MedicineDailyObservationRepository;
import resourcesync.backend.repository.OxygenDailyObservationRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;
import resourcesync.backend.repository.ResourceOxygenProfileRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Asset-specific DQ-V2 evaluator.
 * Weights: completeness 30%, consistency 30%, reliability 25%, freshness 15%.
 * Separates wall-clock freshness from series continuity gap days.
 * Never penalizes legitimate non-applicable NULLs and never treats NULL as zero.
 */
@Service
public class AssetDqV2Service {

    public static final String ASSESSMENT_VERSION = "DQ-V2";

    private final AssetDqAssessmentRepository dqRepository;
    private final ResourceDailySnapshotRepository bedSnapshotRepository;
    private final OxygenDailyObservationRepository oxygenRepository;
    private final MedicineDailyObservationRepository medicineRepository;
    private final ResourceOxygenProfileRepository oxygenProfileRepository;

    public AssetDqV2Service(
            AssetDqAssessmentRepository dqRepository,
            ResourceDailySnapshotRepository bedSnapshotRepository,
            OxygenDailyObservationRepository oxygenRepository,
            MedicineDailyObservationRepository medicineRepository,
            ResourceOxygenProfileRepository oxygenProfileRepository
    ) {
        this.dqRepository = dqRepository;
        this.bedSnapshotRepository = bedSnapshotRepository;
        this.oxygenRepository = oxygenRepository;
        this.medicineRepository = medicineRepository;
        this.oxygenProfileRepository = oxygenProfileRepository;
    }

    @Transactional
    public AssetDqAssessment assessBedSnapshot(ResourceDailySnapshot snapshot) {
        List<String> missing = new ArrayList<>();
        List<String> issues = new ArrayList<>();

        int mandatoryTotal = 6;
        int present = 0;

        if (snapshot.getTotalQuantity() != null) present++; else missing.add("totalQuantity");
        if (snapshot.getAvailableQuantity() != null) present++; else missing.add("availableQuantity");
        if (snapshot.getInUseQuantity() != null) present++; else missing.add("inUseQuantity");
        if (snapshot.getUnavailableQuantity() != null) present++; else missing.add("unavailableQuantity");
        if (snapshot.getAvailabilityStatus() != null && !snapshot.getAvailabilityStatus().isBlank()) present++;
        else missing.add("availabilityStatus");

        boolean sourceValid = !ObservationSourceValidator.isInvalidOrSyntheticSource(
                snapshot.getDataSource(), snapshot.getRemarks());
        if (snapshot.getDataSource() != null && !snapshot.getDataSource().isBlank()) {
            present++;
            if (!sourceValid) {
                issues.add("Data source is invalid or flagged as synthetic/test");
            }
        } else {
            missing.add("dataSource");
        }

        boolean criticalFailure = !missing.isEmpty() || !sourceValid;
        double completeness = (present * 100.0) / mandatoryTotal;

        double consistency = 100.0;
        if (snapshot.getTotalQuantity() != null
                && snapshot.getAvailableQuantity() != null
                && snapshot.getInUseQuantity() != null
                && snapshot.getUnavailableQuantity() != null) {
            double total = snapshot.getTotalQuantity();
            double avail = snapshot.getAvailableQuantity();
            double inUse = snapshot.getInUseQuantity();
            double unavail = snapshot.getUnavailableQuantity();

            if (!ObservationSourceValidator.isFiniteNonNegative(total)
                    || !ObservationSourceValidator.isFiniteNonNegative(avail)
                    || !ObservationSourceValidator.isFiniteNonNegative(inUse)
                    || !ObservationSourceValidator.isFiniteNonNegative(unavail)) {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Negative or non-finite bed quantity detected");
            } else if (Math.abs(total - (avail + inUse + unavail)) > ObservationSourceValidator.COUNT_TOLERANCE) {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Total beds must equal available + in-use + unavailable");
            } else if (!ObservationSourceValidator.isWholeNumber(total)
                    || !ObservationSourceValidator.isWholeNumber(avail)
                    || !ObservationSourceValidator.isWholeNumber(inUse)
                    || !ObservationSourceValidator.isWholeNumber(unavail)) {
                consistency = 70.0;
                issues.add("Fractional bed count detected");
            }
        } else {
            consistency = 0.0;
            criticalFailure = true;
            issues.add("Missing mandatory bed quantities for reconciliation");
        }

        double reliability = scoreReliability(snapshot.getDataReliability(), issues);
        Integer gapDays = computeSeriesGapDays(
                bedSnapshotRepository.findByResourceIdAndDatasetMode(
                                snapshot.getResource().getId(),
                                ResourceDailySnapshot.GENUINE_HOSPITAL)
                        .stream()
                        .filter(s -> !s.getId().equals(snapshot.getId()))
                        .filter(s -> ResourceDailySnapshot.APPROVED.equals(s.getVerificationStatus()))
                        .map(ResourceDailySnapshot::getSnapshotDate)
                        .toList(),
                snapshot.getSnapshotDate()
        );
        double wallClockFreshness = scoreWallClockFreshness(snapshot.getSnapshotDate());
        if (gapDays != null && gapDays > 1) {
            issues.add("Series gap of " + (gapDays - 1) + " missing calendar day(s) before observation");
        }

        return saveAssessment(
                AssetClass.BED,
                snapshot.getId(),
                snapshot.getResource(),
                completeness,
                consistency,
                reliability,
                wallClockFreshness,
                gapDays,
                missing,
                issues,
                criticalFailure
        );
    }

    @Transactional
    public AssetDqAssessment assessOxygenObservation(OxygenDailyObservation obs) {
        ResourceOxygenProfile profile = oxygenProfileRepository.findById(obs.getResource().getId())
                .orElse(null);
        OxygenAssetType assetType = profile != null ? profile.getOxygenAssetType() : null;
        boolean stockBearing = assetType == null || assetType.isStockBearing();

        List<String> missing = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        int mandatoryTotal = 0;
        int present = 0;

        // Data source always mandatory
        mandatoryTotal++;
        boolean sourceValid = !ObservationSourceValidator.isInvalidOrSyntheticSource(
                obs.getDataSource(), obs.getRemarks());
        if (obs.getDataSource() != null && !obs.getDataSource().isBlank()) {
            present++;
            if (!sourceValid) {
                issues.add("Data source is invalid or flagged as synthetic/test");
            }
        } else {
            missing.add("dataSource");
        }

        boolean criticalFailure = !sourceValid;
        double consistency = 100.0;

        if (stockBearing) {
            mandatoryTotal += 4;
            if (obs.getOpeningStock() != null) present++; else missing.add("openingStock");
            if (obs.getReplenishmentReceived() != null) present++; else missing.add("replenishmentReceived");
            if (obs.getConsumptionQuantity() != null) present++; else missing.add("consumptionQuantity");
            if (obs.getClosingStock() != null) present++; else missing.add("closingStock");

            if (obs.getOpeningStock() != null
                    && obs.getReplenishmentReceived() != null
                    && obs.getConsumptionQuantity() != null
                    && obs.getClosingStock() != null) {
                double loss = obs.getLossQuantity() == null ? 0.0 : obs.getLossQuantity();
                double adj = obs.getAuditAdjustmentSigned() == null ? 0.0 : obs.getAuditAdjustmentSigned();
                double expected = obs.getOpeningStock() + obs.getReplenishmentReceived()
                        - obs.getConsumptionQuantity() - loss + adj;
                if (Math.abs(obs.getClosingStock() - expected) > ObservationSourceValidator.VOLUME_TOLERANCE) {
                    consistency = 0.0;
                    criticalFailure = true;
                    issues.add("Oxygen stock reconciliation failed: closing != opening + replenishment - consumption - loss + adjustment");
                }
            } else {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Missing mandatory oxygen stock-balance fields");
            }

            if (obs.getDemandQuantity() != null && obs.getConsumptionQuantity() != null
                    && obs.getDemandQuantity() + ObservationSourceValidator.VOLUME_TOLERANCE < obs.getConsumptionQuantity()) {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Demand quantity cannot be less than fulfilled consumption");
            }
            if (obs.getUnmetDemandQuantity() != null && obs.getDemandQuantity() != null
                    && obs.getUnmetDemandQuantity() > obs.getDemandQuantity() + ObservationSourceValidator.VOLUME_TOLERANCE) {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Unmet demand cannot exceed total demand");
            }
        } else {
            // Flow-based assets: do NOT require stock fields; legitimate NULL stock is never penalized.
            mandatoryTotal += 3;
            if (obs.getFlowUnit() != null && !obs.getFlowUnit().isBlank()) present++; else missing.add("flowUnit");
            if (obs.getAvgFlowRate() != null) present++; else missing.add("avgFlowRate");
            if (obs.getUptimeHours() != null) present++; else missing.add("uptimeHours");

            if (obs.getAvgFlowRate() == null || obs.getUptimeHours() == null || obs.getFlowUnit() == null) {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Missing mandatory flow-based oxygen metrics");
            } else {
                if (obs.getUptimeHours() < 0 || obs.getUptimeHours() > 24) {
                    consistency = 0.0;
                    criticalFailure = true;
                    issues.add("Uptime hours must be between 0 and 24");
                }
                if (obs.getPeakFlowRate() != null && obs.getPeakFlowRate() + ObservationSourceValidator.VOLUME_TOLERANCE < obs.getAvgFlowRate()) {
                    consistency = 0.0;
                    criticalFailure = true;
                    issues.add("Peak flow rate cannot be less than average flow rate");
                }
                if (profile != null && profile.getRatedFlowCapacity() != null
                        && obs.getPeakFlowRate() != null
                        && obs.getPeakFlowRate() > profile.getRatedFlowCapacity() * 1.05) {
                    consistency = Math.min(consistency, 75.0);
                    issues.add("Peak flow exceeds rated capacity by more than 5%");
                }
            }
        }

        if (!missing.isEmpty()) {
            criticalFailure = true;
        }
        double completeness = mandatoryTotal == 0 ? 0.0 : (present * 100.0) / mandatoryTotal;
        double reliability = scoreReliability(obs.getDataReliability(), issues);
        Integer gapDays = computeSeriesGapDays(
                oxygenRepository.findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                                obs.getResource().getId(),
                                OxygenDailyObservation.GENUINE_HOSPITAL,
                                OxygenDailyObservation.APPROVED)
                        .stream()
                        .filter(o -> !o.getId().equals(obs.getId()))
                        .map(OxygenDailyObservation::getObservationDate)
                        .toList(),
                obs.getObservationDate()
        );
        double wallClockFreshness = scoreWallClockFreshness(obs.getObservationDate());
        if (gapDays != null && gapDays > 1) {
            issues.add("Series gap of " + (gapDays - 1) + " missing calendar day(s) before observation");
        }

        return saveAssessment(
                AssetClass.OXYGEN,
                obs.getId(),
                obs.getResource(),
                completeness,
                consistency,
                reliability,
                wallClockFreshness,
                gapDays,
                missing,
                issues,
                criticalFailure
        );
    }

    @Transactional
    public AssetDqAssessment assessMedicineObservation(MedicineDailyObservation obs) {
        List<String> missing = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        int mandatoryTotal = 8;
        int present = 0;

        if (obs.getOpeningStock() != null) present++; else missing.add("openingStock");
        if (obs.getReplenishmentReceived() != null) present++; else missing.add("replenishmentReceived");
        if (obs.getQuantityIssuedDispensed() != null) present++; else missing.add("quantityIssuedDispensed");
        if (obs.getExpiredQuantity() != null) present++; else missing.add("expiredQuantity");
        if (obs.getWriteOffDamagedQuantity() != null) present++; else missing.add("writeOffDamagedQuantity");
        if (obs.getClosingStock() != null) present++; else missing.add("closingStock");
        if (obs.getStockoutFlag() != null) present++; else missing.add("stockoutFlag");

        boolean sourceValid = !ObservationSourceValidator.isInvalidOrSyntheticSource(
                obs.getDataSource(), obs.getRemarks());
        if (obs.getDataSource() != null && !obs.getDataSource().isBlank()) {
            present++;
            if (!sourceValid) {
                issues.add("Data source is invalid or flagged as synthetic/test");
            }
        } else {
            missing.add("dataSource");
        }

        boolean criticalFailure = !missing.isEmpty() || !sourceValid;
        double completeness = (present * 100.0) / mandatoryTotal;
        double consistency = 100.0;

        if (obs.getOpeningStock() != null && obs.getReplenishmentReceived() != null
                && obs.getQuantityIssuedDispensed() != null && obs.getExpiredQuantity() != null
                && obs.getWriteOffDamagedQuantity() != null && obs.getClosingStock() != null) {
            double returns = obs.getReturnToStockQuantity() == null ? 0.0 : obs.getReturnToStockQuantity();
            double adj = obs.getAuditAdjustmentSigned() == null ? 0.0 : obs.getAuditAdjustmentSigned();
            double expected = obs.getOpeningStock() + obs.getReplenishmentReceived() + returns
                    - obs.getQuantityIssuedDispensed() - obs.getExpiredQuantity()
                    - obs.getWriteOffDamagedQuantity() + adj;
            if (Math.abs(obs.getClosingStock() - expected) > ObservationSourceValidator.VOLUME_TOLERANCE) {
                consistency = 0.0;
                criticalFailure = true;
                issues.add("Medicine reconciliation failed: closing != opening + receipts + returns - issued - expired - writeoffs + adjustments");
            }
            if (Boolean.FALSE.equals(obs.getStockoutFlag()) && obs.getClosingStock() <= ObservationSourceValidator.COUNT_TOLERANCE) {
                consistency = Math.min(consistency, 60.0);
                issues.add("Closing stock is zero but stockoutFlag is false");
            }
        } else {
            consistency = 0.0;
            criticalFailure = true;
        }

        if (obs.getUnmetDemandQuantity() != null && obs.getDemandQuantity() != null
                && obs.getUnmetDemandQuantity() > obs.getDemandQuantity() + ObservationSourceValidator.VOLUME_TOLERANCE) {
            consistency = 0.0;
            criticalFailure = true;
            issues.add("Unmet demand cannot exceed total demand");
        }

        double reliability = scoreReliability(obs.getDataReliability(), issues);
        Integer gapDays = computeSeriesGapDays(
                medicineRepository.findByResourceIdAndDatasetModeAndVerificationStatusOrderByObservationDateAsc(
                                obs.getResource().getId(),
                                MedicineDailyObservation.GENUINE_HOSPITAL,
                                MedicineDailyObservation.APPROVED)
                        .stream()
                        .filter(m -> !m.getId().equals(obs.getId()))
                        .map(MedicineDailyObservation::getObservationDate)
                        .toList(),
                obs.getObservationDate()
        );
        double wallClockFreshness = scoreWallClockFreshness(obs.getObservationDate());
        if (gapDays != null && gapDays > 1) {
            issues.add("Series gap of " + (gapDays - 1) + " missing calendar day(s) before observation");
        }

        return saveAssessment(
                AssetClass.MEDICINE,
                obs.getId(),
                obs.getResource(),
                completeness,
                consistency,
                reliability,
                wallClockFreshness,
                gapDays,
                missing,
                issues,
                criticalFailure
        );
    }

    private double scoreReliability(String reliability, List<String> issues) {
        String norm = ObservationSourceValidator.normalizeUpper(reliability);
        return switch (norm) {
            case "CONFIRMED" -> 100.0;
            case "ESTIMATED" -> {
                issues.add("Observation quantities are marked ESTIMATED");
                yield 65.0;
            }
            default -> {
                issues.add("Data reliability is UNKNOWN");
                yield 25.0;
            }
        };
    }

    public double scoreWallClockFreshness(LocalDate observationDate) {
        if (observationDate == null) {
            return 0.0;
        }
        long daysBehind = Math.max(0L, ChronoUnit.DAYS.between(observationDate, LocalDate.now()));
        if (daysBehind <= 1) return 100.0;
        if (daysBehind <= 7) return 80.0;
        if (daysBehind <= 30) return 60.0;
        if (daysBehind <= 90) return 40.0;
        return 20.0;
    }

    private Integer computeSeriesGapDays(List<LocalDate> otherApprovedDates, LocalDate currentDate) {
        if (currentDate == null || otherApprovedDates.isEmpty()) {
            return null;
        }
        return otherApprovedDates.stream()
                .filter(d -> d != null && d.isBefore(currentDate))
                .max(Comparator.naturalOrder())
                .map(prev -> (int) ChronoUnit.DAYS.between(prev, currentDate))
                .orElse(null);
    }

    private AssetDqAssessment saveAssessment(
            AssetClass type,
            Long observationId,
            resourcesync.backend.entity.Resource resource,
            double completeness,
            double consistency,
            double reliability,
            double wallClockFreshness,
            Integer seriesGapDays,
            List<String> missing,
            List<String> issues,
            boolean criticalFailure
    ) {
        double score = Math.round((
                completeness * 0.30
                        + consistency * 0.30
                        + reliability * 0.25
                        + wallClockFreshness * 0.15
        ) * 100.0) / 100.0;

        DataQualityLevel level;
        if (criticalFailure) {
            level = DataQualityLevel.INSUFFICIENT;
        } else if (score >= 85.0) {
            level = DataQualityLevel.HIGH;
        } else if (score >= 65.0) {
            level = DataQualityLevel.MEDIUM;
        } else {
            level = DataQualityLevel.LOW;
        }

        AssetDqAssessment assessment = dqRepository
                .findByObservationTypeAndObservationId(type, observationId)
                .orElseGet(AssetDqAssessment::new);
        assessment.setObservationType(type);
        assessment.setObservationId(observationId);
        assessment.setResource(resource);
        assessment.setQualityScore(score);
        assessment.setQualityLevel(level);
        assessment.setCompletenessScore(completeness);
        assessment.setConsistencyScore(consistency);
        assessment.setReliabilityScore(reliability);
        assessment.setFreshnessScore(wallClockFreshness);
        assessment.setWallClockFreshnessScore(wallClockFreshness);
        assessment.setSeriesGapDays(seriesGapDays);
        assessment.setMissingFields(missing.isEmpty() ? null : String.join(", ", missing));
        assessment.setQualityIssues(issues.isEmpty() ? null : String.join("; ", issues));
        assessment.setAssessmentVersion(ASSESSMENT_VERSION);
        return dqRepository.saveAndFlush(assessment);
    }
}
