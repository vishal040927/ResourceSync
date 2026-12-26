from pathlib import Path
import pandas as pd
import numpy as np

ROOT = Path(__file__).resolve().parents[2]

feature_path = (
    ROOT / "datasets" / "processed" / "supervised"
    / "nhs_supervised_forecasting_features_v2.csv"
)

prediction_path = (
    ROOT / "datasets" / "processed" / "supervised"
    / "provider_heldout_experiment"
    / "provider_heldout_predictions.csv"
)

manifest_path = (
    ROOT / "datasets" / "processed" / "supervised"
    / "provider_heldout_experiment"
    / "provider_split_manifest.csv"
)

features = pd.read_csv(feature_path)
predictions = pd.read_csv(prediction_path)
manifest = pd.read_csv(manifest_path)

print("\n===== SELECTED PROVIDER SPLIT MEMBERSHIP =====")

selected = ["RRK", "R0A", "R1H"]

print(
    manifest[manifest.provider_code.isin(selected)]
    .sort_values("provider_code")
    .to_string(index=False)
)

print("\n===== GENERAL ACUTE TRAINING TARGET DISTRIBUTION =====")

train = features[
    (features.resource_category == "GENERAL_ACUTE")
    & (features.split == "TRAIN")
    & (features.provider_code.isin(
        manifest.loc[
            manifest.provider_group == "TRAINING",
            "provider_code"
        ]
    ))
].copy()

print(
    train["actual_occupied_beds"]
    .describe(percentiles=[
        .50, .75, .90, .95, .99, .995
    ])
    .round(2)
    .to_string()
)

print("\n===== TRAINING ROW COUNTS BY OCCUPANCY BAND =====")

bins = [-np.inf, 250, 500, 750, 1000, 1250, 1500,
        1750, 2000, 2250, 2500, np.inf]

labels = [
    "<=250", "251-500", "501-750", "751-1000",
    "1001-1250", "1251-1500", "1501-1750",
    "1751-2000", "2001-2250", "2251-2500", ">2500"
]

train["occupancy_band"] = pd.cut(
    train["actual_occupied_beds"],
    bins=bins,
    labels=labels
)

print(
    train.groupby(
        "occupancy_band", observed=False
    ).size().to_string()
)

print("\n===== HELD-OUT PROVIDER FEATURE AND PREDICTION DETAIL =====")

for provider in selected:
    group = predictions[
        (predictions.resource_category == "GENERAL_ACUTE")
        & (predictions.provider_code == provider)
    ].copy()

    if group.empty:
        continue

    print(f"\n--- PROVIDER {provider} ---")

    print(
        group.groupby("forecast_horizon").agg(
            actual=("actual_occupied_beds", "mean"),
            last_observed=("last_observed_occupancy", "mean"),
            persistence=("PERSISTENCE_prediction", "mean"),
            xgboost=("XGBOOST_prediction", "mean"),
            lightgbm=("LIGHTGBM_prediction", "mean"),
        ).round(2).to_string()
    )

print("\n===== TRAINING PROVIDER HIGH-OCCUPANCY COVERAGE =====")

provider_stats = train.groupby("provider_code").agg(
    rows=("actual_occupied_beds", "size"),
    mean_occupancy=("actual_occupied_beds", "mean"),
    max_occupancy=("actual_occupied_beds", "max"),
    mean_open_beds=("last_observed_open_beds", "mean"),
).reset_index()

print(
    provider_stats.sort_values(
        "mean_occupancy", ascending=False
    ).head(15).round(2).to_string(index=False)
)

print("\nINSPECTION COMPLETE.")
