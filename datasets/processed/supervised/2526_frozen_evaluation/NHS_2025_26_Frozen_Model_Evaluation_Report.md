# NHS 2025–26 Frozen Model Evaluation Report

**Project:** ResourceSync
**Experiment:** NHS 2025–26 Frozen Model Evaluation
**Report generated:** 23 December 2026
**Evaluation target period:** 2 March 2026 – 29 March 2026
**Evaluation samples:** 14,784
**Forecast horizons:** 1–7 days

---

## 1. Executive Summary

This experiment evaluates four previously developed and frozen machine-learning forecasting models against later NHS England 2025–26 daily bed data.

The purpose is to assess whether the models retain predictive value on a later reporting period without retraining, fine-tuning or recalibration.

The experiment evaluates four resource categories:

- Adult critical care
- General acute beds
- Neonatal ICU
- Paediatric ICU

Each category contains 3,696 evaluation samples, covering 132 providers, four forecast origins and seven forecast horizons.

### Main findings

| Resource category | Frozen model | Frozen MAE | Persistence MAE | Result |
|---|---|---:|---:|---|
| Adult critical care | LightGBM | 2.1185 | 2.4361 | Better |
| General acute | XGBoost | 18.0866 | 22.0896 | Better |
| Neonatal ICU | XGBoost | 1.4385 | 1.3344 | Worse |
| Paediatric ICU | LightGBM | 0.2723 | 0.2822 | Slightly better aggregate MAE |

The strongest results are for general acute and adult critical care.

Neonatal ICU does not justify replacing the persistence baseline. Paediatric ICU has a small aggregate MAE improvement, but its provider-level consistency is weak.

**These results support selective research use, not universal deployment or a claim of generalization to unseen hospitals.**

---

## 2. Data Source and Provenance

### 2.1 Official source

NHS England: Urgent and Emergency Care Daily Situation Reports 2025–26.

Official publication page:

https://www.england.nhs.uk/statistics/statistical-work-areas/uec-sitrep/urgent-and-emergency-care-daily-situation-reports-2025-26/

Source workbook:

`datasets/raw/beds/Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx`

The workbook was published on 2 April 2026 and covers 24 November 2025 through 29 March 2026.

The data consists of daily provider-level management information published weekly. NHS England notes that these data are subject to limited validation.

### 2.2 Extracted dataset

File:

`datasets/processed/nhs_uec_bed_observations_2526.csv`

Extraction results:

- 67,536 records
- 134 providers
- 126 reporting dates
- Four resource categories
- 16,884 expected records per category

The extracted CSV was independently compared with the original workbook.

Audit results:

- Source reference records: 67,536
- CSV records: 67,536
- Schema matched: Yes
- Duplicate keys: 0
- Unique keys: 67,536
- Source-to-CSV value/status mismatches: 0
- Extra CSV records: 0

**Source-to-CSV audit: PASS.**

### 2.3 Missing observations

Six provider-date combinations contain missing values in each relevant metric:

- Royal Papworth NHS Foundation Trust — 25 December 2025
- Royal National Orthopaedic Hospital NHS Trust — 2 February 2026
- Royal National Orthopaedic Hospital NHS Trust — 26 February 2026
- Royal National Orthopaedic Hospital NHS Trust — 27 February 2026
- Royal National Orthopaedic Hospital NHS Trust — 28 February 2026
- Royal National Orthopaedic Hospital NHS Trust — 1 March 2026

Missing values were retained as missing, not converted to zero.

### 2.4 Open-bed reconciliation caveat

Total G&A occupied beds matched the sum of adult and paediatric occupied beds across all 16,878 comparable provider-days.

Total G&A open beds did not always equal adult plus paediatric open beds:

- Comparable provider-days: 16,878
- Matching values: 16,702
- Mismatches: 176
- Missing comparisons: 6

All 176 mismatches were confirmed in the original workbook. They were preserved rather than reconstructed or silently corrected.

The total G&A open-bed values were retained as published. This is a documented source-data limitation.

### 2.5 Period separation

The NHS 2024–25 and 2025–26 reporting periods are separated by a substantial reporting gap.

They were not concatenated into one continuous daily time series. No interpolation was used to fill the gap.

The 2025–26 period was used as a later-period evaluation dataset.

---

## 3. Frozen Evaluation Design

### 3.1 Evaluation period and samples

| Item | Value |
|---|---:|
| Evaluation period | 2–29 March 2026 |
| Providers per category | 132 |
| Forecast origins | 4 |
| Forecast horizons | 7 |
| Samples per category | 3,696 |
| Categories | 4 |
| Total samples | 14,784 |

Forecast origins:

- 1 March 2026
- 8 March 2026
- 15 March 2026
- 22 March 2026

Each origin produces forecasts for horizons 1 through 7.

### 3.2 Frozen model policy

The four selected candidate artifacts were loaded for inference only.

No model retraining, fine-tuning, recalibration or artifact modification was performed during this evaluation.

Predictions were clipped at a lower bound of zero because negative occupied-bed forecasts are not meaningful.

### 3.3 Model mapping

| Resource category | Selected artifact | Algorithm |
|---|---|---|
| Adult critical care | adult_critical_care_lightgbm.joblib | LightGBM |
| General acute | general_acute_xgboost.joblib | XGBoost |
| Neonatal ICU | neonatal_icu_xgboost.joblib | XGBoost |
| Paediatric ICU | paediatric_icu_lightgbm.joblib | LightGBM |

### 3.4 Inference feature contract

Each selected model expects 141 inputs:

- 9 numeric features
- 132 provider identity features

Numeric features:

1. `last_observed_occupancy`
2. `last_observation_age_days`
3. `lag_7_calendar`
4. `lag_7_available`
5. `mean_last_7_observations`
6. `mean_last_14_observations`
7. `last_observed_open_beds`
8. `day_of_week`
9. `forecast_horizon`

The rolling means use the last 7 and 14 available observations, respectively. The calendar lag refers specifically to the observation exactly seven calendar days before the forecast origin.

Missing calendar lags were not imputed.

### 3.5 Seasonal baseline matching

The frozen model and persistence baseline were evaluated on all 3,696 samples per category.

Seasonal naive forecasting requires an exact observation from seven calendar days before the forecast origin. Therefore, seasonal naive was evaluated on the 3,689 samples per category where that observation was available.

All three methods were also compared on this identical matched subset.

This prevents the seasonal comparison from using a different sample population without disclosure.

---

## 4. Aggregate Evaluation Results

### 4.1 Full-sample results

MAE and RMSE are measured in occupied beds. WAPE is expressed as a percentage. Bias is signed prediction error.

| Category | Method | MAE | RMSE | WAPE | Bias |
|---|---|---:|---:|---:|---:|
| Adult critical care | Frozen LightGBM | 2.1185 | 3.1805 | 8.9640% | +0.2744 |
| Adult critical care | Persistence | 2.4361 | 3.7202 | 10.3081% | -0.6807 |
| General acute | Frozen XGBoost | 18.0866 | 36.9460 | 2.5307% | -2.7654 |
| General acute | Persistence | 22.0896 | 45.1280 | 3.0909% | -12.9310 |
| Neonatal ICU | Frozen XGBoost | 1.4385 | 2.7952 | 16.0553% | -0.2274 |
| Neonatal ICU | Persistence | 1.3344 | 2.3342 | 14.8931% | +0.0097 |
| Paediatric ICU | Frozen LightGBM | 0.2723 | 0.8656 | 12.6491% | -0.0066 |
| Paediatric ICU | Persistence | 0.2822 | 0.9733 | 13.1096% | -0.0409 |

### 4.2 Interpretation

**Adult critical care**

The frozen LightGBM model improves aggregate MAE from 2.4361 to 2.1185 beds.

It also improves RMSE and WAPE. However, performance is horizon-dependent: persistence is better at horizon 1.

**General acute**

The frozen XGBoost model improves aggregate MAE from 22.0896 to 18.0866 beds.

It also improves RMSE and WAPE. This is the strongest aggregate result in the experiment.

**Neonatal ICU**

The frozen XGBoost model performs worse than persistence on MAE, RMSE and WAPE.

Persistence remains the preferred baseline.

**Paediatric ICU**

The frozen LightGBM model achieves a small aggregate MAE improvement, from 0.2822 to 0.2723 beds.

However, provider-level results show that this improvement is not broadly consistent. The aggregate result alone is insufficient to justify replacing persistence.

---

## 5. Matched Seasonal Naive Comparison

All three methods were compared on the same 3,689 samples per category.

| Category | Frozen model MAE | Persistence MAE | Seasonal naive MAE |
|---|---:|---:|---:|
| Adult critical care | 2.1198 | 2.4375 | 2.8208 |
| General acute | 17.9863 | 22.1046 | 23.3161 |
| Neonatal ICU | 1.4412 | 1.3369 | 1.7135 |
| Paediatric ICU | 0.2711 | 0.2811 | 0.3773 |

The frozen model outperforms both baselines for adult critical care and general acute.

For neonatal ICU, persistence remains better.

For paediatric ICU, the frozen model has the lowest aggregate MAE, but provider-level consistency remains weak.

---

## 6. Provider-Level Reliability

Each category has 132 providers.

### 6.1 Frozen model versus persistence

| Category | Provider wins | Ties | Losses | Mean provider MAE improvement |
|---|---:|---:|---:|---:|
| Adult critical care | 77 | 0 | 55 | +0.3177 |
| General acute | 104 | 0 | 28 | +4.0030 |
| Neonatal ICU | 55 | 0 | 77 | -0.1041 |
| Paediatric ICU | 14 | 0 | 118 | +0.0099 |

Positive improvement means the frozen model has lower MAE than persistence.

The provider-level results reinforce the aggregate findings for general acute and adult critical care.

For paediatric ICU, the positive mean is influenced by the distribution of provider errors: the median provider MAE improvement is -0.0021, meaning the median provider is slightly worse.

### 6.2 Provider-horizon reliability

Each category has 924 provider-horizon comparisons.

| Category | Wins | Losses | Mean improvement |
|---|---:|---:|---:|
| Adult critical care | 539 | 384 | +0.3176 |
| General acute | 625 | 299 | +4.0030 |
| Neonatal ICU | 356 | 567 | -0.1041 |
| Paediatric ICU | 86 | 838 | +0.0099 |

These comparisons are descriptive. Provider-horizon observations are not statistically independent.

---

## 7. Forecast Horizon Stability

The evaluation contains four forecast origins for each horizon.

The following table counts how many of those four origins produced lower aggregate MAE for the frozen model than persistence.

| Category | H1 | H2 | H3 | H4 | H5 | H6 | H7 | Total |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Adult critical care | 0/4 | 3/4 | 4/4 | 4/4 | 4/4 | 4/4 | 4/4 | 23/28 |
| General acute | 3/4 | 4/4 | 4/4 | 4/4 | 3/4 | 3/4 | 1/4 | 22/28 |
| Neonatal ICU | 0/4 | 0/4 | 0/4 | 1/4 | 1/4 | 1/4 | 1/4 | 4/28 |
| Paediatric ICU | 0/4 | 2/4 | 2/4 | 2/4 | 2/4 | 3/4 | 3/4 | 14/28 |

### 7.1 Horizon interpretation

**Adult critical care:** Persistence is preferable for one-day forecasts. The frozen model wins consistently at horizons 3–7 across all four origins.

**General acute:** The model is strongest at horizons 2–4. Its advantage is less consistent at horizon 7.

**Neonatal ICU:** Persistence performs better at nearly all origin-horizon combinations.

**Paediatric ICU:** Results are mixed. The model does not show sufficient provider-level reliability to become the default.

---

## 8. Research Model Selection Decision

The results support the following provisional research policy.

| Resource category | Research preference | Reason |
|---|---|---|
| General acute | Frozen XGBoost candidate | Strong aggregate and provider-level improvement |
| Adult critical care | Frozen LightGBM candidate, with persistence fallback at H1 | Consistent improvement from H3–H7 |
| Neonatal ICU | Persistence baseline | Frozen model loses on aggregate metrics |
| Paediatric ICU | Persistence default; retain LightGBM for further evaluation | Small aggregate gain but weak provider-level consistency |

This is a research selection decision, not an operational deployment authorization.

No model should automatically make hospital allocation decisions.

Any future operational recommendation must remain subject to data-quality checks, local validation, resource dependencies and human approval.

---

## 9. Important Limitations

1. **Limited temporal coverage:** The later-period evaluation uses four forecast origins from one reporting period.

2. **Overlapping forecast windows:** Adjacent origins produce overlapping target dates. The resulting samples and provider-horizon comparisons are not independent.

3. **Known provider identities:** The 132 provider identities were already represented in the training feature design. This is not an unseen-provider generalization experiment.

4. **No Indian hospital validation:** NHS performance cannot establish accuracy for an Indian partner hospital.

5. **Data definition limitations:** NHS administrative management data may have different reporting definitions and operational characteristics from a hospital's own resource records.

6. **Open-bed inconsistencies:** The 176 total-open reconciliation mismatches were preserved and documented.

7. **Missing observations:** Missing values were not converted to zero or interpolated.

8. **No operational adaptation:** The evaluation does not adapt or calibrate the frozen models using genuine partner-hospital observations.

9. **No statistical independence claim:** Provider wins and horizon comparisons are descriptive, not independent statistical trials.

10. **No clinical decision validation:** These are bed-occupancy forecasting experiments, not validated clinical or patient-transfer decision systems.

---

## 10. Reproducibility and Artifact Integrity

### 10.1 Evaluation feature dataset

File:

`datasets/processed/supervised/2526_frozen_evaluation/nhs_2526_frozen_evaluation_features.csv`

SHA-256:

`f0d5bf635fc53bba97b6af4813313cba2bcf558499e38a16e8dd2ca5dd968cfb`

### 10.2 Selected model artifact hashes

| Artifact | SHA-256 |
|---|---|
| adult_critical_care_lightgbm.joblib | `70961fd20cb6fb55c8f964600a12e4445deec04584ae8dd9286ccb2b7e7442ad` |
| general_acute_xgboost.joblib | `d15e10c2c4ee8c7cd88d7472384955ed9b4ce8fe6b031b23bdf6af0058b8bd35` |
| neonatal_icu_xgboost.joblib | `12f4a7d431684b7d27f46490dcbfd6ea26b8a07f61ab06fbe2e590a0855f204d` |
| paediatric_icu_lightgbm.joblib | `91796a8823969ab634cbaec170416ebc50be58106950e675a6f196670bbe2aeb` |

All eight candidate model artifacts, including the four non-selected alternatives, are recorded in the reproducibility manifest.

### 10.3 Workflow scripts

- `ml-service/app/extract_nhs_2526_observations.py`
- `ml-service/app/audit_nhs_2526_extracted_csv.py`
- `ml-service/app/build_nhs_2526_frozen_evaluation_features.py`
- `ml-service/app/evaluate_nhs_2526_frozen_models.py`

### 10.4 Evaluation outputs

Directory:

`datasets/processed/supervised/2526_frozen_evaluation/results/`

Contains:

- `nhs_2526_frozen_predictions.csv`
- `nhs_2526_category_metrics.csv`
- `nhs_2526_horizon_metrics.csv`
- `nhs_2526_provider_comparisons.csv`
- `nhs_2526_provider_horizon_diagnostics.csv`
- `nhs_2526_origin_horizon_diagnostics.csv`
- `nhs_2526_evaluation_metadata.json`

### 10.5 Reproducibility manifest

`datasets/processed/supervised/2526_frozen_evaluation/results/nhs_2526_reproducibility_manifest.json`

The manifest records source artifacts, all eight model artifacts, workflow scripts, evaluation outputs, file sizes and SHA-256 hashes.

---

## 11. Final Conclusion

The later-period NHS evaluation provides evidence that the frozen forecasting models do not perform uniformly across resource categories.

General acute XGBoost and adult critical care LightGBM show the clearest research value against persistence.

Neonatal ICU should retain persistence as its preferred baseline. Paediatric ICU requires further reliability analysis despite a small aggregate MAE improvement.

The experiment demonstrates a reproducible frozen-model evaluation workflow with independent source-to-extraction auditing, explicit feature contracts, baseline comparisons and artifact integrity records.

It does not establish unseen-hospital generalization, Indian hospital accuracy or operational readiness.

**Final research position:** retain the category-specific findings, preserve the frozen artifacts, and proceed to separate local-data validation before any hospital-specific operational use.

---

*End of report.*
