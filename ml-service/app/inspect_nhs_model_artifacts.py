from pathlib import Path
import joblib
import pandas as pd

ROOT = Path(r"D:\ResourceSync")
MODEL_DIR = ROOT / "ml-service/models/final_candidates"

DATASETS = [
    ROOT / "datasets/processed/supervised/nhs_supervised_forecasting_features.csv",
    ROOT / "datasets/processed/supervised/nhs_supervised_forecasting_features_v2.csv",
    ROOT / "datasets/processed/nhs_uec_forecasting_cohort.csv",
]

def inspect_model(obj, indent="  ", depth=0):
    if depth > 3:
        return

    print(indent + "Object type:", type(obj).__name__)

    if isinstance(obj, dict):
        print(indent + "Dictionary keys:", list(obj.keys())[:40])
        for key, value in obj.items():
            if hasattr(value, "predict") or isinstance(value, (dict, list, tuple)):
                print(indent + f"Nested object: {key}")
                inspect_model(value, indent + "  ", depth + 1)
        return

    if isinstance(obj, (list, tuple)):
        print(indent + "Sequence length:", len(obj))
        for i, value in enumerate(obj[:5]):
            inspect_model(value, indent + "  ", depth + 1)
        return

    for attr in ["n_features_in_", "feature_names_in_"]:
        try:
            value = getattr(obj, attr)
            if attr == "feature_names_in_":
                value = list(value)
                print(indent + "Feature count:", len(value))
                print(indent + "First 15 features:", value[:15])
                print(indent + "Last 15 features:", value[-15:])
            else:
                print(indent + attr + ":", value)
        except Exception:
            pass

    try:
        booster = obj.get_booster()
        print(indent + "XGBoost booster features:", booster.num_features())
        print(indent + "XGBoost feature names:", booster.feature_names)
    except Exception:
        pass

    try:
        booster = obj.booster_
        names = booster.feature_name()
        print(indent + "LightGBM feature count:", len(names))
        print(indent + "LightGBM first 15:", names[:15])
        print(indent + "LightGBM last 15:", names[-15:])
    except Exception:
        pass

    try:
        steps = getattr(obj, "steps")
        print(indent + "Pipeline steps:", [name for name, _ in steps])
        for name, step in steps:
            print(indent + "Step:", name)
            inspect_model(step, indent + "  ", depth + 1)
    except Exception:
        pass

print("===== MODEL ARTIFACT INSPECTION =====")

for path in sorted(MODEL_DIR.glob("*.joblib")):
    print("\n---", path.name, "---")
    try:
        model = joblib.load(path)
        inspect_model(model)
    except Exception as exc:
        print("INSPECTION ERROR:", repr(exc))

print("\n===== SUPERVISED DATASET SCHEMAS =====")

for path in DATASETS:
    print("\n---", path.name, "---")
    if not path.exists():
        print("NOT FOUND")
        continue

    df = pd.read_csv(path, nrows=5)
    print("Columns:", len(df.columns))
    print("Column names:", df.columns.tolist())

    for field in ["resource_category", "provider_code", "split", "date"]:
        if field in df.columns:
            print(field, "sample:", df[field].head(5).tolist())

print("\n===== INSPECTION COMPLETE =====")
