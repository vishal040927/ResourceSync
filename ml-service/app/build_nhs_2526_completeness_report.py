from pathlib import Path
from datetime import datetime, date
from collections import defaultdict
from openpyxl import load_workbook
import csv

root = Path(r"D:\ResourceSync")
xlsx = root / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
out = root / "datasets/processed/validation_reports/2526_reconciliation"
out.mkdir(parents=True, exist_ok=True)

sheets = {
    "Total G&A beds": "GENERAL_ACUTE_TOTAL",
    "Adult G&A beds": "GENERAL_ACUTE_ADULT",
    "Paediatric G&A beds": "GENERAL_ACUTE_PAEDIATRIC",
    "Adult critical care": "ADULT_CRITICAL_CARE",
    "Paediatric intensive care": "PAEDIATRIC_ICU",
    "Neonatal critical care": "NEONATAL_ICU",
}

def parse_date(value):
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return None

def is_missing(value):
    return value is None or (
        isinstance(value, str)
        and value.strip().lower() in {"", "-", "–", "—", "n/a", "na"}
    )

wb = load_workbook(xlsx, data_only=True, read_only=False)

summary = []
provider_summary = []

for sheet, category in sheets.items():
    ws = wb[sheet]
    provider_days = defaultdict(lambda: {
        "observed": 0,
        "missing": 0,
        "missing_dates": []
    })

    date_count = len({
        parse_date(ws.cell(14, col).value)
        for col in range(6, ws.max_column + 1)
        if parse_date(ws.cell(14, col).value) is not None
    })

    for col in range(6, ws.max_column + 1):
        day = parse_date(ws.cell(14, col).value)
        if day is None:
            continue

        for row in range(19, ws.max_row + 1):
            code = ws.cell(row, 4).value
            if code is None:
                continue

            value = ws.cell(row, col).value
            record = provider_days[str(code)]

            if is_missing(value):
                record["missing"] += 1
                record["missing_dates"].append(day.isoformat())
            else:
                record["observed"] += 1

    total_providers = len(provider_days)
    total_expected = total_providers * date_count
    total_missing = sum(x["missing"] for x in provider_days.values())
    total_observed = sum(x["observed"] for x in provider_days.values())

    summary.append({
        "category": category,
        "sheet": sheet,
        "providers": total_providers,
        "dates": date_count,
        "expected_observations": total_expected,
        "observed_observations": total_observed,
        "missing_observations": total_missing,
        "completeness_percent": round(
            100 * total_observed / total_expected, 4
        ) if total_expected else 0
    })

    for code, values in sorted(provider_days.items()):
        provider_summary.append({
            "category": category,
            "provider_code": code,
            "observed": values["observed"],
            "missing": values["missing"],
            "missing_dates": ";".join(values["missing_dates"])
        })

wb.close()

summary_path = out / "nhs_2526_observation_completeness.csv"
provider_path = out / "nhs_2526_provider_completeness.csv"

with summary_path.open("w", newline="", encoding="utf-8-sig") as f:
    writer = csv.DictWriter(f, fieldnames=summary[0].keys())
    writer.writeheader()
    writer.writerows(summary)

with provider_path.open("w", newline="", encoding="utf-8-sig") as f:
    writer = csv.DictWriter(f, fieldnames=provider_summary[0].keys())
    writer.writeheader()
    writer.writerows(provider_summary)

print("\n===== 2025-26 OBSERVATION COMPLETENESS =====")
for row in summary:
    print(
        row["category"],
        "| providers:", row["providers"],
        "| dates:", row["dates"],
        "| expected:", row["expected_observations"],
        "| observed:", row["observed_observations"],
        "| missing:", row["missing_observations"],
        "| completeness:", row["completeness_percent"], "%"
    )

print("\n===== PROVIDERS WITH MISSING OBSERVATIONS =====")
for row in provider_summary:
    if row["missing"]:
        print(
            row["category"],
            row["provider_code"],
            "| missing:", row["missing"],
            "| dates:", row["missing_dates"]
        )

print("\nReports saved:")
print(summary_path)
print(provider_path)
