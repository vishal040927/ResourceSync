import csv
from pathlib import Path
from collections import defaultdict

path = Path(
    r"D:\ResourceSync\datasets\processed\validation_reports\nhs_uec_provider_quality_detail.csv"
)

providers = defaultdict(list)

with path.open("r", encoding="utf-8", newline="") as f:
    for row in csv.DictReader(f):
        issues = (
            int(row["missing"])
            + int(row["dashes"])
            + int(row["invalid"])
        )

        if issues:
            key = (row["provider_code"], row["provider_name"])
            providers[key].append({
                "sheet": row["sheet"],
                "metric": row["metric"],
                "missing": row["missing"],
                "dashes": row["dashes"],
                "invalid": row["invalid"],
                "dates": row["issue_dates"],
            })

print("\n===== PROVIDERS WITH DATA QUALITY ISSUES =====")

for (code, name), records in sorted(providers.items()):
    print(f"\nProvider: {name}")
    print(f"Code: {code}")

    for record in records:
        print(
            f"  {record['sheet']} | {record['metric']} | "
            f"Missing: {record['missing']} | "
            f"Dashes: {record['dashes']} | "
            f"Invalid: {record['invalid']}"
        )
        if record["dates"]:
            print(f"    Issue dates: {record['dates']}")

print("\n===== SUMMARY =====")
print(f"Distinct affected providers: {len(providers)}")
