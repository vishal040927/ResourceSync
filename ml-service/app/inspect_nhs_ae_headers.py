from openpyxl import load_workbook
from pathlib import Path

path = Path(
    r"D:\ResourceSync\datasets\raw\beds\Web-File-Timeseries-UEC-Daily-SitRep.xlsx"
)

wb = load_workbook(path, read_only=True, data_only=True)

for sheet_name in ["A&E Closures", "A&E Diverts"]:
    ws = wb[sheet_name]

    print("\n" + "=" * 70)
    print(f"SHEET: {sheet_name}")
    print(f"Dimensions: {ws.max_row} rows x {ws.max_column} columns")

    for row_num in [12, 14, 15, 16]:
        values = next(
            ws.iter_rows(
                min_row=row_num,
                max_row=row_num,
                min_col=1,
                max_col=min(ws.max_column, 25),
                values_only=True
            )
        )

        print(f"\nROW {row_num}:")
        for col_num, value in enumerate(values, start=1):
            if value is not None:
                print(f"  Column {col_num}: {value!r} ({type(value).__name__})")

wb.close()
