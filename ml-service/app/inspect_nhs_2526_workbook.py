from pathlib import Path
from openpyxl import load_workbook

ROOT = Path(__file__).resolve().parents[2]
FILE = ROOT / "datasets" / "raw" / "beds" / "Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"

print("=" * 90)
print("NHS UEC 2025-26 WORKBOOK STRUCTURAL INSPECTION")
print("=" * 90)
print(f"File: {FILE}")
print(f"Size: {FILE.stat().st_size:,} bytes")

wb = load_workbook(FILE, read_only=True, data_only=True)

print(f"\nWorksheet count: {len(wb.sheetnames)}")
print("\nWORKSHEET NAMES AND DIMENSIONS")

for ws in wb.worksheets:
    print(f"{ws.title}: {ws.max_row} rows x {ws.max_column} columns")

print("\n" + "=" * 90)
print("FIRST 22 ROWS OF EACH BED-RELATED WORKSHEET")
print("=" * 90)

keywords = ("bed", "critical care", "intensive care", "icu")

for ws in wb.worksheets:
    if not any(k in ws.title.lower() for k in keywords):
        continue

    print(f"\n{'=' * 90}")
    print(f"SHEET: {ws.title}")
    print(f"{'=' * 90}")

    for row_idx, row in enumerate(
        ws.iter_rows(min_row=1, max_row=min(22, ws.max_row), values_only=True),
        start=1
    ):
        populated = [
            f"C{col_idx}={str(value)[:65]}"
            for col_idx, value in enumerate(row, start=1)
            if value is not None
        ]

        if populated:
            print(f"Row {row_idx}: " + " | ".join(populated[:18]))

wb.close()
print("\nINSPECTION COMPLETE")
