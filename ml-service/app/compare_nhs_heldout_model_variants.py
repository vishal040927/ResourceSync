from pathlib import Path
import pandas as pd
import numpy as np

ROOT = Path(__file__).resolve().parents[2]

BASE = (
    ROOT / "datasets" / "processed" / "supervised"
    / "provider_heldout_experiment"
)

RESIDUAL = (
    ROOT / "datasets" / "processed" / "supervised"
    / "provider_heldout_residual_experiment"
)

absolute = pd.read_csv(BASE / "provider_heldout_predictions.csv")
residual = pd.read_csv(RESIDUAL / "residual_predictions.csv")

key = [
    "resource_category",
    "provider_code",
    "forecast_origin",
    "target_date",
    "forecast_horizon",
]

df = absolute.merge(
    residual[
        key + [
            "XGBOOST_RESIDUAL_prediction",
            "LIGHTGBM_RESIDUAL_prediction",
        ]
    ],
    on=key,
    validate="one_to_one",
)

models = {
    "ABSOLUTE_XGBOOST": "XGBOOST_prediction",
    "ABSOLUTE_LIGHTGBM": "LIGHTGBM_prediction",
    "RESIDUAL_XGBOOST": "XGBOOST_RESIDUAL_prediction",
    "RESIDUAL_LIGHTGBM": "LIGHTGBM_RESIDUAL_prediction",
}

print("\n===== PROVIDER-LEVEL RESIDUAL MODEL COMPARISON =====")

for category in sorted(df.resource_category.unique()):
    subset = df[df.resource_category == category]

    print(f"\n--- {category} ---")

    rows = []

    for provider, group in subset.groupby("provider_code"):
        actual = group.actual_occupied_beds.to_numpy()
        persistence = group.PERSISTENCE_prediction.to_numpy()

        row = {
            "provider": provider,
            "persistence_MAE": np.mean(
                np.abs(actual - persistence)
            ),
        }

        for name, column in models.items():
            prediction = group[column].to_numpy()
            row[name] = np.mean(np.abs(actual - prediction))

        rows.append(row)

    result = pd.DataFrame(rows)

    for name in models:
        result[f"{name}_difference"] = (
            result[name] - result["persistence_MAE"]
        )

    print("\nProvider count improved vs persistence:")

    for name in models:
        improved = (result[f"{name}_difference"] < -1e-10).sum()
        worsened = (result[f"{name}_difference"] > 1e-10).sum()

        print(
            f"{name}: improved={improved}, worsened={worsened}"
        )

    print("\nLargest residual-model regressions:")

    print(
        result.sort_values(
            "RESIDUAL_XGBOOST_difference",
            ascending=False
        ).head(8).round(3).to_string(index=False)
    )

    print("\nSelected high-occupancy providers:")

    selected = result[
        result.provider.isin(["RRK", "R0A", "R1H"])
    ]

    print(selected.round(3).to_string(index=False))

print("\n===== GENERAL ACUTE HORIZON COMPARISON =====")

general = df[df.resource_category == "GENERAL_ACUTE"]

for horizon, group in general.groupby("forecast_horizon"):
    actual = group.actual_occupied_beds.to_numpy()

    print(f"\nHorizon {horizon}")

    for name, column in models.items():
        prediction = group[column].to_numpy()
        mae = np.mean(np.abs(actual - prediction))

        print(f"{name}: MAE={mae:.4f}")

    persistence = group.PERSISTENCE_prediction.to_numpy()

    print(
        "PERSISTENCE: "
        f"MAE={np.mean(np.abs(actual - persistence)):.4f}"
    )

print("\nCOMPARISON COMPLETE.")
