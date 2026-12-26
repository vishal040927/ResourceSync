import csv
from pathlib import Path
from collections import Counter

root = Path(r"D:\ResourceSync\datasets\processed\medicines")

continuity_file = root / "SCMD_trust_product_unit_continuity.csv"
product_file = root / "SCMD_product_unit_summary.csv"

gap_counts = Counter()
history_counts = Counter()
name_variant_counts = Counter()
negative_history_counts = Counter()
multi_trust_counts = Counter()

total = 0
long_series = 0
long_series_with_negative = 0
negative_series = 0
name_changed = 0

with continuity_file.open(encoding="utf-8-sig", newline="") as f:
    for row in csv.DictReader(f):
        total += 1

        observed = int(row["observed_months"])
        span = int(row["span_months"])
        gaps = int(row["missing_months_within_span"])
        variants = int(row["product_name_variants"])
        negatives = int(row["negative_rows"])

        if observed >= 12:
            history_counts["12+"] += 1
        if observed >= 24:
            history_counts["24+"] += 1
        if observed >= 36:
            history_counts["36+"] += 1
        if observed >= 60:
            history_counts["60+"] += 1
        if observed == 84:
            history_counts["84"] += 1

        if gaps == 0:
            gap_counts["0"] += 1
        elif gaps <= 3:
            gap_counts["1-3"] += 1
        elif gaps <= 12:
            gap_counts["4-12"] += 1
        else:
            gap_counts["13+"] += 1

        if variants > 1:
            name_changed += 1

        if negatives > 0:
            negative_series += 1

        if observed >= 60:
            long_series += 1
            if negatives > 0:
                long_series_with_negative += 1

print("\n===== TRUST-PRODUCT-UNIT SERIES =====")
print("Total series:", f"{total:,}")

print("\n===== HISTORY LENGTH =====")
for key in ["12+", "24+", "36+", "60+", "84"]:
    print(f"{key} months: {history_counts[key]:,}")

print("\n===== INTERNAL MISSING MONTHS =====")
for key in ["0", "1-3", "4-12", "13+"]:
    print(f"{key} gaps: {gap_counts[key]:,}")

print("\n===== PRODUCT NAME VARIATIONS =====")
print("Series with multiple names:", f"{name_changed:,}")

print("\n===== NEGATIVE QUANTITY PRESENCE =====")
print("Series with at least one negative row:", f"{negative_series:,}")
print("Series with 60+ observations:", f"{long_series:,}")
print("60+ observation series containing negatives:",
      f"{long_series_with_negative:,}")

print("\n===== PRODUCT-UNIT TRUST COVERAGE =====")
with product_file.open(encoding="utf-8-sig", newline="") as f:
    for row in csv.DictReader(f):
        trusts = int(row["trusts_observed"])
        if trusts == 1:
            multi_trust_counts["1"] += 1
        elif trusts <= 5:
            multi_trust_counts["2-5"] += 1
        elif trusts <= 20:
            multi_trust_counts["6-20"] += 1
        else:
            multi_trust_counts["21+"] += 1

for key in ["1", "2-5", "6-20", "21+"]:
    print(f"{key} trusts: {multi_trust_counts[key]:,}")

print("\n===== ANALYSIS COMPLETE =====")
