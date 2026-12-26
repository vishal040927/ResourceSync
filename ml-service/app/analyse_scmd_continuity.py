import csv
import math
from pathlib import Path
from collections import defaultdict
from datetime import date

ROOT = Path(r"D:\ResourceSync")
RAW = ROOT / "datasets" / "raw" / "medicines"
OUT = ROOT / "datasets" / "processed" / "medicines"
OUT.mkdir(parents=True, exist_ok=True)

EXPECTED_FILES = [
    f"SCMD_FINAL_{year}{month:02d}.csv"
    for year in range(2019, 2027)
    for month in range(1, 13)
    if (year, month) >= (2019, 4) and (year, month) <= (2026, 3)
]

EXPECTED_HEADERS = [
    "YEAR_MONTH",
    "ODS_CODE",
    "VMP_SNOMED_CODE",
    "VMP_PRODUCT_NAME",
    "UNIT_OF_MEASURE_IDENTIFIER",
    "UNIT_OF_MEASURE_NAME",
    "TOTAL_QUANITY_IN_VMP_UNIT",
    "INDICATIVE_COST",
]

def month_index(value):
    return (int(value[:4]) * 12) + int(value[4:6])

def month_label(index):
    year = (index - 1) // 12
    month = ((index - 1) % 12) + 1
    return f"{year:04d}{month:02d}"

months = sorted(
    month_index(f"{year}{month:02d}")
    for year in range(2019, 2027)
    for month in range(1, 13)
    if (year, month) >= (2019, 4) and (year, month) <= (2026, 3)
)

month_to_bit = {m: 1 << i for i, m in enumerate(months)}

series = {}
monthly = defaultdict(lambda: {
    "rows": 0, "negative": 0, "positive": 0, "zero": 0,
    "quantity_sum": 0.0
})
unit_stats = defaultdict(lambda: {
    "rows": 0, "negative": 0, "positive": 0, "zero": 0,
    "quantity_sum": 0.0
})
product_stats = defaultdict(lambda: {
    "rows": 0, "negative": 0, "positive": 0, "zero": 0,
    "quantity_sum": 0.0, "trusts": set(), "months": set()
})

files_read = 0
rows_read = 0
duplicate_keys = 0
invalid_quantities = 0
unexpected_headers = []
missing_files = []

print("SCMD FULL-HISTORY CONTINUITY ANALYSIS")
print("=" * 65)

for filename in EXPECTED_FILES:
    path = RAW / filename

    if not path.exists():
        missing_files.append(filename)
        print(f"MISSING FILE: {filename}")
        continue

    expected_month = filename.replace("SCMD_FINAL_", "").replace(".csv", "")
    print(f"Processing {filename} ...", flush=True)

    files_read += 1
    seen_in_file = set()

    with path.open("r", encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)

        if reader.fieldnames != EXPECTED_HEADERS:
            unexpected_headers.append(filename)

        for row in reader:
            rows_read += 1

            month = (row.get("YEAR_MONTH") or "").strip()
            trust = (row.get("ODS_CODE") or "").strip()
            product = (row.get("VMP_SNOMED_CODE") or "").strip()
            name = (row.get("VMP_PRODUCT_NAME") or "").strip()
            unit_id = (row.get("UNIT_OF_MEASURE_IDENTIFIER") or "").strip()
            unit_name = (row.get("UNIT_OF_MEASURE_NAME") or "").strip()

            key = (trust, product, unit_id)
            duplicate_key = (month, trust, product, unit_id)

            if duplicate_key in seen_in_file:
                duplicate_keys += 1
            else:
                seen_in_file.add(duplicate_key)

            try:
                quantity = float(row["TOTAL_QUANITY_IN_VMP_UNIT"])
                if not math.isfinite(quantity):
                    raise ValueError("non-finite")
            except (ValueError, TypeError, KeyError):
                invalid_quantities += 1
                continue

            mi = month_index(month)
            negative = quantity < 0
            positive = quantity > 0
            zero = quantity == 0

            if key not in series:
                series[key] = {
                    "trust": trust,
                    "product": product,
                    "unit_id": unit_id,
                    "unit_name": unit_name,
                    "first_name": name,
                    "names": {name},
                    "month_bits": 0,
                    "month_count": 0,
                    "rows": 0,
                    "negative": 0,
                    "positive": 0,
                    "zero": 0,
                    "quantity_sum": 0.0,
                    "min_quantity": quantity,
                    "max_quantity": quantity,
                    "first_month": month,
                    "last_month": month,
                }

            item = series[key]
            item["month_bits"] |= month_to_bit.get(mi, 0)
            item["rows"] += 1
            item["negative"] += int(negative)
            item["positive"] += int(positive)
            item["zero"] += int(zero)
            item["quantity_sum"] += quantity
            item["min_quantity"] = min(item["min_quantity"], quantity)
            item["max_quantity"] = max(item["max_quantity"], quantity)
            item["names"].add(name)
            item["first_month"] = min(item["first_month"], month)
            item["last_month"] = max(item["last_month"], month)

            m = monthly[month]
            m["rows"] += 1
            m["negative"] += int(negative)
            m["positive"] += int(positive)
            m["zero"] += int(zero)
            m["quantity_sum"] += quantity

            u = unit_stats[(unit_id, unit_name)]
            u["rows"] += 1
            u["negative"] += int(negative)
            u["positive"] += int(positive)
            u["zero"] += int(zero)
            u["quantity_sum"] += quantity

            p = product_stats[(product, unit_id, unit_name)]
            p["rows"] += 1
            p["negative"] += int(negative)
            p["positive"] += int(positive)
            p["zero"] += int(zero)
            p["quantity_sum"] += quantity
            p["trusts"].add(trust)
            p["months"].add(month)

    print(
        f"  Completed: {filename}; cumulative rows={rows_read:,}",
        flush=True
    )

# Build series continuity metrics.
continuity_counts = defaultdict(int)
series_rows = []
product_negative_rows = []

for item in series.values():
    observed = item["month_bits"].bit_count()
    first_i = month_index(item["first_month"])
    last_i = month_index(item["last_month"])
    span = last_i - first_i + 1
    internal_missing = max(0, span - observed)
    total_missing = len(months) - observed

    item["month_count"] = observed

    if observed >= 12:
        continuity_counts["at_least_12"] += 1
    if observed >= 24:
        continuity_counts["at_least_24"] += 1
    if observed >= 36:
        continuity_counts["at_least_36"] += 1
    if observed >= 60:
        continuity_counts["at_least_60"] += 1
    if observed == 84:
        continuity_counts["all_84"] += 1

    series_rows.append({
        "trust": item["trust"],
        "product_code": item["product"],
        "product_name_first_seen": item["first_name"],
        "product_name_variants": len(item["names"]),
        "unit_identifier": item["unit_id"],
        "unit_name": item["unit_name"],
        "observed_months": observed,
        "first_month": item["first_month"],
        "last_month": item["last_month"],
        "span_months": span,
        "missing_months_within_span": internal_missing,
        "unobserved_months_outside_span": total_missing,
        "rows": item["rows"],
        "negative_rows": item["negative"],
        "positive_rows": item["positive"],
        "zero_rows": item["zero"],
        "quantity_sum_signed": round(item["quantity_sum"], 6),
        "minimum_quantity": item["min_quantity"],
        "maximum_quantity": item["max_quantity"],
    })

    if item["negative"]:
        product_negative_rows.append({
            "trust": item["trust"],
            "product_code": item["product"],
            "product_name": item["first_name"],
            "unit_identifier": item["unit_id"],
            "unit_name": item["unit_name"],
            "observed_months": observed,
            "negative_rows": item["negative"],
            "positive_rows": item["positive"],
            "signed_quantity_sum": round(item["quantity_sum"], 6),
            "first_month": item["first_month"],
            "last_month": item["last_month"],
        })

series_rows.sort(
    key=lambda x: (
        -x["observed_months"],
        x["trust"],
        x["product_code"],
        x["unit_identifier"]
    )
)
product_negative_rows.sort(
    key=lambda x: (-x["negative_rows"], x["trust"], x["product_code"])
)

def write_csv(path, rows, fields):
    with path.open("w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)

series_fields = [
    "trust", "product_code", "product_name_first_seen",
    "product_name_variants", "unit_identifier", "unit_name",
    "observed_months", "first_month", "last_month", "span_months",
    "missing_months_within_span", "unobserved_months_outside_span",
    "rows", "negative_rows", "positive_rows", "zero_rows",
    "quantity_sum_signed", "minimum_quantity", "maximum_quantity"
]

write_csv(
    OUT / "SCMD_trust_product_unit_continuity.csv",
    series_rows,
    series_fields
)

write_csv(
    OUT / "SCMD_negative_trust_product_unit_summary.csv",
    product_negative_rows,
    [
        "trust", "product_code", "product_name", "unit_identifier",
        "unit_name", "observed_months", "negative_rows",
        "positive_rows", "signed_quantity_sum", "first_month",
        "last_month"
    ]
)

monthly_rows = []
for month in sorted(monthly):
    x = monthly[month]
    monthly_rows.append({
        "month": month,
        "rows": x["rows"],
        "negative_rows": x["negative"],
        "positive_rows": x["positive"],
        "zero_rows": x["zero"],
        "signed_quantity_sum": round(x["quantity_sum"], 6),
    })

write_csv(
    OUT / "SCMD_negative_monthly_summary.csv",
    monthly_rows,
    [
        "month", "rows", "negative_rows", "positive_rows",
        "zero_rows", "signed_quantity_sum"
    ]
)

unit_rows = []
for (unit_id, unit_name), x in unit_stats.items():
    unit_rows.append({
        "unit_identifier": unit_id,
        "unit_name": unit_name,
        "rows": x["rows"],
        "negative_rows": x["negative"],
        "positive_rows": x["positive"],
        "zero_rows": x["zero"],
        "signed_quantity_sum": round(x["quantity_sum"], 6),
    })

unit_rows.sort(key=lambda x: (-x["negative_rows"], x["unit_name"]))

write_csv(
    OUT / "SCMD_negative_unit_summary.csv",
    unit_rows,
    [
        "unit_identifier", "unit_name", "rows", "negative_rows",
        "positive_rows", "zero_rows", "signed_quantity_sum"
    ]
)

product_rows = []
for (product, unit_id, unit_name), x in product_stats.items():
    product_rows.append({
        "product_code": product,
        "unit_identifier": unit_id,
        "unit_name": unit_name,
        "trusts_observed": len(x["trusts"]),
        "months_observed_any_trust": len(x["months"]),
        "rows": x["rows"],
        "negative_rows": x["negative"],
        "positive_rows": x["positive"],
        "zero_rows": x["zero"],
        "signed_quantity_sum": round(x["quantity_sum"], 6),
    })

product_rows.sort(
    key=lambda x: (-x["negative_rows"], x["product_code"], x["unit_name"])
)

write_csv(
    OUT / "SCMD_product_unit_summary.csv",
    product_rows,
    [
        "product_code", "unit_identifier", "unit_name",
        "trusts_observed", "months_observed_any_trust",
        "rows", "negative_rows", "positive_rows", "zero_rows",
        "signed_quantity_sum"
    ]
)

summary = [
    ("files_expected", len(EXPECTED_FILES)),
    ("files_read", files_read),
    ("missing_files", len(missing_files)),
    ("unexpected_headers", len(unexpected_headers)),
    ("rows_read", rows_read),
    ("unique_trust_product_unit_series", len(series)),
    ("unique_product_unit_combinations", len(product_stats)),
    ("duplicate_keys_detected", duplicate_keys),
    ("invalid_quantities", invalid_quantities),
    ("series_with_at_least_12_observed_months", continuity_counts["at_least_12"]),
    ("series_with_at_least_24_observed_months", continuity_counts["at_least_24"]),
    ("series_with_at_least_36_observed_months", continuity_counts["at_least_36"]),
    ("series_with_at_least_60_observed_months", continuity_counts["at_least_60"]),
    ("series_with_all_84_months", continuity_counts["all_84"]),
]

summary_path = OUT / "SCMD_continuity_analysis_summary.txt"
with summary_path.open("w", encoding="utf-8") as handle:
    handle.write("SCMD FULL-HISTORY CONTINUITY ANALYSIS\n")
    handle.write("=" * 55 + "\n")
    for key, value in summary:
        handle.write(f"{key}: {value}\n")

print("\n" + "=" * 65)
print("FULL-HISTORY ANALYSIS COMPLETE")
print("=" * 65)
for key, value in summary:
    print(f"{key}: {value}")

print("\nOUTPUT FILES:")
for name in [
    "SCMD_continuity_analysis_summary.txt",
    "SCMD_trust_product_unit_continuity.csv",
    "SCMD_negative_trust_product_unit_summary.csv",
    "SCMD_negative_monthly_summary.csv",
    "SCMD_negative_unit_summary.csv",
    "SCMD_product_unit_summary.csv",
]:
    print(OUT / name)

if missing_files or unexpected_headers or duplicate_keys or invalid_quantities:
    print("\nWARNING: Review missing files, headers, duplicate keys and invalid quantities.")
else:
    print("\nStructural checks completed without detected file/header/key/quantity errors.")
