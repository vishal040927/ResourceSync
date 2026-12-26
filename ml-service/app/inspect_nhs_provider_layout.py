from openpyxl import load_workbook
from pathlib import Path

file = Path(
    r"D:\ResourceSync\datasets\raw\beds\Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
)

wb = load_workbook(file, read_only=True, data_only=True)

sheets = [
    "Total G&A beds",
    "Adult critical care",
    "Paediatric intensive care",
    "Neonatal critical care",
]

for sheet_name in sheets:
    ws = wb[sheet_name]

    print("\n" + "=" * 75)
    print(f"SHEET: {sheet_name}")
    print("=" * 75)

    for row_number in [12, 14, 15, 16, 17, 18, 19, 20]:
        values = next(
            ws.iter_rows(
                min_row=row_number,
                max_row=row_number,
                min_col=1,
                max_col=10,
                values_only=True
            )
        )
        print(f"Excel row {row_number}: {values}")

wb.close()
