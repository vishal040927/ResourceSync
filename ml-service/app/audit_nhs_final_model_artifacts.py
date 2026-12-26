from pathlib import Path
import hashlib
import joblib
import json
import pandas as pd

ROOT = Path(r"D:\ResourceSync")
MODEL_DIR = ROOT / "ml-service" / "models" / "final_candidates"

EXPECTED = {
    "ADULT_CRITICAL_CARE": "LIGHTGBM",
    "GENERAL_ACUTE": "XGBOOST",
    "NEONATAL_ICU": "XGBOOST",
    "PAEDIATRIC_ICU": "LIGHTGBM",
}

EXPECTED_FEATURES = [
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

print("\n===== FINAL MODEL ARTIFACT AUDIT =====")

errors = []
records = []

for category, model_name in EXPECTED.items():

    path = MODEL_DIR / f"{category.lower()}_{model_name.lower()}.joblib"

    print("\n", category, "|", model_name)

    if not path.exists():
        errors.append(f"Missing model: {path}")
        print("MISSING:", path)
        continue

    try:
        artifact = joblib.load(path)
    except Exception as exc:
        errors.append(f"Cannot load {path}: {exc}")
        continue

    required_keys = {
        "model",
        "numeric_features",
        "provider_columns",
        "category",
        "model_name",
    }

    if not required_keys.issubset(artifact):
        errors.append(f"Missing artifact metadata: {path}")

    if artifact.get("category") != category:
        errors.append(f"Category mismatch: {path}")

    if artifact.get("model_name") != model_name:
        errors.append(f"Model name mismatch: {path}")

    if artifact.get("numeric_features") != EXPECTED_FEATURES:
        errors.append(f"Numeric feature schema mismatch: {path}")

    if len(artifact.get("provider_columns", [])) != 132:
        errors.append(f"Unexpected provider feature count: {path}")

    size = path.stat().st_size
    digest = hashlib.sha256(path.read_bytes()).hexdigest()

    records.append({
        "category": category,
        "model": model_name,
        "file": path.name,
        "size_bytes": size,
        "sha256": digest,
        "provider_features": len(artifact.get("provider_columns", [])),
        "numeric_features": len(artifact.get("numeric_features", [])),
    })

    print("File:", path.name)
    print("Size:", size, "bytes")
    print("Numeric features:", len(artifact["numeric_features"]))
    print("Provider features:", len(artifact["provider_columns"]))
    print("SHA256:", digest)

print("\n===== AUDIT RESULT =====")

if errors:
    print("FAILED:", len(errors), "issues")
    for error in errors:
        print("-", error)
    raise SystemExit(1)

report = pd.DataFrame(records)

output = (
    ROOT / "datasets" / "processed" / "supervised"
    / "final_test" / "nhs_final_model_artifact_manifest.csv"
)

report.to_csv(output, index=False)

print("All four final candidate artifacts loaded successfully.")
print("Manifest:", output)
print("\nFINAL MODEL ARTIFACT AUDIT PASSED.")
