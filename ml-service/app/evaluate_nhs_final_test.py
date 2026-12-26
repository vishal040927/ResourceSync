
import json
import warnings
from pathlib import Path

import joblib
import lightgbm as lgb
import numpy as np
import pandas as pd
import xgboost as xgb

warnings.filterwarnings("ignore", category=FutureWarning)

# ============================================================
# PATHS AND VERSIONING
# ============================================================

ROOT = Path(r"D:\ResourceSync")

DATA_DIR = ROOT / "datasets" / "processed" / "supervised"
INPUT = DATA_DIR / "nhs_supervised_forecasting_features_v3.csv"

REPORT_DIR = DATA_DIR / "final_test_v3_matched"
MODEL_DIR = ROOT / "ml-service" / "models" / "research_candidates_v3"

REPORT_DIR.mkdir(parents=True, exist_ok=True)
MODEL_DIR.mkdir(parents=True, exist_ok=True)

CATEGORIES = [
    "ADULT_CRITICAL_CARE",
    "GENERAL_ACUTE",
    "NEONATAL_ICU",
    "PAEDIATRIC_ICU",
]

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

SEED = 42

EXPECTED_PROVIDERS = 132
EXPECTED_ORIGINS = 4
EXPECTED_TEST_ROWS_PER_CATEGORY = 3696

MIN_COMMON_COVERAGE_PERCENT = 70.0
MIN_CANDIDATE_COVERAGE_PERCENT = 95.0

MODEL_NAMES = ["XGBOOST", "LIGHTGBM"]


# ============================================================
# METRICS
# ============================================================

def calculate_metrics(actual, predicted):
    actual = np.asarray(actual, dtype=float)
    predicted = np.asarray(predicted, dtype=float)

    valid = np.isfinite(actual) & np.isfinite(predicted)

    actual = actual[valid]
    predicted = predicted[valid]

    if len(actual) == 0:
        return {
            "observations": 0,
            "MAE": np.nan,
            "RMSE": np.nan,
            "WAPE_percent": np.nan,
            "prediction_bias": np.nan,
        }

    error = predicted - actual
    denominator = np.sum(np.abs(actual))

    return {
        "observations": int(len(actual)),
        "MAE": float(np.mean(np.abs(error))),
        "RMSE": float(np.sqrt(np.mean(error ** 2))),
        "WAPE_percent": (
            float(100 * np.sum(np.abs(error)) / denominator)
            if denominator > 0 else np.nan
        ),
        "prediction_bias": float(np.mean(error)),
    }


def matched_mask(frame, prediction_columns):
    mask = frame["actual_occupied_beds"].notna()

    for column in prediction_columns:
        mask &= frame[column].notna()

    return mask


# ============================================================
# FEATURE CONSTRUCTION
# ============================================================

def build_features(train, test):
    train_provider = pd.get_dummies(
        train["provider_code"].astype(str),
        prefix="provider",
        dtype=float,
    )

    test_provider = pd.get_dummies(
        test["provider_code"].astype(str),
        prefix="provider",
        dtype=float,
    )

    provider_columns = train_provider.columns.tolist()

    unseen_columns = sorted(
        set(test_provider.columns) - set(provider_columns)
    )

    if unseen_columns:
        raise ValueError(
            "Test data contains provider categories not present "
            f"in training: {unseen_columns}"
        )

    test_provider = test_provider.reindex(
        columns=provider_columns,
        fill_value=0,
    )

    X_train = pd.concat(
        [
            train[NUMERIC_FEATURES].reset_index(drop=True),
            train_provider.reset_index(drop=True),
        ],
        axis=1,
    )

    X_test = pd.concat(
        [
            test[NUMERIC_FEATURES].reset_index(drop=True),
            test_provider.reset_index(drop=True),
        ],
        axis=1,
    )

    if list(X_train.columns) != list(X_test.columns):
        raise ValueError(
            "Training and test feature columns do not match."
        )

    if X_train.isna().any().any():
        raise ValueError(
            "Training features contain missing values."
        )

    # A missing exact seven-calendar-day lag is legitimate.
    # XGBoost and LightGBM can handle missing numeric values.
    allowed_missing = {"lag_7_calendar"}

    for column in NUMERIC_FEATURES:
        if column in allowed_missing:
            continue

        if not np.isfinite(
            X_test[column].to_numpy(dtype=float)
        ).all():
            raise ValueError(
                f"Unexpected non-finite test feature: {column}"
            )

    return X_train, X_test, provider_columns


# ============================================================
# TEST STRUCTURE VALIDATION
# ============================================================

def validate_test_structure(category, train, test):
    if train.empty or test.empty:
        raise ValueError(
            f"Missing training or test rows for {category}."
        )

    if test["provider_code"].nunique() != EXPECTED_PROVIDERS:
        raise ValueError(
            f"{category}: expected {EXPECTED_PROVIDERS} test providers, "
            f"found {test['provider_code'].nunique()}."
        )

    if test["forecast_origin"].nunique() != EXPECTED_ORIGINS:
        raise ValueError(
            f"{category}: expected {EXPECTED_ORIGINS} test origins, "
            f"found {test['forecast_origin'].nunique()}."
        )

    if len(test) != EXPECTED_TEST_ROWS_PER_CATEGORY:
        raise ValueError(
            f"{category}: expected {EXPECTED_TEST_ROWS_PER_CATEGORY} "
            f"test rows, found {len(test)}."
        )

    if not (test["forecast_origin"].dt.day_of_week == 6).all():
        raise ValueError(
            f"{category}: test forecast origins must be Sundays."
        )

    if set(test["forecast_horizon"].unique()) != set(range(1, 8)):
        raise ValueError(
            f"{category}: test horizons must be exactly 1 through 7."
        )

    if test.duplicated(
        ["provider_code", "forecast_origin", "forecast_horizon"]
    ).any():
        raise ValueError(
            f"{category}: duplicate provider/origin/horizon test rows."
        )

    for provider, provider_group in test.groupby("provider_code"):
        if provider_group["forecast_origin"].nunique() != EXPECTED_ORIGINS:
            raise ValueError(
                f"{category}: provider {provider} does not have "
                f"{EXPECTED_ORIGINS} test origins."
            )

        for origin, origin_group in provider_group.groupby(
            "forecast_origin"
        ):
            horizons = sorted(
                origin_group["forecast_horizon"].astype(int).tolist()
            )

            if horizons != list(range(1, 8)):
                raise ValueError(
                    f"{category}: provider {provider}, origin {origin} "
                    "does not have one row for each horizon 1-7."
                )

    train_providers = set(train["provider_code"].astype(str))
    test_providers = set(test["provider_code"].astype(str))

    if train_providers != test_providers:
        raise ValueError(
            f"{category}: training and test provider sets differ. "
            "This experiment expects a temporal holdout for known providers."
        )

    if train["target_date"].max() >= test["target_date"].min():
        raise ValueError(
            f"{category}: training/validation target dates overlap "
            "or extend into the final test period."
        )


# ============================================================
# MODEL DEFINITIONS
# ============================================================

def build_candidate_models():
    return {
        "XGBOOST": xgb.XGBRegressor(
            objective="reg:squarederror",
            n_estimators=400,
            max_depth=4,
            learning_rate=0.04,
            subsample=0.85,
            colsample_bytree=0.85,
            min_child_weight=5,
            reg_lambda=5,
            tree_method="hist",
            random_state=SEED,
            n_jobs=4,
        ),

        "LIGHTGBM": lgb.LGBMRegressor(
            objective="regression",
            n_estimators=400,
            learning_rate=0.03,
            num_leaves=15,
            max_depth=-1,
            min_child_samples=40,
            subsample=0.85,
            subsample_freq=1,
            colsample_bytree=0.85,
            reg_lambda=5,
            random_state=SEED,
            n_jobs=-1,
            verbosity=-1,
        ),
    }


# ============================================================
# OVERALL METRICS
# ============================================================

def build_overall_metric_rows(category, frame):
    rows = []

    prediction_columns = {
        "PERSISTENCE": "PERSISTENCE_prediction",
        "SEASONAL_NAIVE_7": "SEASONAL_NAIVE_7_prediction",
        "XGBOOST": "XGBOOST_prediction",
        "LIGHTGBM": "LIGHTGBM_prediction",
    }

    for model_name, prediction_column in prediction_columns.items():
        available = frame[
            frame[prediction_column].notna()
        ]

        score = calculate_metrics(
            available["actual_occupied_beds"],
            available[prediction_column],
        )

        rows.append({
            "resource_category": category,
            "model": model_name,
            "total_test_observations": int(len(frame)),
            "available_observations": score["observations"],
            "coverage_percent": (
                100 * score["observations"] / len(frame)
            ),
            "MAE": score["MAE"],
            "RMSE": score["RMSE"],
            "WAPE_percent": score["WAPE_percent"],
            "prediction_bias": score["prediction_bias"],
        })

    return rows


# ============================================================
# MATCHED BASELINE COMPARISONS AND ACCEPTANCE
# ============================================================

def build_acceptance_rows(category, frame):
    rows = []

    baseline_column = "PERSISTENCE_prediction"
    seasonal_column = "SEASONAL_NAIVE_7_prediction"

    for candidate in MODEL_NAMES:
        candidate_column = f"{candidate}_prediction"

        # Candidate versus persistence on identical observations.
        persistence_matched = frame[
            matched_mask(
                frame,
                [candidate_column, baseline_column],
            )
        ]

        candidate_persistence_score = calculate_metrics(
            persistence_matched["actual_occupied_beds"],
            persistence_matched[candidate_column],
        )

        persistence_score = calculate_metrics(
            persistence_matched["actual_occupied_beds"],
            persistence_matched[baseline_column],
        )

        # Candidate versus seasonal naive on identical observations.
        seasonal_matched = frame[
            matched_mask(
                frame,
                [candidate_column, seasonal_column],
            )
        ]

        candidate_seasonal_score = calculate_metrics(
            seasonal_matched["actual_occupied_beds"],
            seasonal_matched[candidate_column],
        )

        seasonal_score = calculate_metrics(
            seasonal_matched["actual_occupied_beds"],
            seasonal_matched[seasonal_column],
        )

        # Acceptance uses observations where all three predictions exist.
        common = frame[
            matched_mask(
                frame,
                [
                    candidate_column,
                    baseline_column,
                    seasonal_column,
                ],
            )
        ]

        candidate_common = calculate_metrics(
            common["actual_occupied_beds"],
            common[candidate_column],
        )

        persistence_common = calculate_metrics(
            common["actual_occupied_beds"],
            common[baseline_column],
        )

        seasonal_common = calculate_metrics(
            common["actual_occupied_beds"],
            common[seasonal_column],
        )

        strongest_baseline = None
        strongest_baseline_mae = np.nan
        candidate_beats_strongest = False

        if len(common) > 0:
            if persistence_common["MAE"] <= seasonal_common["MAE"]:
                strongest_baseline = "PERSISTENCE"
                strongest_baseline_mae = persistence_common["MAE"]
            else:
                strongest_baseline = "SEASONAL_NAIVE_7"
                strongest_baseline_mae = seasonal_common["MAE"]

            candidate_beats_strongest = (
                candidate_common["MAE"]
                < strongest_baseline_mae - 1e-9
            )

        common_coverage = (
            100 * len(common) / len(frame)
            if len(frame) else 0.0
        )

        candidate_coverage = (
            100 * frame[candidate_column].notna().sum() / len(frame)
        )

        # Provider wins/losses against each provider's stronger baseline.
        provider_wins = 0
        provider_ties = 0
        provider_losses = 0

        for _, provider_group in common.groupby("provider_code"):
            actual = provider_group[
                "actual_occupied_beds"
            ].to_numpy(dtype=float)

            candidate_mae = np.mean(
                np.abs(
                    actual
                    - provider_group[candidate_column].to_numpy(dtype=float)
                )
            )

            persistence_mae = np.mean(
                np.abs(
                    actual
                    - provider_group[baseline_column].to_numpy(dtype=float)
                )
            )

            seasonal_mae = np.mean(
                np.abs(
                    actual
                    - provider_group[seasonal_column].to_numpy(dtype=float)
                )
            )

            best_baseline_mae = min(
                persistence_mae,
                seasonal_mae,
            )

            if candidate_mae < best_baseline_mae - 1e-9:
                provider_wins += 1
            elif candidate_mae > best_baseline_mae + 1e-9:
                provider_losses += 1
            else:
                provider_ties += 1

        if common_coverage < MIN_COMMON_COVERAGE_PERCENT:
            decision = "INSUFFICIENT_EVIDENCE"
            reason = (
                "Common baseline coverage is below the required threshold."
            )

        elif candidate_coverage < MIN_CANDIDATE_COVERAGE_PERCENT:
            decision = "REJECT"
            reason = (
                "Candidate prediction coverage is below the required threshold."
            )

        elif not candidate_beats_strongest:
            decision = "REJECT"
            reason = (
                "Candidate did not beat the strongest baseline "
                "on matched observations."
            )

        elif provider_wins <= provider_losses:
            decision = "REJECT"
            reason = (
                "Candidate did not win on more providers than it lost."
            )

        else:
            decision = "ACCEPT_RESEARCH_CANDIDATE"
            reason = (
                "Candidate beat the strongest baseline on the common sample "
                "and had more provider wins than losses."
            )

        rows.append({
            "resource_category": category,
            "candidate": candidate,
            "total_test_observations": int(len(frame)),
            "candidate_coverage_percent": round(
                candidate_coverage, 4
            ),

            "matched_vs_persistence": int(
                len(persistence_matched)
            ),
            "candidate_MAE_vs_persistence": (
                candidate_persistence_score["MAE"]
            ),
            "persistence_MAE_matched": (
                persistence_score["MAE"]
            ),

            "matched_vs_seasonal": int(
                len(seasonal_matched)
            ),
            "candidate_MAE_vs_seasonal": (
                candidate_seasonal_score["MAE"]
            ),
            "seasonal_MAE_matched": (
                seasonal_score["MAE"]
            ),

            "common_observations": int(len(common)),
            "common_coverage_percent": round(
                common_coverage, 4
            ),

            "candidate_MAE_common": candidate_common["MAE"],
            "candidate_RMSE_common": candidate_common["RMSE"],
            "candidate_WAPE_common_percent": (
                candidate_common["WAPE_percent"]
            ),
            "candidate_bias_common": (
                candidate_common["prediction_bias"]
            ),

            "persistence_MAE_common": persistence_common["MAE"],
            "seasonal_MAE_common": seasonal_common["MAE"],

            "strongest_baseline": strongest_baseline,
            "strongest_baseline_MAE": strongest_baseline_mae,
            "beats_strongest_baseline": candidate_beats_strongest,

            "provider_wins_vs_best_baseline": provider_wins,
            "provider_ties": provider_ties,
            "provider_losses_vs_best_baseline": provider_losses,
            "providers_compared": (
                provider_wins + provider_ties + provider_losses
            ),

            "decision": decision,
            "decision_reason": reason,
            "deployment_status": "NOT_APPROVED_RESEARCH_ONLY",
        })

    return rows


# ============================================================
# HORIZON METRICS
# ============================================================

def build_horizon_rows(category, frame):
    rows = []

    for horizon, group in frame.groupby("forecast_horizon"):
        horizon = int(horizon)

        columns = {
            "PERSISTENCE": "PERSISTENCE_prediction",
            "SEASONAL_NAIVE_7": "SEASONAL_NAIVE_7_prediction",
            "XGBOOST": "XGBOOST_prediction",
            "LIGHTGBM": "LIGHTGBM_prediction",
        }

        # Individual model metrics.
        for model_name, prediction_column in columns.items():
            available = group[
                group[prediction_column].notna()
            ]

            score = calculate_metrics(
                available["actual_occupied_beds"],
                available[prediction_column],
            )

            rows.append({
                "resource_category": category,
                "forecast_horizon": horizon,
                "model": model_name,
                "total_observations": int(len(group)),
                "available_observations": score["observations"],
                "coverage_percent": (
                    100 * score["observations"] / len(group)
                    if len(group) else 0.0
                ),
                "MAE": score["MAE"],
                "RMSE": score["RMSE"],
                "WAPE_percent": score["WAPE_percent"],
                "prediction_bias": score["prediction_bias"],
            })

        # Matched candidate comparisons.
        for candidate in MODEL_NAMES:
            candidate_column = f"{candidate}_prediction"

            common = group[
                matched_mask(
                    group,
                    [
                        candidate_column,
                        "PERSISTENCE_prediction",
                        "SEASONAL_NAIVE_7_prediction",
                    ],
                )
            ]

            candidate_score = calculate_metrics(
                common["actual_occupied_beds"],
                common[candidate_column],
            )

            persistence_score = calculate_metrics(
                common["actual_occupied_beds"],
                common["PERSISTENCE_prediction"],
            )

            seasonal_score = calculate_metrics(
                common["actual_occupied_beds"],
                common["SEASONAL_NAIVE_7_prediction"],
            )

            rows.append({
                "resource_category": category,
                "forecast_horizon": horizon,
                "model": f"{candidate}_MATCHED_COMPARISON",
                "total_observations": int(len(group)),
                "available_observations": int(len(common)),
                "coverage_percent": (
                    100 * len(common) / len(group)
                    if len(group) else 0.0
                ),
                "MAE": candidate_score["MAE"],
                "RMSE": candidate_score["RMSE"],
                "WAPE_percent": candidate_score["WAPE_percent"],
                "prediction_bias": candidate_score["prediction_bias"],
                "persistence_MAE_matched": persistence_score["MAE"],
                "seasonal_MAE_matched": seasonal_score["MAE"],
            })

    return rows


# ============================================================
# PROVIDER COMPARISON
# ============================================================

def build_provider_rows(category, frame):
    rows = []

    comparisons = [
        (
            "PERSISTENCE",
            "PERSISTENCE_prediction",
        ),
        (
            "SEASONAL_NAIVE_7",
            "SEASONAL_NAIVE_7_prediction",
        ),
    ]

    for candidate in MODEL_NAMES:
        candidate_column = f"{candidate}_prediction"

        for baseline_name, baseline_column in comparisons:
            common = frame[
                matched_mask(
                    frame,
                    [candidate_column, baseline_column],
                )
            ]

            wins = 0
            ties = 0
            losses = 0

            for provider, group in common.groupby("provider_code"):
                actual = group[
                    "actual_occupied_beds"
                ].to_numpy(dtype=float)

                candidate_prediction = group[
                    candidate_column
                ].to_numpy(dtype=float)

                baseline_prediction = group[
                    baseline_column
                ].to_numpy(dtype=float)

                candidate_mae = np.mean(
                    np.abs(actual - candidate_prediction)
                )

                baseline_mae = np.mean(
                    np.abs(actual - baseline_prediction)
                )

                if candidate_mae < baseline_mae - 1e-9:
                    wins += 1
                    outcome = "WIN"
                elif candidate_mae > baseline_mae + 1e-9:
                    losses += 1
                    outcome = "LOSS"
                else:
                    ties += 1
                    outcome = "TIE"

                rows.append({
                    "resource_category": category,
                    "candidate": candidate,
                    "baseline": baseline_name,
                    "provider_code": provider,
                    "matched_observations": int(len(group)),
                    "candidate_MAE": float(candidate_mae),
                    "baseline_MAE": float(baseline_mae),
                    "result": outcome,
                })

            print(
                f"{candidate} vs {baseline_name}: "
                f"Wins={wins}, Ties={ties}, Losses={losses}, "
                f"Providers={wins + ties + losses}"
            )

    return rows


# ============================================================
# MAIN EVALUATION
# ============================================================

print("\n===== FINAL NHS HOLDOUT TEST EVALUATION V3 =====")
print("Input:", INPUT)
print("XGBoost:", xgb.__version__)
print("LightGBM:", lgb.__version__)
print("Output directory:", REPORT_DIR)
print("Model directory:", MODEL_DIR)

if not INPUT.exists():
    raise FileNotFoundError(
        f"V3 supervised feature dataset not found: {INPUT}"
    )

data = pd.read_csv(
    INPUT,
    parse_dates=["forecast_origin", "target_date"],
)

required_columns = [
    "resource_category",
    "provider_code",
    "forecast_origin",
    "target_date",
    "forecast_horizon",
    "split",
    "actual_occupied_beds",
    *NUMERIC_FEATURES,
]

missing_columns = sorted(
    set(required_columns) - set(data.columns)
)

if missing_columns:
    raise ValueError(
        f"V3 feature dataset is missing columns: {missing_columns}"
    )

# Only lag_7_calendar is allowed to contain missing values.
allowed_missing = {"lag_7_calendar"}

unexpected_missing = [
    column
    for column in required_columns
    if column not in allowed_missing and data[column].isna().any()
]

if unexpected_missing:
    raise ValueError(
        "Unexpected missing values in required dataset columns: "
        f"{unexpected_missing}"
    )

if set(data["split"].unique()) != {"TRAIN", "VALIDATION", "TEST"}:
    raise ValueError(
        f"Unexpected split labels: {sorted(data['split'].unique())}"
    )

if set(data["resource_category"].unique()) != set(CATEGORIES):
    raise ValueError(
        "Resource categories in V3 dataset do not match expected categories."
    )

all_metrics = []
all_predictions = []
all_horizon_metrics = []
all_provider_comparisons = []
all_acceptance = []

for category in CATEGORIES:

    print("\n" + "=" * 75)
    print(category)
    print("=" * 75)

    category_data = data[
        data["resource_category"] == category
    ].copy()

    train = category_data[
        category_data["split"].isin(["TRAIN", "VALIDATION"])
    ].copy().reset_index(drop=True)

    test = category_data[
        category_data["split"] == "TEST"
    ].copy().reset_index(drop=True)

    validate_test_structure(category, train, test)

    X_train, X_test, provider_columns = build_features(
        train,
        test,
    )

    y_train = train[
        "actual_occupied_beds"
    ].to_numpy(dtype=float)

    if not np.isfinite(y_train).all():
        raise ValueError(
            f"{category}: training targets contain non-finite values."
        )

    if not np.isfinite(
        test["actual_occupied_beds"].to_numpy(dtype=float)
    ).all():
        raise ValueError(
            f"{category}: final test targets contain non-finite values."
        )

    print("TRAIN + VALIDATION rows:", len(train))
    print("TEST rows:", len(test))
    print("Training providers:", train["provider_code"].nunique())
    print("Test providers:", test["provider_code"].nunique())
    print("Test origins:", test["forecast_origin"].nunique())
    print("Input features:", X_train.shape[1])
    print(
        "Missing exact 7-day test lags:",
        int(test["lag_7_calendar"].isna().sum()),
    )

    result = test[
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "target_date",
            "forecast_horizon",
            "actual_occupied_beds",
            "last_observed_occupancy",
            "lag_7_calendar",
            "lag_7_available",
        ]
    ].copy()

    # Baseline predictions.
    result["PERSISTENCE_prediction"] = (
        result["last_observed_occupancy"].astype(float)
    )

    result["SEASONAL_NAIVE_7_prediction"] = (
        pd.to_numeric(
            result["lag_7_calendar"],
            errors="coerce",
        )
    )

    # Fit fixed-configuration research candidates.
    candidate_models = build_candidate_models()

    for model_name, model in candidate_models.items():

        print(
            f"\nFitting {model_name} on TRAIN + VALIDATION..."
        )

        model.fit(X_train, y_train)

        prediction = np.asarray(
            model.predict(X_test),
            dtype=float,
        )

        if not np.isfinite(prediction).all():
            raise ValueError(
                f"{category} {model_name}: non-finite model predictions."
            )

        prediction = np.maximum(prediction, 0.0)

        result[f"{model_name}_prediction"] = prediction

        artifact = {
            "model": model,
            "numeric_features": NUMERIC_FEATURES,
            "provider_columns": provider_columns,
            "category": category,
            "model_name": model_name,
            "training_splits": ["TRAIN", "VALIDATION"],
            "random_seed": SEED,
            "dataset_version": "V3",
            "evaluation_role": "RESEARCH_ONLY",
            "deployment_approved": False,
        }

        model_path = (
            MODEL_DIR
            / f"{category.lower()}_{model_name.lower()}_v3.joblib"
        )

        joblib.dump(artifact, model_path)

        print("Saved research artifact:", model_path)

    # Overall model metrics.
    metric_rows = build_overall_metric_rows(
        category,
        result,
    )

    all_metrics.extend(metric_rows)

    # Matched baseline acceptance.
    acceptance_rows = build_acceptance_rows(
        category,
        result,
    )

    all_acceptance.extend(acceptance_rows)

    # Horizon-level metrics.
    horizon_rows = build_horizon_rows(
        category,
        result,
    )

    all_horizon_metrics.extend(horizon_rows)

    # Provider-level comparisons.
    provider_rows = build_provider_rows(
        category,
        result,
    )

    all_provider_comparisons.extend(provider_rows)

    all_predictions.append(result)

    print("\nOverall category metrics:")

    print(
        pd.DataFrame(metric_rows)[
            [
                "model",
                "available_observations",
                "coverage_percent",
                "MAE",
                "RMSE",
                "WAPE_percent",
                "prediction_bias",
            ]
        ].round(4).to_string(index=False)
    )

    print("\nResearch candidate decisions:")

    print(
        pd.DataFrame(acceptance_rows)[
            [
                "candidate",
                "common_observations",
                "common_coverage_percent",
                "candidate_MAE_common",
                "strongest_baseline",
                "strongest_baseline_MAE",
                "provider_wins_vs_best_baseline",
                "provider_losses_vs_best_baseline",
                "decision",
            ]
        ].round(4).to_string(index=False)
    )


# ============================================================
# COMBINE RESULTS
# ============================================================

metrics_df = pd.DataFrame(all_metrics)

predictions_df = pd.concat(
    all_predictions,
    ignore_index=True,
)

horizon_df = pd.DataFrame(all_horizon_metrics)

provider_df = pd.DataFrame(
    all_provider_comparisons
)

acceptance_df = pd.DataFrame(
    all_acceptance
)


# ============================================================
# FINAL STRUCTURAL ASSERTIONS
# ============================================================

if len(metrics_df) != 16:
    raise AssertionError(
        f"Expected 16 overall metric rows, got {len(metrics_df)}."
    )

if len(predictions_df) != 14784:
    raise AssertionError(
        f"Expected 14784 prediction rows, got {len(predictions_df)}."
    )

if len(acceptance_df) != 8:
    raise AssertionError(
        f"Expected 8 candidate acceptance rows, got {len(acceptance_df)}."
    )

# 4 categories x 7 horizons x (4 individual models + 2 matched comparisons)
if len(horizon_df) != 168:
    raise AssertionError(
        f"Expected 168 horizon metric rows, got {len(horizon_df)}."
    )

# 4 categories x 2 candidates x 2 baselines x 132 providers
if len(provider_df) != 2112:
    raise AssertionError(
        f"Expected 2112 provider comparison rows, got {len(provider_df)}."
    )

if predictions_df.duplicated(
    [
        "resource_category",
        "provider_code",
        "forecast_origin",
        "forecast_horizon",
    ]
).any():
    raise AssertionError(
        "Combined predictions contain duplicate test keys."
    )

if not predictions_df["PERSISTENCE_prediction"].notna().all():
    raise AssertionError(
        "Persistence baseline unexpectedly has missing predictions."
    )

if not (
    predictions_df["XGBOOST_prediction"].notna().all()
    and predictions_df["LIGHTGBM_prediction"].notna().all()
):
    raise AssertionError(
        "One or more candidate models did not predict every test row."
    )

if not (
    acceptance_df["deployment_status"]
    == "NOT_APPROVED_RESEARCH_ONLY"
).all():
    raise AssertionError(
        "Unexpected deployment status in acceptance output."
    )


# ============================================================
# SAVE VERSIONED OUTPUTS
# ============================================================

metrics_path = (
    REPORT_DIR / "nhs_final_test_metrics_v3.csv"
)

predictions_path = (
    REPORT_DIR / "nhs_final_test_predictions_v3.csv"
)

horizon_path = (
    REPORT_DIR / "nhs_final_test_horizon_metrics_v3.csv"
)

provider_path = (
    REPORT_DIR / "nhs_final_test_provider_comparison_v3.csv"
)

acceptance_path = (
    REPORT_DIR / "nhs_final_test_acceptance_v3.csv"
)

metadata_path = (
    REPORT_DIR / "nhs_final_test_run_metadata_v3.json"
)

metrics_df.to_csv(metrics_path, index=False)
predictions_df.to_csv(predictions_path, index=False)
horizon_df.to_csv(horizon_path, index=False)
provider_df.to_csv(provider_path, index=False)
acceptance_df.to_csv(acceptance_path, index=False)

metadata = {
    "dataset": str(INPUT),
    "dataset_version": "V3",
    "evaluation": "temporal_final_holdout",
    "training_splits": ["TRAIN", "VALIDATION"],
    "test_split": "TEST",
    "categories": CATEGORIES,
    "expected_test_rows_per_category": EXPECTED_TEST_ROWS_PER_CATEGORY,
    "expected_total_test_rows": 14784,
    "expected_providers_per_category": EXPECTED_PROVIDERS,
    "expected_origins_per_category": EXPECTED_ORIGINS,
    "numeric_features": NUMERIC_FEATURES,
    "model_configurations": (
        "Fixed configurations; no hyperparameter search"
    ),
    "random_seed": SEED,
    "xgboost_version": xgb.__version__,
    "lightgbm_version": lgb.__version__,
    "minimum_common_coverage_percent": MIN_COMMON_COVERAGE_PERCENT,
    "minimum_candidate_coverage_percent": (
        MIN_CANDIDATE_COVERAGE_PERCENT
    ),
    "model_artifacts_role": (
        "RESEARCH_ONLY_NOT_APPROVED_FOR_DEPLOYMENT"
    ),
    "automatic_retraining": False,
}

with metadata_path.open("w", encoding="utf-8") as file:
    json.dump(metadata, file, indent=2)


# ============================================================
# FINAL REPORT
# ============================================================

print("\n" + "=" * 75)
print("FINAL TEST METRICS")
print("=" * 75)

print(
    metrics_df[
        [
            "resource_category",
            "model",
            "available_observations",
            "coverage_percent",
            "MAE",
            "RMSE",
            "WAPE_percent",
            "prediction_bias",
        ]
    ].round(4).to_string(index=False)
)

print("\n" + "=" * 75)
print("MATCHED CANDIDATE ACCEPTANCE")
print("=" * 75)

print(
    acceptance_df[
        [
            "resource_category",
            "candidate",
            "common_observations",
            "common_coverage_percent",
            "candidate_MAE_common",
            "persistence_MAE_common",
            "seasonal_MAE_common",
            "strongest_baseline",
            "provider_wins_vs_best_baseline",
            "provider_losses_vs_best_baseline",
            "decision",
        ]
    ].round(4).to_string(index=False)
)

print("\n" + "=" * 75)
print("OUTPUT FILES")
print("=" * 75)

print("Metrics:", metrics_path)
print("Predictions:", predictions_path)
print("Horizon metrics:", horizon_path)
print("Provider comparisons:", provider_path)
print("Acceptance decisions:", acceptance_path)
print("Run metadata:", metadata_path)
print("Research candidate models:", MODEL_DIR)

print("\nPASS: All final evaluation structural assertions passed.")
print("Final test data was used only for evaluation.")
print("Candidate artifacts are research-only and not deployment-approved.")
print("\nFINAL NHS HOLDOUT TEST EVALUATION V3 COMPLETE.")
