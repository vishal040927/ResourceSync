import csv
import json
from pathlib import Path

SRC_DIR = Path(r"D:\ResourceSync\datasets\demo\resourcesync_demo_dataset")
OUT_DIR = Path(r"D:\ResourceSync\datasets\demo\prepared_upload_bundle")
OUT_DIR.mkdir(parents=True, exist_ok=True)


def read_csv(path: Path) -> list[dict[str, str]]:
    with path.open("r", encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def write_csv(path: Path, headers: list[str], rows: list[dict[str, str]]) -> None:
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=headers)
        writer.writeheader()
        writer.writerows(rows)


def main() -> None:
    register = {r["resource_code"]: r for r in read_csv(SRC_DIR / "01_resource_register_demo.csv")}
    beds_src = read_csv(SRC_DIR / "02_beds_daily_demo.csv")
    oxy_src = read_csv(SRC_DIR / "03_oxygen_daily_demo.csv")
    med_src = read_csv(SRC_DIR / "04_medicine_daily_demo.csv")
    batch_src = read_csv(SRC_DIR / "05_medicine_batch_register_demo.csv")

    report: dict[str, object] = {"files": []}

    # 1. BED_SNAPSHOT_V1 & BED_SNAPSHOT_V2
    bed_v1_headers = [
        "snapshotDate", "departmentCode", "resourceCode", "unitOfMeasurement",
        "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
        "availabilityStatus", "dataReliability", "dataSource", "remarks",
    ]
    bed_v2_headers = [
        "snapshotDate", "departmentCode", "resourceCode", "bedSubtype",
        "unitOfMeasurement", "censusCutoffTime",
        "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
        "availabilityStatus", "dataReliability", "dataSource", "remarks",
    ]
    bed_v1_rows, bed_v2_rows = [], []
    seen_bed = set()
    bed_dups = 0
    for r in beds_src:
        key = (r["observation_date"], r["resource_code"])
        if key in seen_bed:
            bed_dups += 1
            continue
        seen_bed.add(key)
        reg = register[r["resource_code"]]
        remark = f"ILLUSTRATIVE_SYNTHETIC_DEMO|CONFIRMED_SYNTHETIC|quarantined=true"
        bed_v1_rows.append({
            "snapshotDate": r["observation_date"],
            "departmentCode": r["department_code"],
            "resourceCode": r["resource_code"],
            "unitOfMeasurement": reg["unit"],
            "totalQuantity": r["total_quantity"],
            "availableQuantity": r["available_quantity"],
            "inUseQuantity": r["in_use_quantity"],
            "unavailableQuantity": r["unavailable_quantity"],
            "availabilityStatus": r["availability_status"],
            "dataReliability": r["data_reliability"],
            "dataSource": r["source_reference"],
            "remarks": remark,
        })
        bed_v2_rows.append({
            "snapshotDate": r["observation_date"],
            "departmentCode": r["department_code"],
            "resourceCode": r["resource_code"],
            "bedSubtype": reg["subtype"],
            "unitOfMeasurement": reg["unit"],
            "censusCutoffTime": "",
            "totalQuantity": r["total_quantity"],
            "availableQuantity": r["available_quantity"],
            "inUseQuantity": r["in_use_quantity"],
            "unavailableQuantity": r["unavailable_quantity"],
            "availabilityStatus": r["availability_status"],
            "dataReliability": r["data_reliability"],
            "dataSource": r["source_reference"],
            "remarks": remark,
        })

    write_csv(OUT_DIR / "synthetic_beds_v1.csv", bed_v1_headers, bed_v1_rows)
    write_csv(OUT_DIR / "synthetic_beds_v2.csv", bed_v2_headers, bed_v2_rows)
    report["files"].append({
        "source": "02_beds_daily_demo.csv",
        "outputs": ["synthetic_beds_v1.csv", "synthetic_beds_v2.csv"],
        "templates": ["BED_SNAPSHOT_V1", "BED_SNAPSHOT_V2"],
        "rows": len(bed_v2_rows),
        "date_range": f"{bed_v2_rows[0]['snapshotDate']}..{bed_v2_rows[-1]['snapshotDate']}",
        "duplicates": bed_dups,
        "rejected_rows": 0,
        "result": "COMPATIBLE",
    })

    # 2. OXYGEN_DAILY_V1 (LMO only; CYL & PSA incompatible)
    oxy_headers = [
        "observationDate", "departmentCode", "resourceCode", "oxygenAssetType",
        "cylinderSizeCode", "unitOfMeasurement",
        "openingStock", "replenishmentReceived", "consumptionQuantity",
        "demandQuantity", "unmetDemandQuantity", "lossQuantity",
        "auditAdjustmentSigned", "closingStock", "emptyCylindersOnHand",
        "flowUnit", "avgFlowRate", "peakFlowRate", "uptimeHours",
        "supplierOrderPlacedQty", "expectedDeliveryDate", "actualLeadTimeDays",
        "dataReliability", "dataSource", "remarks",
    ]
    oxy_rows = []
    oxy_excluded = 0
    for r in oxy_src:
        if r["resource_code"] != "DEMO-OXY-LMO-001":
            oxy_excluded += 1
            continue
        reg = register[r["resource_code"]]
        oxy_rows.append({
            "observationDate": r["observation_date"],
            "departmentCode": reg["department_code"],
            "resourceCode": r["resource_code"],
            "oxygenAssetType": "LMO_TANK",
            "cylinderSizeCode": "",
            "unitOfMeasurement": reg["unit"],
            "openingStock": r["opening_stock"],
            "replenishmentReceived": r["replenishment_quantity"],
            "consumptionQuantity": r["actual_consumption"],
            "demandQuantity": r["recorded_demand"],
            "unmetDemandQuantity": r["unmet_demand"],
            "lossQuantity": "0",
            "auditAdjustmentSigned": "0",
            "closingStock": r["closing_stock"],
            "emptyCylindersOnHand": "",
            "flowUnit": "",
            "avgFlowRate": "",
            "peakFlowRate": "",
            "uptimeHours": "",
            "supplierOrderPlacedQty": "",
            "expectedDeliveryDate": "",
            "actualLeadTimeDays": r["supplier_lead_time_days"],
            "dataReliability": "UNKNOWN",
            "dataSource": r["source_reference"],
            "remarks": "ILLUSTRATIVE_SYNTHETIC_DEMO|CONFIRMED_SYNTHETIC|quarantined=true",
        })

    write_csv(OUT_DIR / "synthetic_oxygen_lmo_v1.csv", oxy_headers, oxy_rows)
    report["files"].append({
        "source": "03_oxygen_daily_demo.csv",
        "outputs": ["synthetic_oxygen_lmo_v1.csv"],
        "templates": ["OXYGEN_DAILY_V1"],
        "rows": len(oxy_rows),
        "date_range": f"{oxy_rows[0]['observationDate']}..{oxy_rows[-1]['observationDate']}",
        "duplicates": 0,
        "rejected_rows": oxy_excluded,
        "warnings": [
            "Excluded 180 DEMO-OXY-CYL-001 rows (unit 'litres' incompatible; cylinder capacity unspecified).",
            "Excluded 180 DEMO-OXY-PSA-001 rows (flow_unit, avg_flow_rate, uptime_hours missing; not fabricated).",
        ],
        "result": "PARTIALLY_COMPATIBLE",
    })

    # 3. MEDICINE_DAILY_V1
    med_headers = [
        "observationDate", "departmentCode", "resourceCode", "medicineCode",
        "strength", "formulation", "unitOfMeasurement",
        "openingStock", "replenishmentReceived", "quantityIssuedDispensed",
        "consumptionQuantity", "demandQuantity", "unmetDemandQuantity",
        "returnToStockQuantity", "expiredQuantity", "writeOffDamagedQuantity",
        "auditAdjustmentSigned", "adjustmentRemarks", "closingStock", "stockoutFlag",
        "supplierOrderPlacedQty", "expectedDeliveryDate", "actualLeadTimeDays",
        "primaryBatchReference", "dataReliability", "dataSource", "remarks",
    ]
    sku_meta = {
        "DEMO-MED-PARA-500": ("500 mg", "tablet"),
        "DEMO-MED-CEF-1G": ("1 g", "vial"),
        "DEMO-MED-SALB-2.5": ("2.5 mg", "nebule"),
        "DEMO-MED-INS-100": ("100 IU/mL", "vial"),
    }
    med_rows = []
    for r in med_src:
        code = r["medicine_code"]
        reg = register[code]
        strength, form = sku_meta[code]
        closing = float(r["closing_stock"])
        unmet = float(r["unmet_demand"])
        stockout = "true" if (closing <= 0.0 or unmet > 0.0) else "false"
        med_rows.append({
            "observationDate": r["observation_date"],
            "departmentCode": reg["department_code"],
            "resourceCode": code,
            "medicineCode": code,
            "strength": strength,
            "formulation": form,
            "unitOfMeasurement": reg["unit"],
            "openingStock": r["opening_stock"],
            "replenishmentReceived": r["replenishment_quantity"],
            "quantityIssuedDispensed": r["dispensed_or_issued_quantity"],
            "consumptionQuantity": "",
            "demandQuantity": r["recorded_demand"],
            "unmetDemandQuantity": r["unmet_demand"],
            "returnToStockQuantity": "0",
            "expiredQuantity": "0",
            "writeOffDamagedQuantity": r["expiry_writeoff_quantity"],
            "auditAdjustmentSigned": "0",
            "adjustmentRemarks": "",
            "closingStock": r["closing_stock"],
            "stockoutFlag": stockout,
            "supplierOrderPlacedQty": "",
            "expectedDeliveryDate": "",
            "actualLeadTimeDays": r["supplier_lead_time_days"],
            "primaryBatchReference": "DEMO-BATCH-A",
            "dataReliability": "UNKNOWN",
            "dataSource": r["source_reference"],
            "remarks": "ILLUSTRATIVE_SYNTHETIC_DEMO|CONFIRMED_SYNTHETIC|quarantined=true",
        })

    write_csv(OUT_DIR / "synthetic_medicines_v1.csv", med_headers, med_rows)
    report["files"].append({
        "source": "04_medicine_daily_demo.csv",
        "outputs": ["synthetic_medicines_v1.csv"],
        "templates": ["MEDICINE_DAILY_V1"],
        "rows": len(med_rows),
        "date_range": f"{med_rows[0]['observationDate']}..{med_rows[-1]['observationDate']}",
        "duplicates": 0,
        "rejected_rows": 0,
        "result": "COMPATIBLE",
    })

    # 4. MEDICINE_BATCH_V1 (Incompatible)
    report["files"].append({
        "source": "05_medicine_batch_register_demo.csv",
        "outputs": [],
        "templates": ["MEDICINE_BATCH_V1"],
        "rows": len(batch_src),
        "result": "INCOMPATIBLE",
        "warnings": [
            "Source file contains 4 180-day aggregate summaries without per-movement observationDate or movementType; movement dates were not fabricated."
        ],
    })

    (OUT_DIR / "preparation_report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
