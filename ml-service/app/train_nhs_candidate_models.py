import json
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
DATA = ROOT / "datasets" / "processed" / "supervised"
MODEL_DIR = ROOT / "ml-service" / "models" / "candidates"
REPORT_DIR = DATA / "model_validation"

INPUT = DATA / "nhs_supervised_forecasting_features_v2.csv"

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


def provider_macro_metrics(frame, prediction_column):
    results = []

    for provider, group in frame.groupby("provider_code"):
        metrics = calculate_metrics(
            group["actual_occupied_beds"],
            group[prediction_column],
        )
        results.append(metrics)

    return {
        "mean_provider_MAE": float(
            np.mean([x["MAE"] for x in results])
        ),
        "median_provider_MAE": float(
            np.median([x["MAE"] for x in results])
        ),
        "mean_provider_RMSE": float(
            np.mean([x["RMSE"] for x in results])
        ),
        "providers_evaluated": len(results),
    }


def make_features(train, validation):
    train_dummies = pd.get_dummies(
        train["provider_code"],
        prefix="provider",
        dtype=float,
    )

    validation_dummies = pd.get_dummies(
        validation["provider_code"],
        prefix="provider",
        dtype=float,
    )

    provider_columns = train_dummies.columns.tolist()

    validation_dummies = validation_dummies.reindex(
        columns=provider_columns,
        fill_value=0,
    )

    X_train = pd.concat(
        [
            train[NUMERIC_FEATURES].reset_index(drop=True),
            train_dummies.reset_index(drop=True),
        ],
        axis=1,
    )

    X_validation = pd.concat(
        [
            validation[NUMERIC_FEATURES].reset_index(drop=True),
            validation_dummies.reset_index(drop=True),
        ],
        axis=1,
    )

    return X_train, X_validation, provider_columns


def evaluate_candidate(
    category,
    model_name,
    model,
    X_train,
    y_train,
    X_validation,
    validation,
    provider_columns,
):
    print(f"Training {model_name}...")

    model.fit(X_train, y_train)

    predictions = np.maximum(
        model.predict(X_validation),
        0,
    )

    result = validation[
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "target_date",
            "forecast_horizon",
            "actual_occupied_beds",
            "last_observed_occupancy",
            "lag_7_calendar",
        ]
    ].copy()

    prediction_column = f"{model_name}_prediction"
    result[prediction_column] = predictions

    metrics = calculate_metrics(
        result["actual_occupied_beds"],
        result[prediction_column],
    )

    macro = provider_macro_metrics(result, prediction_column)

    artifact = {
        "model": model,
        "numeric_features": NUMERIC_FEATURES,
        "provider_columns": provider_columns,
        "category": category,
        "model_name": model_name,
    }

    model_path = MODEL_DIR / f"{category.lower()}_{model_name.lower()}.joblib"
    joblib.dump(artifact, model_path)

    print(
        f"{model_name}: "
        f"MAE={metrics['MAE']:.4f}, "
        f"RMSE={metrics['RMSE']:.4f}, "
        f"WAPE={metrics['WAPE_percent']:.4f}%"
    )

    return result, metrics, macro, str(model_path)


print("\n===== NHS RESOURCE FORECAST MODEL EXPERIMENT =====")
print("XGBoost version:", xgb.__version__)
print("LightGBM version:", lgb.__version__)

data = pd.read_csv(
    INPUT,
    parse_dates=["forecast_origin", "target_date"],
)

# Deliberately exclude TEST from this experiment.
data = data[data["split"].isin(["TRAIN", "VALIDATION"])].copy()

all_metrics = []
all_predictions = []

for category in CATEGORIES:

    print("\n" + "=" * 65)
    print(category)
    print("=" * 65)

    category_data = data[
        data["resource_category"] == category
    ].copy()

    train = category_data[
        category_data["split"] == "TRAIN"
    ].copy().reset_index(drop=True)

    validation = category_data[
        category_data["split"] == "VALIDATION"
    ].copy().reset_index(drop=True)

    if train.empty or validation.empty:
        raise ValueError(f"Missing split for {category}")

    X_train, X_validation, provider_columns = make_features(
        train, validation
    )

    y_train = train["actual_occupied_beds"].to_numpy()

    print("Training rows:", len(train))
    print("Validation rows:", len(validation))
    print("Providers:", train["provider_code"].nunique())
    print("Input features:", X_train.shape[1])

    candidates = {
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

    category_predictions = validation[
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "target_date",
            "forecast_horizon",
            "actual_occupied_beds",
            "last_observed_occupancy",
            "lag_7_calendar",
        ]
    ].copy()

    # Baselines on the exact validation forecast samples.
    category_predictions["PERSISTENCE_prediction"] = (
        category_predictions["last_observed_occupancy"]
    )

    category_predictions["SEASONAL_NAIVE_7_prediction"] = (
        category_predictions["lag_7_calendar"]
    )

    for baseline in [
        "PERSISTENCE",
        "SEASONAL_NAIVE_7",
    ]:
        prediction_column = f"{baseline}_prediction"

        valid = category_predictions[
            category_predictions[prediction_column].notna()
        ]

        metrics = calculate_metrics(
            valid["actual_occupied_beds"],
            valid[prediction_column],
        )

        macro = provider_macro_metrics(valid, prediction_column)

        all_metrics.append({
            "resource_category": category,
            "model": baseline,
            "evaluation_split": "VALIDATION",
            **metrics,
            **macro,
            "model_path": "BASELINE",
        })

        print(
            f"{baseline}: "
            f"MAE={metrics['MAE']:.4f}, "
            f"RMSE={metrics['RMSE']:.4f}, "
            f"WAPE={metrics['WAPE_percent']:.4f}% "
            f"(n={metrics['observations']})"
        )

    for model_name, model in candidates.items():

        result, metrics, macro, model_path = evaluate_candidate(
            category,
            model_name,
            model,
            X_train,
            y_train,
            X_validation,
            validation,
            provider_columns,
        )

        prediction_column = f"{model_name}_prediction"

        category_predictions[prediction_column] = (
            result[prediction_column].to_numpy()
        )

        all_metrics.append({
            "resource_category": category,
            "model": model_name,
            "evaluation_split": "VALIDATION",
            **metrics,
            **macro,
            "model_path": model_path,
        })

    all_predictions.append(category_predictions)

metrics_df = pd.DataFrame(all_metrics)
predictions_df = pd.concat(all_predictions, ignore_index=True)

metrics_path = REPORT_DIR / "nhs_candidate_validation_metrics.csv"
predictions_path = REPORT_DIR / "nhs_candidate_validation_predictions.csv"

metrics_df.to_csv(metrics_path, index=False)
predictions_df.to_csv(predictions_path, index=False)

print("\n===== VALIDATION METRICS SUMMARY =====")

print(
    metrics_df[
        [
            "resource_category",
            "model",
            "MAE",
            "RMSE",
            "WAPE_percent",
            "observations",
            "mean_provider_MAE",
            "median_provider_MAE",
        ]
    ].to_string(index=False)
)

print("\n===== OUTPUTS =====")
print("Metrics:", metrics_path)
print("Predictions:", predictions_path)
print("Candidate models:", MODEL_DIR)

print("\nTEST DATA WAS NOT USED.")
print("CANDIDATE MODEL EXPERIMENT COMPLETE.")
