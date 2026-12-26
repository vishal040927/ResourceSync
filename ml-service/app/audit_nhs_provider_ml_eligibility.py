import pandas as pd
from pathlib import Path

path = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_bed_observations.csv"
)

df = pd.read_csv(path)

print("\n===== PROVIDER TIME-SERIES ELIGIBILITY =====")

# Verify numeric integrity
print("\n1. NUMERIC INTEGRITY")
for col in ["open_beds", "occupied_beds", "unavailable_beds"]:
    values = df[col].dropna()
    non_integer = ((values % 1) != 0).sum()
    negative = (values < 0).sum()
    print(
        f"{col}: non_integer={non_integer}, "
        f"negative={negative}"
    )

# Check status/value consistency
print("\n2. STATUS-VALUE CONSISTENCY")
for value_col, status_col in [
    ("open_beds", "open_status"),
    ("occupied_beds", "occupied_status"),
    ("unavailable_beds", "unavailable_status"),
]:
    observed_without_value = (
        (df[status_col] == "OBSERVED") & df[value_col].isna()
    ).sum()

    nonobserved_with_value = (
        (df[status_col] != "OBSERVED") & df[value_col].notna()
    ).sum()

    print(
        f"{value_col}: observed_without_value="
        f"{observed_without_value}, "
        f"nonobserved_with_value={nonobserved_with_value}"
    )

# Provider-level observed counts
print("\n3. PROVIDER COMPLETENESS")
results = []

for category, group in df.groupby("resource_category"):
    expected = group["date"].nunique()

    provider_stats = (
        group.groupby(["provider_code", "provider_name"])
        .agg(
            records=("date", "size"),
            open_observed=("open_status", lambda x: (x == "OBSERVED").sum()),
            open_missing=("open_status", lambda x: (x == "MISSING").sum()),
            open_dash=("open_status", lambda x: (x == "DASH").sum()),
            occupied_observed=(
                "occupied_status",
                lambda x: (x == "OBSERVED").sum()
            ),
        )
        .reset_index()
    )

    provider_stats["category"] = category
    provider_stats["expected_dates"] = expected
    provider_stats["fully_observed"] = (
        (provider_stats["open_observed"] == expected) &
        (provider_stats["occupied_observed"] == expected)
    )

    results.append(provider_stats)

    print(f"\n{category}")
    print(f"Expected dates per provider: {expected}")
    print(
        "Fully observed providers:",
        provider_stats["fully_observed"].sum()
    )
    print(
        "Providers with incomplete observations:",
        (~provider_stats["fully_observed"]).sum()
    )

    print("\nIncomplete providers:")
    print(
        provider_stats.loc[
            ~provider_stats["fully_observed"],
            [
                "provider_code", "provider_name",
                "open_observed", "open_missing", "open_dash"
            ]
        ].to_string(index=False)
    )

summary = pd.concat(results, ignore_index=True)

output = Path(
    r"D:\ResourceSync\datasets\processed\validation_reports"
)
output.mkdir(parents=True, exist_ok=True)

report = output / "nhs_uec_provider_ml_eligibility.csv"
summary.to_csv(report, index=False)

print("\nReport saved:", report)
print("\n===== ELIGIBILITY AUDIT COMPLETE =====")
