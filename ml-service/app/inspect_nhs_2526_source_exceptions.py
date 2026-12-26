import csv
from pathlib import Path
from datetime import datetime, date
from openpyxl import load_workbook

root = Path(r"D:\ResourceSync")
xlsx = root / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
old_csv = root / "datasets/processed/nhs_uec_bed_observations.csv"

sheets = [
    "Total G&A beds",
    "Adult G&A beds",
    "Paediatric G&A beds",
    "Adult critical care",
    "Paediatric intensive care",
    "Neonatal critical care",
]

def get_date(value):
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return None

print("\n===== PROVIDER PRESENT IN 2024-25 BUT ABSENT IN 2025-26 =====")

old_providers = {}
with old_csv.open(newline="", encoding="utf-8-sig") as f:
    for row in csv.DictReader(f):
        old_providers.setdefault(
            row["resource_category"], {}
        )[row["provider_code"]] = row["provider_name"]

wb = load_workbook(xlsx, data_only=True, read_only=False)

new_codes = {}
for sheet in sheets:
    ws = wb[sheet]
    new_codes[sheet] = {
        str(ws.cell(r, 4).value).strip()
        for r in range(19, ws.max_row + 1)
        if ws.cell(r, 4).value is not None
    }

for category in old_providers:
    old_codes = set(old_providers[category])
    common_sheet = {
        "GENERAL_ACUTE": "Total G&A beds",
        "ADULT_CRITICAL_CARE": "Adult critical care",
        "PAEDIATRIC_ICU": "Paediatric intensive care",
        "NEONATAL_ICU": "Neonatal critical care",
    }[category]

    missing = old_codes - new_codes[common_sheet]
    for code in sorted(missing):
        print(category, code, old_providers[category][code])

print("\n===== EXACT MISSING CELLS IN 2025-26 =====")

for sheet in sheets:
    ws = wb[sheet]
    print(f"\n--- {sheet} ---")

    for col in range(6, ws.max_column + 1):
        day = get_date(ws.cell(14, col).value)
        if day is None:
            continue

        metric = ws.cell(15, col).value

        for r in range(19, ws.max_row + 1):
            code = ws.cell(r, 4).value
            name = ws.cell(r, 5).value
            value = ws.cell(r, col).value

            if code is not None and value is None:
                print(
                    f"provider={code} | {name} | "
                    f"date={day} | metric={metric} | "
                    f"cell={ws.cell(r, col).coordinate}"
                )

print("\n===== RJN ORIGINAL SOURCE VALUES =====")

for sheet in [
    "Total G&A beds",
    "Adult G&A beds",
    "Paediatric G&A beds",
]:
    ws = wb[sheet]

    provider_row = None
    for r in range(19, ws.max_row + 1):
        if str(ws.cell(r, 4).value).strip() == "RJN":
            provider_row = r
            break

    print(f"\n--- {sheet}, provider row {provider_row} ---")

    if provider_row is None:
        print("RJN not found")
        continue

    for col in range(6, ws.max_column + 1):
        day = get_date(ws.cell(14, col).value)
        if day is None or not (date(2026, 3, 6) <= day <= date(2026, 3, 17)):
            continue

        metric = ws.cell(15, col).value
        value = ws.cell(provider_row, col).value

        print(
            f"{day} | {metric} | value={value} | "
            f"cell={ws.cell(provider_row, col).coordinate}"
        )

wb.close()
print("\n===== SOURCE CELL INSPECTION COMPLETE =====")
