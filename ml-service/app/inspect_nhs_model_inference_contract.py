from pathlib import Path
import joblib

MODEL_DIR = Path(r"D:\ResourceSync\ml-service\models\final_candidates")

FILES = [
    "adult_critical_care_lightgbm.joblib",
    "general_acute_xgboost.joblib",
    "neonatal_icu_xgboost.joblib",
    "paediatric_icu_lightgbm.joblib",
]

for filename in FILES:
    path = MODEL_DIR / filename
    artifact = joblib.load(path)

    model = artifact["model"]

    print("\n" + "=" * 70)
    print(filename)
    print("=" * 70)

    print("\nArtifact keys:")
    print(list(artifact.keys()))

    print("\nEstimator class:")
    print(type(model).__module__ + "." + type(model).__name__)

    print("\nExpected feature count:")
    print(getattr(model, "n_features_in_", "Not exposed"))

    print("\nEstimator feature names:")
    names = getattr(model, "feature_names_in_", None)
    if names is None:
        print("Not exposed")
    else:
        print("Count:", len(names))
        print("First 15:", list(names[:15]))

    print("\nNumeric feature names:")
    print(artifact["numeric_features"])

    print("\nProvider feature count:")
    print(len(artifact["provider_columns"]))

    print("\nProvider feature examples:")
    print(artifact["provider_columns"][:10])

    print("\nStored category:")
    print(artifact["category"])

    print("\nStored model name:")
    print(artifact["model_name"])

print("\nMODEL INFERENCE CONTRACT INSPECTION COMPLETE.")
