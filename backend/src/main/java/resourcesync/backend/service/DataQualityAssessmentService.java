
package resourcesync.backend.service;

import resourcesync.backend.dto.response.DataQualityAssessmentBatchResponse;
import resourcesync.backend.dto.response.DataQualityAssessmentResponse;
import resourcesync.backend.entity.DataQualityAssessment;
import resourcesync.backend.entity.Resource;
import resourcesync.backend.entity.ResourceDailySnapshot;
import resourcesync.backend.enums.DataQualityLevel;
import resourcesync.backend.repository.DataQualityAssessmentRepository;
import resourcesync.backend.repository.ResourceDailySnapshotRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class DataQualityAssessmentService {

    private static final String ASSESSMENT_VERSION = "DQ-V1";
    private static final int BATCH_SIZE = 500;

    private final DataQualityAssessmentRepository assessmentRepository;
    private final ResourceDailySnapshotRepository snapshotRepository;
    private final TransactionTemplate transactionTemplate;

    public DataQualityAssessmentService(
            DataQualityAssessmentRepository assessmentRepository,
            ResourceDailySnapshotRepository snapshotRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.assessmentRepository = assessmentRepository;
        this.snapshotRepository = snapshotRepository;
        this.transactionTemplate =
                new TransactionTemplate(transactionManager);
    }

    @Transactional
    public DataQualityAssessmentResponse assessSnapshot(Long snapshotId) {

        ResourceDailySnapshot snapshot = snapshotRepository.findById(snapshotId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Resource snapshot not found: " + snapshotId
                ));

        if (snapshot.getResource() == null) {
            throw new IllegalStateException(
                    "Snapshot has no associated resource: " + snapshotId
            );
        }

        String datasetMode = normalizeDatasetMode(snapshot.getDatasetMode());

        List<ResourceDailySnapshot> resourceSnapshots =
                snapshotRepository.findByResourceIdAndDatasetMode(
                        snapshot.getResource().getId(),
                        datasetMode
                );

        LocalDate latestDate = resourceSnapshots.stream()
                .map(ResourceDailySnapshot::getSnapshotDate)
                .filter(Objects::nonNull)
                .max(LocalDate::compareTo)
                .orElse(snapshot.getSnapshotDate());

        DataQualityAssessment existing =
                assessmentRepository.findBySnapshotId(snapshotId)
                        .orElse(null);

        DataQualityAssessment assessment =
                createAssessment(snapshot, latestDate, existing);

        DataQualityAssessment saved =
                assessmentRepository.saveAndFlush(assessment);

        return toResponse(saved);
    }

    public DataQualityAssessmentBatchResponse assessAllSnapshots() {

        long totalSnapshots = snapshotRepository.count();

        if (totalSnapshots == 0) {
            return new DataQualityAssessmentBatchResponse(
                    0, 0, 0, 0, BATCH_SIZE,
                    "COMPLETED",
                    "No resource snapshots were available for assessment."
            );
        }

        Map<String, LocalDate> latestDates = new HashMap<>();

        List<Object[]> latestDateRows =
                assessmentRepository
                        .findLatestSnapshotDatesByResourceAndDatasetMode();

        for (Object[] row : latestDateRows) {

            Long resourceId = (Long) row[0];
            String datasetMode = normalizeDatasetMode((String) row[1]);
            LocalDate latestDate = (LocalDate) row[2];

            if (resourceId != null && latestDate != null) {
                latestDates.put(
                        buildFreshnessKey(resourceId, datasetMode),
                        latestDate
                );
            }
        }

        long processedSnapshots = 0;
        long createdAssessments = 0;
        long updatedAssessments = 0;

        int pageNumber = 0;
        boolean hasMore = true;

        while (hasMore) {

            final int currentPage = pageNumber;

            BatchResult result = transactionTemplate.execute(status -> {

                Page<ResourceDailySnapshot> page =
                        snapshotRepository.findAll(
                                PageRequest.of(
                                        currentPage,
                                        BATCH_SIZE,
                                        Sort.by(Sort.Direction.ASC, "id")
                                )
                        );

                if (page.isEmpty()) {
                    return new BatchResult(0L, 0L, 0L, false);
                }

                List<ResourceDailySnapshot> snapshots = page.getContent();

                List<Long> snapshotIds = snapshots.stream()
                        .map(ResourceDailySnapshot::getId)
                        .toList();

                List<DataQualityAssessment> existingAssessments =
                        assessmentRepository.findAllBySnapshotIdIn(snapshotIds);

                Map<Long, DataQualityAssessment> existingBySnapshotId =
                        new HashMap<>();

                for (DataQualityAssessment assessment : existingAssessments) {
                    existingBySnapshotId.put(
                            assessment.getSnapshot().getId(),
                            assessment
                    );
                }

                List<DataQualityAssessment> assessmentsToSave =
                        new ArrayList<>(snapshots.size());

                long batchCreated = 0;
                long batchUpdated = 0;

                for (ResourceDailySnapshot snapshot : snapshots) {

                    if (snapshot.getResource() == null) {
                        throw new IllegalStateException(
                                "Snapshot has no associated resource: "
                                        + snapshot.getId()
                        );
                    }

                    Long resourceId = snapshot.getResource().getId();
                    String datasetMode =
                            normalizeDatasetMode(snapshot.getDatasetMode());

                    LocalDate latestDate = latestDates.get(
                            buildFreshnessKey(resourceId, datasetMode)
                    );

                    if (latestDate == null) {
                        latestDate = snapshot.getSnapshotDate();
                    }

                    DataQualityAssessment existing =
                            existingBySnapshotId.get(snapshot.getId());

                    if (existing == null) {
                        batchCreated++;
                    } else {
                        batchUpdated++;
                    }

                    assessmentsToSave.add(
                            createAssessment(
                                    snapshot,
                                    latestDate,
                                    existing
                            )
                    );
                }

                assessmentRepository.saveAll(assessmentsToSave);
                assessmentRepository.flush();

                return new BatchResult(
                        (long) snapshots.size(),
                        batchCreated,
                        batchUpdated,
                        page.hasNext()
                );
            });

            if (result == null) {
                throw new IllegalStateException(
                        "Assessment batch processing returned no result."
                );
            }

            processedSnapshots += result.processed();
            createdAssessments += result.created();
            updatedAssessments += result.updated();

            hasMore = result.hasNext();
            pageNumber++;
        }

        return new DataQualityAssessmentBatchResponse(
                totalSnapshots,
                processedSnapshots,
                createdAssessments,
                updatedAssessments,
                BATCH_SIZE,
                "COMPLETED",
                "Data quality assessment processing completed successfully."
        );
    }

    private String buildFreshnessKey(
            Long resourceId,
            String datasetMode
    ) {
        return resourceId + "|" + datasetMode;
    }

    private String normalizeDatasetMode(String datasetMode) {

        if (datasetMode == null || datasetMode.isBlank()) {
            throw new IllegalStateException(
                    "Snapshot dataset mode is missing."
            );
        }

        String normalized = datasetMode.trim().toUpperCase(Locale.ROOT);

        if (!ResourceDailySnapshot.GENUINE_HOSPITAL.equals(normalized)
                && !ResourceDailySnapshot.SYNTHETIC_EXPERIMENT.equals(normalized)) {
            throw new IllegalStateException(
                    "Invalid snapshot dataset mode: " + normalized
            );
        }

        return normalized;
    }

    @Transactional(readOnly = true)
    public DataQualityAssessmentResponse getAssessmentBySnapshotId(
            Long snapshotId
    ) {

        DataQualityAssessment assessment =
                assessmentRepository.findBySnapshotId(snapshotId)
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Quality assessment not found for snapshot: "
                                        + snapshotId
                        ));

        return toResponse(assessment);
    }

    @Transactional(readOnly = true)
    public List<DataQualityAssessmentResponse> getAllAssessments() {

        return assessmentRepository.findAllByOrderByAssessedAtDesc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DataQualityAssessmentResponse> getAssessmentsByLevel(
            DataQualityLevel level
    ) {

        return assessmentRepository.findByQualityLevel(level)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private DataQualityAssessment createAssessment(
            ResourceDailySnapshot snapshot,
            LocalDate latestDate,
            DataQualityAssessment existing
    ) {

        List<String> missingFields = new ArrayList<>();
        List<String> issues = new ArrayList<>();

        Double total = snapshot.getTotalQuantity();
        Double available = snapshot.getAvailableQuantity();
        Double inUse = snapshot.getInUseQuantity();
        Double unavailable = snapshot.getUnavailableQuantity();

        // 1. Completeness
        int presentFields = 0;
        int requiredFields = 4;

        if (total != null) {
            presentFields++;
        } else {
            missingFields.add("totalQuantity");
        }

        if (available != null) {
            presentFields++;
        } else {
            missingFields.add("availableQuantity");
        }

        if (inUse != null) {
            presentFields++;
        } else {
            missingFields.add("inUseQuantity");
        }

        if (unavailable != null) {
            presentFields++;
        } else {
            missingFields.add("unavailableQuantity");
        }

        double completenessScore =
                (presentFields * 100.0) / requiredFields;

        if (snapshot.getDataSource() == null
                || snapshot.getDataSource().isBlank()) {
            issues.add("Data source information is missing");
        }

        // 2. Consistency
        double consistencyScore = 100.0;

        if (total != null && available != null
                && inUse != null && unavailable != null) {

            if (!isValidQuantity(total)
                    || !isValidQuantity(available)
                    || !isValidQuantity(inUse)
                    || !isValidQuantity(unavailable)) {

                consistencyScore = 0.0;
                issues.add("Invalid or non-finite quantity detected");

            } else {

                double calculated = available + inUse + unavailable;

                if (Math.abs(total - calculated) > 0.000001) {
                    consistencyScore = 0.0;
                    issues.add(
                            "Total quantity does not equal available + in-use + unavailable"
                    );
                }
            }

        } else {
            consistencyScore = 0.0;
            issues.add("Insufficient quantity data for consistency check");
        }

        // 3. Reliability
        double reliabilityScore;

        String reliability = snapshot.getDataReliability();

        if ("CONFIRMED".equalsIgnoreCase(reliability)) {
            reliabilityScore = 100.0;
        } else if ("ESTIMATED".equalsIgnoreCase(reliability)) {
            reliabilityScore = 65.0;
            issues.add("Resource quantities are estimated");
        } else {
            reliabilityScore = 25.0;
            issues.add("Data reliability is unknown");
        }

        // 4. Freshness
        double freshnessScore = calculateFreshness(
                snapshot.getSnapshotDate(),
                latestDate
        );

        // 5. Weighted quality score
        double qualityScore =
                (completenessScore * 0.30)
                        + (consistencyScore * 0.30)
                        + (reliabilityScore * 0.25)
                        + (freshnessScore * 0.15);

        qualityScore = Math.round(qualityScore * 100.0) / 100.0;

        DataQualityLevel level;

        if (presentFields < requiredFields) {
            level = DataQualityLevel.INSUFFICIENT;
        } else if (qualityScore >= 85) {
            level = DataQualityLevel.HIGH;
        } else if (qualityScore >= 65) {
            level = DataQualityLevel.MEDIUM;
        } else {
            level = DataQualityLevel.LOW;
        }

        DataQualityAssessment assessment =
                existing != null
                        ? existing
                        : new DataQualityAssessment();

        assessment.setSnapshot(snapshot);
        assessment.setQualityScore(qualityScore);
        assessment.setQualityLevel(level);
        assessment.setCompletenessScore(completenessScore);
        assessment.setConsistencyScore(consistencyScore);
        assessment.setReliabilityScore(reliabilityScore);
        assessment.setFreshnessScore(freshnessScore);

        assessment.setMissingFields(
                missingFields.isEmpty()
                        ? null
                        : String.join(", ", missingFields)
        );

        assessment.setQualityIssues(
                issues.isEmpty()
                        ? null
                        : String.join("; ", issues)
        );

        assessment.setAssessmentVersion(ASSESSMENT_VERSION);

        return assessment;
    }

    private double calculateFreshness(
            LocalDate snapshotDate,
            LocalDate latestDate
    ) {

        if (snapshotDate == null || latestDate == null) {
            return 0.0;
        }

        long daysBehind = ChronoUnit.DAYS.between(
                snapshotDate,
                latestDate
        );

        if (daysBehind <= 1) {
            return 100.0;
        } else if (daysBehind <= 7) {
            return 80.0;
        } else if (daysBehind <= 30) {
            return 60.0;
        } else if (daysBehind <= 90) {
            return 40.0;
        }

        return 20.0;
    }

    private boolean isValidQuantity(Double value) {
        return value != null
                && Double.isFinite(value)
                && value >= 0;
    }

    private DataQualityAssessmentResponse toResponse(
            DataQualityAssessment assessment
    ) {

        ResourceDailySnapshot snapshot = assessment.getSnapshot();
        Resource resource = snapshot.getResource();

        return new DataQualityAssessmentResponse(
                assessment.getId(),
                snapshot.getId(),
                resource.getId(),
                resource.getResourceName(),
                resource.getResourceCode(),
                snapshot.getSnapshotDate(),
                assessment.getQualityScore(),
                assessment.getQualityLevel().name(),
                assessment.getCompletenessScore(),
                assessment.getConsistencyScore(),
                assessment.getReliabilityScore(),
                assessment.getFreshnessScore(),
                assessment.getMissingFields(),
                assessment.getQualityIssues(),
                assessment.getAssessmentVersion(),
                assessment.getAssessedAt()
        );
    }

    private record BatchResult(
            long processed,
            long created,
            long updated,
            boolean hasNext
    ) {
    }
}
