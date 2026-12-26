from pathlib import Path
import hashlib
import json

import joblib
import numpy as np
import pandas as pd


ROOT = Path(r"D:\ResourceSync")

FEATURE_FILE = (
    ROOT / "datasets" / "processed" / "supervised"
    / "2526_frozen_evaluation"
    / "nhs_2526_frozen_evaluation_features.csv"
)

MODEL_DIR = ROOT / "ml-service" / "models" / "final_candidates"

OUTPUT_DIR = (
    ROOT / "datasets" / "processed" / "supervised"
    / "2526_frozen_evaluation" / "results"
)

MODEL_FILES = {
    "ADULT_CRITICAL_CARE": "adult_critical_care_lightgbm.joblib",
    "GENERAL_ACUTE": "general_acute_xgboost.joblib",
    "NEONATAL_ICU": "neonatal_icu_xgboost.joblib",
    "PAEDIATRIC_ICU": "paediatric_icu_lightgbm.joblib",
}

EXPECTED_NUMERIC_FEATURES = [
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

EXPECTED_TOTAL_ROWS = 14784


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as file:
        for chunk in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def calculate_metrics(actual, predicted):
    actual = np.asarray(actual, dtype=float)
    predicted = np.asarray(predicted, dtype=float)

    if len(actual) == 0:
        raise ValueError("Cannot calculate metrics on an empty sample.")

    errors = predicted - actual
    absolute_errors = np.abs(errors)

    denominator = np.abs(actual).sum()
    wape = (
        float(absolute_errors.sum() / denominator * 100)
        if denominator > 0 else np.nan
    )

    return {
        "samples": int(len(actual)),
        "MAE": float(absolute_errors.mean()),
        "RMSE": float(np.sqrt(np.mean(errors ** 2))),
        "WAPE_percent": wape,
        "bias": float(errors.mean()),
    }


def compare_provider_wins(frame, candidate_column, baseline_column):
    wins = 0
    ties = 0
    losses = 0
    provider_differences = []

    for provider, group in frame.groupby("provider_code"):
        actual = group["actual_occupied_beds"].to_numpy(dtype=float)
        candidate = group[candidate_column].to_numpy(dtype=float)
        baseline = group[baseline_column].to_numpy(dtype=float)

        candidate_mae = float(np.mean(np.abs(candidate - actual)))
        baseline_mae = float(np.mean(np.abs(baseline - actual)))

        difference = baseline_mae - candidate_mae
        provider_differences.append(difference)

        if difference > 1e-9:
            wins += 1
        elif difference < -1e-9:
            losses += 1
        else:
            ties += 1

    return {
        "providers_evaluated": len(provider_differences),
        "wins": wins,
        "ties": ties,
        "losses": losses,
        "mean_provider_MAE_improvement": float(
            np.mean(provider_differences)
        ),
        "median_provider_MAE_improvement": float(
            np.median(provider_differences)
        ),
    }


def main():
    print("===== CHECKING EVALUATION INPUT =====")

    if not FEATURE_FILE.exists():
        raise FileNotFoundError(f"Feature dataset not found: {FEATURE_FILE}")

    if OUTPUT_DIR.exists():
        raise FileExistsError(
            "Results directory already exists. Nothing was overwritten: "
            f"{OUTPUT_DIR}"
        )

    features = pd.read_csv(FEATURE_FILE)

    if len(features) != EXPECTED_TOTAL_ROWS:
        raise ValueError(
            f"Expected {EXPECTED_TOTAL_ROWS} rows, found {len(features)}"
        )

    required_columns = (
        EXPECTED_NUMERIC_FEATURES
        + [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "target_date",
            "actual_occupied_beds",
        ]
    )

    missing = set(required_columns) - set(features.columns)
    if missing:
        raise ValueError(f"Missing feature dataset columns: {sorted(missing)}")

    features["forecast_origin"] = pd.to_datetime(
        features["forecast_origin"], errors="raise"
    )
    features["target_date"] = pd.to_datetime(
        features["target_date"], errors="raise"
    )

    if features.duplicated(
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "forecast_horizon",
        ]
    ).any():
        raise ValueError("Duplicate evaluation keys found.")

    if features["actual_occupied_beds"].isna().any():
        raise ValueError("Missing actual evaluation targets found.")

    print(f"Evaluation rows: {len(features)}")
    print(f"Feature dataset SHA-256: {sha256_file(FEATURE_FILE)}")

    category_metrics = []
    horizon_metrics = []
    provider_comparisons = []
    prediction_frames = []
    model_metadata = {}

    print("\n===== RUNNING FROZEN MODEL INFERENCE =====")

    for category, filename in MODEL_FILES.items():
        print(f"\n--- {category} ---")

        artifact_path = MODEL_DIR / filename

        if not artifact_path.exists():
            raise FileNotFoundError(f"Model artifact not found: {artifact_path}")

        artifact = joblib.load(artifact_path)

        if artifact.get("category") != category:
            raise ValueError(f"Artifact category mismatch: {filename}")

        numeric_features = list(artifact["numeric_features"])
        provider_columns = list(artifact["provider_columns"])
        expected_columns = numeric_features + provider_columns

        if numeric_features != EXPECTED_NUMERIC_FEATURES:
            raise ValueError(
                f"{category}: numeric feature contract mismatch."
            )

        if len(provider_columns) != 132 or len(expected_columns) != 141:
            raise ValueError(
                f"{category}: expected 132 provider columns and 141 inputs."
            )

        category_frame = features[
            features["resource_category"] == category
        ].copy().reset_index(drop=True)

        if len(category_frame) != 3696:
            raise ValueError(
                f"{category}: expected 3696 samples, found {len(category_frame)}"
            )

        model_provider_codes = {
            column.removeprefix("provider_"): column
            for column in provider_columns
        }

        unknown_providers = sorted(
            set(category_frame["provider_code"]) - set(model_provider_codes)
        )

        if unknown_providers:
            raise ValueError(
                f"{category}: providers not encoded in model: {unknown_providers}"
            )

        # Construct exact model input column order from the saved artifact.
        X = category_frame[numeric_features].copy()

        for column in provider_columns:
            X[column] = 0.0

        for row_index, provider_code in enumerate(
            category_frame["provider_code"]
        ):
            X.at[row_index, model_provider_codes[provider_code]] = 1.0

        X = X[expected_columns]

        if X.shape != (3696, 141):
            raise ValueError(
                f"{category}: unexpected inference matrix shape {X.shape}"
            )

        if list(X.columns) != expected_columns:
            raise ValueError(f"{category}: model input column order mismatch.")

        if X.isna().sum().to_dict().get("lag_7_calendar", 0) != int(
            category_frame["lag_7_calendar"].isna().sum()
        ):
            raise ValueError(f"{category}: lag missingness changed unexpectedly.")

        unexpected_missing = X.drop(
            columns=["lag_7_calendar"]
        ).isna().sum().sum()

        if unexpected_missing:
            raise ValueError(
                f"{category}: missing values in required model features."
            )

        model = artifact["model"]
        predictions = np.asarray(model.predict(X), dtype=float)

        if predictions.shape != (3696,):
            raise ValueError(
                f"{category}: unexpected prediction shape {predictions.shape}"
            )

        if not np.isfinite(predictions).all():
            raise ValueError(f"{category}: non-finite predictions produced.")

        # Research evaluation uses non-negative occupancy predictions.
        predictions = np.maximum(predictions, 0.0)

        category_frame["model_prediction"] = predictions
        category_frame["persistence_prediction"] = (
            category_frame["last_observed_occupancy"].astype(float)
        )
        category_frame["seasonal_prediction"] = (
            category_frame["lag_7_calendar"].astype(float)
        )

        category_frame["model_error"] = (
            category_frame["model_prediction"]
            - category_frame["actual_occupied_beds"]
        )

        category_frame["persistence_error"] = (
            category_frame["persistence_prediction"]
            - category_frame["actual_occupied_beds"]
        )

        category_frame["seasonal_error"] = (
            category_frame["seasonal_prediction"]
            - category_frame["actual_occupied_beds"]
        )

        paired = category_frame[
            category_frame["lag_7_calendar"].notna()
        ].copy()

        actual = category_frame["actual_occupied_beds"]

        # Full-sample model and persistence metrics.
        for name, column in [
            ("FROZEN_MODEL", "model_prediction"),
            ("PERSISTENCE", "persistence_prediction"),
        ]:
            metrics = calculate_metrics(actual, category_frame[column])
            category_metrics.append({
                "resource_category": category,
                "comparison_set": "FULL_3696",
                "model": name,
                **metrics,
            })

        # Fair three-way comparison on identical rows.
        for name, column in [
            ("FROZEN_MODEL", "model_prediction"),
            ("PERSISTENCE", "persistence_prediction"),
            ("SEASONAL_NAIVE_7", "seasonal_prediction"),
        ]:
            metrics = calculate_metrics(
                paired["actual_occupied_beds"],
                paired[column],
            )
            category_metrics.append({
                "resource_category": category,
                "comparison_set": "MATCHED_SEASONAL_LAG",
                "model": name,
                **metrics,
            })

        # Horizon metrics: full sample for model/persistence;
        # matched rows for all three methods.
        for horizon in range(1, 8):
            horizon_frame = category_frame[
                category_frame["forecast_horizon"] == horizon
            ]

            for name, column in [
                ("FROZEN_MODEL", "model_prediction"),
                ("PERSISTENCE", "persistence_prediction"),
            ]:
                metrics = calculate_metrics(
                    horizon_frame["actual_occupied_beds"],
                    horizon_frame[column],
                )
                horizon_metrics.append({
                    "resource_category": category,
                    "horizon": horizon,
                    "comparison_set": "FULL",
                    "model": name,
                    **metrics,
                })

            horizon_paired = horizon_frame[
                horizon_frame["lag_7_calendar"].notna()
            ]

            for name, column in [
                ("FROZEN_MODEL", "model_prediction"),
                ("PERSISTENCE", "persistence_prediction"),
                ("SEASONAL_NAIVE_7", "seasonal_prediction"),
            ]:
                metrics = calculate_metrics(
                    horizon_paired["actual_occupied_beds"],
                    horizon_paired[column],
                )
                horizon_metrics.append({
                    "resource_category": category,
                    "horizon": horizon,
                    "comparison_set": "MATCHED_SEASONAL_LAG",
                    "model": name,
                    **metrics,
                })

        # Provider-level MAE comparisons.
        for baseline_name, baseline_column, comparison_frame in [
            (
                "PERSISTENCE",
                "persistence_prediction",
                category_frame,
            ),
            (
                "SEASONAL_NAIVE_7",
                "seasonal_prediction",
                paired,
            ),
        ]:
            comparison = compare_provider_wins(
                comparison_frame,
                "model_prediction",
                baseline_column,
            )

            provider_comparisons.append({
                "resource_category": category,
                "candidate": "FROZEN_MODEL",
                "baseline": baseline_name,
                **comparison,
            })

        prediction_frames.append(category_frame)

        model_metadata[category] = {
            "artifact": filename,
            "model_name": artifact.get("model_name"),
            "artifact_sha256": sha256_file(artifact_path),
            "numeric_feature_count": len(numeric_features),
            "provider_feature_count": len(provider_columns),
            "total_model_inputs": len(expected_columns),
            "evaluation_samples": len(category_frame),
            "seasonal_matched_samples": len(paired),
            "missing_seasonal_lags": int(
                category_frame["lag_7_calendar"].isna().sum()
            ),
            "predictions_clipped_at_zero": True,
            "retrained": False,
        }

        print(
            f"Samples={len(category_frame)}, "
            f"matched seasonal samples={len(paired)}, "
            f"missing seasonal lags="
            f"{category_frame['lag_7_calendar'].isna().sum()}"
        )
        print(f"Model inputs verified: {X.shape[1]}")

    predictions_output = pd.concat(
        prediction_frames, ignore_index=True
    )

    if len(predictions_output) != EXPECTED_TOTAL_ROWS:
        raise ValueError("Final prediction count does not equal 14784.")

    category_metrics_df = pd.DataFrame(category_metrics)
    horizon_metrics_df = pd.DataFrame(horizon_metrics)
    provider_comparisons_df = pd.DataFrame(provider_comparisons)

    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    predictions_path = OUTPUT_DIR / "nhs_2526_frozen_predictions.csv"
    category_metrics_path = OUTPUT_DIR / "nhs_2526_category_metrics.csv"
    horizon_metrics_path = OUTPUT_DIR / "nhs_2526_horizon_metrics.csv"
    provider_path = OUTPUT_DIR / "nhs_2526_provider_comparisons.csv"
    metadata_path = OUTPUT_DIR / "nhs_2526_evaluation_metadata.json"

    predictions_output.to_csv(predictions_path, index=False)
    category_metrics_df.to_csv(category_metrics_path, index=False)
    horizon_metrics_df.to_csv(horizon_metrics_path, index=False)
    provider_comparisons_df.to_csv(provider_path, index=False)

    metadata = {
        "evaluation_period": "2026-03-02 to 2026-03-29",
        "source_feature_file": str(FEATURE_FILE),
        "source_feature_sha256": sha256_file(FEATURE_FILE),
        "total_evaluation_samples": EXPECTED_TOTAL_ROWS,
        "categories": list(MODEL_FILES),
        "forecast_origins": [
            "2026-03-01",
            "2026-03-08",
            "2026-03-15",
            "2026-03-22",
        ],
        "horizons": list(range(1, 8)),
        "comparison_policy": (
            "Model and persistence are evaluated on all 3696 samples per "
            "category. Seasonal naive is evaluated only where the exact "
            "origin-minus-seven-day observation is available. All three "
            "methods are also compared on this identical matched subset."
        ),
        "model_policy": (
            "Frozen candidate artifacts loaded for inference only. No "
            "training, fine-tuning, recalibration, or artifact modification."
        ),
        "model_metadata": model_metadata,
        "outputs": [
            str(predictions_path),
            str(category_metrics_path),
            str(horizon_metrics_path),
            str(provider_path),
        ],
    }

    metadata_path.write_text(
        json.dumps(metadata, indent=2),
        encoding="utf-8",
    )

    print("\n===== CATEGORY METRICS =====")
    print(
        category_metrics_df[
            [
                "resource_category",
                "comparison_set",
                "model",
                "samples",
                "MAE",
                "RMSE",
                "WAPE_percent",
                "bias",
            ]
        ].round(4).to_string(index=False)
    )

    print("\n===== PROVIDER-LEVEL COMPARISONS =====")
    print(provider_comparisons_df.round(4).to_string(index=False))

    print("\n===== OUTPUT FILES =====")
    print(predictions_path)
    print(category_metrics_path)
    print(horizon_metrics_path)
    print(provider_path)
    print(metadata_path)

    print("\nFROZEN 2025-26 MODEL EVALUATION: PASS")


if __name__ == "__main__":
    main()
