import pandas as pd
from pathlib import Path

source = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_bed_observations.csv"
)
output = Path(
    r"D:\ResourceSync\datasets\processed\validation_reports"
)
output.mkdir(parents=True, exist_ok=True)

df = pd.read_csv(source)
df["date"] = pd.to_datetime(df["date"])

results = []

for category, category_df in df.groupby("resource_category"):
    source_dates = sorted(category_df["date"].unique())
    expected = len(source_dates)

    for (code, name), group in category_df.groupby(
        ["provider_code", "provider_name"]
    ):
        group = group.sort_values("date")

        observed = (
            (group["open_status"] == "OBSERVED") &
            (group["occupied_status"] == "OBSERVED") &
            group["open_beds"].notna() &
            group["occupied_beds"].notna()
        )

        complete = (
            len(group) == expected and
            group["date"].tolist() == source_dates and
            observed.all()
        )

        if not complete:
            continue

        values = group["occupied_beds"].astype(float)

        results.append({
            "resource_category": category,
            "provider_code": code,
            "provider_name": name,
            "observations": len(values),
            "constant_series": values.nunique() == 1,
            "zero_days": int((values == 0).sum()),
            "unique_occupancy_values": int(values.nunique()),
            "mean_occupancy": values.mean(),
            "std_occupancy": values.std(),
            "min_occupancy": values.min(),
            "max_occupancy": values.max(),
            "first_date": group["date"].iloc[0].date(),
            "last_date": group["date"].iloc[-1].date(),
        })

result = pd.DataFrame(results)

print("\n===== CORRECTED SOURCE-DATE ELIGIBILITY =====")

for category, group in result.groupby("resource_category"):
    print(f"\n{category}")
    print("Complete providers:", len(group))
    print("Available observations per provider:", group["observations"].unique())
    print("Constant series:", group["constant_series"].sum())
    print("Providers with zero days:", (group["zero_days"] > 0).sum())

    if category == "PAEDIATRIC_ICU":
        print("Providers with variable occupancy:", (~group["constant_series"]).sum())

result_path = output / "nhs_uec_corrected_provider_eligibility.csv"
result.to_csv(result_path, index=False)

print("\nSaved:", result_path)
print("\n===== CORRECTED ELIGIBILITY COMPLETE =====")
