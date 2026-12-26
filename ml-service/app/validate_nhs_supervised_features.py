import pandas as pd
import numpy as np
from pathlib import Path

SOURCE = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_forecasting_cohort.csv"
)

FEATURES = Path(
    r"D:\ResourceSync\datasets\processed\supervised\nhs_supervised_forecasting_features.csv"
)

source = pd.read_csv(SOURCE)
features = pd.read_csv(FEATURES)

source["date"] = pd.to_datetime(source["date"])
features["forecast_origin"] = pd.to_datetime(features["forecast_origin"])
features["target_date"] = pd.to_datetime(features["target_date"])

errors = []

def check(condition, message):
    if not condition:
        errors.append(message)

print("\n===== SUPERVISED DATASET INDEPENDENT AUDIT =====")

print("\n1. BASIC COUNTS")
print("Rows:", len(features))
print("Training:", (features["split"] == "TRAIN").sum())
print("Testing:", (features["split"] == "TEST").sum())
print("Duplicate samples:", features.duplicated(
    ["resource_category", "provider_code",
     "forecast_origin", "forecast_horizon"]
).sum())

check(len(features) == 58212, "Unexpected total row count")
check(not features.duplicated(
    ["resource_category", "provider_code",
     "forecast_origin", "forecast_horizon"]
).any(), "Duplicate forecast samples")

print("\n2. TARGET DATE AND HORIZON")

date_match = (
    features["target_date"]
    == features["forecast_origin"]
       + pd.to_timedelta(features["forecast_horizon"], unit="D")
)

print("Correct target-date relationships:", date_match.sum(), "/", len(features))
check(date_match.all(), "Target date does not match origin plus horizon")

print("\n3. FORECAST ORIGIN WEEKDAY")
weekday_ok = (features["forecast_origin"].dt.day_of_week == 6)
print("Sunday origins:", weekday_ok.sum(), "/", len(features))
check(weekday_ok.all(), "Non-Sunday forecast origin found")

print("\n4. HISTORICAL FEATURE RECONSTRUCTION")

reconstructed = 0

for (category, provider), group in features.groupby(
    ["resource_category", "provider_code"]
):

    history = source[
        (source["resource_category"] == category)
        & (source["provider_code"] == provider)
    ].copy()

    actual = dict(zip(history["date"], history["occupied_beds"]))
    opened = dict(zip(history["date"], history["open_beds"]))

    for row in group.itertuples():

        origin = row.forecast_origin

        available_dates = sorted(
            date for date in actual if date <= origin
        )

        if not available_dates:
            errors.append(f"No history: {category}/{provider}/{origin}")
            continue

        latest = available_dates[-1]
        values_14 = [actual[d] for d in available_dates[-14:]]
        values_7 = values_14[-7:]

        expected = {
            "last_observed_occupancy": actual[latest],
            "last_observation_age_days": (origin - latest).days,
            "mean_last_7_observations": np.mean(values_7),
            "mean_last_14_observations": np.mean(values_14),
            "last_observed_open_beds": opened[latest],
            "lag_7_calendar": actual.get(
                origin - pd.Timedelta(days=7)
            ),
        }

        for column, value in expected.items():

            observed = getattr(row, column)

            if value is None:
                valid = pd.isna(observed)
            else:
                valid = (
                    pd.notna(observed)
                    and np.isclose(float(observed), float(value))
                )

            if not valid:
                errors.append(
                    f"Feature mismatch: {category}/{provider}/"
                    f"{origin}/{column}"
                )

        reconstructed += 1

print("Reconstructed samples:", reconstructed)
check(reconstructed == len(features), "Not all features reconstructed")

print("\n5. NEONATAL LAG AVAILABILITY")

neonatal = features[
    features["resource_category"] == "NEONATAL_ICU"
]

print(
    neonatal.groupby(
        ["split", "forecast_origin", "lag_7_available"]
    ).size().to_string()
)

print("\nNeonatal missing lag values:",
      neonatal["lag_7_calendar"].isna().sum())

check(
    (
        neonatal["lag_7_calendar"].isna()
        == (neonatal["lag_7_available"] == 0)
    ).all(),
    "Neonatal lag indicator mismatch"
)

print("\n6. TRAIN / TEST TARGET SEPARATION")

for category, group in features.groupby("resource_category"):

    train = group[group["split"] == "TRAIN"]
    test = group[group["split"] == "TEST"]

    train_max = train["target_date"].max()
    test_min = test["target_date"].min()

    print(category)
    print("Last training target:", train_max.date())
    print("First testing target:", test_min.date())

    check(train_max < test_min, f"Train/test overlap: {category}")

print("\n7. FEATURE MISSINGNESS")
print(features.isna().sum().to_string())

print("\n===== AUDIT RESULT =====")

if errors:
    print("FAILED:", len(errors), "issues")
    for error in errors[:30]:
        print("-", error)
    raise SystemExit(1)

print("ALL CHECKS PASSED")
