import csv
from pathlib import Path
from collections import Counter

path = Path(
    r"D:\ResourceSync\datasets\processed\medicines"
    r"\SCMD_trust_product_unit_continuity.csv"
)

cohorts = Counter()
history_gap = Counter()
history_negative = Counter()
eligible = []

with path.open(encoding="utf-8-sig", newline="") as f:
    for row in csv.DictReader(f):
        observed = int(row["observed_months"])
        gaps = int(row["missing_months_within_span"])
        negatives = int(row["negative_rows"])
        name_variants = int(row["product_name_variants"])

        if observed >= 60:
            history_gap["60+ total"] += 1
            history_gap[f"60+ gaps={gaps}"] += 1

            if gaps == 0:
                cohorts["60+ continuous"] += 1
                if negatives == 0:
                    cohorts["60+ continuous, no negatives"] += 1
                else:
                    cohorts["60+ continuous, with negatives"] += 1

            if gaps <= 3:
                cohorts["60+ with 0-3 gaps"] += 1

            if negatives == 0:
                history_negative["60+ no negatives"] += 1
            else:
                history_negative["60+ with negatives"] += 1

            if name_variants > 1:
                cohorts["60+ with name variations"] += 1

        if observed == 84:
            cohorts["84 observed months"] += 1
            if gaps == 0:
                cohorts["84 consecutive months"] += 1
                if negatives == 0:
                    cohorts["84 consecutive, no negatives"] += 1

        if observed >= 60 and gaps == 0 and negatives == 0 and name_variants == 1:
            eligible.append(row)

print("\n===== LONG-HISTORY COHORTS =====")
for key, value in sorted(cohorts.items()):
    print(f"{key}: {value:,}")

print("\n===== 60+ MONTH NEGATIVE QUANTITY BREAKDOWN =====")
for key, value in sorted(history_negative.items()):
    print(f"{key}: {value:,}")

print("\n===== 60+ MONTH INTERNAL GAP COUNTS =====")
for key, value in sorted(history_gap.items()):
    print(f"{key}: {value:,}")

print("\n===== STRICT RESEARCH CANDIDATE COUNT =====")
print("60+ months, zero internal gaps, no negative rows, one product name:",
      f"{len(eligible):,}")

print("\n===== COMPLETE =====")
