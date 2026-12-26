from pathlib import Path
import numpy as np
import pandas as pd

REPORT_DIR = (
    Path(__file__).resolve().parents[2]
    / "datasets"
    / "processed"
    / "supervised"
    / "provider_heldout_experiment"
)

INPUT = REPORT_DIR / "provider_heldout_predictions.csv"

df = pd.read_csv(INPUT)

models = ["XGBOOST", "LIGHTGBM"]
categories = sorted(df["resource_category"].unique())

print("\n===== PROVIDER-HELD-OUT ERROR DIAGNOSTICS =====")
print(f"Prediction rows: {len(df):,}")
print(f"Categories: {len(categories)}")
print(f"Providers: {df['provider_code'].nunique()}")

# ---------------------------------------------------------
# 1. Forecast-horizon performance
# ---------------------------------------------------------

horizon_rows = []

for category in categories:
    category_df = df[df["resource_category"] == category]

    for horizon, group in category_df.groupby("forecast_horizon"):
        actual = group["actual_occupied_beds"].to_numpy()
        persistence = group["PERSISTENCE_prediction"].to_numpy()

        for model in models:
            prediction = group[f"{model}_prediction"].to_numpy()
            errors = prediction - actual

            horizon_rows.append({
                "resource_category": category,
                "horizon": horizon,
                "model": model,
                "MAE": np.mean(np.abs(errors)),
                "RMSE": np.sqrt(np.mean(errors ** 2)),
                "bias": np.mean(errors),
                "persistence_MAE": np.mean(
                    np.abs(persistence - actual)
                ),
                "MAE_difference_vs_persistence": (
                    np.mean(np.abs(errors))
                    - np.mean(np.abs(persistence - actual))
                ),
            })

horizon_df = pd.DataFrame(horizon_rows)

print("\n===== PERFORMANCE BY FORECAST HORIZON =====")

for category in categories:
    print(f"\n--- {category} ---")
    print(
        horizon_df[
            horizon_df["resource_category"] == category
        ].round(3).to_string(index=False)
    )

horizon_df.to_csv(
    REPORT_DIR / "provider_heldout_horizon_diagnostics.csv",
    index=False
)

# ---------------------------------------------------------
# 2. Provider-level error and bias
# ---------------------------------------------------------

provider_rows = []

for (category, provider), group in df.groupby(
    ["resource_category", "provider_code"]
):
    actual = group["actual_occupied_beds"].to_numpy()
    persistence = group["PERSISTENCE_prediction"].to_numpy()

    persistence_mae = np.mean(np.abs(persistence - actual))

    for model in models:
        prediction = group[f"{model}_prediction"].to_numpy()
        errors = prediction - actual

        provider_rows.append({
            "resource_category": category,
            "provider_code": provider,
            "model": model,
            "observations": len(group),
            "actual_mean": np.mean(actual),
            "prediction_mean": np.mean(prediction),
            "MAE": np.mean(np.abs(errors)),
            "RMSE": np.sqrt(np.mean(errors ** 2)),
            "bias": np.mean(errors),
            "max_absolute_error": np.max(np.abs(errors)),
            "persistence_MAE": persistence_mae,
            "MAE_difference_vs_persistence": (
                np.mean(np.abs(errors)) - persistence_mae
            ),
        })

provider_df = pd.DataFrame(provider_rows)

provider_df.to_csv(
    REPORT_DIR / "provider_heldout_error_diagnostics.csv",
    index=False
)

print("\n===== WORST PROVIDERS BY MAE DIFFERENCE =====")
print("Positive difference means ML is worse than persistence.")

for category in categories:
    print(f"\n--- {category} ---")

    for model in models:
        subset = provider_df[
            (provider_df["resource_category"] == category)
            & (provider_df["model"] == model)
        ].sort_values(
            "MAE_difference_vs_persistence",
            ascending=False
        )

        print(f"\n{model}:")
        print(
            subset.head(10)[[
                "provider_code",
                "observations",
                "actual_mean",
                "prediction_mean",
                "MAE",
                "persistence_MAE",
                "MAE_difference_vs_persistence",
                "bias",
                "max_absolute_error",
            ]].round(3).to_string(index=False)
        )

# ---------------------------------------------------------
# 3. Overall prediction bias and extreme errors
# ---------------------------------------------------------

print("\n===== OVERALL PREDICTION BIAS =====")

for category in categories:
    subset = df[df["resource_category"] == category]
    actual = subset["actual_occupied_beds"].to_numpy()

    print(f"\n--- {category} ---")

    for model in models:
        prediction = subset[f"{model}_prediction"].to_numpy()
        errors = prediction - actual

        print(
            f"{model}: "
            f"mean_bias={np.mean(errors):.3f}, "
            f"median_bias={np.median(errors):.3f}, "
            f"max_prediction={np.max(prediction):.2f}, "
            f"max_actual={np.max(actual):.2f}, "
            f"max_abs_error={np.max(np.abs(errors)):.2f}"
        )

print("\n===== DIAGNOSTIC FILES SAVED =====")
print(REPORT_DIR / "provider_heldout_horizon_diagnostics.csv")
print(REPORT_DIR / "provider_heldout_error_diagnostics.csv")

print("\nDIAGNOSTICS COMPLETE.")
