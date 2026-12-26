import pandas as pd
from pathlib import Path

SOURCE = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_forecasting_cohort.csv"
)

OUTPUT_DIR = Path(
    r"D:\ResourceSync\datasets\processed\supervised"
)

OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

df = pd.read_csv(SOURCE)
df["date"] = pd.to_datetime(df["date"])

FEATURE_COLUMNS = [
    "last_observed_occupancy",
    "last_observation_age_days",
    "lag_7_calendar",
    "lag_7_available",
    "mean_last_7_observations",
    "mean_last_14_observations",
    "last_observed_open_beds",
    "day_of_week",
    "forecast_horizon",
]

feature_rows = []

print("\n===== BUILDING SUPERVISED FORECASTING DATASET =====")

for (category, provider), group in df.groupby(
    ["resource_category", "provider_code"]
):

    group = group.sort_values("date").copy()

    actual_by_date = {
        row.date: float(row.occupied_beds)
        for row in group.itertuples()
    }

    open_by_date = {
        row.date: float(row.open_beds)
        for row in group.itertuples()
    }

    train_dates = sorted(
        group.loc[group["split"] == "TRAIN", "date"].tolist()
    )

    test_dates = sorted(
        group.loc[group["split"] == "TEST", "date"].tolist()
    )

    all_dates = set(actual_by_date)

    def create_forecast_block(origin, target_dates, split_name):

        history_dates = sorted(
            date for date in actual_by_date
            if date <= origin
        )

        if not history_dates:
            raise ValueError(
                f"No historical observations: {category}, {provider}"
            )

        latest_date = history_dates[-1]

        last_values = [
            actual_by_date[date]
            for date in history_dates[-14:]
        ]

        last_7_values = last_values[-7:]

        last_observed = actual_by_date[latest_date]

        exact_lag_date = origin - pd.Timedelta(days=7)

        lag_7 = actual_by_date.get(exact_lag_date)

        last_open_beds = open_by_date[latest_date]

        for horizon, target_date in enumerate(target_dates, start=1):

            if target_date not in actual_by_date:
                raise ValueError(
                    f"Missing target observation: {category}, "
                    f"{provider}, {target_date}"
                )

            row = {
                "resource_category": category,
                "provider_code": provider,
                "forecast_origin": origin,
                "target_date": target_date,
                "forecast_horizon": horizon,
                "split": split_name,

                "last_observed_occupancy": last_observed,

                "last_observation_age_days": (
                    origin - latest_date
                ).days,

                "lag_7_calendar": lag_7,

                "lag_7_available": int(lag_7 is not None),

                "mean_last_7_observations": (
                    sum(last_7_values) / len(last_7_values)
                ),

                "mean_last_14_observations": (
                    sum(last_values) / len(last_values)
                ),

                "last_observed_open_beds": last_open_beds,

                "day_of_week": target_date.day_of_week,

                "actual_occupied_beds": (
                    actual_by_date[target_date]
                ),
            }

            feature_rows.append(row)

    # Training forecast origins: Sundays.
    for origin in train_dates:

        if origin.day_of_week != 6:
            continue

        target_dates = [
            origin + pd.Timedelta(days=offset)
            for offset in range(1, 8)
        ]

        if not all(date in all_dates for date in target_dates):
            continue

        if not all(date in train_dates for date in target_dates):
            continue

        history_dates = [
            date for date in train_dates if date <= origin
        ]

        if len(history_dates) < 14:
            continue

        create_forecast_block(
            origin,
            target_dates,
            "TRAIN"
        )

    # Four weekly test forecast origins.
    for start in range(0, len(test_dates), 7):

        target_dates = test_dates[start:start + 7]

        if len(target_dates) != 7:
            continue

        origin = target_dates[0] - pd.Timedelta(days=1)

        create_forecast_block(
            origin,
            target_dates,
            "TEST"
        )

features = pd.DataFrame(feature_rows)

if features.empty:
    raise ValueError("No supervised samples were generated.")

features = features.sort_values(
    [
        "resource_category",
        "provider_code",
        "forecast_origin",
        "forecast_horizon",
    ]
).reset_index(drop=True)

# Validation
assert features["actual_occupied_beds"].notna().all()

required_features = [
    column for column in FEATURE_COLUMNS
    if column != "lag_7_calendar"
]

assert features[required_features].notna().all().all()

assert features["lag_7_available"].isin([0, 1]).all()

assert features.loc[
    features["lag_7_available"] == 1,
    "lag_7_calendar"
].notna().all()

assert features.loc[
    features["lag_7_available"] == 0,
    "lag_7_calendar"
].isna().all()

assert not features.duplicated(
    [
        "resource_category",
        "provider_code",
        "forecast_origin",
        "forecast_horizon",
    ]
).any()

assert set(features["split"].unique()) == {"TRAIN", "TEST"}

assert (
    features.loc[
        features["split"] == "TRAIN", "target_date"
    ].max()
    <
    features.loc[
        features["split"] == "TEST", "target_date"
    ].min()
)

output_path = OUTPUT_DIR / "nhs_supervised_forecasting_features.csv"

features.to_csv(output_path, index=False)

print("\n===== SUPERVISED DATASET SUMMARY =====")

print("Total rows:", len(features))
print("Training rows:", (features["split"] == "TRAIN").sum())
print("Testing rows:", (features["split"] == "TEST").sum())

print("\nCATEGORY SUMMARY")

for category, group in features.groupby("resource_category"):

    train = group[group["split"] == "TRAIN"]
    test = group[group["split"] == "TEST"]

    print(f"\n{category}")
    print("Providers:", group["provider_code"].nunique())
    print("Training samples:", len(train))
    print("Testing samples:", len(test))
    print(
        "Training forecast origins:",
        train["forecast_origin"].nunique()
    )
    print(
        "Testing forecast origins:",
        test["forecast_origin"].nunique()
    )

print("\nFEATURE MISSINGNESS")
print(features[FEATURE_COLUMNS].isna().sum().to_string())

print("\nNEONATAL FIRST TEST ORIGIN")

neonatal = features[
    (features["resource_category"] == "NEONATAL_ICU") &
    (features["split"] == "TEST")
]

print(
    neonatal[
        [
            "forecast_origin",
            "target_date",
            "forecast_horizon",
            "last_observation_age_days",
            "lag_7_calendar",
            "lag_7_available",
            "mean_last_7_observations",
            "mean_last_14_observations",
        ]
    ].head(7).to_string(index=False)
)

print("\nOUTPUT:", output_path)

print("\n===== SUPERVISED FEATURE BUILD COMPLETE =====")
