import pandas as pd
from pathlib import Path

path = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_forecasting_cohort.csv"
)

df = pd.read_csv(path)
df["date"] = pd.to_datetime(df["date"])

print("\n===== INDEPENDENT COHORT VALIDATION =====")

key = ["resource_category", "provider_code", "date"]

print("\n1. Dataset size:", len(df))
print("2. Duplicate keys:", df.duplicated(key).sum())
print("3. Missing occupied targets:", df["occupied_beds"].isna().sum())
print("4. Missing open-bed values:", df["open_beds"].isna().sum())

print("\n5. CATEGORY SPLIT VALIDATION")

for category, group in df.groupby("resource_category"):

    train = group[group["split"] == "TRAIN"]
    test = group[group["split"] == "TEST"]

    train_dates = sorted(train["date"].unique())
    test_dates = sorted(test["date"].unique())

    train_providers = train["provider_code"].nunique()
    test_providers = test["provider_code"].nunique()

    overlap = set(train_dates) & set(test_dates)

    print(f"\n{category}")
    print("Training records:", len(train))
    print("Testing records:", len(test))
    print("Training providers:", train_providers)
    print("Testing providers:", test_providers)
    print("Training date range:", train_dates[0].date(), "to", train_dates[-1].date())
    print("Testing date range:", test_dates[0].date(), "to", test_dates[-1].date())
    print("Train/test date overlap:", len(overlap))
    print("Gap between train and test (days):",
          (test_dates[0] - train_dates[-1]).days - 1)

    assert train_providers == 132
    assert test_providers == 132
    assert len(overlap) == 0
    assert train_dates[-1] < test_dates[0]

print("\n6. PROVIDER-CATEGORY SERIES")
print(
    df[["resource_category", "provider_code"]]
    .drop_duplicates()
    .shape[0]
)

print("\n7. VARIATION CLASSIFICATION")
print(
    df.groupby(["resource_category", "variation_class"])
    ["provider_code"].nunique()
    .to_string()
)

print("\n===== INDEPENDENT VALIDATION COMPLETE =====")
