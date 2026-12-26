import pandas as pd
from pathlib import Path

SOURCE = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_bed_observations.csv"
)

OUTPUT = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_forecasting_cohort.csv"
)

REPORT = Path(
    r"D:\ResourceSync\datasets\processed\validation_reports"
)

REPORT.mkdir(parents=True, exist_ok=True)

df = pd.read_csv(SOURCE)
df["date"] = pd.to_datetime(df["date"])

categories = sorted(df["resource_category"].unique())

cohort_parts = []
summary_rows = []

for category in categories:

    category_df = df[
        df["resource_category"] == category
    ].copy()

    source_dates = sorted(category_df["date"].unique())
    date_count = len(source_dates)

    if date_count <= 28:
        raise ValueError(
            f"Insufficient dates for chronological split: {category}"
        )

    train_count = date_count - 28
    train_dates = source_dates[:train_count]
    test_dates = source_dates[train_count:]

    category_eligible = []

    for (code, name), provider_df in category_df.groupby(
        ["provider_code", "provider_name"]
    ):

        provider_df = provider_df.sort_values("date").copy()

        observed = (
            (provider_df["open_status"] == "OBSERVED") &
            (provider_df["occupied_status"] == "OBSERVED") &
            provider_df["open_beds"].notna() &
            provider_df["occupied_beds"].notna()
        )

        complete = (
            len(provider_df) == date_count
            and provider_df["date"].tolist() == source_dates
            and observed.all()
        )

        if not complete:
            continue

        occupancy = provider_df["occupied_beds"].astype(float)

        if occupancy.nunique() == 1:
            variation_class = "CONSTANT"
        elif (occupancy == 0).any():
            variation_class = "VARIABLE_WITH_ZERO_DAYS"
        else:
            variation_class = "VARIABLE"

        provider_df["source_date_index"] = range(date_count)

        provider_df["split"] = provider_df["date"].apply(
            lambda d: "TRAIN" if d in train_dates else "TEST"
        )

        provider_df["variation_class"] = variation_class

        provider_df["calendar_gap_before_test_days"] = (
            (test_dates[0] - train_dates[-1]).days - 1
        )

        provider_df["forecast_target"] = "occupied_beds"

        category_eligible.append(provider_df)

        summary_rows.append({
            "resource_category": category,
            "provider_code": code,
            "provider_name": name,
            "variation_class": variation_class,
            "total_observations": date_count,
            "training_observations": train_count,
            "testing_observations": 28,
            "training_start": train_dates[0].date(),
            "training_end": train_dates[-1].date(),
            "testing_start": test_dates[0].date(),
            "testing_end": test_dates[-1].date(),
            "calendar_gap_before_test_days": (
                test_dates[0] - train_dates[-1]
            ).days - 1,
        })

    if category_eligible:
        cohort_parts.extend(category_eligible)

cohort = pd.concat(cohort_parts, ignore_index=True)
summary = pd.DataFrame(summary_rows)

# Preserve chronological order.
cohort = cohort.sort_values(
    ["resource_category", "provider_code", "date"]
).reset_index(drop=True)

# Core safety checks.
key = ["resource_category", "provider_code", "date"]

assert not cohort.duplicated(key).any()
assert cohort["open_beds"].notna().all()
assert cohort["occupied_beds"].notna().all()
assert (cohort["occupied_beds"] <= cohort["open_beds"]).all()
assert set(cohort["split"].unique()) == {"TRAIN", "TEST"}

cohort.to_csv(OUTPUT, index=False)

summary_path = REPORT / "nhs_uec_forecasting_cohort_summary.csv"
summary.to_csv(summary_path, index=False)

print("\n===== FORECASTING COHORT BUILD COMPLETE =====")

print("\nTotal records:", len(cohort))
print("Providers:", cohort["provider_code"].nunique())
print("Categories:", cohort["resource_category"].nunique())

print("\nCATEGORY SUMMARY")

for category, group in cohort.groupby("resource_category"):

    providers = group["provider_code"].nunique()

    train_records = (group["split"] == "TRAIN").sum()
    test_records = (group["split"] == "TEST").sum()

    print(f"\n{category}")
    print("Providers:", providers)
    print("Training records:", train_records)
    print("Testing records:", test_records)

    print("\nVariation classification:")
    print(
        group.groupby("provider_code")["variation_class"]
        .first()
        .value_counts()
        .to_string()
    )

    print(
        "Calendar gap before test:",
        group["calendar_gap_before_test_days"].iloc[0],
        "days"
    )

print("\nOUTPUT:", OUTPUT)
print("SUMMARY:", summary_path)

print("\n===== COHORT SAFETY CHECKS PASSED =====")
