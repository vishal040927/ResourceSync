import pandas as pd
from pathlib import Path

file = Path(
    r"D:\ResourceSync\datasets\processed\nhs_uec_bed_observations.csv"
)

df = pd.read_csv(file)

print("\n===== PROCESSED NHS BED DATASET AUDIT =====")

print("\n1. DATASET DIMENSIONS")
print(f"Rows: {len(df)}")
print(f"Columns: {len(df.columns)}")

print("\n2. COLUMN NAMES")
for column in df.columns:
    print(f"  {column}")

print("\n3. DATA TYPES")
print(df.dtypes.to_string())

print("\n4. FIRST FIVE RECORDS")
print(df.head(5).to_string(index=False))

print("\n5. CATEGORY COUNTS")
if "category" in df.columns:
    print(df["category"].value_counts(dropna=False).to_string())

print("\n6. MISSING VALUES PER COLUMN")
print(df.isna().sum().to_string())

print("\n7. DUPLICATE ROWS")
print(df.duplicated().sum())

print("\n8. SAMPLE PROVIDERS")
for column in ["provider_code", "provider_name"]:
    if column in df.columns:
        print(f"\n{column}:")
        print(df[column].dropna().drop_duplicates().head(10).to_list())

print("\n9. DATE RANGE")
for column in df.columns:
    if "date" in column.lower():
        dates = pd.to_datetime(df[column], errors="coerce")
        print(f"{column}: {dates.min()} to {dates.max()}")

print("\n===== CSV AUDIT COMPLETE =====")
