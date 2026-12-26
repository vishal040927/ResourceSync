import pandas as pd
from pathlib import Path

path = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_bed_observations.csv"
)

df = pd.read_csv(path)
key = ["date", "provider_code", "resource_category"]

print("\n===== NHS PROCESSED DATA: DETAILED VALIDATION =====")

print("\n1. RESOURCE CATEGORY COUNTS")
print(df["resource_category"].value_counts(dropna=False).to_string())

print("\n2. OBSERVATION STATUS COUNTS")
for col in ["open_status", "occupied_status", "unavailable_status"]:
    print(f"\n{col}:")
    print(df[col].value_counts(dropna=False).to_string())

print("\n3. NULL COUNTS BY RESOURCE CATEGORY")
print(
    df.groupby("resource_category")[
        ["open_beds", "occupied_beds", "unavailable_beds"]
    ].agg(["count", "size"]).to_string()
)

print("\n4. STATUS COUNTS BY RESOURCE CATEGORY")
for col in ["open_status", "occupied_status", "unavailable_status"]:
    print(f"\n{col}:")
    print(pd.crosstab(
        df["resource_category"],
        df[col],
        dropna=False
    ).to_string())

print("\n5. DUPLICATE PROVIDER-DATE-CATEGORY KEYS")
print(df.duplicated(key).sum())

print("\n6. PROVIDER COUNTS PER CATEGORY")
print(
    df.groupby("resource_category")["provider_code"]
      .nunique()
      .to_string()
)

print("\n7. INVALID OR NEGATIVE NUMERIC VALUES")
for col in ["open_beds", "occupied_beds", "unavailable_beds"]:
    numeric = df[col].dropna()
    print(
        f"{col}: negative={(numeric < 0).sum()}, "
        f"non_integer=((numeric % 1) != 0).sum()"
    )

print("\n8. OCCUPIED GREATER THAN OPEN")
valid = df[["open_beds", "occupied_beds"]].notna().all(axis=1)
print(
    (
        df.loc[valid, "occupied_beds"] >
        df.loc[valid, "open_beds"]
    ).sum()
)

print("\n9. PROVIDERS WITH INCOMPLETE OPEN/OCCUPIED DATA")
incomplete = (
    df.groupby(["resource_category", "provider_code", "provider_name"])
      .agg(
          records=("date", "size"),
          open_nulls=("open_beds", lambda x: x.isna().sum()),
          occupied_nulls=("occupied_beds", lambda x: x.isna().sum())
      )
      .query("open_nulls > 0 or occupied_nulls > 0")
)
print(incomplete.to_string())

print("\n10. DATE COVERAGE PER CATEGORY")
for category, group in df.groupby("resource_category"):
    dates = pd.to_datetime(group["date"], errors="coerce")
    print(
        f"{category}: {dates.nunique()} unique dates, "
        f"{dates.min().date()} to {dates.max().date()}"
    )

print("\n===== DETAILED VALIDATION COMPLETE =====")
