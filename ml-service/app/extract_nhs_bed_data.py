import csv
from collections import Counter
from datetime import datetime, date
from pathlib import Path

from openpyxl import load_workbook

SOURCE = Path(
    r"D:\ResourceSync\datasets\raw\beds\Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
)

OUTPUT_DIR = Path(
    r"D:\ResourceSync\datasets\processed"
)

OUTPUT_FILE = OUTPUT_DIR / "nhs_uec_bed_observations.csv"
SUMMARY_FILE = OUTPUT_DIR / "validation_reports" / "nhs_uec_bed_extraction_summary.csv"

SHEET_CONFIG = {
    "Total G&A beds": {
        "category": "GENERAL_ACUTE",
        "open": "Total G&A Beds Open",
        "occupied": "Total G&A beds occ'd",
        "unavailable": 'Total G&A Beds Unavailable to non-covid admissions "void"',
    },
    "Adult critical care": {
        "category": "ADULT_CRITICAL_CARE",
        "open": "CC Adult Open",
        "occupied": "CC Adult Occ",
        "unavailable": None,
    },
    "Paediatric intensive care": {
        "category": "PAEDIATRIC_ICU",
        "open": "Paed Int Care Open",
        "occupied": "Paed Int Care Occ",
        "unavailable": None,
    },
    "Neonatal critical care": {
        "category": "NEONATAL_ICU",
        "open": "Neo Int Care Open",
        "occupied": "Neo Int Care Occ",
        "unavailable": None,
    },
}

def classify(value):
    if value is None:
        return "MISSING"
    if isinstance(value, str) and value.strip() == "-":
        return "DASH"
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return "OBSERVED"
    return "INVALID"

def clean_value(value):
    return value if classify(value) == "OBSERVED" else ""

OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
SUMMARY_FILE.parent.mkdir(parents=True, exist_ok=True)

if not SOURCE.exists():
    raise FileNotFoundError(f"Source workbook not found: {SOURCE}")

wb = load_workbook(SOURCE, read_only=True, data_only=True)

columns = [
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

summary_rows = []
total_records = 0

with OUTPUT_FILE.open("w", newline="", encoding="utf-8-sig") as output:
    writer = csv.DictWriter(output, fieldnames=columns)
    writer.writeheader()

    for sheet_name, config in SHEET_CONFIG.items():
        ws = wb[sheet_name]

        iterator = ws.iter_rows(values_only=True)

        header_rows = []
        for _ in range(18):
            header_rows.append(next(iterator))

        date_header = header_rows[13]   # Excel row 14
        metric_header = header_rows[14] # Excel row 15

        target_metrics = {
            config["open"]: "open",
            config["occupied"]: "occupied",
        }

        if config["unavailable"]:
            target_metrics[config["unavailable"]] = "unavailable"

        date_metric_columns = {}
        current_date = None

        for col_index in range(5, len(metric_header)):
            date_value = date_header[col_index]

            if isinstance(date_value, datetime):
                current_date = date_value.date()
            elif isinstance(date_value, date):
                current_date = date_value

            metric = metric_header[col_index]

            if current_date and metric is not None:
                metric_name = str(metric).strip()

                if metric_name in target_metrics:
                    date_metric_columns.setdefault(current_date, {})[
                        target_metrics[metric_name]
                    ] = col_index

        category_records = 0
        provider_codes = set()
        dates = set()
        status_counts = Counter()

        for row in iterator:
            if len(row) < 5:
                continue

            region = row[1]
            provider_code = row[3]
            provider_name = row[4]

            if not provider_code or not provider_name:
                continue

            provider_code = str(provider_code).strip()
            provider_name = str(provider_name).strip()

            # Only provider-level records: rows 19 onward.
            # England aggregate rows 16 and 17 are intentionally excluded.
            provider_codes.add(provider_code)

            for observation_date, metric_columns in date_metric_columns.items():
                open_value = (
                    row[metric_columns["open"]]
                    if "open" in metric_columns and metric_columns["open"] < len(row)
                    else None
                )

                occupied_value = (
                    row[metric_columns["occupied"]]
                    if "occupied" in metric_columns and metric_columns["occupied"] < len(row)
                    else None
                )

                open_status = classify(open_value)
                occupied_status = classify(occupied_value)

                if "unavailable" in metric_columns:
                    unavailable_value = (
                        row[metric_columns["unavailable"]]
                        if metric_columns["unavailable"] < len(row)
                        else None
                    )
                    unavailable_status = classify(unavailable_value)
                else:
                    unavailable_value = None
                    unavailable_status = "NOT_APPLICABLE"

                record = {
                    "date": observation_date.isoformat(),
                    "provider_region": region or "",
                    "provider_code": provider_code,
                    "provider_name": provider_name,
                    "resource_category": config["category"],
                    "open_beds": clean_value(open_value),
                    "open_status": open_status,
                    "occupied_beds": clean_value(occupied_value),
                    "occupied_status": occupied_status,
                    "unavailable_beds": clean_value(unavailable_value),
                    "unavailable_status": unavailable_status,
                }

                writer.writerow(record)

                category_records += 1
                total_records += 1
                dates.add(observation_date)

                status_counts[f"open_{open_status}"] += 1
                status_counts[f"occupied_{occupied_status}"] += 1

                if config["unavailable"]:
                    status_counts[f"unavailable_{unavailable_status}"] += 1

        summary_rows.append({
            "sheet": sheet_name,
            "resource_category": config["category"],
            "provider_count": len(provider_codes),
            "date_count": len(dates),
            "first_date": min(dates).isoformat() if dates else "",
            "last_date": max(dates).isoformat() if dates else "",
            "observation_records": category_records,
            "open_missing": status_counts["open_MISSING"],
            "open_dashes": status_counts["open_DASH"],
            "occupied_missing": status_counts["occupied_MISSING"],
            "occupied_dashes": status_counts["occupied_DASH"],
            "unavailable_missing": status_counts["unavailable_MISSING"],
            "unavailable_dashes": status_counts["unavailable_DASH"],
        })

        print("\n" + "=" * 65)
        print(f"SHEET: {sheet_name}")
        print(f"Category: {config['category']}")
        print(f"Providers: {len(provider_codes)}")
        print(f"Dates: {len(dates)}")
        print(f"Observation records: {category_records}")
        print(f"Open missing: {status_counts['open_MISSING']}")
        print(f"Open dashes: {status_counts['open_DASH']}")
        print(f"Occupied missing: {status_counts['occupied_MISSING']}")
        print(f"Occupied dashes: {status_counts['occupied_DASH']}")

wb.close()

with SUMMARY_FILE.open("w", newline="", encoding="utf-8-sig") as summary_file:
    writer = csv.DictWriter(
        summary_file,
        fieldnames=list(summary_rows[0].keys())
    )
    writer.writeheader()
    writer.writerows(summary_rows)

print("\n" + "=" * 65)
print("NHS BED DATA EXTRACTION COMPLETE")
print("=" * 65)
print(f"Total observation records: {total_records}")
print(f"Output: {OUTPUT_FILE}")
print(f"Summary: {SUMMARY_FILE}")
