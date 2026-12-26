import pandas as pd
import numpy as np
from pathlib import Path

source = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_bed_observations.csv"
)

output_dir = Path(
    r"D:\ResourceSync\datasets\processed\validation_reports"
)
output_dir.mkdir(parents=True, exist_ok=True)

df = pd.read_csv(source)
df["date"] = pd.to_datetime(df["date"])

categories = [
    "GENERAL_ACUTE",
    "ADULT_CRITICAL_CARE",
    "PAEDIATRIC_ICU",
    "NEONATAL_ICU",
]

details = []
summaries = []

print("\n===== NHS BED FORECASTING READINESS =====")

for category in categories:
    category_df = df[df["resource_category"] == category].copy()

    category_dates = sorted(category_df["date"].unique())
    expected_dates = pd.date_range(
        category_dates[0],
        category_dates[-1],
        freq="D"
    )

    expected_count = len(expected_dates)

    complete_providers = []

    for (code, name), group in category_df.groupby(
        ["provider_code", "provider_name"]
    ):
        group = group.sort_values("date")

        valid = (
            (group["open_status"] == "OBSERVED") &
            (group["occupied_status"] == "OBSERVED") &
            group["open_beds"].notna() &
            group["occupied_beds"].notna()
        )

        dates_match = (
            len(group) == expected_count and
            group["date"].tolist() == list(expected_dates)
        )

        complete = valid.all() and dates_match

        if not complete:
            continue

        occupied = group["occupied_beds"].astype(float)
        opened = group["open_beds"].astype(float)

        std = occupied.std()
        constant = occupied.nunique() == 1

        details.append({
            "resource_category": category,
            "provider_code": code,
            "provider_name": name,
            "observations": len(group),
            "occupied_mean": occupied.mean(),
            "occupied_std": std,
            "occupied_min": occupied.min(),
            "occupied_max": occupied.max(),
            "occupied_zero_days": (occupied == 0).sum(),
            "occupied_unique_values": occupied.nunique(),
            "constant_occupancy": constant,
            "open_mean": opened.mean(),
            "open_min": opened.min(),
            "open_max": opened.max(),
            "train_start": group["date"].iloc[0].date(),
            "train_end": group["date"].iloc[-29].date(),
            "test_start": group["date"].iloc[-28].date(),
            "test_end": group["date"].iloc[-1].date(),
        })

        complete_providers.append(code)

    result = pd.DataFrame([
        row for row in details
        if row["resource_category"] == category
    ])

    summaries.append({
        "resource_category": category,
        "available_dates": expected_count,
        "complete_providers": len(complete_providers),
        "total_observations": len(result) * expected_count,
        "constant_series": (
            int(result["constant_occupancy"].sum())
            if not result.empty else 0
        ),
        "zero_occupancy_series": (
            int((result["occupied_zero_days"] > 0).sum())
            if not result.empty else 0
        ),
        "average_occupancy_std": (
            result["occupied_std"].mean()
            if not result.empty else np.nan
        ),
    })

    print("\n" + "=" * 65)
    print(category)
    print("=" * 65)
    print(f"Available dates: {expected_count}")
    print(f"Complete providers: {len(complete_providers)}")
    print(f"Constant occupancy series: {summaries[-1]['constant_series']}")
    print(f"Providers with zero-occupancy days: {summaries[-1]['zero_occupancy_series']}")

    if not result.empty:
        print(
            "Average occupancy standard deviation:",
            round(result["occupied_std"].mean(), 3)
        )

summary_df = pd.DataFrame(summaries)
detail_df = pd.DataFrame(details)

summary_path = output_dir / "nhs_uec_forecast_readiness_summary.csv"
detail_path = output_dir / "nhs_uec_forecast_readiness_providers.csv"

summary_df.to_csv(summary_path, index=False)
detail_df.to_csv(detail_path, index=False)

print("\n===== FORECASTING READINESS COMPLETE =====")
print("Summary:", summary_path)
print("Provider detail:", detail_path)

print("\nCHRONOLOGICAL HOLDOUT DESIGN")
print("General acute / Adult critical care / Paediatric ICU:")
print("  Training: first 98 days")
print("  Testing: final 28 days")

print("Neonatal ICU:")
print("  Training: first 91 available days")
print("  Testing: final 28 available days")
