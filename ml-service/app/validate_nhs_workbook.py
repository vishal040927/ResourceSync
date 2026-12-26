
from pathlib import Path
from collections import defaultdict
from datetime import datetime, timedelta
import csv

from openpyxl import load_workbook


ROOT = Path(__file__).resolve().parents[2]

WORKBOOK = (
    ROOT / "datasets" / "raw" / "beds"
    / "Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
)

REPORT_DIR = ROOT / "datasets" / "processed" / "validation_reports"

METRIC_REPORT = REPORT_DIR / "nhs_uec_metric_quality.csv"
DAILY_REPORT = REPORT_DIR / "nhs_uec_daily_missingness.csv"


def write_csv(path, rows):
    if not rows:
        return

    with path.open("w", newline="", encoding="utf-8-sig") as f:
        writer = csv.DictWriter(f, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)


def validate_workbook():
    if not WORKBOOK.exists():
        raise FileNotFoundError(WORKBOOK)

    REPORT_DIR.mkdir(parents=True, exist_ok=True)

    wb = load_workbook(
        WORKBOOK,
        read_only=False,
        data_only=True
    )

    metric_results = []
    daily_results = []

    print("\n===== NHS UEC METRIC-LEVEL VALIDATION =====", flush=True)

    for sheet_name in wb.sheetnames:
        ws = wb[sheet_name]

        date_row = None

        for candidate in (14, 15):
            values = next(
                ws.iter_rows(
                    min_row=candidate,
                    max_row=candidate,
                    min_col=6,
                    values_only=True
                )
            )

            if any(isinstance(v, datetime) for v in values):
                date_row = candidate
                break

        if date_row is None:
            print(f"SKIPPED: {sheet_name} - date row not found")
            continue

        metric_row = date_row + 1

        dates = []
        current_date = None

        columns = defaultdict(list)

        for col in range(6, ws.max_column + 1):
            date_value = ws.cell(date_row, col).value
            metric_value = ws.cell(metric_row, col).value

            if isinstance(date_value, datetime):
                current_date = date_value.date()

            if current_date is None or not metric_value:
                continue

            metric_name = str(metric_value).strip()

            dates.append(current_date)
            columns[metric_name].append((col, current_date))

        # Identify provider rows, excluding national aggregate rows.
        provider_rows = []

        for row in range(19, ws.max_row + 1):
            code = ws.cell(row, 4).value
            name = ws.cell(row, 5).value

            if not code or not name:
                continue

            if str(code).strip() == "-":
                continue

            if str(name).strip().upper().startswith("ENGLAND"):
                continue

            provider_rows.append(row)

        unique_dates = sorted(set(dates))

        print(f"\nSheet: {sheet_name}", flush=True)
        print(f"Providers: {len(provider_rows)}", flush=True)
        print(f"Dates: {len(unique_dates)}", flush=True)

        for metric_name, metric_columns in columns.items():
            missing = 0
            dashes = 0
            non_numeric = 0
            negative = 0
            numeric = 0

            for col, date_value in metric_columns:
                for row in provider_rows:
                    value = ws.cell(row, col).value

                    if value is None:
                        missing += 1
                    elif isinstance(value, (int, float)) and not isinstance(value, bool):
                        numeric += 1
                        if value < 0:
                            negative += 1
                    elif isinstance(value, str) and value.strip() == "-":
                        dashes += 1
                    else:
                        non_numeric += 1

                daily_missing = 0
                daily_dashes = 0

                for row in provider_rows:
                    value = ws.cell(row, col).value

                    if value is None:
                        daily_missing += 1
                    elif isinstance(value, str) and value.strip() == "-":
                        daily_dashes += 1

                daily_results.append({
                    "sheet": sheet_name,
                    "metric": metric_name,
                    "date": str(date_value),
                    "provider_count": len(provider_rows),
                    "missing_cells": daily_missing,
                    "dash_markers": daily_dashes
                })

            result = {
                "sheet": sheet_name,
                "metric": metric_name,
                "provider_count": len(provider_rows),
                "date_count": len(metric_columns),
                "first_date": str(min(d for _, d in metric_columns)),
                "last_date": str(max(d for _, d in metric_columns)),
                "expected_cells": len(provider_rows) * len(metric_columns),
                "numeric_cells": numeric,
                "missing_cells": missing,
                "dash_markers": dashes,
                "non_numeric_cells": non_numeric,
                "negative_values": negative
            }

            metric_results.append(result)

            print(
                f"  {metric_name}: "
                f"missing={missing}, "
                f"dashes={dashes}, "
                f"invalid={non_numeric}, "
                f"negative={negative}",
                flush=True
            )

        expected_dates = set()
        if unique_dates:
            day = unique_dates[0]
            while day <= unique_dates[-1]:
                expected_dates.add(day)
                day += timedelta(days=1)

        absent_dates = sorted(expected_dates - set(unique_dates))

        if absent_dates:
            print(
                f"  Missing date headers: {len(absent_dates)}",
                flush=True
            )

    wb.close()

    write_csv(METRIC_REPORT, metric_results)
    write_csv(DAILY_REPORT, daily_results)

    print("\n===== VALIDATION COMPLETE =====")
    print(f"Metric records: {len(metric_results)}")
    print(f"Daily records: {len(daily_results)}")
    print(f"Metric report: {METRIC_REPORT}")
    print(f"Daily report: {DAILY_REPORT}")


if __name__ == "__main__":
    validate_workbook()
