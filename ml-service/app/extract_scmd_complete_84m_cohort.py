import csv
from pathlib import Path

ROOT = Path(r"D:\ResourceSync")
SOURCE = ROOT / "datasets" / "processed" / "medicines" / "SCMD_research_candidates_strict_series.csv"
OUTPUT = ROOT / "datasets" / "processed" / "medicines" / "SCMD_complete_84m_research_series.csv"

EXPECTED_SERIES = 92045
EXPECTED_OBSERVATIONS = EXPECTED_SERIES * 84

required_columns = {
    "trust",
    "product_code",
    "product_name",
    "unit_identifier",
    "unit_name",
    "observed_months_expected",
    "expected_observations",
    "first_month",
    "last_month",
    "internal_missing_months",
    "negative_rows_in_source_audit",
    "product_name_variants",
}

if not SOURCE.exists():
    raise FileNotFoundError(f"Source manifest not found: {SOURCE}")

selected = []
source_count = 0

with SOURCE.open("r", newline="", encoding="utf-8-sig") as source_file:
    reader = csv.DictReader(source_file)

    missing_columns = required_columns - set(reader.fieldnames or [])
    if missing_columns:
        raise ValueError(f"Missing source columns: {sorted(missing_columns)}")

    for row in reader:
        source_count += 1

        if (
            int(row["observed_months_expected"]) == 84
            and row["first_month"] == "201904"
            and row["last_month"] == "202603"
            and int(row["internal_missing_months"]) == 0
            and int(row["negative_rows_in_source_audit"]) == 0
            and int(row["product_name_variants"]) == 1
        ):
            selected.append(row)

if source_count != 100514:
    raise RuntimeError(
        f"Unexpected source manifest count: {source_count}; expected 100514"
    )

if len(selected) != EXPECTED_SERIES:
    raise RuntimeError(
        f"Unexpected complete cohort count: {len(selected)}; "
        f"expected {EXPECTED_SERIES}"
    )

if sum(int(row["expected_observations"]) for row in selected) != EXPECTED_OBSERVATIONS:
    raise RuntimeError("Expected observation total does not equal 92,045 × 84")

OUTPUT.parent.mkdir(parents=True, exist_ok=True)

with OUTPUT.open("w", newline="", encoding="utf-8") as output_file:
    writer = csv.DictWriter(output_file, fieldnames=list(selected[0].keys()))
    writer.writeheader()
    writer.writerows(selected)

print("=" * 65)
print("SCMD COMPLETE 84-MONTH COHORT")
print("=" * 65)
print(f"Source manifest series:       {source_count:,}")
print(f"Selected complete series:     {len(selected):,}")
print(f"Months per series:             84")
print(f"Expected observations:         {EXPECTED_OBSERVATIONS:,}")
print(f"Period:                       201904 to 202603")
print(f"Internal gaps allowed:        0")
print(f"Negative quantities allowed:  0")
print(f"Product-name variants allowed: 1")
print(f"Output: {OUTPUT}")
print("RESULT: PASS")
