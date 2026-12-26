import csv
import gc
import math
import time
from array import array
from pathlib import Path
from statistics import median

import lightgbm as lgb
import numpy as np

ROOT = Path(r"D:\ResourceSync")
BASE = ROOT / "datasets" / "processed" / "medicines"

MANIFEST = BASE / "SCMD_complete_84m_research_series.csv"
PANEL = BASE / "SCMD_research_candidates_strict_observations.csv"

MODEL_DIR = ROOT / "ml-service" / "models" / "research_only" / "medicines"
MODEL_PATH = MODEL_DIR / "scmd_pooled_lightgbm_validation.txt"

SERIES_OUT = BASE / "SCMD_lightgbm_validation_series_metrics.csv"
HORIZON_OUT = BASE / "SCMD_lightgbm_validation_horizon_metrics.csv"
SUMMARY_OUT = BASE / "SCMD_lightgbm_validation_summary.txt"

N_SERIES = 92045
N_MONTHS = 84
EXPECTED_ROWS = N_SERIES * N_MONTHS
TRAIN_TARGET_MONTHS = (18, 24, 30, 36, 42, 48, 54)
HORIZON = 12
N_FEATURES = 12

def make_features(history, target_index):
    n = len(history)

    recent3 = history[n - 3:n]
    recent6 = history[n - 6:n]
    recent12 = history[n - 12:n]

    lag1 = history[n - 1]
    lag2 = history[n - 2]
    lag3 = history[n - 3]
    lag6 = history[n - 6]
    lag12 = history[n - 12]

    # target_index 60 means April 2024.
    month = (target_index + 3) % 12
    angle = 2.0 * math.pi * month / 12.0

    return (
        math.log1p(max(0.0, lag1)),
        math.log1p(max(0.0, lag2)),
        math.log1p(max(0.0, lag3)),
        math.log1p(max(0.0, lag6)),
        math.log1p(max(0.0, lag12)),
        math.log1p(max(0.0, sum(recent3) / 3.0)),
        math.log1p(max(0.0, sum(recent6) / 6.0)),
        math.log1p(max(0.0, sum(recent12) / 12.0)),
        math.log1p(max(0.0, max(recent3))),
        math.log1p(max(0.0, max(recent12))),
        math.sin(angle),
        math.cos(angle),
    )

def macro_metrics(rows, prediction_field):
    maes, wapes, mases, biases = [], [], [], []

    for row in rows:
        mae = float(row[prediction_field + "_mae"])
        wape = float(row[prediction_field + "_wape"])
        mase = float(row[prediction_field + "_mase"])
        bias = float(row[prediction_field + "_bias"])

        maes.append(mae)
        biases.append(bias)

        if math.isfinite(wape):
            wapes.append(wape)
        if math.isfinite(mase):
            mases.append(mase)

    return {
        "macro_mae": sum(maes) / len(maes),
        "macro_wape": sum(wapes) / len(wapes),
        "macro_mase": sum(mases) / len(mases),
        "macro_bias": sum(biases) / len(biases),
        "median_mae": median(maes),
        "median_wape": median(wapes),
        "median_mase": median(mases),
    }

started = time.time()

# 1. Load manifest
keys = []
index_by_key = {}

with MANIFEST.open("r", newline="", encoding="utf-8-sig") as f:
    for row in csv.DictReader(f):
        key = (
            row["trust"],
            row["product_code"],
            row["unit_identifier"],
        )
        if key in index_by_key:
            raise RuntimeError(f"Duplicate manifest key: {key}")
        index_by_key[key] = len(keys)
        keys.append(key)

if len(keys) != N_SERIES:
    raise RuntimeError(f"Manifest count mismatch: {len(keys)}")

print(f"Manifest loaded: {len(keys):,} series")

# 2. Allocate immutable actual data.
actual_values = array("d", [float("nan")]) * (N_SERIES * N_MONTHS)
masks = [0] * N_SERIES

# 3. Stream panel.
rows_scanned = 0
matched_rows = 0

with PANEL.open("r", newline="", encoding="utf-8-sig") as f:
    for row in csv.DictReader(f):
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
        year, mon = int(month[:4]), int(month[4:])
        t = (year - 2019) * 12 + mon - 4

        if not 0 <= t < N_MONTHS:
            raise RuntimeError(f"Unexpected month: {month}")

        bit = 1 << t
        if masks[idx] & bit:
            raise RuntimeError(f"Duplicate row for {key} {month}")

        quantity = float(row["TOTAL_QUANITY_IN_VMP_UNIT"])
        if not math.isfinite(quantity) or quantity < 0:
            raise RuntimeError(f"Invalid quantity for {key} {month}")

        actual_values[idx * N_MONTHS + t] = quantity
        masks[idx] |= bit

if rows_scanned != 8_343_436 or matched_rows != EXPECTED_ROWS:
    raise RuntimeError("Source row count verification failed")

full_mask = (1 << N_MONTHS) - 1
if any(mask != full_mask for mask in masks):
    raise RuntimeError("Incomplete source series found")

print("Source panel verified.")

# 4. Build training matrix.
sample_count = N_SERIES * len(TRAIN_TARGET_MONTHS)
X = np.empty((sample_count, N_FEATURES), dtype=np.float32)
y = np.empty(sample_count, dtype=np.float32)

pos = 0
for idx in range(N_SERIES):
    start = idx * N_MONTHS
    history = [actual_values[start + t] for t in range(60)]

    for target_t in TRAIN_TARGET_MONTHS:
        X[pos] = make_features(history[:target_t], target_t)
        y[pos] = math.log1p(history[target_t])
        pos += 1

if pos != sample_count or not np.isfinite(X).all() or not np.isfinite(y).all():
    raise RuntimeError("Invalid training matrix")

print(f"Training rows: {pos:,}")
print(f"Feature count: {N_FEATURES}")
print(f"Matrix size: {X.nbytes / 1024**2:.2f} MB")

# 5. Train.
model = lgb.LGBMRegressor(
    objective="regression",
    n_estimators=300,
    learning_rate=0.05,
    num_leaves=31,
    max_depth=8,
    min_child_samples=100,
    max_bin=127,
    colsample_bytree=0.90,
    subsample=0.80,
    subsample_freq=1,
    reg_alpha=0.1,
    reg_lambda=1.0,
    random_state=42,
    n_jobs=4,
    verbosity=-1,
)

print("Training LightGBM...")
model.fit(X, y)

MODEL_DIR.mkdir(parents=True, exist_ok=True)
model.booster_.save_model(str(MODEL_PATH))
del X, y
gc.collect()

print(f"Research model saved: {MODEL_PATH}")

# 6. Generate recursive predictions without overwriting actuals.
predictions = array("d", [0.0]) * (N_SERIES * HORIZON)

for h in range(HORIZON):
    feature_batch = np.empty((N_SERIES, N_FEATURES), dtype=np.float32)

    for idx in range(N_SERIES):
        start = idx * N_MONTHS
        history = [actual_values[start + t] for t in range(60)]
        if h:
            history.extend(
                predictions[idx * HORIZON + j] for j in range(h)
            )

        feature_batch[idx] = make_features(history, 60 + h)

    predicted_log = model.predict(feature_batch, num_threads=4)
    predicted_values = np.maximum(0.0, np.expm1(predicted_log))

    for idx, value in enumerate(predicted_values):
        predictions[idx * HORIZON + h] = float(value)

    del feature_batch, predicted_log, predicted_values
    gc.collect()

    print(f"Validation horizon: {h + 1}/{HORIZON}")

# 7. Evaluate identical series and horizons.
series_rows = []
horizon_data = {
    ("LIGHTGBM", h): [] for h in range(1, HORIZON + 1)
}
horizon_data.update({
    ("PERSISTENCE", h): [] for h in range(1, HORIZON + 1)
})

wins = {"LIGHTGBM": 0, "PERSISTENCE": 0, "TIE": 0}

for idx, key in enumerate(keys):
    start = idx * N_MONTHS
    actual = [actual_values[start + t] for t in range(60, 72)]
    predicted = [
        predictions[idx * HORIZON + h] for h in range(HORIZON)
    ]
    persistence = [actual_values[start + 59]] * HORIZON

    history = [actual_values[start + t] for t in range(60)]
    scale = sum(
        abs(history[t] - history[t - 1])
        for t in range(1, 60)
    ) / 59.0

    def score(forecast):
        errors = [forecast[h] - actual[h] for h in range(HORIZON)]
        abs_errors = [abs(e) for e in errors]
        mae = sum(abs_errors) / HORIZON
        denominator = sum(abs(v) for v in actual)
        wape = sum(abs_errors) / denominator if denominator else float("nan")
        mase = mae / scale if scale else float("nan")
        bias = sum(errors) / HORIZON
        return mae, wape, mase, bias, errors

    lm = score(predicted)
    pm = score(persistence)

    if lm[0] < pm[0]:
        wins["LIGHTGBM"] += 1
    elif lm[0] > pm[0]:
        wins["PERSISTENCE"] += 1
    else:
        wins["TIE"] += 1

    trust, product, unit = key
    series_rows.append({
        "trust": trust,
        "product_code": product,
        "unit_identifier": unit,
        "lightgbm_mae": lm[0],
        "lightgbm_wape": lm[1],
        "lightgbm_mase": lm[2],
        "lightgbm_bias": lm[3],
        "persistence_mae": pm[0],
        "persistence_wape": pm[1],
        "persistence_mase": pm[2],
        "persistence_bias": pm[3],
        "lightgbm_wins": int(lm[0] < pm[0]),
    })

    for h in range(HORIZON):
        actual_h = actual[h]

        for method, forecast in (
            ("LIGHTGBM", predicted[h]),
            ("PERSISTENCE", persistence[h]),
        ):
            error = forecast - actual_h
            item = horizon_data[(method, h + 1)]
            item.append((
                abs(error),
                abs(error) / abs(actual_h) if actual_h else float("nan"),
                error,
            ))

# 8. Write series metrics.
fields = list(series_rows[0].keys())
with SERIES_OUT.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=fields)
    writer.writeheader()
    writer.writerows(series_rows)

# 9. Write horizon metrics.
horizon_rows = []
for method in ("LIGHTGBM", "PERSISTENCE"):
    for h in range(1, HORIZON + 1):
        records = horizon_data[(method, h)]
        valid_wape = [r[1] for r in records if math.isfinite(r[1])]

        horizon_rows.append({
            "method": method,
            "horizon_month": h,
            "macro_mae": sum(r[0] for r in records) / len(records),
            "macro_wape": (
                sum(valid_wape) / len(valid_wape) if valid_wape else ""
            ),
            "macro_bias": sum(r[2] for r in records) / len(records),
            "series_count": len(records),
        })

with HORIZON_OUT.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=list(horizon_rows[0].keys()))
    writer.writeheader()
    writer.writerows(horizon_rows)

# 10. Summary.
summary = []

for method in ("lightgbm", "persistence"):
    metrics = macro_metrics(series_rows, method)
    summary.append((method, metrics))

lines = [
    "SCMD POOLED LIGHTGBM VALIDATION REPORT",
    "=" * 70,
    f"Series: {N_SERIES:,}",
    f"Training observations: {sample_count:,}",
    "Training period: April 2019 - March 2024",
    "Validation period: April 2024 - March 2025",
    "Forecast: recursive 12-month horizon",
    "Target: monthly quantity issued",
    "Model: pooled LightGBM research candidate",
    "",
]

for method, metrics in summary:
    lines.append(method.upper())
    for name, value in metrics.items():
        lines.append(f"{name}: {value:.6f}")
    lines.append("")

lines += [
    "SERIES-LEVEL COMPARISON",
    f"LightGBM wins: {wins['LIGHTGBM']:,}",
    f"Persistence wins: {wins['PERSISTENCE']:,}",
    f"Ties: {wins['TIE']:,}",
    "",
    "No final test data was used for model selection.",
    "This is research-only and not a production model.",
    f"Elapsed seconds: {time.time() - started:.1f}",
    f"Model: {MODEL_PATH}",
    f"Series metrics: {SERIES_OUT}",
    f"Horizon metrics: {HORIZON_OUT}",
    "RESULT: PASS",
]

SUMMARY_OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
print("\n".join(lines))
print(f"\nSummary saved: {SUMMARY_OUT}")
