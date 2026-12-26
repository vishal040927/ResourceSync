from openpyxl import load_workbook
from pathlib import Path
from datetime import datetime, date, timedelta
from collections import defaultdict
import csv

ROOT = Path(r"D:\ResourceSync")
FILE = ROOT / "datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
OUT = ROOT / "datasets/processed/validation_reports"
OUT.mkdir(parents=True, exist_ok=True)

PAIRS = {
    "Total G&A beds": ("Total G&A beds occ'd", "Total G&A Beds Open"),
    "Adult critical care": ("CC Adult Occ", "CC Adult Open"),
    "Paediatric intensive care": ("Paed Int Care Occ", "Paed Int Care Open"),
    "Neonatal critical care": ("Neo Int Care Occ", "Neo Int Care Open"),
}

wb = load_workbook(FILE, read_only=True, data_only=True)

anomalies = []
date_gaps = []

for sheet_name, (occupied_metric, open_metric) in PAIRS.items():
    ws = wb[sheet_name]
    rows = list(ws.iter_rows(values_only=True))

    date_header = rows[13]
    metric_header = rows[14]

    current_date = None
    columns = defaultdict(dict)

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
            metric = str(metric_value).strip()
            columns[current_date][metric] = col

    available_dates = sorted(columns.keys())

    if available_dates:
        expected_dates = set()
        current = available_dates[0]
        last = available_dates[-1]

        while current <= last:
            expected_dates.add(current)
            current += timedelta(days=1)

        missing_dates = sorted(expected_dates - set(available_dates))

        for missing_date in missing_dates:
            date_gaps.append({
                "sheet": sheet_name,
                "missing_date": missing_date.isoformat(),
            })

    print("\n" + "=" * 65)
    print(f"SHEET: {sheet_name}")
    print(f"Dates: {len(available_dates)}")
    print(f"Missing date headers: {len(missing_dates)}")

    comparable = 0
    occupied_above_open = 0
    negative_values = 0
    non_integer_values = 0

    for row in rows[18:]:
        code = row[3] if len(row) > 3 else None
        name = row[4] if len(row) > 4 else None

        if code is None or name is None:
            continue

        for report_date, metric_cols in columns.items():
            occ_col = metric_cols.get(occupied_metric)
            open_col = metric_cols.get(open_metric)

            if occ_col is None or open_col is None:
                continue

            occupied = row[occ_col] if occ_col < len(row) else None
            opened = row[open_col] if open_col < len(row) else None

            for metric, value in [
                (occupied_metric, occupied),
                (open_metric, opened),
            ]:
                if isinstance(value, (int, float)) and not isinstance(value, bool):
                    if value < 0:
                        negative_values += 1
                        anomalies.append({
                            "sheet": sheet_name,
                            "provider_code": str(code),
                            "provider_name": str(name),
                            "date": report_date.isoformat(),
                            "issue": "NEGATIVE_VALUE",
                            "metric": metric,
                            "occupied": occupied,
                            "open": opened,
                        })

                    if not float(value).is_integer():
                        non_integer_values += 1
                        anomalies.append({
                            "sheet": sheet_name,
                            "provider_code": str(code),
                            "provider_name": str(name),
                            "date": report_date.isoformat(),
                            "issue": "NON_INTEGER_VALUE",
                            "metric": metric,
                            "occupied": occupied,
                            "open": opened,
                        })

            if (
                isinstance(occupied, (int, float))
                and not isinstance(occupied, bool)
                and isinstance(opened, (int, float))
                and not isinstance(opened, bool)
            ):
                comparable += 1

                if occupied > opened:
                    occupied_above_open += 1
                    anomalies.append({
                        "sheet": sheet_name,
                        "provider_code": str(code),
                        "provider_name": str(name),
                        "date": report_date.isoformat(),
                        "issue": "OCCUPIED_ABOVE_OPEN",
                        "metric": occupied_metric,
                        "occupied": occupied,
                        "open": opened,
                    })

    print(f"Comparable occupied/open pairs: {comparable}")
    print(f"Occupied greater than open: {occupied_above_open}")
    print(f"Negative values: {negative_values}")
    print(f"Non-integer values: {non_integer_values}")

wb.close()

anomaly_file = OUT / "nhs_uec_capacity_anomalies.csv"
gap_file = OUT / "nhs_uec_date_header_gaps.csv"

anomaly_fields = [
    "sheet", "provider_code", "provider_name", "date",
    "issue", "metric", "occupied", "open"
]

with anomaly_file.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=anomaly_fields)
    writer.writeheader()
    writer.writerows(anomalies)

with gap_file.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(
        f,
        fieldnames=["sheet", "missing_date"]
    )
    writer.writeheader()
    writer.writerows(date_gaps)

print("\n===== CAPACITY CONSISTENCY AUDIT COMPLETE =====")
print(f"Anomalies: {len(anomalies)}")
print(f"Date-header gaps: {len(date_gaps)}")
print(f"Anomaly report: {anomaly_file}")
print(f"Date-gap report: {gap_file}")
