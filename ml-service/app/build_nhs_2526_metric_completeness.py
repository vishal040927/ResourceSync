from pathlib import Path
from datetime import datetime, date
from collections import defaultdict
from openpyxl import load_workbook
import csv

root = Path(r"D:\ResourceSync")
xlsx = root / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
out = root / "datasets/processed/validation_reports/2526_reconciliation"
out.mkdir(parents=True, exist_ok=True)

sheets = [
    "Total G&A beds",
    "Adult G&A beds",
    "Paediatric G&A beds",
    "Adult critical care",
    "Paediatric intensive care",
    "Neonatal critical care",
]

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

metric_summary = []
provider_summary = []

for sheet in sheets:
    ws = wb[sheet]
    current_date = None
    metrics = defaultdict(lambda: {
        "expected": 0,
        "observed": 0,
        "missing": 0
    })
    providers = defaultdict(lambda: defaultdict(
        lambda: {"observed": 0, "missing": 0}
    ))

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

        for row in range(19, ws.max_row + 1):
            code = ws.cell(row, 4).value
            if code is None:
                continue

            code = str(code).strip()
            value = ws.cell(row, col).value

            metrics[metric]["expected"] += 1

            if is_missing(value):
                metrics[metric]["missing"] += 1
                providers[code][metric]["missing"] += 1
            else:
                metrics[metric]["observed"] += 1
                providers[code][metric]["observed"] += 1

    for metric, counts in metrics.items():
        expected = counts["expected"]
        observed = counts["observed"]
        missing = counts["missing"]

        metric_summary.append({
            "sheet": sheet,
            "metric": metric,
            "expected": expected,
            "observed": observed,
            "missing": missing,
            "completeness_percent": round(
                observed * 100 / expected, 4
            ) if expected else 0
        })

    for code, metric_data in providers.items():
        for metric, counts in metric_data.items():
            if counts["missing"] > 0:
                provider_summary.append({
                    "sheet": sheet,
                    "provider_code": code,
                    "metric": metric,
                    "observed": counts["observed"],
                    "missing": counts["missing"]
                })

wb.close()

metric_path = out / "nhs_2526_metric_completeness.csv"
provider_path = out / "nhs_2526_metric_missingness_by_provider.csv"

with metric_path.open("w", newline="", encoding="utf-8-sig") as f:
    writer = csv.DictWriter(f, fieldnames=metric_summary[0].keys())
    writer.writeheader()
    writer.writerows(metric_summary)

with provider_path.open("w", newline="", encoding="utf-8-sig") as f:
    writer = csv.DictWriter(f, fieldnames=provider_summary[0].keys())
    writer.writeheader()
    writer.writerows(provider_summary)

print("\n===== METRIC-LEVEL COMPLETENESS =====")
for item in metric_summary:
    print(
        item["sheet"], "|", item["metric"],
        "| expected:", item["expected"],
        "| observed:", item["observed"],
        "| missing:", item["missing"],
        "| completeness:", item["completeness_percent"], "%"
    )

total_expected = sum(x["expected"] for x in metric_summary)
total_observed = sum(x["observed"] for x in metric_summary)
total_missing = sum(x["missing"] for x in metric_summary)

print("\n===== OVERALL METRIC COMPLETENESS =====")
print("Expected:", total_expected)
print("Observed:", total_observed)
print("Missing:", total_missing)
print(
    "Completeness:",
    round(100 * total_observed / total_expected, 4), "%"
)

print("\n===== PROVIDER METRICS WITH MISSING VALUES =====")
for item in provider_summary:
    print(
        item["sheet"], item["provider_code"], item["metric"],
        "| missing:", item["missing"]
    )

print("\nReports saved:")
print(metric_path)
print(provider_path)
