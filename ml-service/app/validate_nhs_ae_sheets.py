from openpyxl import load_workbook
from pathlib import Path
from datetime import datetime, date
from collections import Counter
import csv

ROOT = Path(r"D:\ResourceSync")
WORKBOOK = ROOT / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
REPORT_DIR = ROOT / "datasets/processed/validation_reports"
REPORT_DIR.mkdir(parents=True, exist_ok=True)

wb = load_workbook(WORKBOOK, read_only=True, data_only=True)

summary_rows = []
daily_rows = []

for sheet_name in ["A&E Closures", "A&E Diverts"]:
    ws = wb[sheet_name]

    # Read the worksheet rows sequentially.
    rows = ws.iter_rows(values_only=True)

    header_rows = []
    provider_rows = []

    for row_index, row in enumerate(rows, start=1):
        if row_index == 15:
            header_rows = row
        elif row_index >= 19:
            provider_rows.append(row)

    date_columns = []

    for col_index in range(5, len(header_rows)):
        value = header_rows[col_index]

        if isinstance(value, (datetime, date)):
            date_value = value.date() if isinstance(value, datetime) else value
            date_columns.append((col_index, date_value))

    valid_providers = []
    codes = []

    for row in provider_rows:
        code = row[3] if len(row) > 3 else None
        name = row[4] if len(row) > 4 else None

        if code is not None and name is not None:
            valid_providers.append(row)
            codes.append(str(code).strip())

    duplicate_codes = [
        code for code, count in Counter(codes).items() if count > 1
    ]

    totals = Counter()

    print("\n" + "=" * 65)
    print(f"SHEET: {sheet_name}")
    print(f"Providers: {len(valid_providers)}")
    print(f"Dates: {len(date_columns)}")

    if date_columns:
        print(f"Date range: {date_columns[0][1]} to {date_columns[-1][1]}")

    print(f"Duplicate provider codes: {len(duplicate_codes)}")

    for col_index, report_date in date_columns:
        daily = Counter()

        for row in valid_providers:
            value = row[col_index] if col_index < len(row) else None

            if value is None or (isinstance(value, str) and not value.strip()):
                daily["missing"] += 1
            elif isinstance(value, str) and value.strip() == "-":
                daily["dash"] += 1
            elif isinstance(value, (int, float)) and not isinstance(value, bool):
                daily["numeric"] += 1
                if value < 0:
                    daily["negative"] += 1
            else:
                daily["invalid"] += 1

        totals.update(daily)

        daily_rows.append({
            "sheet": sheet_name,
            "date": report_date.isoformat(),
            "providers": len(valid_providers),
            "numeric": daily["numeric"],
            "missing": daily["missing"],
            "dashes": daily["dash"],
            "invalid": daily["invalid"],
            "negative": daily["negative"],
        })

    expected = len(valid_providers) * len(date_columns)

    print(f"Expected cells: {expected}")
    print(f"Numeric: {totals['numeric']}")
    print(f"Missing: {totals['missing']}")
    print(f"Dashes: {totals['dash']}")
    print(f"Invalid: {totals['invalid']}")
    print(f"Negative: {totals['negative']}")

    summary_rows.append({
        "sheet": sheet_name,
        "provider_count": len(valid_providers),
        "date_count": len(date_columns),
        "first_date": date_columns[0][1].isoformat() if date_columns else "",
        "last_date": date_columns[-1][1].isoformat() if date_columns else "",
        "expected_cells": expected,
        "numeric": totals["numeric"],
        "missing": totals["missing"],
        "dashes": totals["dash"],
        "invalid": totals["invalid"],
        "negative": totals["negative"],
        "duplicate_provider_codes": len(duplicate_codes),
    })

wb.close()

summary_path = REPORT_DIR / "nhs_uec_ae_quality.csv"
daily_path = REPORT_DIR / "nhs_uec_ae_daily_missingness.csv"

with summary_path.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=summary_rows[0].keys())
    writer.writeheader()
    writer.writerows(summary_rows)

with daily_path.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=daily_rows[0].keys())
    writer.writeheader()
    writer.writerows(daily_rows)

print("\n===== A&E VALIDATION COMPLETE =====")
print(f"Summary report: {summary_path}")
print(f"Daily report: {daily_path}")
