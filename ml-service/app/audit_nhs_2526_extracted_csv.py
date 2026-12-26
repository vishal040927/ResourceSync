from pathlib import Path
from datetime import datetime, date
from collections import Counter
from openpyxl import load_workbook
import csv

ROOT = Path(r"D:\ResourceSync")

XLSX = ROOT / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
CSV_PATH = ROOT / "datasets/processed/nhs_uec_bed_observations_2526.csv"

SHEETS = {
    "Total G&A beds": {
        "category": "GENERAL_ACUTE",
        "metrics": {
            "Total G&A Beds Open": "open_beds",
            'Total G&A Beds Unavailable to non-covid admissions "void"': "unavailable_beds",
            "Total G&A beds occ'd": "occupied_beds",
        },
    },
    "Adult critical care": {
        "category": "ADULT_CRITICAL_CARE",
        "metrics": {
            "CC Adult Open": "open_beds",
            "CC Adult Occ": "occupied_beds",
        },
    },
    "Paediatric intensive care": {
        "category": "PAEDIATRIC_ICU",
        "metrics": {
            "Paed Int Care Open": "open_beds",
            "Paed Int Care Occ": "occupied_beds",
        },
    },
    "Neonatal critical care": {
        "category": "NEONATAL_ICU",
        "metrics": {
            "Neo Int Care Open": "open_beds",
            "Neo Int Care Occ": "occupied_beds",
        },
    },
}

EXPECTED_FIELDS = [
    "date", "provider_region", "provider_code", "provider_name",
    "resource_category", "open_beds", "open_status",
    "occupied_beds", "occupied_status",
    "unavailable_beds", "unavailable_status",
]

def parse_date(value):
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return None

def normalize_source(value):
    if value is None:
        return None, "MISSING"
    if isinstance(value, str):
        value = value.strip()
        if value.lower() in {"", "-", "–", "—", "n/a", "na"}:
            return None, "MISSING"
    try:
        number = float(value)
        return (int(number) if number.is_integer() else number), "OBSERVED"
    except (TypeError, ValueError):
        raise ValueError(f"Unexpected source value: {value!r}")

def normalize_csv(value):
    if value is None or value.strip() == "":
        return None
    number = float(value)
    return int(number) if number.is_integer() else number

def same_text(a, b):
    return str(a or "").strip() == str(b or "").strip()

print("===== BUILDING INDEPENDENT SOURCE REFERENCE =====")

wb = load_workbook(XLSX, data_only=True, read_only=False)
expected = {}

for sheet, config in SHEETS.items():
    ws = wb[sheet]
    current_date = None
    category = config["category"]

    for col in range(6, ws.max_column + 1):
        parsed = parse_date(ws.cell(14, col).value)
        if parsed is not None:
            current_date = parsed

        if current_date is None:
            continue

        metric = ws.cell(15, col).value
        if metric is None:
            continue

        metric = str(metric).strip()
        field = config["metrics"].get(metric)
        if field is None:
            continue

        for row in range(19, ws.max_row + 1):
            code = ws.cell(row, 4).value
            if code is None:
                continue

            code = str(code).strip()
            key = (current_date.isoformat(), code, category)

            if key not in expected:
                expected[key] = {
                    "provider_region": ws.cell(row, 2).value,
                    "provider_name": ws.cell(row, 5).value,
                    "open_beds": None,
                    "open_status": "MISSING",
                    "occupied_beds": None,
                    "occupied_status": "MISSING",
                    "unavailable_beds": None,
                    "unavailable_status": (
                        "MISSING" if category == "GENERAL_ACUTE"
                        else "NOT_APPLICABLE"
                    ),
                }

            value, status = normalize_source(
                ws.cell(row, col).value
            )

            expected[key][field] = value
            expected[key][field.replace("_beds", "_status")] = status

wb.close()

print("Expected source records:", len(expected))

print("\n===== READING EXTRACTED CSV =====")

with CSV_PATH.open(newline="", encoding="utf-8-sig") as f:
    reader = csv.DictReader(f)
    actual_fields = reader.fieldnames
    rows = list(reader)

print("CSV records:", len(rows))
print("CSV columns:", len(actual_fields or []))

schema_ok = actual_fields == EXPECTED_FIELDS
print("Schema exact match:", schema_ok)

actual = {}
duplicates = []

for row in rows:
    key = (
        row["date"],
        row["provider_code"],
        row["resource_category"],
    )

    if key in actual:
        duplicates.append(key)

    actual[key] = row

print("Duplicate keys:", len(duplicates))
print("Unique CSV keys:", len(actual))

print("\n===== SOURCE-TO-CSV VALUE COMPARISON =====")

mismatches = []

for key, source in expected.items():
    row = actual.get(key)

    if row is None:
        mismatches.append((key, "MISSING_CSV_RECORD"))
        continue

    for field in [
        "provider_region",
        "provider_name",
    ]:
        if not same_text(source[field], row[field]):
            mismatches.append(
                (key, field, source[field], row[field])
            )

    for field in [
        "open_beds",
        "occupied_beds",
        "unavailable_beds",
    ]:
        expected_value = source[field]
        actual_value = normalize_csv(row[field])

        if expected_value != actual_value:
            mismatches.append(
                (key, field, expected_value, actual_value)
            )

    for field in [
        "open_status",
        "occupied_status",
        "unavailable_status",
    ]:
        if source[field] != row[field]:
            mismatches.append(
                (key, field, source[field], row[field])
            )

extra_keys = set(actual) - set(expected)

print("Value/status mismatches:", len(mismatches))
print("Extra CSV records:", len(extra_keys))

for item in mismatches[:20]:
    print("MISMATCH:", item)

for item in sorted(extra_keys)[:10]:
    print("EXTRA:", item)

print("\n===== STATUS COUNTS =====")

for category in sorted({r["resource_category"] for r in rows}):
    subset = [r for r in rows if r["resource_category"] == category]

    print(
        category,
        "| open:", Counter(r["open_status"] for r in subset),
        "| occupied:", Counter(r["occupied_status"] for r in subset),
        "| unavailable:", Counter(r["unavailable_status"] for r in subset),
    )

print("\n===== FINAL AUDIT RESULT =====")

passed = (
    schema_ok
    and len(rows) == len(expected)
    and len(actual) == len(expected)
    and len(duplicates) == 0
    and len(extra_keys) == 0
    and len(mismatches) == 0
)

print("SOURCE-TO-CSV AUDIT:", "PASS" if passed else "FAIL")
print("===== AUDIT COMPLETE =====")

if not passed:
    raise SystemExit(1)
