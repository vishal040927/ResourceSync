
package resourcesync.backend.service;

import resourcesync.backend.dto.request.ImportBatchSearchRequest;
import resourcesync.backend.dto.response.ImportBatchResponse;
import resourcesync.backend.dto.response.ImportBatchSummaryResponse;
import resourcesync.backend.entity.ImportBatch;
import resourcesync.backend.enums.ImportStatus;
import resourcesync.backend.repository.ImportBatchRepository;
import resourcesync.backend.util.ImportBatchMapper;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ImportBatchService {

    private static final String OPERATIONAL_DATASET =
            ImportBatch.GENUINE_HOSPITAL;

    private final ImportBatchRepository importBatchRepository;

    public ImportBatchService(
            ImportBatchRepository importBatchRepository
    ) {
        this.importBatchRepository = importBatchRepository;
    }

    public List<ImportBatchResponse> getAllImportBatches() {

        return importBatchRepository
                .findByDatasetModeOrderByUploadedAtDesc(OPERATIONAL_DATASET)
                .stream()
                .map(ImportBatchMapper::toResponse)
                .collect(Collectors.toList());
    }

    public ImportBatchResponse getImportBatchById(Long id) {

        ImportBatch batch = importBatchRepository
                .findByIdAndDatasetMode(id, OPERATIONAL_DATASET)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Hospital import batch not found with ID: " + id
                ));

        return ImportBatchMapper.toResponse(batch);
    }

    public List<ImportBatchResponse> getImportBatchesByStatus(
            ImportStatus status
    ) {

        return importBatchRepository
                .findByDatasetModeAndStatusOrderByUploadedAtDesc(
                        OPERATIONAL_DATASET,
                        status
                )
                .stream()
                .map(ImportBatchMapper::toResponse)
                .collect(Collectors.toList());
    }

    public List<ImportBatchResponse> searchImportBatches(
            ImportBatchSearchRequest request
    ) {

        List<ImportBatch> batches =
                importBatchRepository
                        .findByDatasetModeOrderByUploadedAtDesc(
                                OPERATIONAL_DATASET
                        );

        return batches.stream()
                .filter(batch ->
                        request.getStatus() == null
                                || batch.getStatus() == request.getStatus()
                )
                .filter(batch -> {
                    String fileName = request.getFileName();

                    return fileName == null
                            || fileName.isBlank()
                            || batch.getOriginalFileName()
                                    .toLowerCase(Locale.ROOT)
                                    .contains(
                                            fileName.trim().toLowerCase(Locale.ROOT)
                                    );
                })
                .map(ImportBatchMapper::toResponse)
                .collect(Collectors.toList());
    }

    public ImportBatchSummaryResponse getImportBatchSummary() {

        List<ImportBatch> batches =
                importBatchRepository.findAllByDatasetMode(
                        OPERATIONAL_DATASET
                );

        long uploaded = countByStatus(batches, ImportStatus.UPLOADED);
        long validating = countByStatus(batches, ImportStatus.VALIDATING);
        long validated = countByStatus(batches, ImportStatus.VALIDATED);
        long imported = countByStatus(batches, ImportStatus.IMPORTED);
        long rejected = countByStatus(batches, ImportStatus.REJECTED);
        long failed = countByStatus(batches, ImportStatus.FAILED);

        return new ImportBatchSummaryResponse(
                batches.size(),
                uploaded,
                validating,
                validated,
                imported,
                rejected,
                failed
        );
    }

    private long countByStatus(
            List<ImportBatch> batches,
            ImportStatus status
    ) {

        return batches.stream()
                .filter(batch -> batch.getStatus() == status)
                .count();
    }
}
