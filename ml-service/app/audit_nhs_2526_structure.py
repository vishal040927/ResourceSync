from pathlib import Path
from datetime import datetime, date, timedelta
from openpyxl import load_workbook

ROOT = Path(__file__).resolve().parents[2]
FILE = ROOT / "datasets" / "raw" / "beds" / "Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"

wb = load_workbook(FILE, read_only=True, data_only=True)

print("=" * 100)
print("NHS 2025-26 COMPLETE WORKBOOK AUDIT")
print("=" * 100)
print("Workbook:", FILE.name)
print("Worksheets:", len(wb.sheetnames))

for ws in wb.worksheets:
    print("\n" + "-" * 100)
    print("SHEET:", ws.title)
    print("Dimensions:", ws.max_row, "rows x", ws.max_column, "columns")

    period = ws["C5"].value
    published = ws["C8"].value
    print("Period:", period)
    print("Published:", published)

    # Date headers are expected on row 14.
    dates = []
    for col in range(1, ws.max_column + 1):
        value = ws.cell(14, col).value
        if isinstance(value, (datetime, date)):
            dates.append((col, value.date() if isinstance(value, datetime) else value))

    if dates:
        date_values = [item[1] for item in dates]
        print("Date header count:", len(dates))
        print("First date:", date_values[0])
        print("Last date:", date_values[-1])

        gaps = []
        for previous, current in zip(date_values, date_values[1:]):
            difference = (current - previous).days
            if difference > 1:
                gaps.append((previous, current, difference - 1))

        print("Date gaps:", gaps if gaps else "None")
    else:
        print("Date headers: NOT FOUND on row 14")

    # Display metric names and codes.
    print("Metric headers (row 15):")
    metrics = []
    for col in range(6, ws.max_column + 1):
        value = ws.cell(15, col).value
        if value is not None:
            metrics.append(str(value))

    print(" | ".join(dict.fromkeys(metrics)) if metrics else "None found")

    print("Metric codes (row 12):")
    codes = []
    for col in range(6, ws.max_column + 1):
        value = ws.cell(12, col).value
        if value is not None:
            codes.append(str(value))

    print(" | ".join(dict.fromkeys(codes)) if codes else "None found")

    # Provider records normally start at row 19.
    providers = []
    for row in range(19, ws.max_row + 1):
        code = ws.cell(row, 4).value
        name = ws.cell(row, 5).value
        if code not in (None, "-") and name not in (None, ""):
            providers.append((str(code), str(name)))

    unique_codes = len(set(code for code, _ in providers))
    print("Provider rows:", len(providers))
    print("Unique provider codes:", unique_codes)
    print("Duplicate provider codes:", len(providers) - unique_codes)
    print("First 3 providers:", providers[:3])

wb.close()
print("\n" + "=" * 100)
print("COMPLETE WORKBOOK AUDIT FINISHED")
print("=" * 100)
