# ResourceSync demonstration dataset

**Classification: ILLUSTRATIVE_SYNTHETIC_DEMO**
**Provenance: CONFIRMED_SYNTHETIC**
**Quarantined: true**
**Site identifier: DEMO-SITE-001 (fictional; not a real hospital)**
**Source reference: DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD**
**Period: 2025-01-01 through 2025-06-29 (180 calendar days)**
**Revision: offline-corrected-2026-12-25**

These files are generated illustrative data for isolated offline software testing and demonstration only.
They are **not** hospital records, not collected from a healthcare provider, and must not be represented
as genuine real-world observations, evidence of hospital operations, or clinical/operational validation.

## Files
1. `01_resource_register_demo.csv` — 10 fictional resources across beds (`3`), oxygen assets (`3`), and medicine SKUs (`4`).
2. `02_beds_daily_demo.csv` — 540 daily rows (3 bed resources × 180 days). Bed arithmetic is consistent (`total = available + in_use + unavailable`), `availability_status` follows `UNAVAILABLE` when `available = 0`, `AVAILABLE` when `available = total`, and `PARTIALLY_AVAILABLE` when `0 < available < total` (`1` `UNAVAILABLE` row on `2025-05-29` for `DEMO-NEONATAL-ICU-001`; `539` `PARTIALLY_AVAILABLE` rows). `data_reliability` is set to valid Phase 7 enum `UNKNOWN` (distinct from synthetic provenance fields).
3. `03_oxygen_daily_demo.csv` — 540 daily rows (3 separate assets × 180 days). Units are asset-specific and must **never** be summed across assets:
   - `DEMO-OXY-CYL-001` (`CYL`, unit `litres`): retained in `litres` — **unresolved unit limitation**: cylinder size/capacity is not specified in the source scenario, so no conversion factor to `cylinders` was invented. Opening, replenishment, consumption, demand, unmet demand, and closing represent gas-volume stock quantities in illustrative litres. Note also a synthetic generator quirk on `2025-04-03`–`2025-04-06` (`8–9` L unmet demand while `opening_stock > 181,000` L).
   - `DEMO-OXY-LMO-001` (`LMO`, unit `litres_lmo`): 1:1 exact identity relabel from original unit `litres` to Phase 7 canonical LMO unit `litres_lmo` (no conversion factor invented). Opening, replenishment, consumption, demand, unmet demand, and closing represent liquid-oxygen tank stock quantities; `950,000` L opening stock is illustrative synthetic scale, not representative of a typical hospital VIE tank.
   - `DEMO-OXY-PSA-001` (`PSA`, unit `Nm3`): **unresolved asset-modelling limitation** — the source CSV models this PSA plant as a depleting fixed stock tank (`1,600 -> 0 Nm3` with `0` replenishment and `142` zero-closing days from `2025-02-08`–`2025-06-29`) and omits `flow_unit`, `avg_flow_rate`, `peak_flow_rate`, and `uptime_hours`. No flow or uptime figures were invented. A real PSA plant produces oxygen as a flow-based quantity (`nm3_per_hour` or `lpm` plus `uptimeHours`), not a depleting tank balance.
4. `04_medicine_daily_demo.csv` — 720 daily rows (4 separate medicine SKUs × 180 days). SKUs remain separate and are never aggregated.
   - Demand reconciliation `dispensed_or_issued_quantity + unmet_demand = recorded_demand` is consistent across all 720 rows (24 stockout rows for `DEMO-MED-CEF-1G` corrected to set `unmet_demand = recorded_demand - dispensed_or_issued_quantity`, restoring `1,386` missing unmet-demand vials without altering opening/closing stock or replenishment).
   - `DEMO-MED-SALB-2.5` (`Salbutamol 2.5 mg nebule`): 1:1 discrete count relabel from original unit `nebules` to Phase 7 permitted unit `units` (`1 single-dose 2.5 mg nebule = 1 unit`; no volume or mass conversion factor invented).
5. `05_medicine_batch_register_demo.csv` — 4 fictional 180-day lot summaries (one per SKU), reconciled against `04_medicine_daily_demo.csv`. Not equivalent to daily event-level `MEDICINE_BATCH_V1` movements.

## Data integrity & provenance
- Bed arithmetic: `total_quantity = available_quantity + in_use_quantity + unavailable_quantity` (`540/540`).
- Stock-bearing oxygen (`CYL`, `LMO`) and medicine balances follow `opening + replenishment - consumption/issue - write-off = closing`, with unmet demand tracked separately.
- `data_reliability` (`UNKNOWN` for synthetic bed rows) is kept strictly distinct from provenance (`ILLUSTRATIVE_SYNTHETIC_DEMO`, `CONFIRMED_SYNTHETIC`, `quarantined=true`, `DEMO_SCENARIO_NOT_A_HOSPITAL_RECORD`).
- Missing/zero/unmet demand semantics are not interchangeable.

## Important ResourceSync compatibility warning
All five files use **demonstration schemas** and are **`0/5` incompatible as-is** with the current live Phase 7 production upload templates (`BED_SNAPSHOT_V1`, `BED_SNAPSHOT_V2`, `OXYGEN_DAILY_V1`, `MEDICINE_DAILY_V1`, `MEDICINE_BATCH_V1`).

- **Resource register (`01`):** No direct production CSV template exists (departments, resources, and profiles are registered via admin APIs/DB).
- **Bed daily (`02`):** **Both `BED_SNAPSHOT_V1` and `BED_SNAPSHOT_V2` require a per-row `snapshotDate` column in `yyyy-MM-dd` format** (there is **not** a single batch-level observation date), plus camelCase headers (`snapshotDate`, `departmentCode`, `resourceCode`, `unitOfMeasurement`, `totalQuantity`, `availableQuantity`, `inUseQuantity`, `unavailableQuantity`, `availabilityStatus`, `dataReliability`, `dataSource`, optional `remarks`; `V2` adds `bedSubtype` and optional `censusCutoffTime`).
- **Oxygen daily (`03`):** Incompatible as-is with `OXYGEN_DAILY_V1` (different column names, missing `departmentCode`/`dataReliability`/`dataSource`, enum mapping `CYL`/`LMO`/`PSA` → `CYLINDER_POOL`/`LMO_TANK`/`PSA_PLANT`, unresolved `CYL` cylinder-size unit, and unresolved `PSA` flow-based representation).
- **Medicine daily (`04`):** Incompatible as-is with `MEDICINE_DAILY_V1` (missing `departmentCode`/`resourceCode`/`strength`/`formulation`/`stockoutFlag`/`dataReliability`/`dataSource` and split `expiredQuantity`/`writeOffDamagedQuantity`).
- **Medicine batch register (`05`):** Incompatible as-is with `MEDICINE_BATCH_V1` (180-day aggregated lot summary, not per-date `MedicineMovementType` events).

**Do not upload these files to the live `GENUINE_HOSPITAL` workflow.** Do not connect this package to `resourcesync_db`, do not map `DEMO-SITE-001` to quarantined `ICU-BED-001`, and do not use these rows in readiness checks, NHS model evaluation, or operational forecasting.

## Suggested safe use
- Offline schema, arithmetic, and data-quality validation via `python validate_demo_dataset.py`.
- Offline edge-case demonstrations (stockouts, unmet demand, `UNAVAILABLE` vs `PARTIALLY_AVAILABLE` bed states, and explicit oxygen unit/modelling limitations).
- Keep all rows quarantined and strictly excluded from genuine hospital workflows, frozen NHS research models, and operational forecasts.
