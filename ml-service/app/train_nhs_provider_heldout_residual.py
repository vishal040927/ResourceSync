from pathlib import Path
import json
import joblib
import numpy as np
import pandas as pd

from xgboost import XGBRegressor
from lightgbm import LGBMRegressor

SEED = 42

ROOT = Path(__file__).resolve().parents[2]

INPUT = (
    ROOT / "datasets" / "processed" / "supervised"
    / "nhs_supervised_forecasting_features_v2.csv"
)

EXPERIMENT_DIR = (
    ROOT / "datasets" / "processed" / "supervised"
    / "provider_heldout_residual_experiment"
)

MODEL_DIR = (
    ROOT / "ml-service" / "models"
    / "provider_heldout_residual_experiment"
)

EXPERIMENT_DIR.mkdir(parents=True, exist_ok=True)
MODEL_DIR.mkdir(parents=True, exist_ok=True)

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

REQUIRED = [
    "resource_category",
    "provider_code",
    "forecast_origin",
    "target_date",
    "forecast_horizon",
    "split",
    "actual_occupied_beds",
    *NUMERIC_FEATURES,
]


def calculate_metrics(actual, prediction):
    errors = prediction - actual

    denominator = np.sum(np.abs(actual))
    wape = (
        np.sum(np.abs(errors)) / denominator * 100
        if denominator > 0 else np.nan
    )

    return {
        "MAE": float(np.mean(np.abs(errors))),
        "RMSE": float(np.sqrt(np.mean(errors ** 2))),
        "WAPE_percent": float(wape),
        "bias": float(np.mean(errors)),
        "observations": int(len(actual)),
    }


def build_model(model_name):
    if model_name == "XGBOOST":
        return XGBRegressor(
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
        )

    return LGBMRegressor(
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
    )


print("\n===== PROVIDER-HELD-OUT RESIDUAL FORECAST EXPERIMENT =====")

data = pd.read_csv(INPUT)

missing_columns = sorted(set(REQUIRED) - set(data.columns))
if missing_columns:
    raise ValueError(f"Missing required columns: {missing_columns}")

nullable_columns = {"lag_7_calendar"}
check_columns = [
    column for column in REQUIRED
    if column not in nullable_columns
]

if data[check_columns].isnull().any().any():
    raise ValueError(
        "Unexpected null values in required non-nullable columns."
    )

if not data["split"].isin(["TRAIN", "VALIDATION", "TEST"]).all():
    raise ValueError("Unexpected split values found.")

# Reproduce the exact original provider split.
manifest_path = (
    ROOT / "datasets" / "processed" / "supervised"
    / "provider_heldout_experiment"
    / "provider_split_manifest.csv"
)

manifest = pd.read_csv(manifest_path)

training_providers = set(
    manifest.loc[
        manifest["provider_group"] == "TRAINING",
        "provider_code"
    ]
)

heldout_providers = set(
    manifest.loc[
        manifest["provider_group"] == "HELD_OUT_EVALUATION",
        "provider_code"
    ]
)

if len(training_providers) != 105 or len(heldout_providers) != 27:
    raise ValueError("Original provider split does not match expected size.")

if training_providers & heldout_providers:
    raise ValueError("Provider split overlap detected.")

print(f"Training providers: {len(training_providers)}")
print(f"Held-out providers: {len(heldout_providers)}")
print(f"Input features: {len(NUMERIC_FEATURES)}")
print("Target: actual_occupied_beds - last_observed_occupancy")

metric_rows = []
prediction_frames = []
provider_frames = []

for category in CATEGORIES:
    print("\n" + "=" * 72)
    print(f"CATEGORY: {category}")
    print("=" * 72)

    category_data = data[
        data["resource_category"] == category
    ].copy()

    train = category_data[
        (category_data["split"] == "TRAIN")
        & category_data["provider_code"].isin(training_providers)
    ].copy()

    evaluation = category_data[
        (category_data["split"] == "VALIDATION")
        & category_data["provider_code"].isin(heldout_providers)
    ].copy()

    if train.empty or evaluation.empty:
        raise ValueError(f"Empty training/evaluation set: {category}")

    if set(train["provider_code"]) & set(evaluation["provider_code"]):
        raise ValueError(f"Provider leakage detected: {category}")

    if train["provider_code"].nunique() != 105:
        raise ValueError(f"Unexpected training provider count: {category}")

    if evaluation["provider_code"].nunique() != 27:
        raise ValueError(f"Unexpected evaluation provider count: {category}")

    X_train = train[NUMERIC_FEATURES]
    X_eval = evaluation[NUMERIC_FEATURES]

    # Predict change from the most recent known observation.
    y_train = (
        train["actual_occupied_beds"]
        - train["last_observed_occupancy"]
    )

    actual = evaluation["actual_occupied_beds"].to_numpy()
    last_observed = evaluation[
        "last_observed_occupancy"
    ].to_numpy()

    persistence = np.maximum(last_observed, 0)

    category_predictions = evaluation[
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "target_date",
            "forecast_horizon",
            "actual_occupied_beds",
            "last_observed_occupancy",
        ]
    ].copy()

    category_predictions["PERSISTENCE_prediction"] = persistence

    baseline_metrics = calculate_metrics(actual, persistence)

    metric_rows.append({
        "resource_category": category,
        "model": "PERSISTENCE",
        "target_type": "absolute",
        **baseline_metrics,
    })

    print(
        f"PERSISTENCE: MAE={baseline_metrics['MAE']:.4f}, "
        f"RMSE={baseline_metrics['RMSE']:.4f}"
    )

    for model_name in ["XGBOOST", "LIGHTGBM"]:
        print(f"\nTraining residual {model_name}...")

        model = build_model(model_name)
        model.fit(X_train, y_train)

        predicted_change = model.predict(X_eval)

        # Reconstruct absolute occupancy.
        prediction = np.maximum(
            last_observed + predicted_change,
            0
        )

        prediction_column = f"{model_name}_RESIDUAL_prediction"
        category_predictions[prediction_column] = prediction

        metrics = calculate_metrics(actual, prediction)

        metric_rows.append({
            "resource_category": category,
            "model": model_name,
            "target_type": "residual",
            **metrics,
        })

        print(
            f"{model_name} residual: "
            f"MAE={metrics['MAE']:.4f}, "
            f"RMSE={metrics['RMSE']:.4f}, "
            f"WAPE={metrics['WAPE_percent']:.4f}, "
            f"bias={metrics['bias']:.4f}"
        )

        # Provider-level comparison against persistence.
        provider_results = []

        for provider, group in category_predictions.groupby(
            "provider_code"
        ):
            provider_actual = group[
                "actual_occupied_beds"
            ].to_numpy()

            provider_prediction = group[
                prediction_column
            ].to_numpy()

            provider_persistence = group[
                "PERSISTENCE_prediction"
            ].to_numpy()

            candidate_mae = np.mean(
                np.abs(provider_prediction - provider_actual)
            )

            persistence_mae = np.mean(
                np.abs(provider_persistence - provider_actual)
            )

            improvement = persistence_mae - candidate_mae

            provider_results.append({
                "resource_category": category,
                "provider_code": provider,
                "model": model_name,
                "MAE_persistence": persistence_mae,
                "MAE_candidate": candidate_mae,
                "MAE_improvement": improvement,
                "result": (
                    "IMPROVED" if improvement > 1e-10
                    else "WORSENED" if improvement < -1e-10
                    else "TIED"
                ),
            })

        provider_frames.extend(provider_results)

        # Save experimental artifact separately.
        artifact_path = (
            MODEL_DIR
            / f"{category.lower()}_{model_name.lower()}_residual.joblib"
        )

        joblib.dump({
            "model": model,
            "category": category,
            "model_name": model_name,
            "target_type": "occupancy_change_from_last_observation",
            "numeric_features": NUMERIC_FEATURES,
            "training_provider_count": 105,
            "heldout_provider_count": 27,
            "random_seed": SEED,
            "experiment": "provider_heldout_residual",
        }, artifact_path)

        print(f"Saved: {artifact_path}")

    prediction_frames.append(category_predictions)

metrics_df = pd.DataFrame(metric_rows)
predictions_df = pd.concat(prediction_frames, ignore_index=True)
provider_df = pd.DataFrame(provider_frames)

metrics_path = EXPERIMENT_DIR / "residual_metrics.csv"
predictions_path = EXPERIMENT_DIR / "residual_predictions.csv"
provider_path = EXPERIMENT_DIR / "residual_provider_comparison.csv"

metrics_df.to_csv(metrics_path, index=False)
predictions_df.to_csv(predictions_path, index=False)
provider_df.to_csv(provider_path, index=False)

print("\n" + "=" * 72)
print("===== RESIDUAL EXPERIMENT METRICS =====")
print("=" * 72)
print(metrics_df.round(4).to_string(index=False))

print("\n===== PROVIDER COMPARISON =====")
print(
    provider_df.groupby(
        ["resource_category", "model", "result"]
    ).size().unstack(fill_value=0).to_string()
)

print("\n===== SAVED OUTPUTS =====")
print(metrics_path)
print(predictions_path)
print(provider_path)
print("\nRESIDUAL EXPERIMENT COMPLETE.")
