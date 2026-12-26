import csv
import math
from pathlib import Path

ROOT = Path(r"D:\ResourceSync")
BASE = ROOT / "datasets" / "processed" / "medicines"

MANIFEST = BASE / "SCMD_complete_84m_research_series.csv"
PANEL = BASE / "SCMD_research_candidates_strict_observations.csv"
REPORT = BASE / "SCMD_complete_84m_panel_verification.txt"

EXPECTED_SERIES = 92045
EXPECTED_ROWS = EXPECTED_SERIES * 84
FULL_MASK = (1 << 84) - 1

for path in (MANIFEST, PANEL):
    if not path.exists():
        raise FileNotFoundError(path)

expected = {}

with MANIFEST.open("r", newline="", encoding="utf-8-sig") as f:
    reader = csv.DictReader(f)
    for row in reader:
        key = (
            row["trust"],
            row["product_code"],
            row["unit_identifier"],
        )
        if key in expected:
            raise RuntimeError(f"Duplicate manifest series: {key}")
        expected[key] = (row["product_name"], row["unit_name"])

if len(expected) != EXPECTED_SERIES:
    raise RuntimeError(f"Manifest count mismatch: {len(expected)}")

masks = {key: 0 for key in expected}

rows_scanned = 0
matched_rows = 0
duplicate_records = 0
unexpected_months = 0
invalid_quantities = 0
negative_quantities = 0
product_name_mismatches = 0
unit_name_mismatches = 0
outside_cohort_rows = 0

with PANEL.open("r", newline="", encoding="utf-8-sig") as f:
    reader = csv.DictReader(f)

    required = {
        "YEAR_MONTH", "ODS_CODE", "VMP_SNOMED_CODE",
        "VMP_PRODUCT_NAME", "UNIT_OF_MEASURE_IDENTIFIER",
        "UNIT_OF_MEASURE_NAME", "TOTAL_QUANITY_IN_VMP_UNIT",
    }
    missing = required - set(reader.fieldnames or [])
    if missing:
        raise RuntimeError(f"Panel missing columns: {sorted(missing)}")

    for row in reader:
        rows_scanned += 1
        key = (
            row["ODS_CODE"],
            row["VMP_SNOMED_CODE"],
            row["UNIT_OF_MEASURE_IDENTIFIER"],
        )

        if key not in expected:
            outside_cohort_rows += 1
            continue

        matched_rows += 1
        expected_product, expected_unit = expected[key]

        if row["VMP_PRODUCT_NAME"] != expected_product:
            product_name_mismatches += 1

        if row["UNIT_OF_MEASURE_NAME"] != expected_unit:
            unit_name_mismatches += 1

        month = row["YEAR_MONTH"]
        if len(month) != 6 or not month.isdigit():
            unexpected_months += 1
            continue

        year = int(month[:4])
        mon = int(month[4:])
        month_index = (year - 2019) * 12 + (mon - 4)

        if not (0 <= month_index < 84):
            unexpected_months += 1
            continue

        bit = 1 << month_index
        if masks[key] & bit:
            duplicate_records += 1
        else:
            masks[key] |= bit

        try:
            quantity = float(row["TOTAL_QUANITY_IN_VMP_UNIT"])
            if not math.isfinite(quantity):
                invalid_quantities += 1
            elif quantity < 0:
                negative_quantities += 1
        except (ValueError, TypeError):
            invalid_quantities += 1

complete_series = sum(mask == FULL_MASK for mask in masks.values())
incomplete_series = EXPECTED_SERIES - complete_series
missing_month_slots = sum(84 - mask.bit_count() for mask in masks.values())

checks = {
    "Manifest series count": len(expected) == EXPECTED_SERIES,
    "Matched observation count": matched_rows == EXPECTED_ROWS,
    "All series have 84 months": complete_series == EXPECTED_SERIES,
    "No duplicate records": duplicate_records == 0,
    "No unexpected months": unexpected_months == 0,
    "No invalid quantities": invalid_quantities == 0,
    "No negative quantities": negative_quantities == 0,
    "Product names match": product_name_mismatches == 0,
    "Unit names match": unit_name_mismatches == 0,
}

lines = [
    "SCMD COMPLETE 84-MONTH PANEL VERIFICATION",
    "=" * 65,
    f"Panel rows scanned:              {rows_scanned:,}",
    f"Rows matching selected cohort:   {matched_rows:,}",
    f"Rows outside selected cohort:    {outside_cohort_rows:,}",
    f"Expected selected observations:  {EXPECTED_ROWS:,}",
    f"Selected series:                 {EXPECTED_SERIES:,}",
    f"Complete 84-month series:        {complete_series:,}",
    f"Incomplete series:               {incomplete_series:,}",
    f"Missing month slots:              {missing_month_slots:,}",
    f"Duplicate records:                {duplicate_records:,}",
    f"Unexpected months:                {unexpected_months:,}",
    f"Invalid quantities:               {invalid_quantities:,}",
    f"Negative quantities:              {negative_quantities:,}",
    f"Product-name mismatches:          {product_name_mismatches:,}",
    f"Unit-name mismatches:             {unit_name_mismatches:,}",
    "",
    "VALIDATION CHECKS",
]

for name, passed in checks.items():
    lines.append(f"{'PASS' if passed else 'FAIL'}: {name}")

success = all(checks.values())

lines += [
    "",
    f"RESULT: {'ALL CHECKS PASSED' if success else 'VALIDATION FAILED'}",
]

REPORT.write_text("\n".join(lines) + "\n", encoding="utf-8")
print("\n".join(lines))
print(f"\nReport: {REPORT}")

if not success:
    raise SystemExit(1)
