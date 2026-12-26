import csv
import math
from collections import defaultdict
from pathlib import Path
from statistics import median

BASE = Path(r"D:\ResourceSync\datasets\processed\medicines")
SERIES_FILE = BASE / "SCMD_baseline_series_metrics.csv"
HORIZON_FILE = BASE / "SCMD_baseline_horizon_metrics.csv"
OUTPUT = BASE / "SCMD_baseline_diagnostic_report.txt"

def read_csv(path):
    with path.open("r", newline="", encoding="utf-8-sig") as f:
        return list(csv.DictReader(f))

series = read_csv(SERIES_FILE)
horizons = read_csv(HORIZON_FILE)

groups = defaultdict(dict)
for row in series:
    groups[(row["split"], row["trust"], row["product_code"],
            row["unit_identifier"])][row["method"]] = row

lines = [
    "SCMD BASELINE DIAGNOSTIC REPORT",
    "=" * 72,
    f"Per-series records: {len(series):,}",
    f"Unique series: {len(groups):,}",
    "",
]

for split in ("VALIDATION", "TEST"):
    wins = {"PERSISTENCE": 0, "SEASONAL_NAIVE": 0, "TIE": 0}
    persistence_wape = []
    seasonal_wape = []
    persistence_mase = []
    seasonal_mase = []
    persistence_bias = []
    seasonal_bias = []
    persistence_mae = []
    seasonal_mae = []
    wape_missing = 0
    mase_missing = 0

    for (row_split, trust, product, unit), methods in groups.items():
        if row_split != split:
            continue

        p = methods["PERSISTENCE"]
        s = methods["SEASONAL_NAIVE"]

        p_mae = float(p["mae"])
        s_mae = float(s["mae"])

        persistence_mae.append(p_mae)
        seasonal_mae.append(s_mae)

        if math.isclose(p_mae, s_mae, rel_tol=1e-12, abs_tol=1e-12):
            wins["TIE"] += 1
        elif p_mae < s_mae:
            wins["PERSISTENCE"] += 1
        else:
            wins["SEASONAL_NAIVE"] += 1

        for row, wapes, mases, biases in (
            (p, persistence_wape, persistence_mase, persistence_bias),
            (s, seasonal_wape, seasonal_mase, seasonal_bias),
        ):
            if row["wape"] != "":
                wapes.append(float(row["wape"]))
            else:
                wape_missing += 1

            if row["mase"] != "":
                mases.append(float(row["mase"]))
            else:
                mase_missing += 1

            biases.append(float(row["bias"]))

    lines += [
        f"{split} — SERIES-LEVEL DIAGNOSTICS",
        "-" * 72,
        f"Persistence MAE wins:       {wins['PERSISTENCE']:,}",
        f"Seasonal naïve MAE wins:    {wins['SEASONAL_NAIVE']:,}",
        f"Exact ties:                 {wins['TIE']:,}",
        f"Persistence median MAE:     {median(persistence_mae):.6f}",
        f"Seasonal naïve median MAE:  {median(seasonal_mae):.6f}",
        f"Persistence median WAPE:    {median(persistence_wape):.6f}" if persistence_wape else "Persistence median WAPE: N/A",
        f"Seasonal median WAPE:       {median(seasonal_wape):.6f}" if seasonal_wape else "Seasonal median WAPE: N/A",
        f"Persistence median MASE:    {median(persistence_mase):.6f}" if persistence_mase else "Persistence median MASE: N/A",
        f"Seasonal median MASE:       {median(seasonal_mase):.6f}" if seasonal_mase else "Seasonal median MASE: N/A",
        f"Persistence median bias:    {median(persistence_bias):.6f}",
        f"Seasonal median bias:       {median(seasonal_bias):.6f}",
        "",
    ]

lines += [
    "HORIZON-LEVEL MACRO METRICS",
    "-" * 72,
    "Split       Method            Horizon    MAE          WAPE         Bias",
]

for row in horizons:
    lines.append(
        f"{row['split']:<11} {row['method']:<17} "
        f"{int(row['horizon_month']):>3}       "
        f"{float(row['macro_mae']):>10.4f} "
        f"{float(row['macro_wape']):>10.4f} "
        f"{float(row['macro_bias']):>12.4f}"
    )

# Compare total validation MAE per series and find large differences.
lines += ["", "VALIDATION ERROR DIFFERENCE DIAGNOSTICS", "-" * 72]

differences = []
for (split, trust, product, unit), methods in groups.items():
    if split != "VALIDATION":
        continue
    p = float(methods["PERSISTENCE"]["mae"])
    s = float(methods["SEASONAL_NAIVE"]["mae"])
    differences.append((p - s, trust, product, unit))

differences.sort()

lines.append("Largest persistence advantages (negative = persistence better):")
for diff, trust, product, unit in differences[:10]:
    lines.append(
        f"Difference={diff:.4f} | Trust={trust} | "
        f"Product={product} | Unit={unit}"
    )

lines.append("")
lines.append("Largest persistence disadvantages (positive = seasonal better):")
for diff, trust, product, unit in differences[-10:]:
    lines.append(
        f"Difference={diff:.4f} | Trust={trust} | "
        f"Product={product} | Unit={unit}"
    )

lines += [
    "",
    "INTERPRETATION NOTES",
    "- Series-level wins compare 12-month MAE within each series.",
    "- Macro WAPE is the average of per-series WAPE values with nonzero actual totals.",
    "- Median metrics show typical series behaviour, not volume-weighted performance.",
    "- These are descriptive diagnostics, not model-selection evidence from the test set.",
    "",
]

OUTPUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
print("\n".join(lines))
print(f"\nReport saved: {OUTPUT}")
