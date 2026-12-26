import csv
from pathlib import Path
from collections import Counter, defaultdict

folder = Path(
    r"D:\ResourceSync\datasets\processed\validation_reports\2526_reconciliation"
)

def read_csv(name):
    with (folder / name).open(
        newline="", encoding="utf-8-sig"
    ) as f:
        return list(csv.DictReader(f))

print("\n===== 1. PROVIDER MISSING FROM 2025-26 =====")
for row in read_csv("provider_overlap.csv"):
    print(row["category"], "old-only:", row["old_only_count"])

print("\n===== 2. PROVIDER-LEVEL OPEN-BED MISMATCHES =====")
rows = read_csv("adult_paediatric_total_mismatches.csv")
by_provider = defaultdict(list)

for row in rows:
    by_provider[row["provider_code"]].append(row)

for code, items in sorted(
    by_provider.items(),
    key=lambda x: len(x[1]),
    reverse=True
):
    differences = [float(x["difference"]) for x in items]
    print(
        code,
        "mismatches:", len(items),
        "mean_difference:", round(sum(differences) / len(differences), 2),
        "minimum:", min(differences),
        "maximum:", max(differences),
        "dates:", items[0]["date"], "to", items[-1]["date"]
    )

print("\n===== 3. MISSING VALUE COUNTS BY SHEET =====")
for row in read_csv("new_workbook_missingness.csv"):
    print(
        row["sheet"],
        row["metric"],
        "missing:", row["missing_or_dash_values"]
    )

print("\n===== 4. PROVIDERS WITH THE MOST MISMATCHES =====")
for code in ["RJN", "RTG", "RX1", "RXF", "RAX"]:
    print(f"\n--- {code} ---")
    for row in by_provider.get(code, []):
        print(
            row["date"],
            "total:", row["total_value"],
            "adult:", row["adult_value"],
            "paediatric:", row["paediatric_value"],
            "difference:", row["difference"]
        )

print("\n===== DIAGNOSTIC COMPLETE =====")
