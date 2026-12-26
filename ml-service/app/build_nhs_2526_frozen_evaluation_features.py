from pathlib import Path
from datetime import timedelta
import hashlib
import json

import joblib
import numpy as np
import pandas as pd


ROOT = Path(r"D:\ResourceSync")
SOURCE = ROOT / "datasets" / "processed" / "nhs_uec_bed_observations_2526.csv"
MODEL_DIR = ROOT / "ml-service" / "models" / "final_candidates"
OUTPUT_DIR = ROOT / "datasets" / "processed" / "supervised" / "2526_frozen_evaluation"

OUTPUT_CSV = OUTPUT_DIR / "nhs_2526_frozen_evaluation_features.csv"
OUTPUT_JSON = OUTPUT_DIR / "nhs_2526_frozen_evaluation_metadata.json"

ORIGINS = pd.to_datetime([
    "2026-03-01",
    "2026-03-08",
    "2026-03-15",
    "2026-03-22",
])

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

EXPECTED_ROWS_PER_CATEGORY = 132 * 4 * 7
EXPECTED_TOTAL_ROWS = EXPECTED_ROWS_PER_CATEGORY * 4


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as file:
        for chunk in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def load_model_contract(category, filename):
    path = MODEL_DIR / filename

    if not path.exists():
        raise FileNotFoundError(f"Frozen model artifact not found: {path}")

    artifact = joblib.load(path)

    if artifact.get("category") != category:
        raise ValueError(
            f"Category mismatch in {filename}: {artifact.get('category')}"
        )

    numeric_features = list(artifact["numeric_features"])
    provider_columns = list(artifact["provider_columns"])

    if numeric_features != EXPECTED_NUMERIC_FEATURES:
        raise ValueError(
            f"Unexpected numeric feature order for {category}: "
            f"{numeric_features}"
        )

    if len(provider_columns) != 132:
        raise ValueError(
            f"{category} has {len(provider_columns)} provider columns; expected 132"
        )

    model = artifact["model"]
    if getattr(model, "n_features_in_", None) != 141:
        raise ValueError(
            f"{category} model input count is not 141"
        )

    return {
        "path": path,
        "artifact": artifact,
        "numeric_features": numeric_features,
        "provider_columns": provider_columns,
        "model_name": artifact.get("model_name"),
        "sha256": sha256_file(path),
    }


def main():
    print("===== CHECKING INPUTS =====")

    if not SOURCE.exists():
        raise FileNotFoundError(f"Source CSV not found: {SOURCE}")

    if OUTPUT_CSV.exists() or OUTPUT_JSON.exists():
        raise FileExistsError(
            "Output already exists. No files were overwritten. "
            f"Inspect or move the existing output directory first: {OUTPUT_DIR}"
        )

    data = pd.read_csv(SOURCE)

    required_columns = {
        "date",
        "provider_code",
        "provider_name",
        "resource_category",
        "open_beds",
        "occupied_beds",
    }

    missing_columns = required_columns - set(data.columns)
    if missing_columns:
        raise ValueError(f"Missing source columns: {sorted(missing_columns)}")

    data["date"] = pd.to_datetime(data["date"], errors="raise")
    data["open_beds"] = pd.to_numeric(data["open_beds"], errors="coerce")
    data["occupied_beds"] = pd.to_numeric(
        data["occupied_beds"], errors="coerce"
    )

    print(f"Source rows: {len(data)}")
    print(f"Source date range: {data['date'].min().date()} to {data['date'].max().date()}")
    print(f"Source categories: {sorted(data['resource_category'].unique())}")

    if data.duplicated(
        ["resource_category", "provider_code", "date"]
    ).any():
        raise ValueError("Duplicate category/provider/date keys found.")

    contracts = {}
    for category, filename in MODEL_FILES.items():
        contracts[category] = load_model_contract(category, filename)

    print("\n===== FROZEN MODEL CONTRACTS =====")
    for category, contract in contracts.items():
        print(
            f"{category} | model={contract['model_name']} | "
            f"numeric={len(contract['numeric_features'])} | "
            f"providers={len(contract['provider_columns'])} | inputs=141"
        )

    all_rows = []
    category_summaries = {}

    print("\n===== BUILDING EVALUATION FEATURES =====")

    for category, contract in contracts.items():
        category_data = data[data["resource_category"] == category].copy()

        if category_data.empty:
            raise ValueError(f"No source rows found for {category}")

        source_provider_codes = sorted(
            category_data["provider_code"].dropna().unique()
        )

        provider_columns = set(contract["provider_columns"])

        model_provider_codes = sorted(
            column.removeprefix("provider_")
            for column in contract["provider_columns"]
        )

        if len(model_provider_codes) != 132:
            raise ValueError(
                f"{category}: frozen model does not contain 132 provider identities"
            )

        missing_model_providers = sorted(
            set(model_provider_codes) - set(source_provider_codes)
        )

        source_only_providers = sorted(
            set(source_provider_codes) - set(model_provider_codes)
        )

        if missing_model_providers:
            raise ValueError(
                f"{category}: frozen model providers missing from source: "
                f"{missing_model_providers}"
            )

        if source_only_providers != ["RBV", "RET"]:
            raise ValueError(
                f"{category}: unexpected source-only providers: "
                f"{source_only_providers}"
            )

        provider_codes = model_provider_codes

        print(
            f"{category}: source providers={len(source_provider_codes)}, "
            f"model providers={len(provider_codes)}, "
            f"excluded source-only providers={source_only_providers}"
        )
        category_rows = []

        for provider_code in provider_codes:
            provider_data = category_data[
                category_data["provider_code"] == provider_code
            ].sort_values("date")

            if len(provider_data) != 126:
                raise ValueError(
                    f"{category}/{provider_code}: expected 126 dates, "
                    f"found {len(provider_data)}"
                )

            if provider_data["date"].nunique() != 126:
                raise ValueError(
                    f"{category}/{provider_code}: expected 126 unique dates"
                )

            occupancy_by_date = dict(
                zip(provider_data["date"], provider_data["occupied_beds"])
            )
            open_by_date = dict(
                zip(provider_data["date"], provider_data["open_beds"])
            )

            for origin in ORIGINS:
                history = provider_data[
                    (provider_data["date"] <= origin)
                    & provider_data["occupied_beds"].notna()
                ].sort_values("date")

                if len(history) < 14:
                    raise ValueError(
                        f"{category}/{provider_code}/{origin.date()}: "
                        "fewer than 14 valid historical occupancy observations"
                    )

                latest = history.iloc[-1]
                latest_date = latest["date"]
                latest_occupancy = float(latest["occupied_beds"])
                latest_open = open_by_date.get(latest_date, np.nan)

                if pd.isna(latest_open):
                    raise ValueError(
                        f"{category}/{provider_code}/{origin.date()}: "
                        "latest valid occupancy has no matching open-bed value"
                    )

                latest_open = float(latest_open)

                if latest_occupancy < 0 or latest_open < 0:
                    raise ValueError("Negative historical resource value found.")

                last_7 = history["occupied_beds"].tail(7).astype(float)
                last_14 = history["occupied_beds"].tail(14).astype(float)

                lag_date = origin - timedelta(days=7)
                lag_value = occupancy_by_date.get(lag_date, np.nan)
                lag_available = int(pd.notna(lag_value))

                for horizon in range(1, 8):
                    target_date = origin + timedelta(days=horizon)
                    actual = occupancy_by_date.get(target_date, np.nan)
                    target_open = open_by_date.get(target_date, np.nan)

                    if pd.isna(actual):
                        raise ValueError(
                            f"Missing evaluation target: {category}/"
                            f"{provider_code}/{target_date.date()}"
                        )

                    if pd.isna(target_open):
                        raise ValueError(
                            f"Missing target open beds: {category}/"
                            f"{provider_code}/{target_date.date()}"
                        )

                    actual = float(actual)
                    target_open = float(target_open)

                    if actual < 0 or target_open < 0:
                        raise ValueError("Negative target value found.")

                    if actual > target_open:
                        raise ValueError(
                            f"Occupied beds exceed open beds: {category}/"
                            f"{provider_code}/{target_date.date()}"
                        )

                    row = {
                        "resource_category": category,
                        "provider_code": provider_code,
                        "provider_name": str(provider_data.iloc[0]["provider_name"]),
                        "forecast_origin": origin.date().isoformat(),
                        "target_date": target_date.date().isoformat(),
                        "actual_occupied_beds": actual,
                        "target_open_beds": target_open,
                        "last_observed_occupancy": latest_occupancy,
                        "last_observation_age_days": (origin - latest_date).days,
                        "lag_7_calendar": (
                            float(lag_value) if lag_available else np.nan
                        ),
                        "lag_7_available": lag_available,
                        "mean_last_7_observations": float(last_7.mean()),
                        "mean_last_14_observations": float(last_14.mean()),
                        "last_observed_open_beds": latest_open,
                        "day_of_week": target_date.day_of_week,
                        "forecast_horizon": horizon,
                    }

                    category_rows.append(row)

        category_frame = pd.DataFrame(category_rows)

        if len(category_frame) != EXPECTED_ROWS_PER_CATEGORY:
            raise ValueError(
                f"{category}: expected {EXPECTED_ROWS_PER_CATEGORY} rows, "
                f"generated {len(category_frame)}"
            )

        if category_frame.duplicated(
            ["provider_code", "forecast_origin", "forecast_horizon"]
        ).any():
            raise ValueError(f"{category}: duplicate evaluation samples found.")

        if category_frame["provider_code"].nunique() != 132:
            raise ValueError(f"{category}: provider coverage is incomplete.")

        if set(category_frame["forecast_horizon"].unique()) != set(range(1, 8)):
            raise ValueError(f"{category}: horizon coverage is incomplete.")

        category_rows_count = len(category_frame)
        missing_lags = int(category_frame["lag_7_calendar"].isna().sum())

        category_summaries[category] = {
            "rows": category_rows_count,
            "providers": int(category_frame["provider_code"].nunique()),
            "origins": int(category_frame["forecast_origin"].nunique()),
            "missing_calendar_lags": missing_lags,
            "model_name": contract["model_name"],
            "artifact": contract["path"].name,
            "artifact_sha256": contract["sha256"],
        }

        print(
            f"{category}: rows={category_rows_count}, "
            f"providers=132, origins=4, missing calendar lags={missing_lags}"
        )

        all_rows.append(category_frame)

    result = pd.concat(all_rows, ignore_index=True)

    print("\n===== FINAL DATASET VALIDATION =====")

    if len(result) != EXPECTED_TOTAL_ROWS:
        raise ValueError(
            f"Expected {EXPECTED_TOTAL_ROWS} total rows, found {len(result)}"
        )

    if result.duplicated(
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "forecast_horizon",
        ]
    ).any():
        raise ValueError("Duplicate evaluation keys found in final dataset.")

    if set(result["resource_category"].unique()) != set(MODEL_FILES):
        raise ValueError("Unexpected category coverage.")

    if not result["forecast_origin"].isin(
        [date.date().isoformat() for date in ORIGINS]
    ).all():
        raise ValueError("Unexpected forecast origin found.")

    if not result["forecast_horizon"].between(1, 7).all():
        raise ValueError("Invalid forecast horizon found.")

    numeric_non_lag = [
        feature for feature in EXPECTED_NUMERIC_FEATURES
        if feature != "lag_7_calendar"
    ]

    if result[numeric_non_lag].isna().any().any():
        raise ValueError("Missing values found in required numeric features.")

    if not np.isfinite(result[numeric_non_lag].to_numpy(dtype=float)).all():
        raise ValueError("Non-finite values found in required numeric features.")

    invalid_lag_flags = result[
        result["lag_7_calendar"].isna()
        & (result["lag_7_available"] != 0)
    ]

    if not invalid_lag_flags.empty:
        raise ValueError("Missing calendar lag has an invalid availability flag.")

    invalid_available_flags = result[
        result["lag_7_calendar"].notna()
        & (result["lag_7_available"] != 1)
    ]

    if not invalid_available_flags.empty:
        raise ValueError("Available calendar lag has an invalid availability flag.")

    result = result.sort_values(
        [
            "resource_category",
            "provider_code",
            "forecast_origin",
            "forecast_horizon",
        ]
    ).reset_index(drop=True)

    metadata = {
        "source_file": str(SOURCE),
        "source_sha256": sha256_file(SOURCE),
        "evaluation_period_start": "2026-03-02",
        "evaluation_period_end": "2026-03-29",
        "forecast_origins": [
            date.date().isoformat() for date in ORIGINS
        ],
        "forecast_horizons": list(range(1, 8)),
        "total_rows": len(result),
        "rows_per_category": EXPECTED_ROWS_PER_CATEGORY,
        "numeric_features": EXPECTED_NUMERIC_FEATURES,
        "model_input_count": 141,
        "provider_encoding": "One-hot provider columns are loaded from each frozen model artifact during inference.",
        "missing_history_policy": (
            "No imputation or interpolation. Rolling means use the latest "
            "7 and 14 valid historical occupancy observations. Calendar lag "
            "uses the exact origin-minus-7-days observation and may remain null."
        ),
        "category_summaries": category_summaries,
        "output_file": str(OUTPUT_CSV),
    }

    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    result.to_csv(OUTPUT_CSV, index=False)
    OUTPUT_JSON.write_text(
        json.dumps(metadata, indent=2),
        encoding="utf-8",
    )

    print(f"Total rows: {len(result)}")
    print(f"Categories: {result['resource_category'].nunique()}")
    print(f"Providers per category: 132")
    print(f"Origins per category: 4")
    print(f"Horizons: 1 to 7")
    print(
        "Missing calendar lag values:",
        int(result["lag_7_calendar"].isna().sum()),
    )
    print("\n===== OUTPUT FILES =====")
    print(OUTPUT_CSV)
    print(OUTPUT_JSON)
    print("\nFROZEN EVALUATION FEATURE BUILD: PASS")


if __name__ == "__main__":
    main()
