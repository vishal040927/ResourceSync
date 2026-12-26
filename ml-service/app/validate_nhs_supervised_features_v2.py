import pandas as pd
import numpy as np
from pathlib import Path

SOURCE = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_forecasting_cohort.csv"
)
V1 = Path(
    r"D:\ResourceSync\datasets\processed\supervised\nhs_supervised_forecasting_features.csv"
)
V2 = Path(
    r"D:\ResourceSync\datasets\processed\supervised\nhs_supervised_forecasting_features_v2.csv"
)

source = pd.read_csv(SOURCE, parse_dates=["date"])
v1 = pd.read_csv(V1, parse_dates=["forecast_origin", "target_date"])
v2 = pd.read_csv(V2, parse_dates=["forecast_origin", "target_date"])

errors = []

def check(condition, message):
    if not condition:
        errors.append(message)

print("\n===== INDEPENDENT V2 AUDIT =====")

print("\n1. COUNTS")
print("Total:", len(v2))
print(v2["split"].value_counts().to_string())
print("Duplicates:", v2.duplicated([
    "resource_category", "provider_code",
    "forecast_origin", "forecast_horizon"
]).sum())

check(len(v2) == 274428, "Unexpected total row count")
check(not v2.duplicated([
    "resource_category", "provider_code",
    "forecast_origin", "forecast_horizon"
]).any(), "Duplicate samples")

print("\n2. TARGET DATE / HORIZON")
date_ok = (
    v2["target_date"]
    == v2["forecast_origin"]
       + pd.to_timedelta(v2["forecast_horizon"], unit="D")
)
print("Valid:", int(date_ok.sum()), "/", len(v2))
check(date_ok.all(), "Target date/horizon mismatch")

print("\n3. DAILY TRAIN AND VALIDATION ORIGINS")
for split in ["TRAIN", "VALIDATION"]:
    subset = v2[v2["split"] == split]
    weekdays = sorted(subset["forecast_origin"].dt.day_of_week.unique())
    print(split, "| weekdays:", weekdays)

    check(
        subset["forecast_origin"].dt.day_of_week.nunique() > 1,
        f"{split} does not contain multiple weekdays"
    )

print("\n4. TEST ORIGINS MATCH V1")

for category in sorted(v2["resource_category"].unique()):
    for provider in sorted(
        v2.loc[
            v2["resource_category"] == category, "provider_code"
        ].unique()
    ):
        old_origins = set(
            v1.loc[
                (v1["resource_category"] == category)
                & (v1["provider_code"] == provider)
                & (v1["split"] == "TEST"),
                "forecast_origin"
            ]
        )

        new_origins = set(
            v2.loc[
                (v2["resource_category"] == category)
                & (v2["provider_code"] == provider)
                & (v2["split"] == "TEST"),
                "forecast_origin"
            ]
        )

        if old_origins != new_origins:
            errors.append(
                f"Test origin mismatch: {category}/{provider}"
            )

print("Test-origin comparison completed.")

print("\n5. SOURCE RECONSTRUCTION")

checked = 0

for (category, provider), group in v2.groupby(
    ["resource_category", "provider_code"],
    sort=False
):
    hist = source[
        (source["resource_category"] == category)
        & (source["provider_code"] == provider)
    ].sort_values("date")

    dates = hist["date"].tolist()
    occupied = hist["occupied_beds"].to_numpy(dtype=float)
    opened = hist["open_beds"].to_numpy(dtype=float)

    date_to_index = {d: i for i, d in enumerate(dates)}

    for row in group.itertuples(index=False):
        origin = row.forecast_origin
        target = row.target_date

        available_indices = [
            i for i, d in enumerate(dates) if d <= origin
        ]

        if not available_indices:
            errors.append(f"No history: {category}/{provider}/{origin}")
            continue

        latest_index = available_indices[-1]
        latest_date = dates[latest_index]

        last7 = occupied[available_indices[-7:]]
        last14 = occupied[available_indices[-14:]]

        lag_index = date_to_index.get(
            origin - pd.Timedelta(days=7)
        )

        expected = {
            "last_observed_occupancy": occupied[latest_index],
            "last_observation_age_days": (origin - latest_date).days,
            "mean_last_7_observations": np.mean(last7),
            "mean_last_14_observations": np.mean(last14),
            "last_observed_open_beds": opened[latest_index],
            "lag_7_calendar": (
                occupied[lag_index] if lag_index is not None else np.nan
            ),
        }

        for column, expected_value in expected.items():
            actual_value = getattr(row, column)

            if pd.isna(expected_value):
                valid = pd.isna(actual_value)
            else:
                valid = (
                    pd.notna(actual_value)
                    and np.isclose(
                        float(actual_value),
                        float(expected_value)
                    )
                )

            if not valid:
                errors.append(
                    f"Feature mismatch: {category}/{provider}/"
                    f"{origin}/{column}"
                )

        if target not in date_to_index:
            errors.append(
                f"Target absent from source: {category}/{provider}/{target}"
            )
        else:
            source_target = occupied[date_to_index[target]]
            if not np.isclose(
                float(row.actual_occupied_beds), float(source_target)
            ):
                errors.append(
                    f"Target mismatch: {category}/{provider}/{target}"
                )

        if latest_date > origin:
            errors.append(
                f"Future-history leakage: {category}/{provider}/{origin}"
            )

        checked += 1

print("Reconstructed rows:", checked)
check(checked == len(v2), "Not all rows reconstructed")

print("\n6. SPLIT DATE BOUNDARIES")

for category, group in v2.groupby("resource_category"):
    bounds = {}

    for split in ["TRAIN", "VALIDATION", "TEST"]:
        subset = group[group["split"] == split]
        bounds[split] = (
            subset["target_date"].min(),
            subset["target_date"].max()
        )

        print(
            category, split,
            "|", bounds[split][0].date(),
            "to", bounds[split][1].date()
        )

    check(
        bounds["TRAIN"][1] < bounds["VALIDATION"][0],
        f"Train/validation overlap: {category}"
    )
    check(
        bounds["VALIDATION"][1] < bounds["TEST"][0],
        f"Validation/test overlap: {category}"
    )

print("\n7. FEATURE MISSINGNESS")
print(v2.isna().sum().to_string())

allowed_missing = {"lag_7_calendar"}
for column in v2.columns:
    if column not in allowed_missing and v2[column].isna().any():
        errors.append(f"Unexpected missing values: {column}")

check(
    (
        v2["lag_7_available"]
        == v2["lag_7_calendar"].notna().astype(int)
    ).all(),
    "Lag availability indicator mismatch"
)

print("\n===== FINAL RESULT =====")

if errors:
    print("FAILED:", len(errors), "issues")
    for error in errors[:40]:
        print("-", error)
    raise SystemExit(1)

print("ALL INDEPENDENT V2 AUDIT CHECKS PASSED")
