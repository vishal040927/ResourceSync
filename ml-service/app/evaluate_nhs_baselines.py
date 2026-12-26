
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

OUTPUT_DIR = (
    ROOT
    / "datasets"
    / "processed"
    / "baseline_evaluation"
)

OUTPUT_VERSION = "v3_corrected_coverage"

PREDICTIONS_OUTPUT = (
    OUTPUT_DIR
    / f"nhs_baseline_predictions_{OUTPUT_VERSION}.csv"
)

OVERALL_OUTPUT = (
    OUTPUT_DIR
    / f"nhs_baseline_metrics_overall_{OUTPUT_VERSION}.csv"
)

HORIZON_OUTPUT = (
    OUTPUT_DIR
    / f"nhs_baseline_metrics_by_horizon_{OUTPUT_VERSION}.csv"
)

PROVIDER_OUTPUT = (
    OUTPUT_DIR
    / f"nhs_baseline_metrics_by_provider_{OUTPUT_VERSION}.csv"
)

AVAILABILITY_OUTPUT = (
    OUTPUT_DIR
    / f"nhs_baseline_availability_{OUTPUT_VERSION}.csv"
)


# ============================================================
# CONFIGURATION
# ============================================================

EXPECTED_PROVIDERS = 132
EXPECTED_TEST_DAYS = 28
FORECAST_HORIZON = 7

EXPECTED_CATEGORIES = {
    "ADULT_CRITICAL_CARE",
    "GENERAL_ACUTE",
    "NEONATAL_ICU",
    "PAEDIATRIC_ICU",
}

MODELS = [
    "PERSISTENCE",
    "SEASONAL_NAIVE_7",
]

KEY_COLUMNS = [
    "resource_category",
    "provider_code",
    "forecast_origin",
    "target_date",
    "horizon_days",
]


# ============================================================
# VALIDATION HELPERS
# ============================================================

def require(condition, message):
    if not condition:
        raise ValueError(message)


def validate_source(df):

    required = {
        "date",
        "provider_code",
        "provider_name",
        "resource_category",
        "occupied_beds",
        "split",
    }

    missing = required - set(df.columns)

    require(
        not missing,
        f"Missing source columns: {sorted(missing)}",
    )

    require(
        not df.empty,
        "Source cohort is empty.",
    )

    df["date"] = pd.to_datetime(
        df["date"],
        errors="raise",
    )

    df["occupied_beds"] = pd.to_numeric(
        df["occupied_beds"],
        errors="raise",
    )

    require(
        df[list(required)].notna().all().all(),
        "Required source fields contain missing values.",
    )

    require(
        np.isfinite(df["occupied_beds"]).all(),
        "Non-finite occupied-bed values found.",
    )

    require(
        (df["occupied_beds"] >= 0).all(),
        "Negative occupied-bed values found.",
    )

    require(
        set(df["split"].unique()) == {"TRAIN", "TEST"},
        "Unexpected source split values.",
    )

    require(
        set(df["resource_category"].unique())
        == EXPECTED_CATEGORIES,
        "Unexpected resource categories.",
    )

    require(
        not df.duplicated(
            [
                "resource_category",
                "provider_code",
                "date",
            ]
        ).any(),
        "Duplicate category/provider/date records found.",
    )

    return df


# ============================================================
# METRIC CALCULATION
# ============================================================

def calculate_metrics(group):

    if group.empty:
        return {
            "evaluated_observations": 0,
            "MAE": np.nan,
            "RMSE": np.nan,
            "Bias_actual_minus_prediction": np.nan,
            "WAPE_percent": np.nan,
        }

    actual = group["actual"].to_numpy(dtype=float)

    prediction = group["prediction"].to_numpy(
        dtype=float
    )

    require(
        np.isfinite(actual).all(),
        "Non-finite actual values in metric calculation.",
    )

    require(
        np.isfinite(prediction).all(),
        "Non-finite predictions in metric calculation.",
    )

    errors = actual - prediction

    actual_total = np.abs(actual).sum()

    wape = (
        np.abs(errors).sum() / actual_total * 100
        if actual_total > 0
        else np.nan
    )

    return {
        "evaluated_observations": len(group),

        "MAE": float(
            np.abs(errors).mean()
        ),

        "RMSE": float(
            np.sqrt(np.mean(errors ** 2))
        ),

        "Bias_actual_minus_prediction": float(
            errors.mean()
        ),

        "WAPE_percent": wape,
    }


# ============================================================
# LOAD SOURCE
# ============================================================

print("\n===== MATCHED BASELINE EVALUATION V3 =====")

require(
    SOURCE.exists(),
    f"Source cohort not found: {SOURCE}",
)

df = pd.read_csv(SOURCE)

df = validate_source(df)

print("Source:", SOURCE)
print("Source rows:", len(df))
print("Categories:", sorted(df["resource_category"].unique()))
print("Providers:", df["provider_code"].nunique())

require(
    df["provider_code"].nunique() == EXPECTED_PROVIDERS,
    "Unexpected overall provider count.",
)

OUTPUT_DIR.mkdir(
    parents=True,
    exist_ok=True,
)


# ============================================================
# GENERATE TEST PREDICTIONS
# ============================================================

prediction_rows = []

print("\n===== GENERATING TEST PREDICTIONS =====")

for category, category_df in df.groupby(
    "resource_category"
):

    print(f"\nProcessing: {category}")

    providers = sorted(
        category_df["provider_code"].unique()
    )

    require(
        len(providers) == EXPECTED_PROVIDERS,
        (
            f"{category}: expected "
            f"{EXPECTED_PROVIDERS} providers, "
            f"found {len(providers)}"
        ),
    )

    test_dates = sorted(
        category_df.loc[
            category_df["split"] == "TEST",
            "date",
        ].unique()
    )

    require(
        len(test_dates) == EXPECTED_TEST_DAYS,
        (
            f"{category}: expected "
            f"{EXPECTED_TEST_DAYS} test dates, "
            f"found {len(test_dates)}"
        ),
    )

    expected_dates = pd.date_range(
        test_dates[0],
        test_dates[-1],
        freq="D",
    )

    require(
        pd.DatetimeIndex(test_dates).equals(
            expected_dates
        ),
        f"{category}: test dates are not contiguous.",
    )

    forecast_weeks = [
        test_dates[i:i + FORECAST_HORIZON]
        for i in range(
            0,
            len(test_dates),
            FORECAST_HORIZON,
        )
    ]

    require(
        len(forecast_weeks) == 4,
        f"{category}: expected four weekly test blocks.",
    )

    for provider_code, provider_df in category_df.groupby(
        "provider_code"
    ):

        provider_df = provider_df.sort_values(
            "date"
        )

        actual_by_date = {
            pd.Timestamp(row.date): float(row.occupied_beds)
            for row in provider_df.itertuples()
        }

        test_provider_dates = sorted(
            provider_df.loc[
                provider_df["split"] == "TEST",
                "date",
            ].tolist()
        )

        require(
            test_provider_dates == list(
                pd.to_datetime(test_dates)
            ),
            (
                f"Test date mismatch: "
                f"{category}/{provider_code}"
            ),
        )

        for week_number, target_week in enumerate(
            forecast_weeks,
            start=1,
        ):

            first_target_date = pd.Timestamp(
                target_week[0]
            )

            origin = (
                first_target_date
                - pd.Timedelta(days=1)
            )

            require(
                len(target_week) == FORECAST_HORIZON,
                (
                    f"Incomplete test week: "
                    f"{category}/{provider_code}"
                ),
            )

            expected_week_dates = pd.date_range(
                first_target_date,
                periods=FORECAST_HORIZON,
                freq="D",
            )

            require(
                pd.DatetimeIndex(target_week).equals(
                    expected_week_dates
                ),
                (
                    f"Non-contiguous test block: "
                    f"{category}/{provider_code}"
                ),
            )

            available_history = {
                date: value
                for date, value in actual_by_date.items()
                if date <= origin
            }

            require(
                bool(available_history),
                (
                    f"No history before origin: "
                    f"{category}/{provider_code}/{origin}"
                ),
            )

            latest_observed_date = max(
                available_history
            )

            latest_observed_value = (
                available_history[latest_observed_date]
            )

            for horizon, target_date in enumerate(
                target_week,
                start=1,
            ):

                target_date = pd.Timestamp(
                    target_date
                )

                expected_target = (
                    origin
                    + pd.Timedelta(days=horizon)
                )

                require(
                    target_date == expected_target,
                    "Target date does not match forecast horizon.",
                )

                require(
                    target_date in actual_by_date,
                    (
                        f"Missing test target: "
                        f"{category}/{provider_code}/{target_date}"
                    ),
                )

                actual = actual_by_date[target_date]

                # ------------------------------------------------
                # BASELINE 1: PERSISTENCE
                # ------------------------------------------------

                prediction_rows.append({

                    "resource_category": category,
                    "provider_code": provider_code,
                    "forecast_week": week_number,
                    "forecast_origin": origin,
                    "target_date": target_date,
                    "horizon_days": horizon,

                    "model": "PERSISTENCE",

                    "actual": actual,
                    "prediction": latest_observed_value,

                    "prediction_status": "AVAILABLE",

                    "reference_date": latest_observed_date,

                })

                # ------------------------------------------------
                # BASELINE 2: EXACT SEVEN-DAY SEASONAL NAIVE
                # ------------------------------------------------

                seasonal_reference_date = (
                    target_date
                    - pd.Timedelta(days=7)
                )

                seasonal_value = (
                    actual_by_date.get(
                        seasonal_reference_date
                    )
                )

                if (
                    seasonal_reference_date > origin
                    or seasonal_value is None
                ):

                    status = (
                        "UNAVAILABLE_NO_EXACT_LAG_7_OBSERVATION"
                    )

                    seasonal_prediction = np.nan

                else:

                    status = "AVAILABLE"

                    seasonal_prediction = (
                        seasonal_value
                    )

                prediction_rows.append({

                    "resource_category": category,
                    "provider_code": provider_code,
                    "forecast_week": week_number,
                    "forecast_origin": origin,
                    "target_date": target_date,
                    "horizon_days": horizon,

                    "model": "SEASONAL_NAIVE_7",

                    "actual": actual,
                    "prediction": seasonal_prediction,

                    "prediction_status": status,

                    "reference_date": seasonal_reference_date,

                })


# ============================================================
# BUILD PREDICTION DATAFRAME
# ============================================================

predictions = pd.DataFrame(
    prediction_rows
)

require(
    not predictions.empty,
    "No baseline predictions were generated.",
)

require(
    not predictions.duplicated(
        KEY_COLUMNS + ["model"]
    ).any(),
    "Duplicate baseline prediction rows found.",
)

require(
    set(predictions["model"].unique()) == set(MODELS),
    "One or more expected baseline models are missing.",
)

require(
    (
        predictions["target_date"]
        == predictions["forecast_origin"]
        + pd.to_timedelta(
            predictions["horizon_days"],
            unit="D",
        )
    ).all(),
    "Forecast chronology validation failed.",
)

require(
    (
        predictions.loc[
            predictions["model"] == "PERSISTENCE",
            "prediction_status",
        ] == "AVAILABLE"
    ).all(),
    "Persistence predictions unexpectedly unavailable.",
)

require(
    len(predictions) == 2 * 14784,
    "Unexpected total prediction row count.",
)


# ============================================================
# MATCH BOTH BASELINES ON IDENTICAL OBSERVATIONS
# ============================================================

print("\n===== MATCHED SAMPLE CONSTRUCTION =====")

persistence = predictions[
    predictions["model"] == "PERSISTENCE"
].copy()

seasonal = predictions[
    predictions["model"] == "SEASONAL_NAIVE_7"
].copy()

persistence = persistence.rename(
    columns={
        "prediction": "persistence_prediction",
        "prediction_status": "persistence_status",
    }
)

seasonal = seasonal.rename(
    columns={
        "prediction": "seasonal_prediction",
        "prediction_status": "seasonal_status",
    }
)

matched = persistence[
    KEY_COLUMNS + [
        "actual",
        "persistence_prediction",
        "persistence_status",
    ]
].merge(
    seasonal[
        KEY_COLUMNS + [
            "seasonal_prediction",
            "seasonal_status",
        ]
    ],
    on=KEY_COLUMNS,
    how="inner",
    validate="one_to_one",
)

require(
    len(matched) == len(persistence),
    "Baseline prediction sets do not align.",
)

matched = matched[
    (
        matched["persistence_status"] == "AVAILABLE"
    )
    &
    (
        matched["seasonal_status"] == "AVAILABLE"
    )
].copy()

print("Persistence observations:", len(persistence))
print("Seasonal observations:", len(seasonal))
print("Matched observations:", len(matched))


# ============================================================
# METRIC REPORTING
# ============================================================

def build_metric_rows(
    source_predictions,
    matched_predictions,
    grouping_columns,
    report_name,
):

    rows = []

    grouped = source_predictions.groupby(
        grouping_columns,
        dropna=False,
    )

    for group_key, group in grouped:

        if not isinstance(group_key, tuple):
            group_key = (group_key,)

        group_values = dict(
            zip(grouping_columns, group_key)
        )

        for model in MODELS:

            model_group = group[
                group["model"] == model
            ].copy()

            available = model_group[
                model_group["prediction_status"] == "AVAILABLE"
            ].copy()

            matched_group = matched_predictions

            for column, value in group_values.items():
                matched_group = matched_group[
                    matched_group[column] == value
                ]

            total = len(model_group)

            available_count = len(available)

            matched_count = len(matched_group)

            if model == "PERSISTENCE":

                matched_model = matched_group[
                    [
                        "actual",
                        "persistence_prediction",
                    ]
                ].rename(
                    columns={
                        "persistence_prediction": "prediction"
                    }
                )

            else:

                matched_model = matched_group[
                    [
                        "actual",
                        "seasonal_prediction",
                    ]
                ].rename(
                    columns={
                        "seasonal_prediction": "prediction"
                    }
                )

            available_metrics = calculate_metrics(
                available[
                    ["actual", "prediction"]
                ]
            )

            matched_metrics = calculate_metrics(
                matched_model
            )

            rows.append({

                **group_values,

                "report": report_name,
                "model": model,

                "total_observations": total,

                "available_observations": available_count,

                "unavailable_observations": (
                    total - available_count
                ),

                "coverage_percent": (
                    available_count / total * 100
                    if total
                    else np.nan
                ),

                "matched_observations": matched_count,

                "matched_coverage_percent": (
                    matched_count / total * 100
                    if total
                    else np.nan
                ),

                "all_available_MAE": (
                    available_metrics["MAE"]
                ),

                "all_available_RMSE": (
                    available_metrics["RMSE"]
                ),

                "all_available_bias": (
                    available_metrics[
                        "Bias_actual_minus_prediction"
                    ]
                ),

                "all_available_WAPE_percent": (
                    available_metrics["WAPE_percent"]
                ),

                "matched_MAE": (
                    matched_metrics["MAE"]
                ),

                "matched_RMSE": (
                    matched_metrics["RMSE"]
                ),

                "matched_bias": (
                    matched_metrics[
                        "Bias_actual_minus_prediction"
                    ]
                ),

                "matched_WAPE_percent": (
                    matched_metrics["WAPE_percent"]
                ),

            })

    return rows


overall_rows = build_metric_rows(
    predictions,
    matched,
    ["resource_category"],
    "CATEGORY_OVERALL",
)

horizon_rows = build_metric_rows(
    predictions,
    matched,
    ["resource_category", "horizon_days"],
    "CATEGORY_BY_HORIZON",
)

provider_rows = build_metric_rows(
    predictions,
    matched,
    ["resource_category", "provider_code"],
    "CATEGORY_BY_PROVIDER",
)

overall = pd.DataFrame(overall_rows)

by_horizon = pd.DataFrame(horizon_rows)

by_provider = pd.DataFrame(provider_rows)


# ============================================================
# AVAILABILITY REPORT
# ============================================================

availability = (
    predictions.assign(
        is_available=predictions[
            "prediction_status"
        ].eq("AVAILABLE")
    )
    .groupby(
        [
            "resource_category",
            "forecast_week",
            "model",
        ],
        dropna=False,
    )
    .agg(
        total_records=("prediction_status", "size"),
        available_records=("is_available", "sum"),
    )
    .reset_index()
)

availability["unavailable_records"] = (
    availability["total_records"]
    - availability["available_records"]
)

availability["availability_percent"] = (
    availability["available_records"]
    / availability["total_records"]
    * 100
)


# ============================================================
# FINAL STRUCTURAL ASSERTIONS
# ============================================================

require(
    len(overall) == 8,
    "Expected 8 overall category/model metric rows.",
)

require(
    len(by_horizon) == 56,
    "Expected 56 category/horizon/model metric rows.",
)

require(
    len(by_provider) == 1056,
    "Expected 1056 category/provider/model metric rows.",
)

require(
    len(availability) == 32,
    "Expected 32 category/week/model availability rows.",
)

require(
    (
        availability["total_records"] == 924
    ).all(),
    "Unexpected weekly availability denominator.",
)

require(
    (
        availability["available_records"]
        + availability["unavailable_records"]
        == availability["total_records"]
    ).all(),
    "Availability counts do not reconcile.",
)

neonatal_seasonal_week_one = availability[
    (
        availability["resource_category"]
        == "NEONATAL_ICU"
    )
    &
    (
        availability["forecast_week"] == 1
    )
    &
    (
        availability["model"] == "SEASONAL_NAIVE_7"
    )
]

require(
    len(neonatal_seasonal_week_one) == 1,
    "Neonatal seasonal week-one row missing.",
)

neonatal_row = neonatal_seasonal_week_one.iloc[0]

require(
    neonatal_row["available_records"] == 0,
    "Expected zero available neonatal seasonal predictions in week one.",
)

require(
    neonatal_row["unavailable_records"] == 924,
    "Expected 924 unavailable neonatal seasonal predictions in week one.",
)

require(
    neonatal_row["availability_percent"] == 0,
    "Neonatal seasonal week-one availability must be 0%.",
)


# ============================================================
# WRITE VERSIONED OUTPUTS
# ============================================================

predictions.to_csv(
    PREDICTIONS_OUTPUT,
    index=False,
)

overall.to_csv(
    OVERALL_OUTPUT,
    index=False,
)

by_horizon.to_csv(
    HORIZON_OUTPUT,
    index=False,
)

by_provider.to_csv(
    PROVIDER_OUTPUT,
    index=False,
)

availability.to_csv(
    AVAILABILITY_OUTPUT,
    index=False,
)


# ============================================================
# FINAL REPORT
# ============================================================

print("\n===== OVERALL BASELINE METRICS =====")

print(
    overall[
        [
            "resource_category",
            "model",
            "total_observations",
            "available_observations",
            "coverage_percent",
            "matched_observations",
            "matched_MAE",
            "matched_RMSE",
            "matched_bias",
            "matched_WAPE_percent",
        ]
    ].round(3).to_string(index=False)
)

print("\n===== METRICS BY FORECAST HORIZON =====")

print(
    by_horizon[
        [
            "resource_category",
            "horizon_days",
            "model",
            "available_observations",
            "matched_observations",
            "matched_MAE",
            "matched_RMSE",
        ]
    ].round(3).to_string(index=False)
)

print("\n===== CORRECTED PREDICTION AVAILABILITY =====")

print(
    availability.round(3).to_string(index=False)
)

print("\n===== OUTPUT FILES =====")

print("Predictions:", PREDICTIONS_OUTPUT)
print("Overall metrics:", OVERALL_OUTPUT)
print("Horizon metrics:", HORIZON_OUTPUT)
print("Provider metrics:", PROVIDER_OUTPUT)
print("Availability:", AVAILABILITY_OUTPUT)

print("\nPASS: All structural and availability assertions passed.")

print("\nMATCHED BASELINE EVALUATION V3 COMPLETE.")
