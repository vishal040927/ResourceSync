import numpy as np
import pandas as pd
from pathlib import Path

SOURCE = Path(
    r"D:\ResourceSync\datasets\processed\baseline_evaluation\nhs_baseline_predictions.csv"
)

OUTPUT_DIR = Path(
    r"D:\ResourceSync\datasets\processed\baseline_evaluation"
)

pred = pd.read_csv(SOURCE)
pred["target_date"] = pd.to_datetime(pred["target_date"])

available = pred[
    pred["prediction_status"] == "AVAILABLE"
].copy()

available["absolute_error"] = (
    available["actual"] - available["prediction"]
).abs()

available["squared_error"] = (
    available["actual"] - available["prediction"]
) ** 2

provider_rows = []

for (category, provider, model), group in available.groupby(
    ["resource_category", "provider_code", "model"]
):

    actual_total = group["actual"].abs().sum()

    provider_rows.append({
        "resource_category": category,
        "provider_code": provider,
        "model": model,
        "evaluated_observations": len(group),
        "MAE": group["absolute_error"].mean(),
        "RMSE": np.sqrt(group["squared_error"].mean()),
        "WAPE_percent": (
            group["absolute_error"].sum() / actual_total * 100
            if actual_total > 0 else np.nan
        ),
    })

provider_metrics = pd.DataFrame(provider_rows)

provider_path = OUTPUT_DIR / "nhs_baseline_provider_metrics.csv"
provider_metrics.to_csv(provider_path, index=False)

# Macro and median metrics: each provider receives equal weight.
summary_rows = []

for (category, model), group in provider_metrics.groupby(
    ["resource_category", "model"]
):

    summary_rows.append({
        "resource_category": category,
        "model": model,
        "providers_evaluated": len(group),
        "providers_with_defined_WAPE": group["WAPE_percent"].notna().sum(),
        "mean_provider_MAE": group["MAE"].mean(),
        "median_provider_MAE": group["MAE"].median(),
        "mean_provider_RMSE": group["RMSE"].mean(),
        "median_provider_RMSE": group["RMSE"].median(),
        "mean_provider_WAPE_percent": group["WAPE_percent"].mean(),
        "median_provider_WAPE_percent": group["WAPE_percent"].median(),
    })

macro = pd.DataFrame(summary_rows)

macro_path = OUTPUT_DIR / "nhs_baseline_provider_macro_summary.csv"
macro.to_csv(macro_path, index=False)

# Paired comparison: compare both models on identical provider/date rows.
paired = available.pivot_table(
    index=["resource_category", "provider_code", "target_date"],
    columns="model",
    values="absolute_error",
    aggfunc="first",
).reset_index()

paired = paired.dropna(
    subset=["PERSISTENCE", "SEASONAL_NAIVE_7"]
)

comparison_rows = []

for (category, provider), group in paired.groupby(
    ["resource_category", "provider_code"]
):

    persistence_mae = group["PERSISTENCE"].mean()
    seasonal_mae = group["SEASONAL_NAIVE_7"].mean()

    difference = persistence_mae - seasonal_mae

    if abs(difference) < 1e-10:
        winner = "TIE"
    elif difference > 0:
        winner = "SEASONAL_NAIVE_7"
    else:
        winner = "PERSISTENCE"

    comparison_rows.append({
        "resource_category": category,
        "provider_code": provider,
        "common_test_observations": len(group),
        "persistence_paired_MAE": persistence_mae,
        "seasonal_paired_MAE": seasonal_mae,
        "MAE_difference_persistence_minus_seasonal": difference,
        "winner": winner,
    })

comparison = pd.DataFrame(comparison_rows)

comparison_path = OUTPUT_DIR / "nhs_baseline_paired_provider_comparison.csv"
comparison.to_csv(comparison_path, index=False)

win_rows = []

for category, group in comparison.groupby("resource_category"):

    counts = group["winner"].value_counts()

    win_rows.append({
        "resource_category": category,
        "providers_compared": len(group),
        "persistence_wins": counts.get("PERSISTENCE", 0),
        "seasonal_naive_wins": counts.get("SEASONAL_NAIVE_7", 0),
        "ties": counts.get("TIE", 0),
        "common_observations_per_provider_min": group[
            "common_test_observations"
        ].min(),
        "common_observations_per_provider_max": group[
            "common_test_observations"
        ].max(),
    })

wins = pd.DataFrame(win_rows)

wins_path = OUTPUT_DIR / "nhs_baseline_provider_win_counts.csv"
wins.to_csv(wins_path, index=False)

print("\n===== PROVIDER-LEVEL MACRO METRICS =====")
print(macro.round(4).to_string(index=False))

print("\n===== PAIRED PROVIDER COMPARISON =====")
print(wins.to_string(index=False))

print("\n===== NEONATAL PAIRED COVERAGE =====")
print(
    comparison[
        comparison["resource_category"] == "NEONATAL_ICU"
    ]["common_test_observations"]
    .value_counts()
    .to_string()
)

print("\n===== OUTPUT FILES =====")
print("Provider metrics:", provider_path)
print("Macro summary:", macro_path)
print("Paired comparison:", comparison_path)
print("Provider win counts:", wins_path)

print("\n===== PROVIDER-LEVEL EVALUATION COMPLETE =====")
