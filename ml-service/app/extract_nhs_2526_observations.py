from pathlib import Path
from datetime import datetime, date
from collections import defaultdict
from openpyxl import load_workbook
import csv

ROOT = Path(r"D:\ResourceSync")

SOURCE = ROOT / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"

OUTPUT = ROOT / "datasets/processed/nhs_uec_bed_observations_2526.csv"

SHEETS = {
    "Total G&A beds": {
        "category": "GENERAL_ACUTE",
        "metrics": {
            "Total G&A Beds Open": "open_beds",
            'Total G&A Beds Unavailable to non-covid admissions "void"': "unavailable_beds",
            "Total G&A beds occ'd": "occupied_beds",
        },
        "unavailable_applicable": True,
    },
    "Adult critical care": {
        "category": "ADULT_CRITICAL_CARE",
        "metrics": {
            "CC Adult Open": "open_beds",
            "CC Adult Occ": "occupied_beds",
        },
        "unavailable_applicable": False,
    },
    "Paediatric intensive care": {
        "category": "PAEDIATRIC_ICU",
        "metrics": {
            "Paed Int Care Open": "open_beds",
            "Paed Int Care Occ": "occupied_beds",
        },
        "unavailable_applicable": False,
    },
    "Neonatal critical care": {
        "category": "NEONATAL_ICU",
        "metrics": {
            "Neo Int Care Open": "open_beds",
            "Neo Int Care Occ": "occupied_beds",
        },
        "unavailable_applicable": False,
    },
}

FIELDS = [
    "date",
    "provider_region",
    "provider_code",
    "provider_name",
    "resource_category",
    "open_beds",
    "open_status",
    "occupied_beds",
    "occupied_status",
    "unavailable_beds",
    "unavailable_status",
]

def parse_date(value):
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return None

def parse_value(value, sheet, cell):
    if value is None:
        return None, "MISSING"

    if isinstance(value, str):
        cleaned = value.strip()

        if cleaned.lower() in {"", "-", "–", "—", "n/a", "na"}:
            return None, "MISSING"

        value = cleaned

    try:
        numeric = float(value)
    except (TypeError, ValueError):
        raise ValueError(
            f"Unexpected non-numeric value in {sheet}!{cell}: {value!r}"
        )

    if numeric.is_integer():
        numeric = int(numeric)

    return numeric, "OBSERVED"

wb = load_workbook(SOURCE, data_only=True, read_only=False)

records = {}

for sheet_name, config in SHEETS.items():
    ws = wb[sheet_name]
    current_date = None
    category = config["category"]

    print(f"\nExtracting {sheet_name} -> {category}")

    for col in range(6, ws.max_column + 1):
        header_date = parse_date(ws.cell(14, col).value)

        if header_date is not None:
            current_date = header_date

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

            if key not in records:
                records[key] = {
                    "date": current_date.isoformat(),
                    "provider_region": ws.cell(row, 2).value,
                    "provider_code": code,
                    "provider_name": ws.cell(row, 5).value,
                    "resource_category": category,
                    "open_beds": None,
                    "open_status": "MISSING",
                    "occupied_beds": None,
                    "occupied_status": "MISSING",
                    "unavailable_beds": None,
                    "unavailable_status": (
                        "MISSING"
                        if config["unavailable_applicable"]
                        else "NOT_APPLICABLE"
                    ),
                }

            value, status = parse_value(
                ws.cell(row, col).value,
                sheet_name,
                ws.cell(row, col).coordinate,
            )

            records[key][field] = value
            records[key][field.replace("_beds", "_status")] = status

    print("Records accumulated:", sum(
        1 for key in records if key[2] == category
    ))

wb.close()

rows = sorted(
    records.values(),
    key=lambda x: (
        x["date"],
        x["provider_code"],
        x["resource_category"],
    ),
)

keys = [
    (r["date"], r["provider_code"], r["resource_category"])
    for r in rows
]

if len(keys) != len(set(keys)):
    raise ValueError("Duplicate provider/date/category records detected.")

OUTPUT.parent.mkdir(parents=True, exist_ok=True)

with OUTPUT.open("w", newline="", encoding="utf-8-sig") as f:
    writer = csv.DictWriter(f, fieldnames=FIELDS)
    writer.writeheader()
    writer.writerows(rows)

print("\n===== 2025-26 STANDARDIZED EXTRACTION =====")
print("Total records:", len(rows))
print("Unique records:", len(set(keys)))
print("Duplicate records:", len(keys) - len(set(keys)))

for category in sorted({r["resource_category"] for r in rows}):
    subset = [r for r in rows if r["resource_category"] == category]
    providers = len({r["provider_code"] for r in subset})
    dates = len({r["date"] for r in subset})
    missing_open = sum(r["open_status"] == "MISSING" for r in subset)
    missing_occupied = sum(
        r["occupied_status"] == "MISSING" for r in subset
    )

    print(
        category,
        "| records:", len(subset),
        "| providers:", providers,
        "| dates:", dates,
        "| missing open:", missing_open,
        "| missing occupied:", missing_occupied,
    )

print("\nOutput:", OUTPUT)
print("===== EXTRACTION COMPLETE =====")
