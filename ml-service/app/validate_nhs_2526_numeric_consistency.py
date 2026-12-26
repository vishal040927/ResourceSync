from pathlib import Path
from datetime import datetime, date
from collections import defaultdict
from openpyxl import load_workbook

path = Path(
    r"D:\ResourceSync\datasets\raw\beds"
    r"\Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
)

def parse_date(value):
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return None

def missing(value):
    return value is None or (
        isinstance(value, str)
        and value.strip().lower() in {"", "-", "–", "—", "n/a", "na"}
    )

def number(value):
    if missing(value):
        return None
    try:
        return float(value)
    except (TypeError, ValueError):
        return None

wb = load_workbook(path, data_only=True, read_only=False)

data = defaultdict(dict)
numeric_issues = []
occupancy_issues = []

sheet_metrics = {
    "Total G&A beds": {
        "open": "Total G&A Beds Open",
        "occupied": "Total G&A beds occ'd",
    },
    "Adult G&A beds": {
        "open": "Adult G&A Beds Open",
        "occupied": "Adult G&A beds occ'd",
    },
    "Paediatric G&A beds": {
        "open": "Paeds G&A Beds Open",
        "occupied": "Paeds G&A beds occ'd",
    },
    "Adult critical care": {
        "open": "CC Adult Open",
        "occupied": "CC Adult Occ",
    },
    "Paediatric intensive care": {
        "open": "Paed Int Care Open",
        "occupied": "Paed Int Care Occ",
    },
    "Neonatal critical care": {
        "open": "Neo Int Care Open",
        "occupied": "Neo Int Care Occ",
    },
}

print("\n===== 1. NUMERIC VALIDATION =====")

for sheet, metrics in sheet_metrics.items():
    ws = wb[sheet]
    current_date = None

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

            value = ws.cell(row, col).value
            if missing(value):
                continue

            numeric = number(value)

            if numeric is None:
                numeric_issues.append(
                    (sheet, code, current_date, metric, value)
                )
                continue

            if numeric < 0 or not numeric.is_integer():
                numeric_issues.append(
                    (sheet, code, current_date, metric, value)
                )

            for kind, expected_metric in metrics.items():
                if metric == expected_metric:
                    data[(sheet, str(code), current_date)][kind] = numeric

print("Negative/fractional/non-numeric values:", len(numeric_issues))
for item in numeric_issues[:20]:
    print(item)

print("\n===== 2. OCCUPIED GREATER THAN OPEN =====")

for sheet, metrics in sheet_metrics.items():
    for (record_sheet, code, day), values in data.items():
        if record_sheet != sheet:
            continue

        opened = values.get("open")
        occupied = values.get("occupied")

        if opened is not None and occupied is not None:
            if occupied > opened:
                occupancy_issues.append(
                    (sheet, code, day, opened, occupied)
                )

print("Occupied greater than open:", len(occupancy_issues))
for item in occupancy_issues[:30]:
    print(item)

print("\n===== 3. TOTAL OCCUPIED VS ADULT + PAEDIATRIC =====")

total = data
occupied_comparable = 0
occupied_mismatches = 0
occupied_missing = 0

open_comparable = 0
open_mismatches = 0
open_missing = 0
open_examples = []

providers = {
    str(wb["Total G&A beds"].cell(r, 4).value).strip()
    for r in range(19, wb["Total G&A beds"].max_row + 1)
    if wb["Total G&A beds"].cell(r, 4).value is not None
}

dates = sorted({
    key[2] for key in data
    if key[0] == "Total G&A beds"
})

for code in providers:
    for day in dates:
        t = total.get(("Total G&A beds", code, day), {})
        a = total.get(("Adult G&A beds", code, day), {})
        p = total.get(("Paediatric G&A beds", code, day), {})

        values = [t.get("occupied"), a.get("occupied"), p.get("occupied")]
        if all(v is not None for v in values):
            occupied_comparable += 1
            if values[0] != values[1] + values[2]:
                occupied_mismatches += 1
        else:
            occupied_missing += 1

        values = [t.get("open"), a.get("open"), p.get("open")]
        if all(v is not None for v in values):
            open_comparable += 1
            difference = values[0] - values[1] - values[2]

            if difference != 0:
                open_mismatches += 1
                if len(open_examples) < 15:
                    open_examples.append(
                        (code, day, values[0], values[1],
                         values[2], difference)
                    )
        else:
            open_missing += 1

print("Occupied comparable:", occupied_comparable)
print("Occupied mismatches:", occupied_mismatches)
print("Occupied missing comparisons:", occupied_missing)

print("Open comparable:", open_comparable)
print("Open mismatches:", open_mismatches)
print("Open missing comparisons:", open_missing)

print("\nFirst open-bed mismatch examples:")
for item in open_examples:
    print(item)

wb.close()

print("\n===== VALIDATION COMPLETE =====")
