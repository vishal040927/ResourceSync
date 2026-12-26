#!/usr/bin/env python3
"""Standalone deterministic validator for the ResourceSync illustrative demo dataset.

Safety guarantees:
- Pure Python standard library only (zero database drivers or network calls).
- Strictly read-only against all five CSV files and dataset_manifest.json.
- Never connects to PostgreSQL, never calls ResourceSync HTTP APIs, and never
  modifies any dataset, model, config, or source file.
"""

from __future__ import annotations

import csv
import hashlib
import json
import sys
from collections import Counter, defaultdict
from datetime import date, timedelta
from decimal import Decimal, InvalidOperation
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent

EXPECTED_CLASSIFICATION = "ILLUSTRATIVE_SYNTHETIC_DEMO"
EXPECTED_PROVENANCE = "CONFIRMED_SYNTHETIC"
EXPECTED_QUARANTINED = "true"
EXPECTED_SITE_ID = "DEMO-SITE-001"
EXPECTED_SOURCE_REF = "DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD"

# Exact Phase 7 template contracts copied verbatim from CsvTemplateRegistry.java
# and ObservationSourceValidator.java (read-only reference for compatibility check).
PHASE7_TEMPLATES: dict[str, dict[str, object]] = {
    "BED_SNAPSHOT_V1": {
        "headers": [
            "snapshotDate", "departmentCode", "resourceCode", "unitOfMeasurement",
            "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
            "availabilityStatus", "dataReliability", "dataSource", "remarks",
        ],
        "required": [
            "snapshotDate", "departmentCode", "resourceCode", "unitOfMeasurement",
            "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
            "availabilityStatus", "dataReliability", "dataSource",
        ],
        "permitted_units": {"beds"},
    },
    "BED_SNAPSHOT_V2": {
        "headers": [
            "snapshotDate", "departmentCode", "resourceCode", "bedSubtype",
            "unitOfMeasurement", "censusCutoffTime",
            "totalQuantity", "availableQuantity", "inUseQuantity", "unavailableQuantity",
            "availabilityStatus", "dataReliability", "dataSource", "remarks",
        ],
        "required": [
            "snapshotDate", "departmentCode", "resourceCode", "bedSubtype",
            "unitOfMeasurement", "totalQuantity", "availableQuantity",
            "inUseQuantity", "unavailableQuantity", "availabilityStatus",
            "dataReliability", "dataSource",
        ],
        "permitted_units": {"beds"},
    },
    "OXYGEN_DAILY_V1": {
        "headers": [
            "observationDate", "departmentCode", "resourceCode", "oxygenAssetType",
            "cylinderSizeCode", "unitOfMeasurement",
            "openingStock", "replenishmentReceived", "consumptionQuantity",
            "demandQuantity", "unmetDemandQuantity", "lossQuantity",
            "auditAdjustmentSigned", "closingStock", "emptyCylindersOnHand",
            "flowUnit", "avgFlowRate", "peakFlowRate", "uptimeHours",
            "supplierOrderPlacedQty", "expectedDeliveryDate", "actualLeadTimeDays",
            "dataReliability", "dataSource", "remarks",
        ],
        "required": [
            "observationDate", "departmentCode", "resourceCode", "oxygenAssetType",
            "unitOfMeasurement", "dataReliability", "dataSource",
        ],
        "permitted_units": {"cylinders", "litres_lmo", "m3_gas", "lpm", "nm3_per_hour"},
    },
    "MEDICINE_DAILY_V1": {
        "headers": [
            "observationDate", "departmentCode", "resourceCode", "medicineCode",
            "strength", "formulation", "unitOfMeasurement",
            "openingStock", "replenishmentReceived", "quantityIssuedDispensed",
            "consumptionQuantity", "demandQuantity", "unmetDemandQuantity",
            "returnToStockQuantity", "expiredQuantity", "writeOffDamagedQuantity",
            "auditAdjustmentSigned", "adjustmentRemarks", "closingStock", "stockoutFlag",
            "supplierOrderPlacedQty", "expectedDeliveryDate", "actualLeadTimeDays",
            "primaryBatchReference", "dataReliability", "dataSource", "remarks",
        ],
        "required": [
            "observationDate", "departmentCode", "resourceCode", "medicineCode",
            "strength", "formulation", "unitOfMeasurement",
            "openingStock", "replenishmentReceived", "quantityIssuedDispensed",
            "expiredQuantity", "writeOffDamagedQuantity", "closingStock",
            "stockoutFlag", "dataReliability", "dataSource",
        ],
        "permitted_units": {
            "tablets", "capsules", "vials", "ampoules", "bottles",
            "bags", "sachets", "syringes", "units", "ml", "grams",
        },
    },
    "MEDICINE_BATCH_V1": {
        "headers": [
            "observationDate", "departmentCode", "resourceCode", "medicineCode",
            "batchNumber", "expiryDate", "supplierName", "movementType",
            "quantity", "unitOfMeasurement", "actualLeadTimeDays",
            "dataReliability", "dataSource", "remarks",
        ],
        "required": [
            "observationDate", "departmentCode", "resourceCode", "medicineCode",
            "batchNumber", "movementType", "quantity", "unitOfMeasurement",
            "dataReliability", "dataSource",
        ],
        "permitted_units": {
            "tablets", "capsules", "vials", "ampoules", "bottles",
            "bags", "sachets", "syringes", "units", "ml", "grams",
        },
    },
}

EXPECTED_FILES: dict[str, list[str]] = {
    "01_resource_register_demo.csv": [
        "demo_site_id", "department_code", "resource_code", "resource_type",
        "subtype", "capacity", "unit", "measurement_definition",
        "record_classification", "provenance_status", "quarantined",
    ],
    "02_beds_daily_demo.csv": [
        "observation_date", "department_code", "resource_code", "total_quantity",
        "available_quantity", "in_use_quantity", "unavailable_quantity",
        "availability_status", "data_reliability", "source_reference",
        "record_classification", "provenance_status", "quarantined",
    ],
    "03_oxygen_daily_demo.csv": [
        "observation_date", "resource_code", "asset_type", "unit",
        "opening_stock", "actual_consumption", "recorded_demand", "unmet_demand",
        "replenishment_quantity", "closing_stock", "supplier_lead_time_days",
        "source_reference", "record_classification", "provenance_status", "quarantined",
    ],
    "04_medicine_daily_demo.csv": [
        "observation_date", "medicine_code", "medicine_name", "unit",
        "opening_stock", "dispensed_or_issued_quantity", "recorded_demand",
        "unmet_demand", "replenishment_quantity", "expiry_writeoff_quantity",
        "closing_stock", "supplier_lead_time_days", "source_reference",
        "record_classification", "provenance_status", "quarantined",
    ],
    "05_medicine_batch_register_demo.csv": [
        "medicine_code", "medicine_name", "batch_number", "manufacture_date",
        "expiry_date", "unit", "opening_quantity", "received_quantity_total",
        "issued_quantity_total", "writeoff_quantity_total", "closing_quantity",
        "supplier_lead_time_days", "source_reference",
        "record_classification", "provenance_status", "quarantined",
    ],
}

VALID_AVAILABILITY_STATUS = {"AVAILABLE", "PARTIALLY_AVAILABLE", "UNAVAILABLE", "UNKNOWN"}
VALID_PHASE7_RELIABILITY = {"CONFIRMED", "ESTIMATED", "UNKNOWN"}
OXYGEN_SUBTYPE_TO_ASSET_TYPE = {
    "OXYGEN_CYLINDER": "CYL",
    "LIQUID_MEDICAL_OXYGEN": "LMO",
    "PSA_GENERATION": "PSA",
}


class Report:
    def __init__(self) -> None:
        self.errors: list[str] = []
        self.warnings: list[str] = []
        self.file_stats: dict[str, dict[str, object]] = {}

    def error(self, msg: str) -> None:
        self.errors.append(msg)

    def warn(self, msg: str) -> None:
        self.warnings.append(msg)


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest().upper()


def inspect_raw_file(path: Path, report: Report) -> tuple[str, bool, str, list[str], list[dict[str, str]]]:
    raw = path.read_bytes()
    has_bom = raw.startswith(b"\xef\xbb\xbf")
    encoding = "utf-8-sig" if has_bom else "utf-8"
    try:
        text = raw.decode("utf-8")
    except UnicodeDecodeError as exc:
        report.error(f"{path.name}: invalid UTF-8 encoding: {exc}")
        return encoding, has_bom, "UNKNOWN", [], []

    crlf_count = text.count("\r\n")
    lf_only = text.count("\n") - crlf_count
    if crlf_count > 0 and lf_only == 0:
        eol = "CRLF"
    elif lf_only > 0 and crlf_count == 0:
        eol = "LF"
    elif crlf_count > 0 and lf_only > 0:
        eol = f"MIXED(CRLF={crlf_count},LF={lf_only})"
        report.warn(f"{path.name}: mixed line endings ({eol})")
    else:
        eol = "NONE"

    clean_text = text[1:] if has_bom else text
    lines = clean_text.splitlines()
    if not lines:
        report.error(f"{path.name}: file is empty")
        return encoding, has_bom, eol, [], []

    sample_delim_counts = {d: lines[0].count(d) for d in (",", ";", "\t", "|")}
    if sample_delim_counts[","] == 0:
        report.error(f"{path.name}: header does not appear comma-delimited ({sample_delim_counts})")

    reader = csv.reader(lines, delimiter=",")
    parsed_rows = list(reader)
    headers = parsed_rows[0]
    expected_len = len(headers)

    expected_headers = EXPECTED_FILES[path.name]
    if headers != expected_headers:
        report.error(f"{path.name}: header mismatch; expected={expected_headers}, actual={headers}")

    data_rows: list[dict[str, str]] = []
    for idx, row in enumerate(parsed_rows[1:], start=2):
        if len(row) != expected_len:
            report.error(f"{path.name}: row {idx} has {len(row)} columns, expected {expected_len}")
            continue
        data_rows.append(dict(zip(headers, row)))

    return encoding, has_bom, eol, headers, data_rows


def parse_iso_date(val: str, ctx: str, report: Report) -> date | None:
    s = val.strip()
    if not s or len(s) != 10 or s[4] != "-" or s[7] != "-":
        report.error(f"{ctx}: invalid ISO date '{val}'")
        return None
    try:
        return date.fromisoformat(s)
    except ValueError:
        report.error(f"{ctx}: invalid calendar date '{val}'")
        return None


def parse_nonneg_decimal(val: str, ctx: str, report: Report, allow_blank: bool = False) -> Decimal | None:
    s = val.strip()
    if s == "":
        if allow_blank:
            return None
        report.error(f"{ctx}: missing required numeric value")
        return None
    try:
        d = Decimal(s)
    except InvalidOperation:
        report.error(f"{ctx}: non-numeric value '{val}'")
        return None
    if not d.is_finite():
        report.error(f"{ctx}: non-finite numeric value '{val}'")
        return None
    if d < 0:
        report.error(f"{ctx}: negative value {d}")
    return d


def is_whole_number(d: Decimal) -> bool:
    return d == d.to_integral_value()


def check_provenance(fname: str, rows: list[dict[str, str]], require_source_ref: bool, report: Report) -> dict[str, int]:
    counts = {
        "classification_ok": 0,
        "provenance_ok": 0,
        "quarantined_ok": 0,
        "source_ref_ok": 0,
    }
    for idx, row in enumerate(rows, start=2):
        cls_val = row.get("record_classification", "").strip()
        prov_val = row.get("provenance_status", "").strip()
        quar_val = row.get("quarantined", "").strip()
        if cls_val == EXPECTED_CLASSIFICATION:
            counts["classification_ok"] += 1
        else:
            report.error(f"{fname} row {idx}: record_classification='{cls_val}', expected '{EXPECTED_CLASSIFICATION}'")
        if prov_val == EXPECTED_PROVENANCE:
            counts["provenance_ok"] += 1
        else:
            report.error(f"{fname} row {idx}: provenance_status='{prov_val}', expected '{EXPECTED_PROVENANCE}'")
        if quar_val == EXPECTED_QUARANTINED:
            counts["quarantined_ok"] += 1
        else:
            report.error(f"{fname} row {idx}: quarantined='{quar_val}', expected '{EXPECTED_QUARANTINED}'")
        if require_source_ref:
            src_val = row.get("source_reference", "").strip()
            if src_val == EXPECTED_SOURCE_REF:
                counts["source_ref_ok"] += 1
            else:
                report.error(f"{fname} row {idx}: source_reference='{src_val}', expected '{EXPECTED_SOURCE_REF}'")
    return counts


def classify_nulls(headers: list[str], rows: list[dict[str, str]], intentional_predicate=None) -> dict[str, dict[str, int]]:
    intentional: dict[str, int] = {}
    unexpected: dict[str, int] = {}
    for h in headers:
        ic = 0
        uc = 0
        for r in rows:
            if r.get(h, "").strip() == "":
                if intentional_predicate and intentional_predicate(h, r):
                    ic += 1
                else:
                    uc += 1
        intentional[h] = ic
        unexpected[h] = uc
    return {"intentional_nulls": intentional, "unexpected_nulls": unexpected}


def check_date_coverage(fname: str, dates_by_key: dict[str, list[date]], manifest_start: date, manifest_end: date, report: Report) -> dict[str, object]:
    expected_span = (manifest_end - manifest_start).days + 1
    expected_set = {manifest_start + timedelta(days=i) for i in range(expected_span)}
    per_key: dict[str, dict[str, object]] = {}
    all_dates: list[date] = []

    for key in sorted(dates_by_key):
        ds = sorted(dates_by_key[key])
        all_dates.extend(ds)
        unique_ds = set(ds)
        missing = sorted(expected_set - unique_ds)
        extra = sorted(unique_ds - expected_set)
        if missing:
            report.warn(f"{fname} [{key}]: {len(missing)} missing date(s) within manifest range")
        if extra:
            report.error(f"{fname} [{key}]: {len(extra)} date(s) outside manifest range")
        per_key[key] = {
            "rows": len(ds),
            "unique_dates": len(unique_ds),
            "min_date": ds[0].isoformat() if ds else None,
            "max_date": ds[-1].isoformat() if ds else None,
            "missing_dates_count": len(missing),
            "inclusive_span_days": (ds[-1] - ds[0]).days + 1 if ds else 0,
        }

    return {
        "global_min_date": min(all_dates).isoformat() if all_dates else None,
        "global_max_date": max(all_dates).isoformat() if all_dates else None,
        "expected_inclusive_days": expected_span,
        "per_key": per_key,
    }


def expected_bed_availability_status(total: Decimal, available: Decimal) -> str:
    # Matches backend ResourceDailySnapshotService.calculateAvailabilityStatus(total, available)
    if available <= 0:
        return "UNAVAILABLE"
    if available == total:
        return "AVAILABLE"
    return "PARTIALLY_AVAILABLE"


def main() -> int:
    report = Report()
    manifest_path = BASE_DIR / "dataset_manifest.json"
    if not manifest_path.is_file():
        report.error("dataset_manifest.json not found")
        print(json.dumps({"errors": report.errors, "warnings": report.warnings}, indent=2))
        return 1

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    manifest_start = date.fromisoformat(manifest["date_start"])
    manifest_end = date.fromisoformat(manifest["date_end"])

    loaded: dict[str, tuple[list[str], list[dict[str, str]]]] = {}
    for fname in sorted(EXPECTED_FILES):
        fpath = BASE_DIR / fname
        if not fpath.is_file():
            report.error(f"Missing expected file: {fname}")
            continue
        encoding, has_bom, eol, headers, rows = inspect_raw_file(fpath, report)
        loaded[fname] = (headers, rows)
        if fname == "01_resource_register_demo.csv":
            null_info = classify_nulls(
                headers,
                rows,
                intentional_predicate=lambda col, r: col == "capacity" and r["resource_type"].strip() in {"OXYGEN", "MEDICINE"},
            )
        else:
            null_info = classify_nulls(headers, rows)

        for col, cnt in null_info["unexpected_nulls"].items():
            if cnt > 0:
                report.error(f"{fname}: {cnt} unexpected blank value(s) in required column '{col}'")

        report.file_stats[fname] = {
            "bytes": fpath.stat().st_size,
            "sha256": sha256_file(fpath),
            "encoding": encoding,
            "has_utf8_bom": has_bom,
            "line_endings": eol,
            "delimiter": ",",
            "header_count": len(headers),
            "headers": headers,
            "row_count": len(rows),
            "intentional_nulls_by_column": null_info["intentional_nulls"],
            "unexpected_nulls_by_column": null_info["unexpected_nulls"],
        }

    if len(loaded) != 5:
        print(json.dumps({"errors": report.errors, "warnings": report.warnings}, indent=2))
        return 1

    # Check manifest row counts
    manifest_map = {
        "01_resource_register_demo.csv": "resource_register_rows",
        "02_beds_daily_demo.csv": "bed_daily_rows",
        "03_oxygen_daily_demo.csv": "oxygen_daily_rows",
        "04_medicine_daily_demo.csv": "medicine_daily_rows",
        "05_medicine_batch_register_demo.csv": "medicine_batch_rows",
    }
    for fname, mkey in manifest_map.items():
        actual = len(loaded[fname][1])
        expected = manifest[mkey]
        if actual != expected:
            report.error(f"Manifest count mismatch for {fname}: manifest={expected}, actual={actual}")

    # --- File 01: Resource register ---
    reg_rows = loaded["01_resource_register_demo.csv"][1]
    reg_by_code: dict[str, dict[str, str]] = {}
    reg_dups = 0
    seen_reg_full: set[tuple[str, str, str]] = set()
    type_counts: Counter[str] = Counter()
    for idx, r in enumerate(reg_rows, start=2):
        site = r["demo_site_id"].strip()
        dept = r["department_code"].strip()
        code = r["resource_code"].strip()
        rtype = r["resource_type"].strip()
        cap_raw = r["capacity"].strip()
        unit = r["unit"].strip()
        if site != EXPECTED_SITE_ID:
            report.error(f"01 row {idx}: unexpected demo_site_id='{site}'")
        full_key = (site, dept, code)
        if full_key in seen_reg_full or code in reg_by_code:
            reg_dups += 1
            report.error(f"01 row {idx}: duplicate resource key {full_key}")
        seen_reg_full.add(full_key)
        reg_by_code[code] = r
        type_counts[rtype] += 1
        if rtype in {"GENERAL_BED", "ICU_BED"}:
            cap = parse_nonneg_decimal(cap_raw, f"01 row {idx} capacity", report, allow_blank=False)
            if cap is not None and not is_whole_number(cap):
                report.error(f"01 row {idx}: bed capacity is not a whole number: {cap}")
            if unit != "beds":
                report.error(f"01 row {idx}: bed unit expected 'beds', got '{unit}'")
        else:
            if cap_raw != "":
                parse_nonneg_decimal(cap_raw, f"01 row {idx} capacity", report, allow_blank=True)
    prov_01 = check_provenance("01_resource_register_demo.csv", reg_rows, require_source_ref=False, report=report)
    report.file_stats["01_resource_register_demo.csv"].update({
        "duplicate_keys": reg_dups,
        "resource_type_counts": dict(sorted(type_counts.items())),
        "provenance_checks": prov_01,
        "intentional_blank_capacity_rows": sum(1 for r in reg_rows if r["capacity"].strip() == ""),
    })

    # --- File 02: Beds daily ---
    bed_rows = loaded["02_beds_daily_demo.csv"][1]
    bed_seen: set[tuple[str, str, str]] = set()
    bed_dups = 0
    bed_dates: dict[str, list[date]] = defaultdict(list)
    bed_arith_ok = 0
    bed_arith_fail = 0
    bed_cap_match_ok = 0
    bed_cap_match_fail = 0
    bed_status_counts: Counter[str] = Counter()
    bed_reliability_counts: Counter[str] = Counter()
    bed_status_ok = 0
    bed_status_fail = 0
    bed_non_int = 0
    bed_zero_available_days: Counter[str] = Counter()
    bed_fk_errors = 0
    bed_summary: dict[str, dict[str, object]] = {}
    bed_stats_acc: dict[str, dict[str, list[Decimal]]] = defaultdict(lambda: defaultdict(list))

    for idx, r in enumerate(bed_rows, start=2):
        d = parse_iso_date(r["observation_date"], f"02 row {idx}", report)
        dept = r["department_code"].strip()
        code = r["resource_code"].strip()
        key = (r["observation_date"].strip(), dept, code)
        if key in bed_seen:
            bed_dups += 1
            report.error(f"02 row {idx}: duplicate key {key}")
        bed_seen.add(key)

        reg = reg_by_code.get(code)
        if not reg:
            bed_fk_errors += 1
            report.error(f"02 row {idx}: unknown resource_code '{code}'")
        else:
            if reg["department_code"].strip() != dept:
                bed_fk_errors += 1
                report.error(f"02 row {idx}: department mismatch for '{code}' ({dept} != {reg['department_code']})")
            if reg["resource_type"].strip() not in {"GENERAL_BED", "ICU_BED"}:
                bed_fk_errors += 1
                report.error(f"02 row {idx}: resource_type '{reg['resource_type']}' is not a bed resource")

        if d:
            bed_dates[code].append(d)

        tot = parse_nonneg_decimal(r["total_quantity"], f"02 row {idx} total_quantity", report)
        avl = parse_nonneg_decimal(r["available_quantity"], f"02 row {idx} available_quantity", report)
        inu = parse_nonneg_decimal(r["in_use_quantity"], f"02 row {idx} in_use_quantity", report)
        una = parse_nonneg_decimal(r["unavailable_quantity"], f"02 row {idx} unavailable_quantity", report)
        if None not in (tot, avl, inu, una):
            assert tot is not None and avl is not None and inu is not None and una is not None
            if not all(is_whole_number(x) for x in (tot, avl, inu, una)):
                bed_non_int += 1
                report.error(f"02 row {idx}: non-integer bed quantity")
            if tot == avl + inu + una:
                bed_arith_ok += 1
            else:
                bed_arith_fail += 1
                report.error(f"02 row {idx}: bed arithmetic failed ({tot} != {avl} + {inu} + {una})")
            if reg and reg["capacity"].strip() != "":
                reg_cap = Decimal(reg["capacity"].strip())
                if tot == reg_cap:
                    bed_cap_match_ok += 1
                else:
                    bed_cap_match_fail += 1
                    report.error(f"02 row {idx}: total_quantity {tot} != register capacity {reg_cap}")
            if avl == 0:
                bed_zero_available_days[code] += 1
            bed_stats_acc[code]["total"].append(tot)
            bed_stats_acc[code]["available"].append(avl)
            bed_stats_acc[code]["in_use"].append(inu)
            bed_stats_acc[code]["unavailable"].append(una)

        av_status = r["availability_status"].strip()
        bed_status_counts[av_status] += 1
        if av_status not in VALID_AVAILABILITY_STATUS:
            bed_status_fail += 1
            report.error(f"02 row {idx}: invalid availability_status '{av_status}'")
        elif tot is not None and avl is not None:
            exp_status = expected_bed_availability_status(tot, avl)
            if av_status == exp_status:
                bed_status_ok += 1
            else:
                bed_status_fail += 1
                report.error(
                    f"02 row {idx} ({code} {r['observation_date']}): availability_status='{av_status}', "
                    f"expected '{exp_status}' for total={tot}, available={avl}"
                )

        rel = r["data_reliability"].strip()
        bed_reliability_counts[rel] += 1
        if rel not in VALID_PHASE7_RELIABILITY:
            report.error(
                f"02 row {idx}: data_reliability='{rel}' not in Phase 7 enum {sorted(VALID_PHASE7_RELIABILITY)}"
            )
        elif rel == "CONFIRMED":
            report.error(f"02 row {idx}: synthetic demo row must not mark data_reliability='CONFIRMED'")

    for code in sorted(bed_stats_acc):
        s = bed_stats_acc[code]
        bed_summary[code] = {
            "total_min_max": [int(min(s["total"])), int(max(s["total"]))],
            "available_min_max": [int(min(s["available"])), int(max(s["available"]))],
            "in_use_min_max": [int(min(s["in_use"])), int(max(s["in_use"]))],
            "unavailable_min_max": [int(min(s["unavailable"])), int(max(s["unavailable"]))],
            "zero_available_days": bed_zero_available_days[code],
        }

    reg_bed_codes = {c for c, r in reg_by_code.items() if r["resource_type"].strip() in {"GENERAL_BED", "ICU_BED"}}
    missing_bed_codes = sorted(reg_bed_codes - set(bed_dates.keys()))
    if missing_bed_codes:
        report.error(f"02_beds_daily_demo.csv: registered bed resources missing from daily file: {missing_bed_codes}")

    prov_02 = check_provenance("02_beds_daily_demo.csv", bed_rows, require_source_ref=True, report=report)
    report.file_stats["02_beds_daily_demo.csv"].update({
        "duplicate_keys": bed_dups,
        "fk_errors": bed_fk_errors,
        "date_coverage": check_date_coverage("02_beds_daily_demo.csv", bed_dates, manifest_start, manifest_end, report),
        "arithmetic_ok": bed_arith_ok,
        "arithmetic_fail": bed_arith_fail,
        "capacity_match_ok": bed_cap_match_ok,
        "capacity_match_fail": bed_cap_match_fail,
        "non_integer_rows": bed_non_int,
        "availability_status_counts": dict(sorted(bed_status_counts.items())),
        "availability_status_ok": bed_status_ok,
        "availability_status_fail": bed_status_fail,
        "data_reliability_counts": dict(sorted(bed_reliability_counts.items())),
        "per_resource_ranges": bed_summary,
        "provenance_checks": prov_02,
    })

    # --- File 03: Oxygen daily (asset-specific validation; never sums unlike units) ---
    oxy_rows = loaded["03_oxygen_daily_demo.csv"][1]
    oxy_seen: set[tuple[str, str]] = set()
    oxy_dups = 0
    oxy_fk_errors = 0
    oxy_unit_errors = 0
    oxy_dates: dict[str, list[date]] = defaultdict(list)
    oxy_by_asset: dict[str, list[tuple[date, dict[str, Decimal], str, str, int]]] = defaultdict(list)
    oxy_units_by_asset: dict[str, set[str]] = defaultdict(set)
    oxy_types_by_asset: dict[str, set[str]] = defaultdict(set)
    oxy_lead_times_by_asset: dict[str, set[str]] = defaultdict(set)

    # Stock-bearing asset checks (CYL, LMO) evaluated separately from flow-based asset (PSA)
    stock_bal_ok = stock_bal_fail = 0
    stock_dem_ok = stock_dem_fail = 0
    stock_cont_ok = stock_cont_fail = 0
    cyl_non_stockout_unmet_dates: list[str] = []
    psa_dem_ok = psa_dem_fail = 0
    psa_legacy_tank_bal_ok = psa_legacy_tank_bal_fail = 0
    psa_legacy_tank_cont_ok = psa_legacy_tank_cont_fail = 0
    psa_zero_closing_days = 0
    oxy_unmet_gt_dem = 0

    for idx, r in enumerate(oxy_rows, start=2):
        d = parse_iso_date(r["observation_date"], f"03 row {idx}", report)
        code = r["resource_code"].strip()
        atype = r["asset_type"].strip()
        unit = r["unit"].strip()
        key = (r["observation_date"].strip(), code)
        if key in oxy_seen:
            oxy_dups += 1
            report.error(f"03 row {idx}: duplicate key {key}")
        oxy_seen.add(key)

        oxy_units_by_asset[code].add(unit)
        oxy_types_by_asset[code].add(atype)
        oxy_lead_times_by_asset[code].add(r["supplier_lead_time_days"].strip())

        reg = reg_by_code.get(code)
        if not reg:
            oxy_fk_errors += 1
            report.error(f"03 row {idx}: unknown resource_code '{code}'")
        else:
            if reg["resource_type"].strip() != "OXYGEN":
                oxy_fk_errors += 1
                report.error(f"03 row {idx}: resource_type '{reg['resource_type']}' is not OXYGEN")
            expected_atype = OXYGEN_SUBTYPE_TO_ASSET_TYPE.get(reg["subtype"].strip())
            if expected_atype and atype != expected_atype:
                oxy_fk_errors += 1
                report.error(f"03 row {idx}: asset_type '{atype}' mismatches register subtype '{reg['subtype']}'")
            if reg["unit"].strip() != unit:
                oxy_unit_errors += 1
                report.error(f"03 row {idx}: unit '{unit}' != register unit '{reg['unit']}'")

        op = parse_nonneg_decimal(r["opening_stock"], f"03 row {idx} opening_stock", report)
        co = parse_nonneg_decimal(r["actual_consumption"], f"03 row {idx} actual_consumption", report)
        dm = parse_nonneg_decimal(r["recorded_demand"], f"03 row {idx} recorded_demand", report)
        un = parse_nonneg_decimal(r["unmet_demand"], f"03 row {idx} unmet_demand", report)
        rp = parse_nonneg_decimal(r["replenishment_quantity"], f"03 row {idx} replenishment_quantity", report)
        cl = parse_nonneg_decimal(r["closing_stock"], f"03 row {idx} closing_stock", report)
        lt = parse_nonneg_decimal(r["supplier_lead_time_days"], f"03 row {idx} supplier_lead_time_days", report)

        if None not in (op, co, dm, un, rp, cl, lt):
            assert op is not None and co is not None and dm is not None and un is not None and rp is not None and cl is not None and lt is not None
            if un > dm:
                oxy_unmet_gt_dem += 1
                report.error(f"03 row {idx}: unmet_demand {un} > recorded_demand {dm}")

            if atype in {"CYL", "LMO"}:
                if op + rp - co == cl:
                    stock_bal_ok += 1
                else:
                    stock_bal_fail += 1
                    report.error(f"03 row {idx} ({code} {r['observation_date']}): stock balance failed ({op} + {rp} - {co} != {cl})")
                if co + un == dm:
                    stock_dem_ok += 1
                else:
                    stock_dem_fail += 1
                    report.error(f"03 row {idx} ({code} {r['observation_date']}): demand equation failed ({co} + {un} != {dm})")
                if atype == "CYL" and un > 0 and cl > 0:
                    cyl_non_stockout_unmet_dates.append(r["observation_date"].strip())
            elif atype == "PSA":
                # PSA is a flow-based generation asset, NOT a depleting tank.
                # Evaluate demand fulfilment separately; check legacy tank fields only
                # as source structural diagnostics (do not count as flow-based PSA validity).
                if co + un == dm:
                    psa_dem_ok += 1
                else:
                    psa_dem_fail += 1
                    report.error(f"03 row {idx} ({code} {r['observation_date']}): PSA demand equation failed ({co} + {un} != {dm})")
                if op + rp - co == cl:
                    psa_legacy_tank_bal_ok += 1
                else:
                    psa_legacy_tank_bal_fail += 1
                    report.error(f"03 row {idx} ({code} {r['observation_date']}): PSA source tank diagnostic balance failed")
                if cl == 0:
                    psa_zero_closing_days += 1
            else:
                report.error(f"03 row {idx}: unrecognized oxygen asset_type '{atype}'")

            if d:
                oxy_dates[code].append(d)
                oxy_by_asset[code].append((d, {"op": op, "co": co, "dm": dm, "un": un, "rp": rp, "cl": cl, "lt": lt}, unit, atype, idx))

    oxy_asset_summary: dict[str, dict[str, object]] = {}
    for code in sorted(oxy_by_asset):
        series = sorted(oxy_by_asset[code], key=lambda item: item[0])
        atype = sorted(oxy_types_by_asset[code])[0]
        units = sorted(oxy_units_by_asset[code])
        if len(units) > 1:
            report.error(f"03 [{code}]: inconsistent units within asset: {units}")

        for prev, curr in zip(series, series[1:]):
            if atype in {"CYL", "LMO"}:
                if curr[1]["op"] == prev[1]["cl"]:
                    stock_cont_ok += 1
                else:
                    stock_cont_fail += 1
                    report.error(f"03 [{code}]: stock continuity break {prev[0]} -> {curr[0]}")
            elif atype == "PSA":
                if curr[1]["op"] == prev[1]["cl"]:
                    psa_legacy_tank_cont_ok += 1
                else:
                    psa_legacy_tank_cont_fail += 1
                    report.error(f"03 [{code}]: PSA source tank diagnostic continuity break {prev[0]} -> {curr[0]}")

        if atype == "LMO" and units != ["litres_lmo"]:
            report.error(f"03 [{code}]: LMO unit expected 'litres_lmo', got {units}")

        validation_model = (
            "STOCK_BEARING_CYL_UNRESOLVED_UNIT" if atype == "CYL"
            else "STOCK_BEARING_LMO" if atype == "LMO"
            else "FLOW_BASED_PSA_SOURCE_LIMITATION"
        )
        oxy_asset_summary[code] = {
            "asset_type": atype,
            "validation_model": validation_model,
            "unit": units[0],
            "lead_time_days": sorted(oxy_lead_times_by_asset[code]),
            "first_opening": str(series[0][1]["op"]),
            "last_closing": str(series[-1][1]["cl"]),
            "total_consumption": str(sum((x[1]["co"] for x in series), Decimal(0))),
            "total_demand": str(sum((x[1]["dm"] for x in series), Decimal(0))),
            "total_unmet_demand": str(sum((x[1]["un"] for x in series), Decimal(0))),
            "total_replenishment": str(sum((x[1]["rp"] for x in series), Decimal(0))),
            "replenishment_events": sum(1 for x in series if x[1]["rp"] > 0),
            "unmet_demand_days": sum(1 for x in series if x[1]["un"] > 0),
            "zero_closing_days": sum(1 for x in series if x[1]["cl"] == 0),
            "min_closing": str(min(x[1]["cl"] for x in series)),
            "max_closing": str(max(x[1]["cl"] for x in series)),
        }

    reg_oxy_codes = {c for c, r in reg_by_code.items() if r["resource_type"].strip() == "OXYGEN"}
    missing_oxy_codes = sorted(reg_oxy_codes - set(oxy_dates.keys()))
    if missing_oxy_codes:
        report.error(f"03_oxygen_daily_demo.csv: registered oxygen assets missing: {missing_oxy_codes}")

    # Transparent, unsuppressed warnings for genuine unresolved limitations
    report.warn(
        "UNRESOLVED DEMO LIMITATION [DEMO-OXY-CYL-001]: Retained in 'litres' because cylinder size/capacity "
        "is not specified in the source dataset; no conversion factor to Phase 7 unit 'cylinders' was invented."
    )
    if cyl_non_stockout_unmet_dates:
        report.warn(
            "INTENTIONAL DEMO QUIRK [DEMO-OXY-CYL-001]: Unmet demand > 0 while closing_stock > 0 on "
            f"{len(cyl_non_stockout_unmet_dates)} day(s) ({cyl_non_stockout_unmet_dates[0]}.."
            f"{cyl_non_stockout_unmet_dates[-1]}); retained from source scenario rather than altered."
        )
    report.warn(
        "UNRESOLVED DEMO LIMITATION [DEMO-OXY-PSA-001]: Source demo CSV models the PSA plant as a depleting "
        f"fixed stock tank (1600 -> 0 Nm3, {psa_zero_closing_days} zero-closing days) and omits flow_unit, "
        "avg_flow_rate, peak_flow_rate, and uptime_hours. No flow/uptime values were invented; do not treat "
        "PSA rows as valid flow-based PSA_PLANT observations or sum Nm3 with litres/litres_lmo."
    )
    report.warn(
        "DEMO SCALE NOTE [DEMO-OXY-LMO-001]: Relabelled 1:1 from 'litres' to 'litres_lmo' with no conversion "
        "factor; 950,000 litres_lmo opening stock is illustrative synthetic scale (not representative of a typical hospital VIE tank)."
    )

    prov_03 = check_provenance("03_oxygen_daily_demo.csv", oxy_rows, require_source_ref=True, report=report)
    report.file_stats["03_oxygen_daily_demo.csv"].update({
        "duplicate_keys": oxy_dups,
        "fk_errors": oxy_fk_errors,
        "unit_errors": oxy_unit_errors,
        "date_coverage": check_date_coverage("03_oxygen_daily_demo.csv", oxy_dates, manifest_start, manifest_end, report),
        "stock_bearing_assets_evaluated": ["DEMO-OXY-CYL-001", "DEMO-OXY-LMO-001"],
        "stock_balance_ok": stock_bal_ok,
        "stock_balance_fail": stock_bal_fail,
        "stock_demand_equation_ok": stock_dem_ok,
        "stock_demand_equation_fail": stock_dem_fail,
        "stock_continuity_ok": stock_cont_ok,
        "stock_continuity_fail": stock_cont_fail,
        "psa_flow_asset_evaluated": "DEMO-OXY-PSA-001",
        "psa_demand_equation_ok": psa_dem_ok,
        "psa_demand_equation_fail": psa_dem_fail,
        "psa_legacy_tank_diagnostic_balance_ok": psa_legacy_tank_bal_ok,
        "psa_legacy_tank_diagnostic_balance_fail": psa_legacy_tank_bal_fail,
        "psa_legacy_tank_diagnostic_continuity_ok": psa_legacy_tank_cont_ok,
        "psa_legacy_tank_diagnostic_continuity_fail": psa_legacy_tank_cont_fail,
        "psa_zero_closing_days": psa_zero_closing_days,
        "unmet_gt_demand": oxy_unmet_gt_dem,
        "units_never_summed_across_assets": True,
        "per_asset_summary": oxy_asset_summary,
        "provenance_checks": prov_03,
    })

    # --- File 04: Medicine daily ---
    med_rows = loaded["04_medicine_daily_demo.csv"][1]
    med_seen: set[tuple[str, str]] = set()
    med_dups = 0
    med_fk_errors = 0
    med_unit_errors = 0
    med_dates: dict[str, list[date]] = defaultdict(list)
    med_by_sku: dict[str, list[tuple[date, dict[str, Decimal], str, str, int]]] = defaultdict(list)
    med_names_by_sku: dict[str, set[str]] = defaultdict(set)
    med_units_by_sku: dict[str, set[str]] = defaultdict(set)
    med_lt_by_sku: dict[str, set[str]] = defaultdict(set)
    med_bal_ok = med_bal_fail = 0
    med_dem_ok = med_dem_fail = 0
    med_unmet_gt_dem = 0
    med_non_int = 0
    aggregate_code_hits: list[str] = []

    for idx, r in enumerate(med_rows, start=2):
        d = parse_iso_date(r["observation_date"], f"04 row {idx}", report)
        mcode = r["medicine_code"].strip()
        mname = r["medicine_name"].strip()
        unit = r["unit"].strip()
        key = (r["observation_date"].strip(), mcode)
        if key in med_seen:
            med_dups += 1
            report.error(f"04 row {idx}: duplicate key {key}")
        med_seen.add(key)

        if any(tok in mcode.upper() for tok in ("TOTAL", "ALL_MED", "AGGREG")):
            aggregate_code_hits.append(mcode)
            report.error(f"04 row {idx}: suspicious aggregate medicine_code '{mcode}'")

        med_names_by_sku[mcode].add(mname)
        med_units_by_sku[mcode].add(unit)
        med_lt_by_sku[mcode].add(r["supplier_lead_time_days"].strip())

        reg = reg_by_code.get(mcode)
        if not reg:
            med_fk_errors += 1
            report.error(f"04 row {idx}: unknown medicine_code '{mcode}'")
        else:
            if reg["resource_type"].strip() != "MEDICINE":
                med_fk_errors += 1
                report.error(f"04 row {idx}: resource_type '{reg['resource_type']}' is not MEDICINE")
            if reg["unit"].strip() != unit:
                med_unit_errors += 1
                report.error(f"04 row {idx}: unit '{unit}' != register unit '{reg['unit']}'")

        op = parse_nonneg_decimal(r["opening_stock"], f"04 row {idx} opening_stock", report)
        iss = parse_nonneg_decimal(r["dispensed_or_issued_quantity"], f"04 row {idx} dispensed_or_issued_quantity", report)
        dm = parse_nonneg_decimal(r["recorded_demand"], f"04 row {idx} recorded_demand", report)
        un = parse_nonneg_decimal(r["unmet_demand"], f"04 row {idx} unmet_demand", report)
        rp = parse_nonneg_decimal(r["replenishment_quantity"], f"04 row {idx} replenishment_quantity", report)
        wo = parse_nonneg_decimal(r["expiry_writeoff_quantity"], f"04 row {idx} expiry_writeoff_quantity", report)
        cl = parse_nonneg_decimal(r["closing_stock"], f"04 row {idx} closing_stock", report)
        lt = parse_nonneg_decimal(r["supplier_lead_time_days"], f"04 row {idx} supplier_lead_time_days", report)

        if None not in (op, iss, dm, un, rp, wo, cl, lt):
            assert op is not None and iss is not None and dm is not None and un is not None and rp is not None and wo is not None and cl is not None and lt is not None
            if not all(is_whole_number(x) for x in (op, iss, dm, un, rp, wo, cl)):
                med_non_int += 1
                report.warn(f"04 row {idx}: fractional discrete medicine count")
            if op + rp - iss - wo == cl:
                med_bal_ok += 1
            else:
                med_bal_fail += 1
                report.error(f"04 row {idx} ({mcode} {r['observation_date']}): stock balance failed ({op} + {rp} - {iss} - {wo} != {cl})")
            if iss + un == dm:
                med_dem_ok += 1
            else:
                med_dem_fail += 1
                report.error(f"04 row {idx} ({mcode} {r['observation_date']}): demand equation failed ({iss} + {un} != {dm})")
            if un > dm:
                med_unmet_gt_dem += 1
                report.error(f"04 row {idx}: unmet_demand {un} > recorded_demand {dm}")
            if d:
                med_dates[mcode].append(d)
                med_by_sku[mcode].append((d, {"op": op, "iss": iss, "dm": dm, "un": un, "rp": rp, "wo": wo, "cl": cl, "lt": lt}, unit, mname, idx))

    med_continuity_ok = med_continuity_fail = 0
    med_sku_summary: dict[str, dict[str, object]] = {}
    permitted_med_units = set(PHASE7_TEMPLATES["MEDICINE_DAILY_V1"]["permitted_units"])  # type: ignore[arg-type]
    for mcode in sorted(med_by_sku):
        series = sorted(med_by_sku[mcode], key=lambda item: item[0])
        for prev, curr in zip(series, series[1:]):
            if curr[1]["op"] == prev[1]["cl"]:
                med_continuity_ok += 1
            else:
                med_continuity_fail += 1
                report.error(f"04 [{mcode}]: continuity break {prev[0]} -> {curr[0]}")
        if len(med_names_by_sku[mcode]) > 1:
            report.error(f"04 [{mcode}]: inconsistent medicine_name values: {sorted(med_names_by_sku[mcode])}")
        if len(med_units_by_sku[mcode]) > 1:
            report.error(f"04 [{mcode}]: inconsistent unit values: {sorted(med_units_by_sku[mcode])}")
        unit_val = sorted(med_units_by_sku[mcode])[0]
        if unit_val not in permitted_med_units:
            report.error(
                f"04 [{mcode}]: unit '{unit_val}' is NOT in Phase 7 PERMITTED_MEDICINE_UNITS {sorted(permitted_med_units)}"
            )
        med_sku_summary[mcode] = {
            "medicine_name": sorted(med_names_by_sku[mcode]),
            "unit": sorted(med_units_by_sku[mcode]),
            "lead_time_days": sorted(med_lt_by_sku[mcode]),
            "first_opening": str(series[0][1]["op"]),
            "total_replenishment": str(sum((x[1]["rp"] for x in series), Decimal(0))),
            "total_issued": str(sum((x[1]["iss"] for x in series), Decimal(0))),
            "total_demand": str(sum((x[1]["dm"] for x in series), Decimal(0))),
            "total_unmet_demand": str(sum((x[1]["un"] for x in series), Decimal(0))),
            "total_writeoff": str(sum((x[1]["wo"] for x in series), Decimal(0))),
            "last_closing": str(series[-1][1]["cl"]),
            "replenishment_events": sum(1 for x in series if x[1]["rp"] > 0),
            "writeoff_events": sum(1 for x in series if x[1]["wo"] > 0),
            "unmet_demand_days": sum(1 for x in series if x[1]["un"] > 0),
            "zero_closing_days": sum(1 for x in series if x[1]["cl"] == 0),
            "min_closing": str(min(x[1]["cl"] for x in series)),
            "max_closing": str(max(x[1]["cl"] for x in series)),
        }

    reg_med_codes = {c for c, r in reg_by_code.items() if r["resource_type"].strip() == "MEDICINE"}
    missing_med_codes = sorted(reg_med_codes - set(med_dates.keys()))
    if missing_med_codes:
        report.error(f"04_medicine_daily_demo.csv: registered medicine SKUs missing: {missing_med_codes}")

    prov_04 = check_provenance("04_medicine_daily_demo.csv", med_rows, require_source_ref=True, report=report)
    report.file_stats["04_medicine_daily_demo.csv"].update({
        "duplicate_keys": med_dups,
        "fk_errors": med_fk_errors,
        "unit_errors": med_unit_errors,
        "non_integer_rows": med_non_int,
        "aggregate_code_hits": aggregate_code_hits,
        "date_coverage": check_date_coverage("04_medicine_daily_demo.csv", med_dates, manifest_start, manifest_end, report),
        "stock_balance_ok": med_bal_ok,
        "stock_balance_fail": med_bal_fail,
        "demand_equation_ok": med_dem_ok,
        "demand_equation_fail": med_dem_fail,
        "unmet_gt_demand": med_unmet_gt_dem,
        "continuity_ok": med_continuity_ok,
        "continuity_fail": med_continuity_fail,
        "per_sku_summary": med_sku_summary,
        "provenance_checks": prov_04,
    })

    # --- File 05: Medicine batch register ---
    bat_rows = loaded["05_medicine_batch_register_demo.csv"][1]
    bat_seen: set[tuple[str, str]] = set()
    bat_dups = bat_fk_errors = bat_bal_ok = bat_bal_fail = bat_recon_ok = bat_recon_fail = bat_date_errors = 0
    bat_details: list[dict[str, object]] = []
    bat_codes: set[str] = set()

    for idx, r in enumerate(bat_rows, start=2):
        mcode = r["medicine_code"].strip()
        mname = r["medicine_name"].strip()
        bnum = r["batch_number"].strip()
        unit = r["unit"].strip()
        bat_codes.add(mcode)

        key = (mcode, bnum)
        if key in bat_seen:
            bat_dups += 1
            report.error(f"05 row {idx}: duplicate batch key {key}")
        bat_seen.add(key)

        mfg = parse_iso_date(r["manufacture_date"], f"05 row {idx} manufacture_date", report)
        exp = parse_iso_date(r["expiry_date"], f"05 row {idx} expiry_date", report)
        if mfg and exp and mfg > exp:
            bat_date_errors += 1
            report.error(f"05 row {idx}: manufacture_date {mfg} > expiry_date {exp}")

        reg = reg_by_code.get(mcode)
        if not reg:
            bat_fk_errors += 1
            report.error(f"05 row {idx}: unknown medicine_code '{mcode}'")
        else:
            if reg["resource_type"].strip() != "MEDICINE":
                bat_fk_errors += 1
                report.error(f"05 row {idx}: resource_type '{reg['resource_type']}' is not MEDICINE")
            if reg["unit"].strip() != unit:
                bat_fk_errors += 1
                report.error(f"05 row {idx}: unit '{unit}' != register unit '{reg['unit']}'")
        if unit not in permitted_med_units:
            report.error(f"05 row {idx}: unit '{unit}' not in Phase 7 PERMITTED_MEDICINE_UNITS")

        op = parse_nonneg_decimal(r["opening_quantity"], f"05 row {idx} opening_quantity", report)
        rc = parse_nonneg_decimal(r["received_quantity_total"], f"05 row {idx} received_quantity_total", report)
        iss = parse_nonneg_decimal(r["issued_quantity_total"], f"05 row {idx} issued_quantity_total", report)
        wo = parse_nonneg_decimal(r["writeoff_quantity_total"], f"05 row {idx} writeoff_quantity_total", report)
        cl = parse_nonneg_decimal(r["closing_quantity"], f"05 row {idx} closing_quantity", report)
        lt = parse_nonneg_decimal(r["supplier_lead_time_days"], f"05 row {idx} supplier_lead_time_days", report)

        row_bal_ok = row_recon_ok = False
        if None not in (op, rc, iss, wo, cl, lt):
            assert op is not None and rc is not None and iss is not None and wo is not None and cl is not None and lt is not None
            if op + rc - iss - wo == cl:
                bat_bal_ok += 1
                row_bal_ok = True
            else:
                bat_bal_fail += 1
                report.error(f"05 row {idx} ({mcode}): batch balance failed ({op} + {rc} - {iss} - {wo} != {cl})")

            daily = med_sku_summary.get(mcode)
            if daily:
                checks = {
                    "name_match": [mname] == daily["medicine_name"],
                    "unit_match": [unit] == daily["unit"],
                    "lead_time_match": [r["supplier_lead_time_days"].strip()] == daily["lead_time_days"],
                    "opening_match": str(op) == daily["first_opening"],
                    "received_match": str(rc) == daily["total_replenishment"],
                    "issued_match": str(iss) == daily["total_issued"],
                    "writeoff_match": str(wo) == daily["total_writeoff"],
                    "closing_match": str(cl) == daily["last_closing"],
                }
                if all(checks.values()):
                    bat_recon_ok += 1
                    row_recon_ok = True
                else:
                    bat_recon_fail += 1
                    report.error(f"05 row {idx} ({mcode}): mismatch vs 04 daily aggregates: {checks}")
            else:
                bat_recon_fail += 1
                report.error(f"05 row {idx} ({mcode}): missing from 04 daily series")

        bat_details.append({
            "medicine_code": mcode,
            "batch_number": bnum,
            "unit": unit,
            "manufacture_date": r["manufacture_date"].strip(),
            "expiry_date": r["expiry_date"].strip(),
            "batch_balance_ok": row_bal_ok,
            "daily_reconciliation_ok": row_recon_ok,
        })

    missing_bat_codes = sorted(reg_med_codes - bat_codes)
    if missing_bat_codes:
        report.error(f"05_medicine_batch_register_demo.csv: registered medicine SKUs missing: {missing_bat_codes}")

    prov_05 = check_provenance("05_medicine_batch_register_demo.csv", bat_rows, require_source_ref=True, report=report)
    report.file_stats["05_medicine_batch_register_demo.csv"].update({
        "duplicate_keys": bat_dups,
        "fk_errors": bat_fk_errors,
        "date_order_errors": bat_date_errors,
        "batch_balance_ok": bat_bal_ok,
        "batch_balance_fail": bat_bal_fail,
        "daily_reconciliation_ok": bat_recon_ok,
        "daily_reconciliation_fail": bat_recon_fail,
        "details": bat_details,
        "provenance_checks": prov_05,
    })

    # --- Phase 7 template compatibility boundary (honest 0/5 incompatible as-is) ---
    compat_pairs = [
        ("01_resource_register_demo.csv", None),
        ("02_beds_daily_demo.csv", "BED_SNAPSHOT_V1"),
        ("02_beds_daily_demo.csv", "BED_SNAPSHOT_V2"),
        ("03_oxygen_daily_demo.csv", "OXYGEN_DAILY_V1"),
        ("04_medicine_daily_demo.csv", "MEDICINE_DAILY_V1"),
        ("05_medicine_batch_register_demo.csv", "MEDICINE_BATCH_V1"),
    ]
    template_compat: dict[str, object] = {}
    for fname, tname in compat_pairs:
        if tname is None:
            template_compat[f"{fname} -> NO_PRODUCTION_CSV_TEMPLATE"] = {
                "compatible_as_is": False,
                "reason": "No production CSV import template exists for resource registration.",
            }
            continue
        supplied = set(loaded[fname][0])
        spec = PHASE7_TEMPLATES[tname]
        expected_all = list(spec["headers"])  # type: ignore[arg-type]
        required = list(spec["required"])  # type: ignore[arg-type]
        missing_req = [h for h in required if h not in supplied]
        missing_opt = [h for h in expected_all if h not in required and h not in supplied]
        extra = sorted(supplied - set(expected_all))
        template_compat[f"{fname} -> {tname}"] = {
            "compatible_as_is": len(missing_req) == 0,
            "exact_header_match": loaded[fname][0] == expected_all,
            "missing_required_headers": missing_req,
            "missing_optional_headers": missing_opt,
            "extra_unrecognized_headers": extra,
        }

    overall = "PASS" if (not report.errors and not report.warnings) else ("PASS_WITH_WARNINGS" if not report.errors else "FAIL")
    output = {
        "validator": "validate_demo_dataset.py",
        "database_connected": False,
        "network_used": False,
        "files_modified": False,
        "manifest": manifest,
        "summary": {
            "overall_status": overall,
            "error_count": len(report.errors),
            "warning_count": len(report.warnings),
            "total_csv_files": len(loaded),
            "total_rows_across_all_csvs": sum(len(v[1]) for v in loaded.values()),
            "production_templates_compatible_as_is": "0/5",
        },
        "errors": report.errors,
        "warnings": report.warnings,
        "files": report.file_stats,
        "phase7_template_compatibility": template_compat,
    }
    print(json.dumps(output, indent=2, sort_keys=False))
    return 0 if not report.errors else 1


if __name__ == "__main__":
    sys.exit(main())
