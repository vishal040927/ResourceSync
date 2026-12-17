package resourcesync.backend.dto.request;

public record BulkResourceRow(
        long rowNumber,
        String departmentCode,
        String departmentName,
        String resourceCode,
        String resourceName,
        String categoryCode,
        String unitOfMeasurement,
        String dataClassification
) {
}