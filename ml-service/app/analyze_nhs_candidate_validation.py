import pandas as pd
import numpy as np
from pathlib import Path

INPUT = Path(
    r"D:\ResourceSync\datasets\processed\supervised\model_validation\nhs_candidate_validation_predictions.csv"
)

OUTPUT = Path(
    r"D:\ResourceSync\datasets\processed\supervised\model_validation"
)

df = pd.read_csv(INPUT)

MODELS = [
    "PERSISTENCE",
    "SEASONAL_NAIVE_7",
    "XGBOOST",
    "LIGHTGBM",
]

print("\n===== PROVIDER AND HORIZON VALIDATION DIAGNOSTICS =====")

# ---------------------------------------------------------
# 1. Provider-level MAE comparison
# ---------------------------------------------------------

provider_rows = []

for (category, provider), group in df.groupby(
    ["resource_category", "provider_code"]
):
    actual = group["actual_occupied_beds"].to_numpy(dtype=float)

    row = {
        "resource_category": category,
        "provider_code": provider,
    }

    for model in MODELS:
        prediction = group[f"{model}_prediction"].to_numpy(dtype=float)

        valid = np.isfinite(actual) & np.isfinite(prediction)

        row[f"{model}_MAE"] = (
            np.mean(np.abs(actual[valid] - prediction[valid]))
            if valid.any() else np.nan
        )

    provider_rows.append(row)

provider_metrics = pd.DataFrame(provider_rows)

print("\n1. PROVIDER-LEVEL MODEL WINS")

win_rows = []

for category, group in provider_metrics.groupby("resource_category"):

    print(f"\n{category}")

    for model in ["XGBOOST", "LIGHTGBM"]:
        candidate = group[f"{model}_MAE"]
        persistence = group["PERSISTENCE_MAE"]

        wins = int((candidate < persistence - 1e-9).sum())
        ties = int(
            np.isclose(candidate, persistence, atol=1e-9).sum()
        )
        losses = int((candidate > persistence + 1e-9).sum())

        win_rows.append({
            "resource_category": category,
            "candidate": model,
            "wins_vs_persistence": wins,
            "ties": ties,
            "losses": losses,
            "providers": len(group),
        })

        print(
            f"{model} vs Persistence: "
            f"Wins={wins}, Ties={ties}, Losses={losses}"
        )

    for model in ["XGBOOST", "LIGHTGBM"]:
        candidate = group[f"{model}_MAE"]
        seasonal = group["SEASONAL_NAIVE_7_MAE"]

        wins = int((candidate < seasonal - 1e-9).sum())
        ties = int(
            np.isclose(candidate, seasonal, atol=1e-9).sum()
        )
        losses = int((candidate > seasonal + 1e-9).sum())

        print(
            f"{model} vs Seasonal Naive 7: "
            f"Wins={wins}, Ties={ties}, Losses={losses}"
        )

provider_path = OUTPUT / "nhs_candidate_provider_validation_metrics.csv"
provider_metrics.to_csv(provider_path, index=False)

# ---------------------------------------------------------
# 2. Forecast horizon metrics
# ---------------------------------------------------------

horizon_rows = []

for (category, horizon), group in df.groupby(
    ["resource_category", "forecast_horizon"]
):
    actual = group["actual_occupied_beds"].to_numpy(dtype=float)

    for model in MODELS:
        prediction = group[f"{model}_prediction"].to_numpy(dtype=float)

        valid = np.isfinite(actual) & np.isfinite(prediction)

        errors = np.abs(actual[valid] - prediction[valid])
        squared = (actual[valid] - prediction[valid]) ** 2

        denominator = np.sum(np.abs(actual[valid]))

        horizon_rows.append({
            "resource_category": category,
            "forecast_horizon": int(horizon),
            "model": model,
            "observations": int(valid.sum()),
            "MAE": float(np.mean(errors)),
            "RMSE": float(np.sqrt(np.mean(squared))),
            "WAPE_percent": (
                float(100 * np.sum(errors) / denominator)
                if denominator > 0 else np.nan
            ),
        })

horizon_metrics = pd.DataFrame(horizon_rows)

print("\n2. MAE BY FORECAST HORIZON")

for category in sorted(horizon_metrics["resource_category"].unique()):
    print(f"\n{category}")

    subset = horizon_metrics[
        horizon_metrics["resource_category"] == category
    ]

    pivot = subset.pivot(
        index="forecast_horizon",
        columns="model",
        values="MAE",
    )

    print(pivot.round(4).to_string())

horizon_path = OUTPUT / "nhs_candidate_horizon_validation_metrics.csv"
horizon_metrics.to_csv(horizon_path, index=False)

# ---------------------------------------------------------
# 3. Overall paired provider summary
# ---------------------------------------------------------

print("\n3. PROVIDER MACRO MAE")

summary = provider_metrics.groupby("resource_category")[
    [f"{model}_MAE" for model in MODELS]
].mean()

print(summary.round(4).to_string())

# ---------------------------------------------------------
# 4. Check prediction completeness
# ---------------------------------------------------------

print("\n4. PREDICTION COMPLETENESS")

for model in MODELS:
    missing = int(df[f"{model}_prediction"].isna().sum())
    print(model, "missing predictions:", missing)

print("\n===== DIAGNOSTIC FILES =====")
print("Provider metrics:", provider_path)
print("Horizon metrics:", horizon_path)

print("\nVALIDATION DIAGNOSTICS COMPLETE.")
print("No test observations were accessed.")
