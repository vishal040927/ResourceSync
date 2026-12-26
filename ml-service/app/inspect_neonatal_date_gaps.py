from openpyxl import load_workbook
from pathlib import Path
from datetime import datetime, date, timedelta

file = Path(
    r"D:\ResourceSync\datasets\raw\beds\Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
)

wb = load_workbook(file, read_only=True, data_only=True)
ws = wb["Neonatal critical care"]

rows = list(ws.iter_rows(values_only=True))
date_header = rows[13]
metric_header = rows[14]

current_date = None
dates = []

for col in range(5, len(metric_header)):
    value = date_header[col]

    if isinstance(value, (datetime, date)):
        current_date = value.date() if isinstance(value, datetime) else value

    metric = metric_header[col]

    if current_date and metric is not None:
        if str(metric).strip() in ["Neo Int Care Open", "Neo Int Care Occ"]:
            dates.append(current_date)

unique_dates = sorted(set(dates))

expected = set()
current = unique_dates[0]
while current <= unique_dates[-1]:
    expected.add(current)
    current += timedelta(days=1)

missing_dates = sorted(expected - set(unique_dates))

print("\n===== NEONATAL DATE GAP INVESTIGATION =====")
print(f"First date: {unique_dates[0]}")
print(f"Last date: {unique_dates[-1]}")
print(f"Available dates: {len(unique_dates)}")
print(f"Missing dates: {len(missing_dates)}")

for missing in missing_dates:
    print(f"  Missing: {missing}")

print("\n===== SOURCE HEADER CELLS AROUND GAP =====")

for row_number in [14, 15]:
    print(f"\nExcel row {row_number}:")
    for col in range(240, min(275, ws.max_column) + 1):
        value = ws.cell(row=row_number, column=col).value
        if value is not None:
            print(f"Column {col}: {value!r}")

wb.close()
