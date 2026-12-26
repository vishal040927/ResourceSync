from pathlib import Path
from datetime import datetime, date
from openpyxl import load_workbook

path = Path(
    r"D:\ResourceSync\datasets\raw\beds"
    r"\Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx"
)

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
    if value is None:
        return True
    if isinstance(value, str):
        return value.strip().lower() in {
            "", "-", "–", "—", "n/a", "na"
        }
    return False

wb = load_workbook(path, data_only=True, read_only=False)

for sheet in sheets:
    ws = wb[sheet]
    print(f"\n===== {sheet} =====")

    missing_count = 0

    for col in range(6, ws.max_column + 1):
        observation_date = parse_date(ws.cell(14, col).value)

        if observation_date is None:
            continue

        metric = ws.cell(15, col).value

        for row in range(19, ws.max_row + 1):
            code = ws.cell(row, 4).value

            if code is None:
                continue

            value = ws.cell(row, col).value

            if is_missing(value):
                missing_count += 1
                print(
                    f"provider={code} | "
                    f"name={ws.cell(row, 5).value} | "
                    f"date={observation_date} | "
                    f"metric={metric} | "
                    f"value={value!r} | "
                    f"cell={ws.cell(row, col).coordinate}"
                )

    print("TOTAL MISSING:", missing_count)

wb.close()
print("\n===== MISSING-VALUE INSPECTION COMPLETE =====")
