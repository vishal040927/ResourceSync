package resourcesync.backend.service;

import resourcesync.backend.enums.AssetClass;
import resourcesync.backend.enums.CsvTemplateType;

import java.util.List;

/**
 * Header-only CSV template metadata registry. Contains zero hospital observation values.
 */
public final class CsvTemplateRegistry {

    public record CsvTemplateSpec(
            CsvTemplateType templateType,
            AssetClass assetClass,
            String displayName,
            String description,
            List<String> headers,
            List<String> requiredHeaders,
            List<String> permittedUnits,
            boolean backwardCompatibleDefault
    ) {
        public String headerLine() {
            return String.join(",", headers);
        }
    }

    public static final List<CsvTemplateSpec> ALL_TEMPLATES = List.of(
            new CsvTemplateSpec(
                    CsvTemplateType.BED_SNAPSHOT_V1,
                    AssetClass.BED,
                    "Beds — Daily Snapshot (v1)",
                    "Backward-compatible daily bed count template (existing contract).",
                    List.of(
                            "snapshotDate", "departmentCode", "resourceCode", "unitOfMeasurement",
                            "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
                            "availabilityStatus", "dataReliability", "dataSource", "remarks"
                    ),
                    List.of(
                            "snapshotDate", "departmentCode", "resourceCode", "unitOfMeasurement",
                            "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
                            "availabilityStatus", "dataReliability", "dataSource"
                    ),
                    List.of("beds"),
                    true
            ),
            new CsvTemplateSpec(
                    CsvTemplateType.BED_SNAPSHOT_V2,
                    AssetClass.BED,
                    "Beds — Daily Snapshot with Subtype & Census Time (v2)",
                    "Extends v1 with bedSubtype assertion and censusCutoffTime (HH:mm).",
                    List.of(
                            "snapshotDate", "departmentCode", "resourceCode", "bedSubtype",
                            "unitOfMeasurement", "censusCutoffTime",
                            "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
                            "availabilityStatus", "dataReliability", "dataSource", "remarks"
                    ),
                    List.of(
                            "snapshotDate", "departmentCode", "resourceCode", "bedSubtype",
                            "unitOfMeasurement", "totalQuantity", "availableQuantity",
                            "inUseQuantity", "unavailableQuantity", "availabilityStatus",
                            "dataReliability", "dataSource"
                    ),
                    List.of("beds"),
                    false
            ),
            new CsvTemplateSpec(
                    CsvTemplateType.OXYGEN_DAILY_V1,
                    AssetClass.OXYGEN,
                    "Oxygen — Daily Stock or Flow (v1)",
                    "One distinct oxygen asset per row; leave non-applicable stock or flow columns blank.",
                    List.of(
                            "observationDate", "departmentCode", "resourceCode", "oxygenAssetType",
                            "cylinderSizeCode", "unitOfMeasurement",
                            "openingStock", "replenishmentReceived", "consumptionQuantity",
                            "demandQuantity", "unmetDemandQuantity", "lossQuantity",
                            "auditAdjustmentSigned", "closingStock", "emptyCylindersOnHand",
                            "flowUnit", "avgFlowRate", "peakFlowRate", "uptimeHours",
                            "supplierOrderPlacedQty", "expectedDeliveryDate", "actualLeadTimeDays",
                            "dataReliability", "dataSource", "remarks"
                    ),
                    List.of(
                            "observationDate", "departmentCode", "resourceCode", "oxygenAssetType",
                            "unitOfMeasurement", "dataReliability", "dataSource"
                    ),
                    List.of("cylinders", "litres_lmo", "m3_gas", "lpm", "nm3_per_hour"),
                    false
            ),
            new CsvTemplateSpec(
                    CsvTemplateType.MEDICINE_DAILY_V1,
                    AssetClass.MEDICINE,
                    "Medicines — Daily SKU Inventory & Dispensing (v1)",
                    "One registered medicine SKU per row; never mix SKUs or upload monthly SCMD aggregates.",
                    List.of(
                            "observationDate", "departmentCode", "resourceCode", "medicineCode",
                            "strength", "formulation", "unitOfMeasurement",
                            "openingStock", "replenishmentReceived", "quantityIssuedDispensed",
                            "consumptionQuantity", "demandQuantity", "unmetDemandQuantity",
                            "returnToStockQuantity", "expiredQuantity", "writeOffDamagedQuantity",
                            "auditAdjustmentSigned", "adjustmentRemarks", "closingStock", "stockoutFlag",
                            "supplierOrderPlacedQty", "expectedDeliveryDate", "actualLeadTimeDays",
                            "primaryBatchReference", "dataReliability", "dataSource", "remarks"
                    ),
                    List.of(
                            "observationDate", "departmentCode", "resourceCode", "medicineCode",
                            "strength", "formulation", "unitOfMeasurement",
                            "openingStock", "replenishmentReceived", "quantityIssuedDispensed",
                            "expiredQuantity", "writeOffDamagedQuantity", "closingStock",
                            "stockoutFlag", "dataReliability", "dataSource"
                    ),
                    List.of("tablets", "capsules", "vials", "ampoules", "bottles",
                            "bags", "sachets", "syringes", "units", "ml", "grams"),
                    false
            ),
            new CsvTemplateSpec(
                    CsvTemplateType.MEDICINE_BATCH_V1,
                    AssetClass.MEDICINE,
                    "Medicines — Lot/Batch Movements (v1)",
                    "Optional lot and expiry breakdown linked to daily medicine SKU observations.",
                    List.of(
                            "observationDate", "departmentCode", "resourceCode", "medicineCode",
                            "batchNumber", "expiryDate", "supplierName", "movementType",
                            "quantity", "unitOfMeasurement", "actualLeadTimeDays",
                            "dataReliability", "dataSource", "remarks"
                    ),
                    List.of(
                            "observationDate", "departmentCode", "resourceCode", "medicineCode",
                            "batchNumber", "movementType", "quantity", "unitOfMeasurement",
                            "dataReliability", "dataSource"
                    ),
                    List.of("tablets", "capsules", "vials", "ampoules", "bottles",
                            "bags", "sachets", "syringes", "units", "ml", "grams"),
                    false
            )
    );

    private CsvTemplateRegistry() {
    }

    public static CsvTemplateSpec getSpec(CsvTemplateType type) {
        return ALL_TEMPLATES.stream()
                .filter(s -> s.templateType() == type)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported CSV template type: " + type));
    }
}
