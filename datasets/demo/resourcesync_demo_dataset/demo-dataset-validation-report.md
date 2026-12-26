# ResourceSync — Offline Demo Dataset Correction & Revalidation Report

**Workspace:** `D:\ResourceSync`
**Demo Directory:** `D:\ResourceSync\datasets\demo\resourcesync_demo_dataset\`
**Revision:** `offline-corrected-2026-12-25`
**Date:** 25 December 2026
**Validator:** [`validate_demo_dataset.py`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/validate_demo_dataset.py) (Python standard library only, read-only, zero DB/network)
**Classification:** **`ILLUSTRATIVE_SYNTHETIC_DEMO`** · **Provenance:** **`CONFIRMED_SYNTHETIC`** · **Quarantined:** **`true`**
**Site:** **`DEMO-SITE-001`** *(fictional; not a real hospital)* · **Source Reference:** **`DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD`**
**Pre-Correction Historical Report:** [`docs/demo-dataset-validation-report.md`](file:///D:/ResourceSync/docs/demo-dataset-validation-report.md) *(left untouched as baseline record)*
**Current Overall Status:** **`PASS_WITH_WARNINGS` (`0` errors, `4` transparent unresolved-limitation/quirk warnings)**
**Validator Runs:** **`EXIT1=0`, `EXIT2=0`, `DETERMINISTIC=True`**
**Phase 7 Production Template Compatibility:** **`0/5` compatible as-is (`DO NOT UPLOAD` to `GENUINE_HOSPITAL` workflow)**

> [!CAUTION]
> These files remain **fictional synthetic demonstration data** (`DEMO-SITE-001`, `2025-01-01`–`2025-06-29`, `180` calendar days). They must **never** be uploaded to `resourcesync_db`, mapped to quarantined `ICU-BED-001`, counted toward genuine-hospital readiness (`0 / 90`), or used to train, fine-tune, recalibrate, or evaluate frozen NHS research models.

---

## 1. Before-and-After Summary

| Check / Metric | Before Correction (`docs/demo-dataset-validation-report.md`) | After Correction (`offline-corrected-2026-12-25`) | Notes |
|---|---|---|---|
| Validator exit codes (2 runs) | `EXIT1=1`, `EXIT2=1`, `DETERMINISTIC=True` | **`EXIT1=0`, `EXIT2=0`, `DETERMINISTIC=True`** | Zero errors; identical JSON stdout across both runs |
| Overall status | `FAIL` (`24` errors, `5` warnings) | **`PASS_WITH_WARNINGS` (`0` errors, `4` warnings)** | All `4` warnings are honest, unsuppressed limitations/quirks |
| `04` `DEMO-MED-CEF-1G` demand equation | `696/720` PASS, **`24` FAIL** (`1,386` missing unmet vials) | **`720/720` PASS (`0` FAIL)** | Set `unmet_demand = recorded_demand - dispensed_or_issued_quantity`; stock/replenishment untouched |
| `02` `availability_status` consistency | `1` warning (`row 510`, `AVAILABLE` with `available=0`); `540` `AVAILABLE` | **`540/540` PASS (`0` FAIL)** | `1` `UNAVAILABLE` (`2025-05-29` `DEMO-NEONATAL-ICU-001`), `539` `PARTIALLY_AVAILABLE` per `ResourceDailySnapshotService.calculateAvailabilityStatus` |
| `02` `data_reliability` | `540` `ILLUSTRATIVE_ONLY` (invalid enum warning) | **`540` `UNKNOWN`** (`0` errors, `0` `CONFIRMED`) | Valid Phase 7 enum; keeps synthetic provenance in its own fields |
| `03` `DEMO-OXY-LMO-001` unit | `litres` (warning) | **`litres_lmo`** (`1:1` exact identity relabel) | No conversion factor invented; illustrative `950,000` L scale warning kept |
| `03` `DEMO-OXY-CYL-001` unit | `litres` (warning) | **`litres`** *(retained — unresolved)* | Cylinder size/capacity absent; **no conversion factor to `cylinders` invented** |
| `03` `DEMO-OXY-PSA-001` model | Stock tank (`Nm3`, `142` zero-closing days) | **`Nm3` source values retained** *(unresolved)* | Validator evaluates PSA separately from `CYL`/`LMO`; **no flow/uptime values invented** |
| `01`/`04`/`05` `DEMO-MED-SALB-2.5` unit | `nebules` (not in Phase 7 enum) | **`units`** (`1:1` discrete relabel) | `1` single-dose 2.5 mg nebule = `1` unit; original unit & name preserved; no volume/mass factor invented |
| `README_DEMO_ONLY.md` batch-date claim | Incorrectly stated legacy bed CSV uses a single batch date | **Corrected** | Both `BED_SNAPSHOT_V1` and `BED_SNAPSHOT_V2` require per-row `snapshotDate` (`yyyy-MM-dd`) |
| Production CSV compatibility | `0/5` incompatible as-is | **`0/5` incompatible as-is** | Demo schemas intentionally preserved — never disguised as production templates |
| Provenance & quarantine | `1,814/1,814` labelled & quarantined | **`1,814/1,814` labelled & quarantined** | `ILLUSTRATIVE_SYNTHETIC_DEMO`, `CONFIRMED_SYNTHETIC`, `quarantined=true`, `DEMO-SITE-001`, `DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD` |

---

## 2. Updated File Inventory & SHA-256

All five CSV files retain their original filenames, UTF-8 with BOM (`utf-8-sig`), `CRLF` line endings, comma delimiters, and exact row counts (`1,814` total).

| File | Rows | Bytes (After) | SHA-256 (Before → After) | Changes Made |
|---|---:|---:|---|---|
| [`01_resource_register_demo.csv`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/01_resource_register_demo.csv) | 10 | 2,362 | `F58B71EF...346B` → `4C8E03AC45710DD2718804A9B050A87F3D907EE9ED44C6E58C2B7161520C236C` | `4` rows updated: `LMO` `unit=litres_lmo`, `SALB-2.5` `unit=units`, explicit `measurement_definition` notes for `CYL`, `LMO`, `PSA`, and `SALB-2.5`. |
| [`02_beds_daily_demo.csv`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/02_beds_daily_demo.csv) | 540 | 88,336 | `6A96BEC0...8AEC` → `BC5D080534DC59AA18BC0EFA403CBF3B88EF5A312832C163C09314FBCFA59BB5` | `availability_status`: `1` `UNAVAILABLE`, `539` `PARTIALLY_AVAILABLE`; `data_reliability`: `540` `ILLUSTRATIVE_ONLY` → `UNKNOWN`. |
| [`03_oxygen_daily_demo.csv`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/03_oxygen_daily_demo.csv) | 540 | 83,664 | `17D1659D...E68E` → `076004E624D8B7C4FAC8F56FA359EB5F900C9C7487CCBD4D366EE62C56F83742` | `180` `DEMO-OXY-LMO-001` rows relabelled `litres` → `litres_lmo`. All numeric values untouched. |
| [`04_medicine_daily_demo.csv`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/04_medicine_daily_demo.csv) | 720 | 126,647 | `9602A125...6B1C` → `F6926155D15D67C766A7BA1988E27607EEBD1DC7BF6C22B8AAC51FE7ED1D16D7` | `24` `DEMO-MED-CEF-1G` rows set `unmet_demand = recorded_demand - dispensed_or_issued_quantity` (`+1,386` vials); `180` `DEMO-MED-SALB-2.5` rows relabelled `nebules` → `units`. |
| [`05_medicine_batch_register_demo.csv`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/05_medicine_batch_register_demo.csv) | 4 | 1,077 | `02FDFF75...C389` → `10E8AA76A0EF15850690AE3EFFF4E83915518C92579A1EBEC58C103F1199EC9E` | `1` `DEMO-MED-SALB-2.5` row relabelled `nebules` → `units` to match `01` and `04`. |
| [`dataset_manifest.json`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/dataset_manifest.json) | — | — | `34FBA142...8981` → `B7D90AA7A1B425C037E39AA20B17FF3038BC6D02B5A0BF37A51391B8E4C5C875` | All `8` original keys preserved identically; added `revision`, provenance metadata, `unit_relabels`, and `unresolved_limitations`. |
| [`README_DEMO_ONLY.md`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/README_DEMO_ONLY.md) | — | — | Updated | Corrected per-row `snapshotDate` statement; documented all relabels, oxygen semantics, and unresolved limitations. |
| [`validate_demo_dataset.py`](file:///D:/ResourceSync/datasets/demo/resourcesync_demo_dataset/validate_demo_dataset.py) | — | — | Updated | Added strict bed availability check, strict `data_reliability` enum/no-`CONFIRMED` check, asset-specific oxygen evaluation, intentional vs. unexpected null reporting, and `0/5` template boundary output. |

*(All 5 CSV byte sizes and SHA-256 values are taken verbatim from validator JSON output; exact row counts are `10`, `540`, `540`, `720`, `4`.)*

---

## 3. Detailed Corrections & Arithmetic Verification

### 3.1 `01_resource_register_demo.csv` (`10` rows)
- **Intentional vs. unexpected nulls:** `7` intentional blank `capacity` values (for `3` oxygen and `4` medicine resources); **`0` unexpected nulls** across all columns.
- **Keys, site, provenance:** `0` duplicates; `10/10` `DEMO-SITE-001`, `ILLUSTRATIVE_SYNTHETIC_DEMO`, `CONFIRMED_SYNTHETIC`, `quarantined=true`.
- **Unit relabels documented (no invented conversion factors):**
  - `DEMO-OXY-LMO-001`: `litres` → `litres_lmo` (`1:1` exact identity relabel).
  - `DEMO-MED-SALB-2.5`: `nebules` → `units` (`1` single-dose 2.5 mg nebule = `1` discrete unit; `"Salbutamol 2.5 mg nebule"` and `SALBUTAMOL_2_5MG_NEBULE` retained intact).

### 3.2 `02_beds_daily_demo.csv` (`540` rows)
- **Nulls, duplicates, FKs, dates:** `0` intentional nulls, `0` unexpected nulls, `0` duplicates, `0` FK errors, `180/180` calendar days per bed resource (`0` missing).
- **Capacity arithmetic (`total = available + in_use + unavailable`):** **`540/540` PASS**. Register capacity match: **`540/540` PASS**. Non-integer rows: **`0`**.
- **Availability status (matched strictly to backend `ResourceDailySnapshotService.calculateAvailabilityStatus`):**
  - `UNAVAILABLE` (`available == 0`): **`1` row** (`2025-05-29`, `NICU`, `DEMO-NEONATAL-ICU-001`: `12 = 0 + 10 + 2`).
  - `PARTIALLY_AVAILABLE` (`0 < available < total`): **`539` rows** (`available` ranges: `16–44` GEN, `4–15` ICU, `1–4` NICU).
  - `AVAILABLE` (`available == total`): **`0` rows**.
  - Validator check: **`540/540` PASS (`0` failures)**.
- **Reliability vs. provenance:** `data_reliability` = **`UNKNOWN`** (`540/540`, valid Phase 7 enum, zero synthetic rows marked `CONFIRMED`), while provenance stays `ILLUSTRATIVE_SYNTHETIC_DEMO` / `CONFIRMED_SYNTHETIC` / `quarantined=true` / `DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD`.

### 3.3 `03_oxygen_daily_demo.csv` (`540` rows — Asset-Specific Validation, Zero Cross-Unit Summing)
- **Nulls, duplicates, FKs, dates:** `0` intentional/unexpected nulls, `0` duplicates, `0` FK errors, `0` register-unit errors, `180/180` days per asset. `units_never_summed_across_assets: true`.
- **Stock-bearing assets (`DEMO-OXY-CYL-001` & `DEMO-OXY-LMO-001`, `360` rows):**
  - Stock balance (`opening + replenishment - consumption = closing`): **`360/360` PASS (`0` FAIL)**.
  - Demand equation (`consumption + unmet = recorded_demand`): **`360/360` PASS (`0` FAIL)**.
  - Continuity (`prev.closing == curr.opening`): **`358/358` PASS (`0` FAIL)**.
- **Flow-based asset (`DEMO-OXY-PSA-001`, `180` rows — evaluated separately):**
  - Demand equation (`actual_consumption + unmet_demand = recorded_demand`): **`180/180` PASS (`0` FAIL)**.
  - Legacy source tank diagnostics *(explicitly not counted as valid flow-based PSA observations)*: balance `180/180`, continuity `179/179`, **`142` zero-closing days** (`2025-02-08`–`2025-06-29`).
- **Unresolved oxygen limitations (intentionally NOT fabricated per task rule):**
  - `DEMO-OXY-CYL-001` (`CYL`, **`litres`**): cylinder size/capacity is not specified in the source scenario; converting `180,000` L / `619–882` L/day into integer `cylinders` would require an arbitrary invented cylinder size and rounding. Also retains `8–9` L `unmet_demand` on `2025-04-03`–`2025-04-06` while `opening_stock > 181,000` L (source generator quirk).
  - `DEMO-OXY-PSA-001` (`PSA`, **`Nm3`**): source CSV models a PSA generator as a depleting fixed stock tank (`1,600 → 0 Nm3`) and lacks `flow_unit`, `avg_flow_rate`, `peak_flow_rate`, and `uptime_hours`. No flow or uptime figures were invented.
  - `DEMO-OXY-LMO-001` (`LMO`, **`litres_lmo`**): relabelled `1:1` accurately; `950,000` L opening stock noted as illustrative synthetic scale rather than typical hospital VIE capacity.

### 3.4 `04_medicine_daily_demo.csv` (`720` rows)
- **Nulls, duplicates, FKs, dates, SKU separation:** `0` intentional/unexpected nulls, `0` duplicates, `0` FK errors, `0` unit errors, `0` non-integer rows, `0` aggregate hits, `180/180` days per SKU.
- **Stock balance (`opening + replenishment - issued - writeoff = closing`):** **`720/720` PASS (`0` FAIL)**.
- **Demand equation (`issued + unmet = recorded_demand`):** **`720/720` PASS (`0` FAIL)** — all `24` `DEMO-MED-CEF-1G` rows corrected (`2025-04-08`–`2025-04-29`, `2025-05-29`, `2025-06-28`), restoring `1,386` vials of unmet demand (total `DEMO-MED-CEF-1G` unmet demand = **`1,578` vials across `28` stockout days**, matching `zero_closing_days = 28`). Opening stock (`2,400`), replenishment (`9,000`), issued (`9,653`), write-off (`0`), and closing stock (`1,747`) were **not altered**.
- **Continuity:** **`716/716` PASS (`0` FAIL)**.
- **Permitted Phase 7 units check:** **`4/4` SKUs pass** (`tablets`, `vials`, `vials`, `units` — `DEMO-MED-SALB-2.5` relabelled `1:1` from `nebules`).

### 3.5 `05_medicine_batch_register_demo.csv` (`4` rows)
- **Nulls, duplicates, FKs, date order, units:** `0` intentional/unexpected nulls, `0` duplicates, `0` FK/unit errors, `0` `mfg > exp` errors, all `4` SKUs in `PERMITTED_MEDICINE_UNITS`.
- **Batch arithmetic & daily cross-file reconciliation vs. `04`:** **`4/4` PASS (`0` FAIL)** across `medicine_name`, `unit`, `supplier_lead_time_days`, `first_opening`, `total_replenishment`, `total_issued`, `total_writeoff`, and `last_closing`.
- **Provenance:** `4/4` `ILLUSTRATIVE_SYNTHETIC_DEMO`, `CONFIRMED_SYNTHETIC`, `quarantined=true`, `DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD`.

---

## 4. Two-Run Deterministic Validator Execution

- Command run twice consecutively:
  `python D:\ResourceSync\datasets\demo\resourcesync_demo_dataset\validate_demo_dataset.py`
- Results:
  - Run 1 exit code: **`0`**
  - Run 2 exit code: **`0`**
  - Output equality (`$out1 -ceq $out2`): **`True`**
  - `database_connected`: `false` · `network_used`: `false` · `files_modified`: `false`
  - `overall_status`: **`PASS_WITH_WARNINGS`** (`error_count: 0`, `warning_count: 4`)
- **All 4 retained (unsuppressed) warnings:**
  1. `UNRESOLVED DEMO LIMITATION [DEMO-OXY-CYL-001]:` retained in `litres` because cylinder size/capacity is unspecified (no invented conversion to `cylinders`).
  2. `INTENTIONAL DEMO QUIRK [DEMO-OXY-CYL-001]:` unmet demand `> 0` while `closing_stock > 0` on `4` days (`2025-04-03..2025-04-06`), retained from source scenario rather than altered.
  3. `UNRESOLVED DEMO LIMITATION [DEMO-OXY-PSA-001]:` source CSV models PSA as a depleting tank (`1600 -> 0 Nm3`, `142` zero-closing days) and omits `flow_unit`, `avg_flow_rate`, `peak_flow_rate`, `uptime_hours` (no flow/uptime invented; never sum `Nm3` with `litres`/`litres_lmo`).
  4. `DEMO SCALE NOTE [DEMO-OXY-LMO-001]:` `1:1` relabel `litres` → `litres_lmo`; `950,000 litres_lmo` opening is illustrative synthetic scale, not typical hospital VIE capacity.

---

## 5. Production Template Compatibility Boundary (`0/5` Compatible As-Is)

| Demo File | Production Template | Compatible As-Is? | Reason |
|---|---|---|---|
| `01_resource_register_demo.csv` | *(none)* | **NO** | No production CSV import template exists for resource registration. |
| `02_beds_daily_demo.csv` | `BED_SNAPSHOT_V1` / `BED_SNAPSHOT_V2` | **NO** | Both require per-row camelCase `snapshotDate` (`yyyy-MM-dd`) plus `11`/`12` required camelCase columns (missing `unitOfMeasurement`, `dataSource`, and `bedSubtype` for `V2`); demo uses snake_case headers. |
| `03_oxygen_daily_demo.csv` | `OXYGEN_DAILY_V1` | **NO** | Missing `7` required camelCase headers (`departmentCode`, `oxygenAssetType`, `dataReliability`, `dataSource`, etc.); enum mapping (`CYL`/`LMO`/`PSA`); unresolved `CYL` unit and `PSA` flow-based schema. |
| `04_medicine_daily_demo.csv` | `MEDICINE_DAILY_V1` | **NO** | Missing `16` required camelCase headers (`departmentCode`, `resourceCode`, `strength`, `formulation`, `stockoutFlag`, split `expiredQuantity`/`writeOffDamagedQuantity`, `dataReliability`, `dataSource`). |
| `05_medicine_batch_register_demo.csv` | `MEDICINE_BATCH_V1` | **NO** | 180-day aggregated lot summary — **not** equivalent to daily event-level `MedicineMovementType` movement records (`missing 10 required headers`). |

---

## 6. Workspace, Database & Frozen-Artifact Integrity

- **Only modified paths:** `D:\ResourceSync\datasets\demo\resourcesync_demo_dataset\` (`5` CSVs, `validate_demo_dataset.py`, `README_DEMO_ONLY.md`, `dataset_manifest.json`, and this report) plus `D:\ResourceSync\PROJECT_STATUS.md`.
- **PostgreSQL `resourcesync_db`:** Not connected, not queried, not modified.
- **Production backend/frontend code, migrations, `docs/demo-dataset-validation-report.md`:** Unchanged.
- **Uploads / `.env.local` / Git:** `backend/uploads=0`, `D:\ResourceSync\uploads` absent (`False`), `backend/.env.local` untouched (`106` B, mtime `1798085668.875919`), `D:\ResourceSync\.git` absent (`False`).
- **Frozen Phase 6 NHS artefacts (vs. `task-797.log`):** **`FROZEN_MATCH=20 OF=20 MISMATCH=0`**.
- **Operational ML forecasting:** Remains disabled (`port 8000` closed).

Stopped cleanly after producing this report. Nothing was uploaded and no forecasting was started.
