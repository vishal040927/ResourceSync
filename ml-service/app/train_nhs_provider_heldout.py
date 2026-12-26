import json
import math
import warnings
from pathlib import Path

import joblib
import lightgbm as lgb
import numpy as np
import pandas as pd
import xgboost as xgb

from sklearn.metrics import mean_absolute_error, mean_squared_error

warnings.filterwarnings("ignore")

ROOT = Path(r"D:\ResourceSync")
DATA_DIR = ROOT / "datasets" / "processed" / "supervised"
MODEL_DIR = ROOT / "ml-service" / "models" / "provider_heldout_experiment"
REPORT_DIR = DATA_DIR / "provider_heldout_experiment"

INPUT = DATA_DIR / "nhs_supervised_forecasting_features_v2.csv"

MODEL_DIR.mkdir(parents=True, exist_ok=True)
REPORT_DIR.mkdir(parents=True, exist_ok=True)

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

CATEGORIES = [
    "ADULT_CRITICAL_CARE",
    "GENERAL_ACUTE",
    "NEONATAL_ICU",
    "PAEDIATRIC_ICU",
]

SEED = 42
HOLDOUT_FRACTION = 0.20


def calculate_metrics(actual, predicted):
    actual = np.asarray(actual, dtype=float)
    predicted = np.asarray(predicted, dtype=float)

    mae = mean_absolute_error(actual, predicted)
    rmse = np.sqrt(mean_squared_error(actual, predicted))

    denominator = np.sum(np.abs(actual))

    wape = (
        100.0 * np.sum(np.abs(actual - predicted)) / denominator
        if denominator > 0 else np.nan
    )

    return {
        "MAE": float(mae),
        "RMSE": float(rmse),
        "WAPE_percent": float(wape) if np.isfinite(wape) else np.nan,
        "observations": int(len(actual)),
    }


def create_models():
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


def provider_metrics(frame, prediction_column):
    rows = []

    for provider, group in frame.groupby("provider_code"):
        metrics = calculate_metrics(
            group["actual_occupied_beds"],
            group[prediction_column],
        )

        rows.append({
            "provider_code": provider,
            "MAE": metrics["MAE"],
            "observations": metrics["observations"],
        })

    return pd.DataFrame(rows)


def compare_provider_performance(frame, model_name, prediction_column):
    persistence = provider_metrics(frame, "PERSISTENCE_prediction")
    candidate = provider_metrics(frame, prediction_column)

    comparison = persistence.merge(
        candidate,
        on="provider_code",
        suffixes=("_persistence", "_candidate"),
        validate="one_to_one",
    )

    comparison["resource_category"] = frame["resource_category"].iloc[0]
    comparison["model"] = model_name

    comparison["MAE_improvement"] = (
        comparison["MAE_persistence"] -
        comparison["MAE_candidate"]
    )

    comparison["result"] = np.select(
        [
            comparison["MAE_improvement"] > 1e-10,
            comparison["MAE_improvement"] < -1e-10,
        ],
        ["IMPROVED", "WORSENED"],
        default="TIED",
    )

    return comparison


print("\n===== PROVIDER-HELD-OUT GENERALIZATION EXPERIMENT =====")

if not INPUT.exists():
    raise FileNotFoundError(f"Input dataset not found: {INPUT}")

data = pd.read_csv(INPUT)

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

missing_columns = sorted(set(required_columns) - set(data.columns))

if missing_columns:
    raise ValueError(f"Missing required columns: {missing_columns}")

if data[required_columns].isnull().any().any():
    nullable = [
        "lag_7_calendar",
    ]
    check_columns = [
        column for column in required_columns
        if column not in nullable
    ]

    if data[check_columns].isnull().any().any():
        raise ValueError("Unexpected missing values in required input columns.")

if data["provider_code"].isnull().any():
    raise ValueError("Provider code contains missing values.")

if data.duplicated(
    ["resource_category", "provider_code", "forecast_origin",
     "forecast_horizon"]
).any():
    raise ValueError("Duplicate provider forecast rows detected.")

provider_sets = {
    category: set(
        data.loc[
            data["resource_category"] == category,
            "provider_code"
        ].unique()
    )
    for category in CATEGORIES
}

reference_providers = provider_sets[CATEGORIES[0]]

for category, providers in provider_sets.items():
    if providers != reference_providers:
        raise ValueError(
            f"Provider set differs for {category}. "
            "A shared provider split cannot be guaranteed."
        )

providers = sorted(reference_providers)

if len(providers) != 132:
    raise ValueError(
        f"Expected 132 providers, found {len(providers)}."
    )

rng = np.random.default_rng(SEED)
shuffled = np.array(providers, dtype=object)
rng.shuffle(shuffled)

holdout_count = math.ceil(len(providers) * HOLDOUT_FRACTION)

heldout_providers = sorted(shuffled[:holdout_count].tolist())
training_providers = sorted(shuffled[holdout_count:].tolist())

if set(training_providers) & set(heldout_providers):
    raise AssertionError("Provider leakage detected.")

print("\n===== SHARED PROVIDER SPLIT =====")
print("Total providers:", len(providers))
print("Training providers:", len(training_providers))
print("Held-out providers:", len(heldout_providers))
print("Random seed:", SEED)

split_manifest = pd.DataFrame({
    "provider_code": training_providers + heldout_providers,
    "provider_group": (
        ["TRAINING"] * len(training_providers)
        + ["HELD_OUT_EVALUATION"] * len(heldout_providers)
    ),
})

split_manifest.to_csv(
    REPORT_DIR / "provider_split_manifest.csv",
    index=False,
)

all_metrics = []
all_predictions = []
all_provider_comparisons = []

for category in CATEGORIES:

    print("\n" + "=" * 72)
    print("CATEGORY:", category)
    print("=" * 72)

    category_data = data[
        data["resource_category"] == category
    ].copy()

    train = category_data[
        (category_data["split"] == "TRAIN")
        & (category_data["provider_code"].isin(training_providers))
    ].copy().reset_index(drop=True)

    evaluation = category_data[
        (category_data["split"] == "VALIDATION")
        & (category_data["provider_code"].isin(heldout_providers))
    ].copy().reset_index(drop=True)

    if train.empty or evaluation.empty:
        raise ValueError(f"Empty training/evaluation data for {category}.")

    if set(train["provider_code"]) & set(evaluation["provider_code"]):
        raise AssertionError(f"Provider leakage in {category}.")

    if set(train["provider_code"]) != set(training_providers):
        raise AssertionError(f"Training provider coverage mismatch: {category}")

    if set(evaluation["provider_code"]) != set(heldout_providers):
        raise AssertionError(f"Evaluation provider coverage mismatch: {category}")

    X_train = train[NUMERIC_FEATURES].copy()
    X_evaluation = evaluation[NUMERIC_FEATURES].copy()

    y_train = train["actual_occupied_beds"].to_numpy(dtype=float)

    print("Training rows:", len(train))
    print("Evaluation rows:", len(evaluation))
    print("Training providers:", train["provider_code"].nunique())
    print("Unseen evaluation providers:", evaluation["provider_code"].nunique())
    print("Input features:", X_train.shape[1])

    predictions = evaluation[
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

    predictions["PERSISTENCE_prediction"] = (
        predictions["last_observed_occupancy"].clip(lower=0)
    )

    seasonal_available = (
        (predictions["lag_7_available"] == 1)
        & predictions["lag_7_calendar"].notna()
    )

    predictions["SEASONAL_NAIVE_7_prediction"] = np.where(
        seasonal_available,
        predictions["lag_7_calendar"].clip(lower=0),
        np.nan,
    )

    for baseline_name, column in [
        ("PERSISTENCE", "PERSISTENCE_prediction"),
        ("SEASONAL_NAIVE_7", "SEASONAL_NAIVE_7_prediction"),
    ]:
        eligible = predictions[column].notna()
        baseline_frame = predictions.loc[eligible]

        if baseline_frame.empty:
            continue

        metrics = calculate_metrics(
            baseline_frame["actual_occupied_beds"],
            baseline_frame[column],
        )

        all_metrics.append({
            "resource_category": category,
            "model": baseline_name,
            "evaluation": "UNSEEN_PROVIDERS_VALIDATION",
            **metrics,
            "evaluation_providers": baseline_frame["provider_code"].nunique(),
        })

        print(
            f"{baseline_name}: "
            f"MAE={metrics['MAE']:.4f}, "
            f"RMSE={metrics['RMSE']:.4f}, "
            f"WAPE={metrics['WAPE_percent']:.4f}, "
            f"rows={metrics['observations']}"
        )

    for model_name, model in create_models().items():

        print(f"\nTraining {model_name}...")

        model.fit(X_train, y_train)

        predicted = np.maximum(
            model.predict(X_evaluation),
            0,
        )

        prediction_column = f"{model_name}_prediction"
        predictions[prediction_column] = predicted

        metrics = calculate_metrics(
            evaluation["actual_occupied_beds"],
            predicted,
        )

        comparison = compare_provider_performance(
            predictions,
            model_name,
            prediction_column,
        )

        all_provider_comparisons.append(comparison)

        wins = int((comparison["result"] == "IMPROVED").sum())
        ties = int((comparison["result"] == "TIED").sum())
        losses = int((comparison["result"] == "WORSENED").sum())

        provider_mae = comparison["MAE_candidate"]

        metrics_row = {
            "resource_category": category,
            "model": model_name,
            "evaluation": "UNSEEN_PROVIDERS_VALIDATION",
            **metrics,
            "evaluation_providers": evaluation["provider_code"].nunique(),
            "mean_provider_MAE": float(provider_mae.mean()),
            "median_provider_MAE": float(provider_mae.median()),
            "providers_improved_vs_persistence": wins,
            "providers_tied_vs_persistence": ties,
            "providers_worsened_vs_persistence": losses,
        }

        all_metrics.append(metrics_row)

        artifact = {
            "model": model,
            "numeric_features": NUMERIC_FEATURES,
            "category": category,
            "model_name": model_name,
            "training_provider_count": len(training_providers),
            "heldout_provider_count": len(heldout_providers),
            "training_provider_codes": training_providers,
            "heldout_provider_codes": heldout_providers,
            "random_seed": SEED,
            "experiment": "PROVIDER_HELD_OUT",
        }

        model_path = (
            MODEL_DIR /
            f"{category.lower()}_{model_name.lower()}_provider_heldout.joblib"
        )

        joblib.dump(artifact, model_path)

        print(
            f"{model_name}: "
            f"MAE={metrics['MAE']:.4f}, "
            f"RMSE={metrics['RMSE']:.4f}, "
            f"WAPE={metrics['WAPE_percent']:.4f}"
        )
        print(
            f"Provider comparison vs Persistence: "
            f"{wins} improved, {ties} tied, {losses} worsened"
        )
        print("Saved:", model_path)

    all_predictions.append(predictions)

metrics_df = pd.DataFrame(all_metrics)
predictions_df = pd.concat(all_predictions, ignore_index=True)
provider_df = pd.concat(all_provider_comparisons, ignore_index=True)

metrics_path = REPORT_DIR / "provider_heldout_metrics.csv"
predictions_path = REPORT_DIR / "provider_heldout_predictions.csv"
provider_path = REPORT_DIR / "provider_heldout_provider_comparison.csv"

metrics_df.to_csv(metrics_path, index=False)
predictions_df.to_csv(predictions_path, index=False)
provider_df.to_csv(provider_path, index=False)

print("\n" + "=" * 72)
print("===== PROVIDER-HELD-OUT METRICS SUMMARY =====")
print("=" * 72)

print(
    metrics_df[
        [
            "resource_category",
            "model",
            "MAE",
            "RMSE",
            "WAPE_percent",
            "observations",
        ]
    ].to_string(index=False)
)

print("\n===== PROVIDER COMPARISON SUMMARY =====")

print(
    provider_df.groupby(
        ["resource_category", "model", "result"]
    ).size().unstack(fill_value=0).to_string()
)

print("\n===== SAVED OUTPUTS =====")
print(metrics_path)
print(predictions_path)
print(provider_path)
print(REPORT_DIR / "provider_split_manifest.csv")

print("\nPROVIDER-HELD-OUT EXPERIMENT COMPLETE.")
