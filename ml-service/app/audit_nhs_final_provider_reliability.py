import pandas as pd
import numpy as np
from pathlib import Path

ROOT = Path(r"D:\ResourceSync")

PREDICTIONS = (
    ROOT / "datasets/processed/supervised/final_test/"
    "nhs_final_test_predictions.csv"
)

COHORT = (
    ROOT / "datasets/processed/"
    "nhs_uec_forecasting_cohort.csv"
)

OUTPUT = (
    ROOT / "datasets/processed/supervised/final_test"
)

SEED = 42
BOOTSTRAPS = 10000

# Candidate choices fixed using VALIDATION MAE only.
SELECTED_MODELS = {
    "ADULT_CRITICAL_CARE": "LIGHTGBM",
    "GENERAL_ACUTE": "XGBOOST",
    "NEONATAL_ICU": "XGBOOST",
    "PAEDIATRIC_ICU": "LIGHTGBM",
}

df = pd.read_csv(PREDICTIONS)
cohort = pd.read_csv(COHORT)

rng = np.random.default_rng(SEED)

print("\n===== FINAL TEST PROVIDER RELIABILITY AUDIT =====")

required = [
    "resource_category",
    "provider_code",
    "actual_occupied_beds",
    "PERSISTENCE_prediction",
    "XGBOOST_prediction",
    "LIGHTGBM_prediction",
]

missing = [c for c in required if c not in df.columns]
if missing:
    raise ValueError(f"Missing prediction columns: {missing}")

provider_rows = []
summary_rows = []

for category, selected_model in SELECTED_MODELS.items():

    subset = df[df["resource_category"] == category].copy()

    candidate_column = f"{selected_model}_prediction"

    if candidate_column not in subset.columns:
        raise ValueError(f"Missing column: {candidate_column}")

    print("\n" + "=" * 65)
    print(category, "| Validation-selected:", selected_model)
    print("=" * 65)

    for provider, group in subset.groupby("provider_code"):

        actual = group["actual_occupied_beds"].to_numpy(float)
        persistence = group["PERSISTENCE_prediction"].to_numpy(float)
        candidate = group[candidate_column].to_numpy(float)

        if not (
            np.isfinite(actual).all()
            and np.isfinite(persistence).all()
            and np.isfinite(candidate).all()
        ):
            raise ValueError(f"Non-finite prediction: {category}/{provider}")

        persistence_mae = np.mean(np.abs(actual - persistence))
        candidate_mae = np.mean(np.abs(actual - candidate))

        # Positive means candidate improved on Persistence.
        improvement = persistence_mae - candidate_mae

        provider_rows.append({
            "resource_category": category,
            "provider_code": provider,
            "selected_model": selected_model,
            "persistence_MAE": persistence_mae,
            "candidate_MAE": candidate_mae,
            "MAE_improvement": improvement,
            "improved": int(improvement > 1e-9),
            "tied": int(abs(improvement) <= 1e-9),
            "worsened": int(improvement < -1e-9),
        })

    provider_frame = pd.DataFrame([
        row for row in provider_rows
        if row["resource_category"] == category
    ])

    improvements = provider_frame["MAE_improvement"].to_numpy()

    wins = int((improvements > 1e-9).sum())
    ties = int((np.abs(improvements) <= 1e-9).sum())
    losses = int((improvements < -1e-9).sum())

    # Bootstrap providers, not individual daily rows.
    # This preserves within-provider dependence.
    bootstrap_means = np.empty(BOOTSTRAPS)

    for b in range(BOOTSTRAPS):
        sample = rng.choice(
            improvements,
            size=len(improvements),
            replace=True,
        )
        bootstrap_means[b] = np.mean(sample)

    ci_low, ci_high = np.percentile(
        bootstrap_means, [2.5, 97.5]
    )

    summary_rows.append({
        "resource_category": category,
        "validation_selected_model": selected_model,
        "providers": len(provider_frame),
        "mean_persistence_MAE": provider_frame["persistence_MAE"].mean(),
        "mean_candidate_MAE": provider_frame["candidate_MAE"].mean(),
        "mean_provider_MAE_improvement": improvements.mean(),
        "median_provider_MAE_improvement": np.median(improvements),
        "providers_improved": wins,
        "providers_tied": ties,
        "providers_worsened": losses,
        "bootstrap_95CI_low": ci_low,
        "bootstrap_95CI_high": ci_high,
    })

    print("Providers:", len(provider_frame))
    print("Improved:", wins)
    print("Tied:", ties)
    print("Worsened:", losses)
    print("Mean provider MAE improvement:", round(improvements.mean(), 6))
    print("Median provider MAE improvement:", round(np.median(improvements), 6))
    print("95% provider bootstrap CI:", round(ci_low, 6), "to", round(ci_high, 6))

provider_metrics = pd.DataFrame(provider_rows)
summary = pd.DataFrame(summary_rows)

# Attach source variability classification.
variation = cohort[
    ["resource_category", "provider_code", "variation_class"]
].drop_duplicates()

provider_metrics = provider_metrics.merge(
    variation,
    on=["resource_category", "provider_code"],
    how="left",
    validate="many_to_one",
)

print("\n===== VARIABILITY-CLASS RESULTS =====")

variation_rows = []

for (category, variation_class), group in provider_metrics.groupby(
    ["resource_category", "variation_class"],
    dropna=False,
):
    variation_rows.append({
        "resource_category": category,
        "variation_class": variation_class,
        "providers": group["provider_code"].nunique(),
        "mean_persistence_MAE": group["persistence_MAE"].mean(),
        "mean_candidate_MAE": group["candidate_MAE"].mean(),
        "mean_MAE_improvement": group["MAE_improvement"].mean(),
        "providers_improved": int((group["MAE_improvement"] > 1e-9).sum()),
        "providers_worsened": int((group["MAE_improvement"] < -1e-9).sum()),
    })

variation_summary = pd.DataFrame(variation_rows)

print(variation_summary.round(5).to_string(index=False))

summary_path = OUTPUT / "nhs_selected_model_provider_reliability.csv"
provider_path = OUTPUT / "nhs_selected_model_provider_metrics.csv"
variation_path = OUTPUT / "nhs_selected_model_variability_metrics.csv"

summary.to_csv(summary_path, index=False)
provider_metrics.to_csv(provider_path, index=False)
variation_summary.to_csv(variation_path, index=False)

print("\n===== CATEGORY SUMMARY =====")
print(summary.round(5).to_string(index=False))

print("\n===== SAVED REPORTS =====")
print(summary_path)
print(provider_path)
print(variation_path)

print("\nPROVIDER RELIABILITY AUDIT COMPLETE.")
