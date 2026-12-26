import csv
import math
from array import array
from pathlib import Path

ROOT = Path(r"D:\ResourceSync")
BASE = ROOT / "datasets" / "processed" / "medicines"

MANIFEST = BASE / "SCMD_complete_84m_research_series.csv"
PANEL = BASE / "SCMD_research_candidates_strict_observations.csv"

OUT_SERIES = BASE / "SCMD_baseline_series_metrics.csv"
OUT_HORIZON = BASE / "SCMD_baseline_horizon_metrics.csv"
OUT_SUMMARY = BASE / "SCMD_baseline_benchmark_summary.txt"

N_MONTHS = 84
EXPECTED_SERIES = 92045
EXPECTED_ROWS = EXPECTED_SERIES * N_MONTHS
FULL_MASK = (1 << N_MONTHS) - 1

# ---------------------------------------------------------
# 1. Load the selected series manifest
# ---------------------------------------------------------

series_keys = []
series_names = []
index_by_key = {}

with MANIFEST.open("r", newline="", encoding="utf-8-sig") as f:
    reader = csv.DictReader(f)

    for row in reader:
        key = (
            row["trust"],
            row["product_code"],
            row["unit_identifier"],
        )

        if key in index_by_key:
            raise RuntimeError(f"Duplicate manifest series: {key}")

        index_by_key[key] = len(series_keys)
        series_keys.append(key)
        series_names.append((row["product_name"], row["unit_name"]))

if len(series_keys) != EXPECTED_SERIES:
    raise RuntimeError(f"Unexpected series count: {len(series_keys)}")

print(f"Manifest loaded: {len(series_keys):,} series")

# ---------------------------------------------------------
# 2. Allocate compact numeric storage
# ---------------------------------------------------------

total_cells = EXPECTED_SERIES * N_MONTHS
values = array("d", [float("nan")]) * total_cells
masks = [0] * EXPECTED_SERIES

# ---------------------------------------------------------
# 3. Stream the observation panel
# ---------------------------------------------------------

rows_scanned = 0
matched_rows = 0
duplicate_rows = 0
invalid_rows = 0
unexpected_months = 0
negative_rows = 0

with PANEL.open("r", newline="", encoding="utf-8-sig") as f:
    reader = csv.DictReader(f)

    for row in reader:
        rows_scanned += 1

        key = (
            row["ODS_CODE"],
            row["VMP_SNOMED_CODE"],
            row["UNIT_OF_MEASURE_IDENTIFIER"],
        )

        idx = index_by_key.get(key)

        if idx is None:
            continue

        matched_rows += 1

        month = row["YEAR_MONTH"]

        if len(month) != 6 or not month.isdigit():
            unexpected_months += 1
            continue

        year = int(month[:4])
        mon = int(month[4:])
        month_idx = (year - 2019) * 12 + mon - 4

        if not 0 <= month_idx < N_MONTHS:
            unexpected_months += 1
            continue

        bit = 1 << month_idx

        if masks[idx] & bit:
            duplicate_rows += 1
            continue

        try:
            quantity = float(row["TOTAL_QUANITY_IN_VMP_UNIT"])
            if not math.isfinite(quantity):
                invalid_rows += 1
                continue
            if quantity < 0:
                negative_rows += 1
                continue
        except (TypeError, ValueError):
            invalid_rows += 1
            continue

        values[idx * N_MONTHS + month_idx] = quantity
        masks[idx] |= bit

        if matched_rows % 1_000_000 == 0:
            print(f"Matched rows processed: {matched_rows:,}")

# ---------------------------------------------------------
# 4. Strict integrity checks
# ---------------------------------------------------------

complete_series = sum(mask == FULL_MASK for mask in masks)

if rows_scanned != 8_343_436:
    raise RuntimeError(f"Unexpected panel row count: {rows_scanned}")

if matched_rows != EXPECTED_ROWS:
    raise RuntimeError(f"Unexpected matched row count: {matched_rows}")

if complete_series != EXPECTED_SERIES:
    raise RuntimeError(f"Incomplete series found: {complete_series}")

if duplicate_rows or invalid_rows or unexpected_months or negative_rows:
    raise RuntimeError(
        "Panel integrity failure: "
        f"duplicates={duplicate_rows}, invalid={invalid_rows}, "
        f"unexpected_months={unexpected_months}, negatives={negative_rows}"
    )

print("Panel loaded and integrity checks passed.")

# ---------------------------------------------------------
# 5. Define baseline forecast methods and metrics
# ---------------------------------------------------------

methods = ("PERSISTENCE", "SEASONAL_NAIVE")
splits = {
    "VALIDATION": (60, 72),
    "TEST": (72, 84),
}

series_output = []

# Aggregate macro metrics by split, method and horizon.
aggregate = {}

def add_metric(key, mae, wape, mase, bias):
    item = aggregate.setdefault(
        key,
        {
            "mae_sum": 0.0, "mae_n": 0,
            "wape_sum": 0.0, "wape_n": 0,
            "mase_sum": 0.0, "mase_n": 0,
            "bias_sum": 0.0, "bias_n": 0,
        },
    )

    if math.isfinite(mae):
        item["mae_sum"] += mae
        item["mae_n"] += 1

    if math.isfinite(wape):
        item["wape_sum"] += wape
        item["wape_n"] += 1

    if math.isfinite(mase):
        item["mase_sum"] += mase
        item["mase_n"] += 1

    if math.isfinite(bias):
        item["bias_sum"] += bias
        item["bias_n"] += 1

def mean_or_blank(total, count):
    return total / count if count else ""

for idx, key in enumerate(series_keys):
    start = idx * N_MONTHS
    y = values[start:start + N_MONTHS]

    if any(not math.isfinite(v) for v in y):
        raise RuntimeError(f"Missing value found for series {key}")

    trust, product_code, unit_id = key
    product_name, unit_name = series_names[idx]

    for split, (origin, end) in splits.items():

        actual = y[origin:end]
        horizon = len(actual)

        # Scale based only on history available at the forecast origin.
        history = y[:origin]
        scale = sum(
            abs(history[i] - history[i - 1])
            for i in range(1, len(history))
        ) / (len(history) - 1)

        forecasts = {
            "PERSISTENCE": [history[-1]] * horizon,
            "SEASONAL_NAIVE": y[origin - 12:origin],
        }

        for method in methods:
            predicted = forecasts[method]

            errors = [
                predicted[i] - actual[i]
                for i in range(horizon)
            ]

            absolute_errors = [abs(e) for e in errors]

            mae = sum(absolute_errors) / horizon
            actual_total = sum(abs(v) for v in actual)
            error_total = sum(absolute_errors)

            wape = (
                error_total / actual_total
                if actual_total > 0 else float("nan")
            )

            mase = (
                mae / scale
                if scale > 0 else float("nan")
            )

            bias = sum(errors) / horizon

            series_output.append({
                "split": split,
                "method": method,
                "trust": trust,
                "product_code": product_code,
                "product_name": product_name,
                "unit_identifier": unit_id,
                "unit_name": unit_name,
                "origin_month": (
                    "202403" if split == "VALIDATION" else "202503"
                ),
                "horizon_months": horizon,
                "mae": mae,
                "wape": wape if math.isfinite(wape) else "",
                "mase": mase if math.isfinite(mase) else "",
                "bias": bias,
            })

            add_metric((split, method, "ALL"), mae, wape, mase, bias)

            for h in range(horizon):
                horizon_mae = abs(errors[h])
                horizon_wape = (
                    horizon_mae / abs(actual[h])
                    if actual[h] != 0 else float("nan")
                )

                add_metric(
                    (split, method, h + 1),
                    horizon_mae,
                    horizon_wape,
                    float("nan"),
                    errors[h],
                )

    if (idx + 1) % 10000 == 0:
        print(f"Series benchmarked: {idx + 1:,}/{EXPECTED_SERIES:,}")

# ---------------------------------------------------------
# 6. Write per-series metrics
# ---------------------------------------------------------

series_fields = [
    "split", "method", "trust", "product_code", "product_name",
    "unit_identifier", "unit_name", "origin_month",
    "horizon_months", "mae", "wape", "mase", "bias",
]

with OUT_SERIES.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=series_fields)
    writer.writeheader()
    writer.writerows(series_output)

# ---------------------------------------------------------
# 7. Write horizon-level macro metrics
# ---------------------------------------------------------

horizon_rows = []

for split in splits:
    for method in methods:
        for h in range(1, 13):
            item = aggregate[(split, method, h)]

            horizon_rows.append({
                "split": split,
                "method": method,
                "horizon_month": h,
                "macro_mae": mean_or_blank(
                    item["mae_sum"], item["mae_n"]
                ),
                "macro_wape": mean_or_blank(
                    item["wape_sum"], item["wape_n"]
                ),
                "macro_bias": mean_or_blank(
                    item["bias_sum"], item["bias_n"]
                ),
                "series_count_mae": item["mae_n"],
                "series_count_wape": item["wape_n"],
            })

with OUT_HORIZON.open("w", newline="", encoding="utf-8") as f:
    fields = list(horizon_rows[0].keys())
    writer = csv.DictWriter(f, fieldnames=fields)
    writer.writeheader()
    writer.writerows(horizon_rows)

# ---------------------------------------------------------
# 8. Write summary
# ---------------------------------------------------------

lines = [
    "SCMD BASELINE BENCHMARK SUMMARY",
    "=" * 70,
    f"Series evaluated: {EXPECTED_SERIES:,}",
    f"Observations per series: {N_MONTHS}",
    "Training history: 201904-202403 (60 months)",
    "Validation:       202404-202503 (12 months)",
    "Final test:       202504-202603 (12 months)",
    "",
    "METRICS ARE MACRO-AVERAGES ACROSS TRUST-PRODUCT-UNIT SERIES.",
    "Different product units are not added together.",
    "",
]

for split in splits:
    lines.append(f"{split} RESULTS")
    lines.append("-" * 70)

    for method in methods:
        item = aggregate[(split, method, "ALL")]

        mae = mean_or_blank(item["mae_sum"], item["mae_n"])
        wape = mean_or_blank(item["wape_sum"], item["wape_n"])
        mase = mean_or_blank(item["mase_sum"], item["mase_n"])
        bias = mean_or_blank(item["bias_sum"], item["bias_n"])

        lines.append(
            f"{method}: "
            f"Macro MAE={mae:.6f}; "
            f"Macro WAPE={wape:.6f}; "
            f"Macro MASE={mase:.6f}; "
            f"Macro Bias={bias:.6f}"
        )

    lines.append("")

lines += [
    "INTEGRITY",
    f"Panel rows scanned: {rows_scanned:,}",
    f"Selected observations: {matched_rows:,}",
    f"Complete series: {complete_series:,}",
    f"Duplicates: {duplicate_rows}",
    f"Invalid quantities: {invalid_rows}",
    f"Negative quantities: {negative_rows}",
    f"Unexpected months: {unexpected_months}",
    "",
    "Validation results are for baseline comparison.",
    "Test results are final holdout evidence and must not be used",
    "to select or tune models.",
    "",
    f"Per-series metrics: {OUT_SERIES}",
    f"Horizon metrics: {OUT_HORIZON}",
    "RESULT: PASS",
]

OUT_SUMMARY.write_text("\n".join(lines) + "\n", encoding="utf-8")
print("\n".join(lines))
print(f"\nSummary saved: {OUT_SUMMARY}")
