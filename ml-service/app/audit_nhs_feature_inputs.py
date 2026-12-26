import pandas as pd
from pathlib import Path

path = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_forecasting_cohort.csv"
)

df = pd.read_csv(path)
df["date"] = pd.to_datetime(df["date"])

print("\n===== FEATURE ENGINEERING INPUT AUDIT =====")

print("\nCOLUMNS AND DATA TYPES")
print(df.dtypes.to_string())

print("\nSAMPLE ROWS")
print(df.head(5).to_string(index=False))

print("\nRESOURCE CATEGORY DATE COVERAGE")

for category, group in df.groupby("resource_category"):

    dates = sorted(group["date"].unique())

    print(f"\n{category}")
    print("First date:", dates[0])
    print("Last date:", dates[-1])
    print("Available dates:", len(dates))
    print("Calendar days:", (dates[-1] - dates[0]).days + 1)
    print("Missing calendar days:",
          (dates[-1] - dates[0]).days + 1 - len(dates))

print("\nSTATUS AND MISSINGNESS")

for column in [
    "open_status",
    "occupied_status",
    "unavailable_status"
]:
    if column in df.columns:
        print(f"\n{column}")
        print(df[column].value_counts(dropna=False).to_string())

print("\n===== FEATURE INPUT AUDIT COMPLETE =====")
