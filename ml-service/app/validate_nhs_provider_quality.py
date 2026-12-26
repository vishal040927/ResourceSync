from openpyxl import load_workbook
from pathlib import Path
from datetime import datetime, date
from collections import Counter
import csv

ROOT = Path(r"D:\ResourceSync")
FILE = ROOT / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
OUT = ROOT / "datasets/processed/validation_reports"
OUT.mkdir(parents=True, exist_ok=True)

TARGETS = {
    "Total G&A beds": [
        "Total G&A beds occ'd",
        "Total G&A Beds Open",
    ],
    "Adult critical care": [
        "CC Adult Occ",
        "CC Adult Open",
    ],
    "Paediatric intensive care": [
        "Paed Int Care Occ",
        "Paed Int Care Open",
    ],
    "Neonatal critical care": [
        "Neo Int Care Occ",
        "Neo Int Care Open",
    ],
}

AE_SHEETS = ["A&E Closures", "A&E Diverts"]

wb = load_workbook(FILE, read_only=True, data_only=True)

detail_rows = []
summary_rows = []

def classify(value):
    if value is None or (isinstance(value, str) and not value.strip()):
        return "missing"
    if isinstance(value, str) and value.strip() == "-":
        return "dash"
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return "numeric"
    return "invalid"

for sheet_name, metrics in TARGETS.items():
    ws = wb[sheet_name]
    rows = list(ws.iter_rows(values_only=True))

    date_header = rows[13]  # Excel row 14
    metric_header = rows[14]  # Excel row 15

    current_date = None
    metric_columns = {metric: [] for metric in metrics}

    for col in range(5, len(metric_header)):
        date_value = date_header[col] if col < len(date_header) else None

        if isinstance(date_value, (datetime, date)):
            current_date = (
                date_value.date()
                if isinstance(date_value, datetime)
                else date_value
            )

        metric_value = metric_header[col] if col < len(metric_header) else None

        if current_date and metric_value is not None:
            metric_name = str(metric_value).strip()

            if metric_name in metric_columns:
                metric_columns[metric_name].append((col, current_date))

    print("\n" + "=" * 70)
    print(f"SHEET: {sheet_name}")

    for metric, columns in metric_columns.items():
        total = Counter()
        providers_with_issues = 0

        for row in rows[18:]:
            code = row[3] if len(row) > 3 else None
            name = row[4] if len(row) > 4 else None

            if code is None or name is None:
                continue

            provider_counts = Counter()
            missing_dates = []

            for col, report_date in columns:
                value = row[col] if col < len(row) else None
                result = classify(value)
                provider_counts[result] += 1

                if result in ("missing", "dash", "invalid"):
                    missing_dates.append(report_date.isoformat())

            total.update(provider_counts)

            issue_count = (
                provider_counts["missing"]
                + provider_counts["dash"]
                + provider_counts["invalid"]
            )

            if issue_count:
                providers_with_issues += 1

            detail_rows.append({
                "sheet": sheet_name,
                "metric": metric,
                "provider_code": str(code),
                "provider_name": str(name),
                "date_count": len(columns),
                "numeric": provider_counts["numeric"],
                "missing": provider_counts["missing"],
                "dashes": provider_counts["dash"],
                "invalid": provider_counts["invalid"],
                "issue_dates": ";".join(missing_dates),
            })

        print(f"\nMetric: {metric}")
        print(f"Dates: {len(columns)}")
        print(f"Numeric: {total['numeric']}")
        print(f"Missing: {total['missing']}")
        print(f"Dashes: {total['dash']}")
        print(f"Invalid: {total['invalid']}")
        print(f"Providers with missing/invalid values: {providers_with_issues}")

        summary_rows.append({
            "sheet": sheet_name,
            "metric": metric,
            "date_count": len(columns),
            "numeric": total["numeric"],
            "missing": total["missing"],
            "dashes": total["dash"],
            "invalid": total["invalid"],
            "providers_with_issues": providers_with_issues,
        })

# A&E sheets: dates are directly in row 15.
for sheet_name in AE_SHEETS:
    ws = wb[sheet_name]
    rows = list(ws.iter_rows(values_only=True))
    headers = rows[14]

    date_columns = []

    for col in range(5, len(headers)):
        value = headers[col] if col < len(headers) else None

        if isinstance(value, (datetime, date)):
            report_date = value.date() if isinstance(value, datetime) else value
            date_columns.append((col, report_date))

    total = Counter()
    providers_with_issues = 0

    for row in rows[18:]:
        code = row[3] if len(row) > 3 else None
        name = row[4] if len(row) > 4 else None

        if code is None or name is None:
            continue

        counts = Counter()
        issue_dates = []

        for col, report_date in date_columns:
            value = row[col] if col < len(row) else None
            result = classify(value)
            counts[result] += 1

            if result in ("missing", "dash", "invalid"):
                issue_dates.append(report_date.isoformat())

        total.update(counts)

        if counts["missing"] + counts["dash"] + counts["invalid"]:
            providers_with_issues += 1

        detail_rows.append({
            "sheet": sheet_name,
            "metric": sheet_name,
            "provider_code": str(code),
            "provider_name": str(name),
            "date_count": len(date_columns),
            "numeric": counts["numeric"],
            "missing": counts["missing"],
            "dashes": counts["dash"],
            "invalid": counts["invalid"],
            "issue_dates": ";".join(issue_dates),
        })

    print("\n" + "=" * 70)
    print(f"SHEET: {sheet_name}")
    print(f"Dates: {len(date_columns)}")
    print(f"Numeric: {total['numeric']}")
    print(f"Missing: {total['missing']}")
    print(f"Dashes: {total['dash']}")
    print(f"Invalid: {total['invalid']}")
    print(f"Providers with missing/invalid values: {providers_with_issues}")

    summary_rows.append({
        "sheet": sheet_name,
        "metric": sheet_name,
        "date_count": len(date_columns),
        "numeric": total["numeric"],
        "missing": total["missing"],
        "dashes": total["dash"],
        "invalid": total["invalid"],
        "providers_with_issues": providers_with_issues,
    })

wb.close()

detail_file = OUT / "nhs_uec_provider_quality_detail.csv"
summary_file = OUT / "nhs_uec_provider_quality_summary.csv"

with detail_file.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=detail_rows[0].keys())
    writer.writeheader()
    writer.writerows(detail_rows)

with summary_file.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=summary_rows[0].keys())
    writer.writeheader()
    writer.writerows(summary_rows)

print("\n===== PROVIDER-LEVEL AUDIT COMPLETE =====")
print(f"Detailed report: {detail_file}")
print(f"Summary report:  {summary_file}")
print(f"Provider-metric records: {len(detail_rows)}")
