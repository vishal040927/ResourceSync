from pathlib import Path
import joblib
import pandas as pd

ROOT = Path(r"D:\ResourceSync")
MODEL_DIR = ROOT / "ml-service/models/final_candidates"
CSV_PATH = ROOT / "datasets/processed/nhs_uec_bed_observations_2526.csv"

SELECTED = {
    "ADULT_CRITICAL_CARE": "adult_critical_care_lightgbm.joblib",
    "GENERAL_ACUTE": "general_acute_xgboost.joblib",
    "NEONATAL_ICU": "neonatal_icu_xgboost.joblib",
    "PAEDIATRIC_ICU": "paediatric_icu_lightgbm.joblib",
}

df = pd.read_csv(CSV_PATH, parse_dates=["date"])

print("===== SELECTED MODEL COHORT AUDIT =====")
print("2025-26 rows:", len(df))
print("Date range:", df["date"].min().date(), "to", df["date"].max().date())

reference_providers = None
all_passed = True

for category, filename in SELECTED.items():
    print(f"\n--- {category} ---")

    artifact = joblib.load(MODEL_DIR / filename)
    model = artifact["model"]
    numeric_features = artifact["numeric_features"]
    provider_columns = artifact["provider_columns"]

    model_providers = {
        name.removeprefix("provider_")
        for name in provider_columns
    }

    category_df = df[df["resource_category"] == category].copy()
    source_providers = set(category_df["provider_code"].astype(str))

    shared = model_providers & source_providers
    model_only = model_providers - source_providers
    source_only = source_providers - model_providers

    print("Model:", artifact.get("model_name"))
    print("Artifact category:", artifact.get("category"))
    print("Model input features:", model.n_features_in_)
    print("Numeric features:", len(numeric_features))
    print("Provider columns:", len(provider_columns))
    print("Model providers:", len(model_providers))
    print("Source providers:", len(source_providers))
    print("Shared providers:", len(shared))
    print("Model providers absent from source:", sorted(model_only))
    print("Source providers outside model:", sorted(source_only))

    if reference_providers is None:
        reference_providers = model_providers
    else:
        print(
            "Provider list matches first selected model:",
            model_providers == reference_providers
        )
        if model_providers != reference_providers:
            all_passed = False

    eligible = category_df[
        category_df["provider_code"].astype(str).isin(model_providers)
    ]

    provider_summary = (
        eligible.groupby("provider_code")
        .agg(
            records=("date", "size"),
            unique_dates=("date", "nunique"),
            observed_occupied=("occupied_beds", "count"),
            observed_open=("open_beds", "count"),
        )
    )

    print("Eligible records:", len(eligible))
    print("Eligible providers:", len(provider_summary))
    print("Providers with 126 unique dates:",
          int((provider_summary["unique_dates"] == 126).sum()))
    print("Providers with fewer than 126 dates:",
          int((provider_summary["unique_dates"] < 126).sum()))
    print("Providers with missing occupied observations:",
          int((provider_summary["observed_occupied"] < 126).sum()))

    incomplete = provider_summary[
        (provider_summary["unique_dates"] != 126)
        | (provider_summary["observed_occupied"] != 126)
    ]

    if not incomplete.empty:
        print("Incomplete provider details:")
        print(incomplete.to_string())

    category_pass = (
        len(model_providers) == 132
        and len(shared) == 132
        and len(model_only) == 0
        and len(provider_summary) == 132
        and (provider_summary["unique_dates"] == 126).all()
        and (provider_summary["observed_occupied"] == 126).all()
    )

    print("CATEGORY COHORT CHECK:", "PASS" if category_pass else "FAIL")

    if not category_pass:
        all_passed = False

print("\n===== CROSS-CATEGORY CHECK =====")
print("Selected models have identical provider lists:",
      all_passed)

print("\n===== FINAL RESULT =====")
print("PROVIDER COHORT AUDIT:", "PASS" if all_passed else "FAIL")

if not all_passed:
    raise SystemExit(1)
