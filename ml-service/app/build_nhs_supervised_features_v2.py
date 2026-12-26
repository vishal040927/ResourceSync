
from pathlib import Path

import numpy as np
import pandas as pd


# ============================================================
# PATHS
# ============================================================

ROOT = Path(r"D:\ResourceSync")

SOURCE = (
    ROOT
    / "datasets"
    / "processed"
    / "nhs_uec_forecasting_cohort.csv"
)

OUTPUT = (
    ROOT
    / "datasets"
    / "processed"
    / "supervised"
    / "nhs_supervised_forecasting_features_v3.csv"
)

GAP_OUTPUT = (
    OUTPUT.parent
    / "nhs_supervised_calendar_gaps_v3.csv"
)


# ============================================================
# CONFIGURATION
# ============================================================

CATEGORIES = [
    "ADULT_CRITICAL_CARE",
    "GENERAL_ACUTE",
    "NEONATAL_ICU",
    "PAEDIATRIC_ICU",
]

EXPECTED_PROVIDERS = 132
FORECAST_HORIZON = 7
MINIMUM_HISTORY = 14
VALIDATION_DAYS = 14

NUMERIC_FEATURES = [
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


# ============================================================
# LOAD AND VALIDATE SOURCE
# ============================================================

print("\n===== NHS SUPERVISED DATASET V3 =====")

if not SOURCE.exists():
    raise FileNotFoundError(
        f"Source cohort not found: {SOURCE}"
    )

df = pd.read_csv(SOURCE)

required_columns = {
    "date",
    "provider_code",
    "provider_name",
    "resource_category",
    "open_beds",
    "occupied_beds",
    "split",
}

missing_columns = required_columns - set(df.columns)

if missing_columns:
    raise ValueError(
        f"Missing source columns: {sorted(missing_columns)}"
    )

df["date"] = pd.to_datetime(
    df["date"],
    errors="raise",
)

if df.empty:
    raise ValueError("Source cohort is empty.")

if df[list(required_columns)].isna().any().any():
    raise ValueError(
        "Required source fields contain missing values."
    )

if not set(df["split"].unique()).issubset(
    {"TRAIN", "TEST"}
):
    raise ValueError("Unexpected source split values.")

if not set(df["resource_category"].unique()).issubset(
    set(CATEGORIES)
):
    raise ValueError("Unexpected resource category found.")

if set(df["resource_category"].unique()) != set(CATEGORIES):
    raise ValueError(
        "One or more expected resource categories are absent."
    )

if df.duplicated(
    ["resource_category", "provider_code", "date"]
).any():
    raise ValueError(
        "Duplicate category/provider/date records found."
    )

for column in ["open_beds", "occupied_beds"]:
    df[column] = pd.to_numeric(
        df[column],
        errors="raise",
    )

    if not np.isfinite(df[column]).all():
        raise ValueError(
            f"Non-finite values found in {column}."
        )

if (df["open_beds"] < 0).any():
    raise ValueError("Negative open-bed values found.")

if (df["occupied_beds"] < 0).any():
    raise ValueError("Negative occupied-bed values found.")

if (df["occupied_beds"] > df["open_beds"]).any():
    raise ValueError(
        "Occupied beds exceed open beds."
    )

print("Source:", SOURCE)
print("Source rows:", len(df))
print(
    "Source date range:",
    df["date"].min().date(),
    "to",
    df["date"].max().date(),
)


# ============================================================
# FEATURE CONSTRUCTION
# ============================================================

feature_rows = []
calendar_gap_rows = []


def create_forecast_block(
    category,
    provider,
    origin,
    target_dates,
    split_name,
    actual_by_date,
    open_by_date,
):
    """
    Create one seven-day forecast block.

    Only observations dated on or before the forecast
    origin are permitted as input features.

    Insufficient history is an error here. The caller
    must decide whether an early origin can be skipped.
    """

    history_dates = sorted(
        date
        for date in actual_by_date
        if date <= origin
    )

    if len(history_dates) < MINIMUM_HISTORY:
        raise ValueError(
            f"Insufficient history: "
            f"{category}/{provider}/{origin}; "
            f"found {len(history_dates)}, "
            f"required {MINIMUM_HISTORY}"
        )

    latest_date = history_dates[-1]

    last_7_values = [
        actual_by_date[date]
        for date in history_dates[-7:]
    ]

    last_14_values = [
        actual_by_date[date]
        for date in history_dates[-14:]
    ]

    latest_occupancy = actual_by_date[latest_date]
    latest_open_beds = open_by_date[latest_date]

    lag_date = origin - pd.Timedelta(days=7)

    lag_value = actual_by_date.get(lag_date)

    if any(date > origin for date in history_dates):
        raise AssertionError(
            "Future observation entered forecast history."
        )

    if len(target_dates) != FORECAST_HORIZON:
        raise ValueError(
            f"Incomplete forecast block: "
            f"{category}/{provider}/{origin}"
        )

    # All targets must be exactly one to seven
    # calendar days after the forecast origin.
    for horizon, target_date in enumerate(
        target_dates,
        start=1,
    ):
        expected_date = (
            origin + pd.Timedelta(days=horizon)
        )

        if target_date != expected_date:
            raise ValueError(
                f"Invalid target date: "
                f"{category}/{provider}/{target_date}"
            )

        if target_date not in actual_by_date:
            raise ValueError(
                f"Missing target observation: "
                f"{category}/{provider}/{target_date}"
            )

        feature_rows.append({
            "resource_category": category,
            "provider_code": provider,
            "forecast_origin": origin,
            "target_date": target_date,
            "forecast_horizon": horizon,
            "split": split_name,

            "last_observed_occupancy": (
                latest_occupancy
            ),

            "last_observation_age_days": (
                origin - latest_date
            ).days,

            "lag_7_calendar": lag_value,

            "lag_7_available": int(
                lag_value is not None
            ),

            "mean_last_7_observations": float(
                np.mean(last_7_values)
            ),

            "mean_last_14_observations": float(
                np.mean(last_14_values)
            ),

            "last_observed_open_beds": (
                latest_open_beds
            ),

            "day_of_week": target_date.day_of_week,

            "actual_occupied_beds": (
                actual_by_date[target_date]
            ),
        })


# ============================================================
# PROCESS EACH CATEGORY AND PROVIDER
# ============================================================

for category in CATEGORIES:

    category_df = df[
        df["resource_category"] == category
    ].copy()

    if category_df.empty:
        raise ValueError(
            f"No observations for category: {category}"
        )

    provider_count = category_df[
        "provider_code"
    ].nunique()

    if provider_count != EXPECTED_PROVIDERS:
        raise ValueError(
            f"{category}: expected {EXPECTED_PROVIDERS} "
            f"providers, found {provider_count}"
        )

    print(f"\nProcessing: {category}")
    print("Providers:", provider_count)

    category_dates = sorted(
        category_df["date"].unique()
    )

    # --------------------------------------------------------
    # CATEGORY-LEVEL CALENDAR GAP AUDIT
    # --------------------------------------------------------

    expected_category_dates = pd.date_range(
        category_dates[0],
        category_dates[-1],
        freq="D",
    )

    missing_category_dates = (
        expected_category_dates.difference(
            pd.DatetimeIndex(category_dates)
        )
    )

    for missing_date in missing_category_dates:
        calendar_gap_rows.append({
            "resource_category": category,
            "provider_code": "ALL_PROVIDERS",
            "missing_date": missing_date,
            "gap_scope": "CATEGORY_WIDE",
        })

    # --------------------------------------------------------
    # PROCESS PROVIDERS
    # --------------------------------------------------------

    for provider, group in category_df.groupby(
        "provider_code"
    ):

        group = group.sort_values("date").copy()

        if group["date"].duplicated().any():
            raise ValueError(
                f"Duplicate dates for {category}/{provider}"
            )

        actual_by_date = dict(
            zip(
                group["date"],
                group["occupied_beds"].astype(float),
            )
        )

        open_by_date = dict(
            zip(
                group["date"],
                group["open_beds"].astype(float),
            )
        )

        train_dates = sorted(
            group.loc[
                group["split"] == "TRAIN",
                "date",
            ].tolist()
        )

        test_dates = sorted(
            group.loc[
                group["split"] == "TEST",
                "date",
            ].tolist()
        )

        if not train_dates or not test_dates:
            raise ValueError(
                f"Missing split for {category}/{provider}"
            )

        if train_dates[-1] >= test_dates[0]:
            raise ValueError(
                f"Invalid split chronology: "
                f"{category}/{provider}"
            )

        # ----------------------------------------------------
        # PROVIDER-LEVEL CALENDAR GAP AUDIT
        # ----------------------------------------------------

        expected_dates = pd.date_range(
            group["date"].min(),
            group["date"].max(),
            freq="D",
        )

        missing_dates = expected_dates.difference(
            pd.DatetimeIndex(group["date"])
        )

        for missing_date in missing_dates:
            calendar_gap_rows.append({
                "resource_category": category,
                "provider_code": provider,
                "missing_date": missing_date,
                "gap_scope": "PROVIDER",
            })

        train_date_set = set(train_dates)

        cutoff = train_dates[-1]

        validation_start = (
            cutoff - pd.Timedelta(
                days=VALIDATION_DAYS - 1
            )
        )

        train_origins = 0
        validation_origins = 0
        test_origins = 0
        skipped_early_origins = 0

        # ----------------------------------------------------
        # TRAIN AND VALIDATION
        # ----------------------------------------------------

        for origin in train_dates:

            target_dates = [
                origin + pd.Timedelta(days=h)
                for h in range(1, FORECAST_HORIZON + 1)
            ]

            # Never create a block across missing dates
            # or outside the training period.
            if not all(
                date in train_date_set
                for date in target_dates
            ):
                continue

            target_start = target_dates[0]
            target_end = target_dates[-1]

            if target_end < validation_start:
                split_name = "TRAIN"

            elif target_start >= validation_start:
                split_name = "VALIDATION"

            else:
                # Do not allow a forecast block to cross
                # the training/validation boundary.
                continue

            # ------------------------------------------------
            # FIX: SKIP EARLY ORIGINS WITHOUT ENOUGH HISTORY
            # ------------------------------------------------

            available_history_count = sum(
                1
                for observation_date in actual_by_date
                if observation_date <= origin
            )

            if available_history_count < MINIMUM_HISTORY:
                skipped_early_origins += 1
                continue

            create_forecast_block(
                category,
                provider,
                origin,
                target_dates,
                split_name,
                actual_by_date,
                open_by_date,
            )

            if split_name == "TRAIN":
                train_origins += 1
            else:
                validation_origins += 1

        # ----------------------------------------------------
        # TEST: FOUR CONSECUTIVE WEEKLY BLOCKS
        # ----------------------------------------------------

        if len(test_dates) != 28:
            raise ValueError(
                f"{category}/{provider}: expected "
                f"28 test dates, found {len(test_dates)}"
            )

        expected_test_dates = pd.date_range(
            test_dates[0],
            test_dates[-1],
            freq="D",
        )

        if not pd.DatetimeIndex(test_dates).equals(
            expected_test_dates
        ):
            raise ValueError(
                f"Test dates are not calendar-contiguous: "
                f"{category}/{provider}"
            )

        for start in range(0, len(test_dates), 7):

            target_dates = test_dates[
                start:start + 7
            ]

            if len(target_dates) != 7:
                raise ValueError(
                    "Incomplete weekly test block."
                )

            origin = (
                target_dates[0] - pd.Timedelta(days=1)
            )

            if origin >= target_dates[0]:
                raise AssertionError(
                    "Invalid test forecast origin."
                )

            # Do not skip test origins. A failure here
            # must remain visible to the evaluation process.
            create_forecast_block(
                category,
                provider,
                origin,
                target_dates,
                "TEST",
                actual_by_date,
                open_by_date,
            )

            test_origins += 1

        # ----------------------------------------------------
        # PROVIDER-LEVEL SPLIT VALIDATION
        # ----------------------------------------------------

        if train_origins == 0:
            raise ValueError(
                f"No training origins: {category}/{provider}"
            )

        if validation_origins == 0:
            raise ValueError(
                f"No validation origins: {category}/{provider}"
            )

        if test_origins != 4:
            raise ValueError(
                f"Expected four test origins: "
                f"{category}/{provider}"
            )

        if skipped_early_origins > 0 and provider == group[
            "provider_code"
        ].iloc[0]:
            print(
                f"  {provider}: skipped "
                f"{skipped_early_origins} early origins "
                f"without sufficient history."
            )


# ============================================================
# BUILD OUTPUT
# ============================================================

features = pd.DataFrame(feature_rows)

if features.empty:
    raise ValueError(
        "No supervised forecasting rows generated."
    )

features = features.sort_values(
    [
        "resource_category",
        "provider_code",
        "forecast_origin",
        "forecast_horizon",
    ]
).reset_index(drop=True)

features["forecast_origin"] = pd.to_datetime(
    features["forecast_origin"]
)

features["target_date"] = pd.to_datetime(
    features["target_date"]
)


# ============================================================
# STRUCTURAL VALIDATION
# ============================================================

print("\n===== STRUCTURAL VALIDATION =====")

assert not features.duplicated([
    "resource_category",
    "provider_code",
    "forecast_origin",
    "forecast_horizon",
]).any()

assert (
    features["target_date"]
    == features["forecast_origin"]
    + pd.to_timedelta(
        features["forecast_horizon"],
        unit="D",
    )
).all()

assert features["forecast_horizon"].between(
    1,
    FORECAST_HORIZON,
).all()

assert features["actual_occupied_beds"].notna().all()

required_features = [
    column
    for column in NUMERIC_FEATURES
    if column != "lag_7_calendar"
]

assert features[required_features].notna().all().all()

assert (
    features["lag_7_available"]
    == features["lag_7_calendar"].notna().astype(int)
).all()

assert features["lag_7_available"].isin(
    [0, 1]
).all()

assert (
    features["last_observation_age_days"] >= 0
).all()

assert (
    features["mean_last_7_observations"] >= 0
).all()

assert (
    features["mean_last_14_observations"] >= 0
).all()

assert set(features["split"].unique()) == {
    "TRAIN",
    "VALIDATION",
    "TEST",
}


# ============================================================
# CHRONOLOGICAL VALIDATION
# ============================================================

for category, group in features.groupby(
    "resource_category"
):

    train = group[group["split"] == "TRAIN"]

    validation = group[
        group["split"] == "VALIDATION"
    ]

    test = group[group["split"] == "TEST"]

    assert not train.empty
    assert not validation.empty
    assert not test.empty

    assert (
        train["target_date"].max()
        < validation["target_date"].min()
    )

    assert (
        validation["target_date"].max()
        < test["target_date"].min()
    )

    assert (
        test["provider_code"].nunique()
        == EXPECTED_PROVIDERS
    )

    assert (
        test["forecast_origin"].nunique()
        == 4
    )

    assert (
        test["forecast_origin"].dt.day_of_week == 6
    ).all()

    print(
        category,
        "| TRAIN:", len(train),
        "| VALIDATION:", len(validation),
        "| TEST:", len(test),
        "| Providers:", group["provider_code"].nunique(),
    )


# ============================================================
# PROVIDER-LEVEL TEST BLOCK VALIDATION
# ============================================================

for (category, provider), group in features[
    features["split"] == "TEST"
].groupby(
    ["resource_category", "provider_code"]
):

    origins = sorted(
        group["forecast_origin"].unique()
    )

    if len(origins) != 4:
        raise ValueError(
            f"Incorrect test-origin count: "
            f"{category}/{provider}"
        )

    for origin in origins:

        block = group[
            group["forecast_origin"] == origin
        ]

        if len(block) != FORECAST_HORIZON:
            raise ValueError(
                f"Incomplete test block: "
                f"{category}/{provider}/{origin}"
            )

        expected_horizons = list(
            range(1, FORECAST_HORIZON + 1)
        )

        if sorted(
            block["forecast_horizon"].tolist()
        ) != expected_horizons:
            raise ValueError(
                f"Invalid test horizons: "
                f"{category}/{provider}/{origin}"
            )


# ============================================================
# TEST HISTORY GAP REPORT
# ============================================================

print("\n===== TEST HISTORY AGE =====")

test_features = features[
    features["split"] == "TEST"
]

print(
    test_features.groupby(
        "resource_category"
    )["last_observation_age_days"].agg(
        ["min", "max", "mean"]
    ).round(2).to_string()
)


# ============================================================
# CALENDAR GAP REPORT
# ============================================================

gap_report = pd.DataFrame(calendar_gap_rows)

if not gap_report.empty:
    gap_report = gap_report.drop_duplicates()

print("\n===== CALENDAR GAP SUMMARY =====")

if gap_report.empty:
    print("No calendar gaps detected.")
else:
    print(
        gap_report.groupby(
            ["resource_category", "gap_scope"]
        ).size().to_string()
    )


# ============================================================
# FEATURE MISSINGNESS
# ============================================================

print("\n===== FEATURE MISSINGNESS =====")

print(
    features[NUMERIC_FEATURES]
    .isna()
    .sum()
    .to_string()
)


# ============================================================
# WRITE VERSIONED OUTPUTS
# ============================================================

OUTPUT.parent.mkdir(
    parents=True,
    exist_ok=True,
)

features.to_csv(
    OUTPUT,
    index=False,
)

gap_report.to_csv(
    GAP_OUTPUT,
    index=False,
)

print("\n===== OUTPUTS =====")
print("Features:", OUTPUT)
print("Calendar gaps:", GAP_OUTPUT)

print("\nTotal rows:", len(features))

for split in ["TRAIN", "VALIDATION", "TEST"]:

    subset = features[
        features["split"] == split
    ]

    print(
        split,
        "| rows:", len(subset),
        "| providers:", subset["provider_code"].nunique(),
        "| origins:", subset["forecast_origin"].nunique(),
    )

print("\nSUPERVISED DATASET V3 BUILD COMPLETE.")
