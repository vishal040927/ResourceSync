import csv
import math
from pathlib import Path
from collections import Counter

ROOT = Path(r"D:\ResourceSync")
DATA = ROOT / "datasets" / "raw" / "medicines"
OUT = ROOT / "datasets" / "processed" / "medicines"

OUT.mkdir(parents=True, exist_ok=True)

EXPECTED_COLUMNS = [
    "YEAR_MONTH",
    "ODS_CODE",
    "VMP_SNOMED_CODE",
    "VMP_PRODUCT_NAME",
    "UNIT_OF_MEASURE_IDENTIFIER",
    "UNIT_OF_MEASURE_NAME",
    "TOTAL_QUANITY_IN_VMP_UNIT",
    "INDICATIVE_COST",
]

files = sorted(DATA.glob("SCMD_FINAL_*.csv"))

monthly_results = []
global_trusts = set()
global_products = set()
global_units = set()
negative_samples = []

global_counts = Counter()
header_variants = Counter()

print("=" * 65)
print("NHSBSA SCMD HISTORICAL DATA AUDIT")
print("=" * 65)
print("Files discovered:", len(files))

for file in files:
    expected_month = file.stem.replace("SCMD_FINAL_", "")

    print("\nAuditing:", file.name)

    rows = 0
    duplicates = 0
    negative_quantities = 0
    missing_quantities = 0
    invalid_quantities = 0
    missing_costs = 0
    invalid_costs = 0
    extra_columns = 0
    missing_columns = 0

    months = set()
    trusts = set()
    products = set()
    units = set()
    seen_keys = set()

    actual_header = []

    with file.open("r", encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)

        actual_header = reader.fieldnames or []
        header_variants[tuple(actual_header)] += 1

        if actual_header != EXPECTED_COLUMNS:
            print("WARNING: Header differs from expected schema.")

        for record in reader:
            rows += 1

            if None in record:
                extra_columns += 1

            if any(record.get(column) is None for column in EXPECTED_COLUMNS):
                missing_columns += 1

            month = (record.get("YEAR_MONTH") or "").strip()
            trust = (record.get("ODS_CODE") or "").strip()
            product = (record.get("VMP_SNOMED_CODE") or "").strip()
            unit = (record.get("UNIT_OF_MEASURE_IDENTIFIER") or "").strip()
            quantity = (record.get("TOTAL_QUANITY_IN_VMP_UNIT") or "").strip()
            cost = (record.get("INDICATIVE_COST") or "").strip()

            if month:
                months.add(month)

            if trust:
                trusts.add(trust)
                global_trusts.add(trust)

            if product:
                products.add(product)
                global_products.add(product)

            if unit:
                units.add(unit)
                global_units.add(unit)

            key = (month, trust, product, unit)

            if key in seen_keys:
                duplicates += 1
            else:
                seen_keys.add(key)

            if not quantity:
                missing_quantities += 1
            else:
                try:
                    number = float(quantity)

                    if not math.isfinite(number):
                        invalid_quantities += 1
                    elif number < 0:
                        negative_quantities += 1

                        if len(negative_samples) < 100:
                            negative_samples.append({
                                "source_file": file.name,
                                "month": month,
                                "trust": trust,
                                "product_code": product,
                                "product_name": record.get("VMP_PRODUCT_NAME", ""),
                                "unit_identifier": unit,
                                "unit_name": record.get("UNIT_OF_MEASURE_NAME", ""),
                                "quantity": quantity,
                            })

                except ValueError:
                    invalid_quantities += 1

            if not cost:
                missing_costs += 1
            else:
                try:
                    cost_number = float(cost)

                    if not math.isfinite(cost_number):
                        invalid_costs += 1

                except ValueError:
                    invalid_costs += 1

    month_matches = months == {expected_month}

    result = {
        "file": file.name,
        "expected_month": expected_month,
        "rows": rows,
        "months_found": ";".join(sorted(months)),
        "month_matches": month_matches,
        "trusts": len(trusts),
        "products": len(products),
        "units": len(units),
        "duplicates": duplicates,
        "negative_quantities": negative_quantities,
        "missing_quantities": missing_quantities,
        "invalid_quantities": invalid_quantities,
        "missing_costs": missing_costs,
        "invalid_costs": invalid_costs,
        "extra_columns": extra_columns,
        "missing_columns": missing_columns,
        "header_matches": actual_header == EXPECTED_COLUMNS,
    }

    monthly_results.append(result)

    global_counts.update({
        "rows": rows,
        "duplicates": duplicates,
        "negative_quantities": negative_quantities,
        "missing_quantities": missing_quantities,
        "invalid_quantities": invalid_quantities,
        "missing_costs": missing_costs,
        "invalid_costs": invalid_costs,
        "extra_columns": extra_columns,
        "missing_columns": missing_columns,
    })

    print("Rows:", rows)
    print("Trusts:", len(trusts))
    print("Products:", len(products))
    print("Duplicates:", duplicates)
    print("Negative quantities:", negative_quantities)
    print("Missing costs:", missing_costs)
    print("Month matches:", month_matches)

monthly_path = OUT / "SCMD_monthly_audit.csv"
negative_path = OUT / "SCMD_negative_quantity_samples.csv"

with monthly_path.open("w", newline="", encoding="utf-8-sig") as handle:
    writer = csv.DictWriter(handle, fieldnames=monthly_results[0].keys())
    writer.writeheader()
    writer.writerows(monthly_results)

with negative_path.open("w", newline="", encoding="utf-8-sig") as handle:
    fields = [
        "source_file", "month", "trust", "product_code",
        "product_name", "unit_identifier", "unit_name", "quantity"
    ]
    writer = csv.DictWriter(handle, fieldnames=fields)
    writer.writeheader()
    writer.writerows(negative_samples)

print("\n" + "=" * 65)
print("OVERALL AUDIT SUMMARY")
print("=" * 65)

print("Files:", len(files))
print("Monthly rows:", global_counts["rows"])
print("Unique trusts:", len(global_trusts))
print("Unique VMP codes:", len(global_products))
print("Unique unit identifiers:", len(global_units))

for key, value in global_counts.items():
    print(key + ":", value)

print("\nHeader variants:", len(header_variants))

for header, count in header_variants.items():
    print("Header occurrence count:", count)
    print("Columns:", header)

print("\nAll months match:",
      all(item["month_matches"] for item in monthly_results))

print("All headers match:",
      all(item["header_matches"] for item in monthly_results))

print("\nMonthly audit:", monthly_path)
print("Negative samples:", negative_path)
print("\nAUDIT COMPLETE")
