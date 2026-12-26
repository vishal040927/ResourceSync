import csv
from pathlib import Path
from collections import defaultdict
from datetime import datetime, date
from openpyxl import load_workbook

ROOT = Path(r"D:\ResourceSync")
OLD_CSV = ROOT / "datasets/processed/nhs_uec_bed_observations.csv"
NEW_XLSX = ROOT / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
OUT = ROOT / "datasets/processed/validation_reports/2526_reconciliation"

OUT.mkdir(parents=True, exist_ok=True)

SHEET_CONFIG = {
    "GENERAL_ACUTE": {
        "total": "Total G&A beds",
        "adult": "Adult G&A beds",
        "paediatric": "Paediatric G&A beds",
        "metrics": ["open_beds", "unavailable_beds", "occupied_beds"],
    },
    "ADULT_CRITICAL_CARE": {
        "sheet": "Adult critical care",
        "metrics": ["open_beds", "occupied_beds"],
    },
    "PAEDIATRIC_ICU": {
        "sheet": "Paediatric intensive care",
        "metrics": ["open_beds", "occupied_beds"],
    },
    "NEONATAL_ICU": {
        "sheet": "Neonatal critical care",
        "metrics": ["open_beds", "occupied_beds"],
    },
}

def parse_number(value):
    if value is None:
        return None
    if isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        return float(value)
    text = str(value).strip().replace(",", "")
    if text in ("", "-", "—", "–", "N/A", "NA"):
        return None
    try:
        return float(text)
    except ValueError:
        return None

def parse_date(value):
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    if isinstance(value, str):
        try:
            return datetime.strptime(value[:10], "%Y-%m-%d").date()
        except ValueError:
            return None
    return None

def metric_from_header(header):
    text = str(header or "").lower()
    if "unavailable" in text or "void" in text:
        return "unavailable_beds"
    if "open" in text:
        return "open_beds"
    if "occ" in text:
        return "occupied_beds"
    return None

def load_old_data():
    records = defaultdict(dict)
    providers = defaultdict(dict)
    dates = defaultdict(set)

    with OLD_CSV.open(newline="", encoding="utf-8-sig") as f:
        for row in csv.DictReader(f):
            category = row["resource_category"]
            code = row["provider_code"]
            day = parse_date(row["date"])

            if not day:
                continue

            providers[category][code] = row["provider_name"]
            dates[category].add(day)

            for metric in ("open_beds", "occupied_beds", "unavailable_beds"):
                records[(category, code, day)][metric] = parse_number(row.get(metric))

    return records, providers, dates

def extract_sheet(ws):
    records = {}
    providers = {}
    dates = set()
    missing = defaultdict(int)
    observed = defaultdict(int)

    current_date = None

    for col in range(6, ws.max_column + 1):
        header_date = parse_date(ws.cell(14, col).value)
        if header_date is not None:
            current_date = header_date

        if current_date is None:
            continue

        metric = metric_from_header(ws.cell(15, col).value)
        if metric is None:
            continue

        dates.add(current_date)

        for row in range(19, ws.max_row + 1):
            code_value = ws.cell(row, 4).value
            name_value = ws.cell(row, 5).value

            if code_value is None or name_value is None:
                continue

            code = str(code_value).strip()
            name = str(name_value).strip()

            if not code:
                continue

            providers[code] = name
            value = parse_number(ws.cell(row, col).value)

            key = (code, current_date)
            if key not in records:
                records[key] = {}

            records[key][metric] = value

            if value is None:
                missing[metric] += 1
            else:
                observed[metric] += 1

    return records, providers, dates, missing, observed

def write_csv(path, rows, fields):
    with path.open("w", newline="", encoding="utf-8-sig") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)

print("\n===== LOADING 2024-25 DATA =====")
old_records, old_providers, old_dates = load_old_data()
print("Old categories:", sorted(old_providers))
print("Old total records:", len(old_records))

print("\n===== READING 2025-26 WORKBOOK =====")
wb = load_workbook(NEW_XLSX, read_only=False, data_only=True)

new_data = {}
new_providers = {}
new_dates = {}
missingness_rows = []

sheet_to_category = {
    "Total G&A beds": "GENERAL_ACUTE",
    "Adult G&A beds": "GENERAL_ACUTE_ADULT",
    "Paediatric G&A beds": "GENERAL_ACUTE_PAEDIATRIC",
    "Adult critical care": "ADULT_CRITICAL_CARE",
    "Paediatric intensive care": "PAEDIATRIC_ICU",
    "Neonatal critical care": "NEONATAL_ICU",
}

for sheet_name, category in sheet_to_category.items():
    records, providers, dates, missing, observed = extract_sheet(wb[sheet_name])

    new_data[category] = records
    new_providers[category] = providers
    new_dates[category] = dates

    for metric in sorted(set(missing) | set(observed)):
        missingness_rows.append({
            "category": category,
            "sheet": sheet_name,
            "metric": metric,
            "observed_values": observed[metric],
            "missing_or_dash_values": missing[metric],
            "total_cells": observed[metric] + missing[metric],
        })

    print(
        f"{sheet_name}: providers={len(providers)}, "
        f"dates={len(dates)}, records={len(records)}"
    )

wb.close()

print("\n===== PROVIDER OVERLAP =====")
overlap_rows = []
name_change_rows = []

category_mapping = {
    "GENERAL_ACUTE": "GENERAL_ACUTE",
    "ADULT_CRITICAL_CARE": "ADULT_CRITICAL_CARE",
    "PAEDIATRIC_ICU": "PAEDIATRIC_ICU",
    "NEONATAL_ICU": "NEONATAL_ICU",
}

for old_category, new_category in category_mapping.items():
    old_set = set(old_providers.get(old_category, {}))
    new_set = set(new_providers.get(new_category, {}))

    common = old_set & new_set
    old_only = old_set - new_set
    new_only = new_set - old_set

    overlap_rows.append({
        "category": old_category,
        "old_provider_count": len(old_set),
        "new_provider_count": len(new_set),
        "common_provider_count": len(common),
        "old_only_count": len(old_only),
        "new_only_count": len(new_only),
        "old_first_date": min(old_dates[old_category]).isoformat(),
        "old_last_date": max(old_dates[old_category]).isoformat(),
        "new_first_date": min(new_dates[new_category]).isoformat(),
        "new_last_date": max(new_dates[new_category]).isoformat(),
        "calendar_date_overlap": len(old_dates[old_category] & new_dates[new_category]),
    })

    for code in sorted(common):
        old_name = old_providers[old_category][code]
        new_name = new_providers[new_category][code]

        if old_name != new_name:
            name_change_rows.append({
                "category": old_category,
                "provider_code": code,
                "old_provider_name": old_name,
                "new_provider_name": new_name,
            })

    print(
        f"{old_category}: common={len(common)}, "
        f"old_only={len(old_only)}, new_only={len(new_only)}"
    )

print("\n===== ADULT + PAEDIATRIC VS TOTAL G&A =====")
total = new_data["GENERAL_ACUTE"]
adult = new_data["GENERAL_ACUTE_ADULT"]
paediatric = new_data["GENERAL_ACUTE_PAEDIATRIC"]

check_rows = []
check_summary = defaultdict(lambda: {
    "comparable": 0,
    "matches": 0,
    "mismatches": 0,
    "missing_comparison": 0,
})

for key, total_values in total.items():
    code, day = key
    adult_values = adult.get(key, {})
    paed_values = paediatric.get(key, {})

    for metric in ("open_beds", "occupied_beds"):
        total_value = total_values.get(metric)
        adult_value = adult_values.get(metric)
        paed_value = paed_values.get(metric)

        summary = check_summary[metric]

        if total_value is None or adult_value is None or paed_value is None:
            summary["missing_comparison"] += 1
            continue

        summary["comparable"] += 1
        combined = adult_value + paed_value

        if abs(combined - total_value) < 0.000001:
            summary["matches"] += 1
        else:
            summary["mismatches"] += 1
            check_rows.append({
                "provider_code": code,
                "date": day.isoformat(),
                "metric": metric,
                "total_value": total_value,
                "adult_value": adult_value,
                "paediatric_value": paed_value,
                "adult_plus_paediatric": combined,
                "difference": combined - total_value,
            })

check_summary_rows = []
for metric, values in check_summary.items():
    check_summary_rows.append({
        "metric": metric,
        **values,
    })
    print(metric, values)

write_csv(
    OUT / "provider_overlap.csv",
    overlap_rows,
    [
        "category", "old_provider_count", "new_provider_count",
        "common_provider_count", "old_only_count", "new_only_count",
        "old_first_date", "old_last_date", "new_first_date",
        "new_last_date", "calendar_date_overlap",
    ],
)

write_csv(
    OUT / "provider_name_changes.csv",
    name_change_rows,
    ["category", "provider_code", "old_provider_name", "new_provider_name"],
)

write_csv(
    OUT / "new_workbook_missingness.csv",
    missingness_rows,
    [
        "category", "sheet", "metric", "observed_values",
        "missing_or_dash_values", "total_cells",
    ],
)

write_csv(
    OUT / "adult_paediatric_total_mismatches.csv",
    check_rows,
    [
        "provider_code", "date", "metric", "total_value",
        "adult_value", "paediatric_value", "adult_plus_paediatric",
        "difference",
    ],
)

write_csv(
    OUT / "adult_paediatric_total_summary.csv",
    check_summary_rows,
    ["metric", "comparable", "matches", "mismatches", "missing_comparison"],
)

print("\n===== AUDIT COMPLETE =====")
print("Reports folder:", OUT)
for path in sorted(OUT.glob("*.csv")):
    print(path.name, path.stat().st_size, "bytes")

print("\nNo source workbook or existing forecasting dataset was modified.")
