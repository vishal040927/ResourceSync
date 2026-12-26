# NHS 2025–26 Frozen Model Evaluation

## ResourceSync — Research Evaluation Report

**Evaluation period:** 2 March 2026 – 29 March 2026
**Forecast origins:** 1 March, 8 March, 15 March and 22 March 2026
**Forecast horizon:** 1–7 days
**Evaluation samples:** 14,784
**Providers:** 132
**Resource categories:** 4
**Evaluation type:** Frozen-model, out-of-time, same-provider evaluation

---

## 1. Executive summary

This experiment evaluated four previously trained and frozen resource-occupancy forecasting models against a persistence baseline using NHS England 2025–26 daily urgent and emergency care data.

The evaluation covered four resource categories:

- Adult critical care
- General acute
- Neonatal ICU
- Paediatric ICU

The models were loaded for inference only. No training, fine-tuning, recalibration or model-artifact modification was performed during this evaluation.

The principal findings were:

1. General acute XGBoost achieved the strongest overall improvement over persistence.
2. Adult critical care LightGBM consistently improved on persistence across all four forecast origins.
3. Neonatal ICU XGBoost underperformed persistence.
4. Paediatric ICU LightGBM showed a small aggregate improvement but weak provider-level consistency.

The findings support retaining general acute and adult critical care as research model candidates. Persistence is the preferred baseline for neonatal and paediatric ICU at this stage.

These results do not establish generalization to unseen hospitals or Indian hospital environments.

## 2. Dataset provenance

**Source organization:** NHS England

**Dataset:** Urgent and Emergency Care Daily Situation Reports 2025–26.

**Official publication page:**
https://www.england.nhs.uk/statistics/statistical-work-areas/uec-sitrep/urgent-and-emergency-care-daily-situation-reports-2025-26/

**Original workbook:**
`Web-File-Timeseries-UEC-Daily-SitRep-2526-ed389pw.xlsx`

**Extracted observation file:**
`nhs_uec_bed_observations_2526.csv`

The workbook contains daily provider-level observations covering 24 November 2025 to 29 March 2026.

The extracted evaluation dataset contains:

- 134 source providers.
- 126 calendar dates.
- Four forecasting resource categories.
- 67,536 provider-category-date records.
- 16,884 records per category before model-provider filtering.

The frozen models contain 132 provider identities. The two additional source providers, RBV and RET, were excluded from model evaluation because they were not represented in the model feature schema.

The resulting evaluation cohort contains 132 providers per category.

### 2.1 Data quality and reconciliation

The extraction was independently audited against the original workbook.

The source-to-CSV audit established:

- 67,536 source records.
- 67,536 extracted records.
- Exact 11-column schema match.
- Zero duplicate keys.
- Zero source-to-CSV value or status mismatches.
- Zero extra CSV records.

The workbook reconciliation identified 176 mismatches between total G&A open beds and the sum of adult and paediatric open beds across comparable provider-days. The original reported total-open values were retained rather than reconstructed.

Total G&A occupied beds reconciled exactly with adult plus paediatric occupied beds across all comparable provider-days.

Six provider-date combinations contained missing observations. Missing values were preserved as missing rather than converted to zero or interpolated.

The extracted dataset and feature-generation process retained these data-quality limitations.

## 3. Evaluation design

### 3.1 Forecast origins

Four weekly forecast origins were used:

| Origin | Forecast dates |
|---|---|
| 1 March 2026 | 2–8 March |
| 8 March 2026 | 9–15 March |
| 15 March 2026 | 16–22 March |
| 22 March 2026 | 23–29 March |

Each origin generated seven forecast horizons for 132 providers in each of four categories.

Therefore:

132 providers × 4 origins × 7 horizons = 3,696 samples per category.

Total evaluation samples:

3,696 × 4 = 14,784.

### 3.2 Frozen model configuration

Each model uses 141 input features:

- Nine numeric features.
- 132 provider one-hot features.

The nine numeric features are:

1. `last_observed_occupancy`
2. `last_observation_age_days`
3. `lag_7_calendar`
4. `lag_7_available`
5. `mean_last_7_observations`
6. `mean_last_14_observations`
7. `last_observed_open_beds`
8. `day_of_week`
9. `forecast_horizon`

Rolling means retain the original training semantics: the last seven or fourteen available observations, not fixed calendar windows.

The exact seven-day calendar lag is missing where the origin-minus-seven-day observation is unavailable. Missing seasonal lags were not filled with fabricated values.

Negative model predictions were clipped to zero.

### 3.3 Selected frozen models

| Category | Frozen model |
|---|---|
| Adult critical care | LightGBM |
| General acute | XGBoost |
| Neonatal ICU | XGBoost |
| Paediatric ICU | LightGBM |

Each selected artifact contains 141 model inputs and 132 provider features.

All selected artifacts were loaded for inference only. Their frozen state was preserved.

### 3.4 Baselines

Two baselines were evaluated:

**Persistence:** predicts the last observed occupancy.

**Seasonal naive:** predicts occupancy from the exact calendar date seven days before the forecast origin.

Model and persistence comparisons use all 3,696 samples per category.

Seasonal naive comparisons use the 3,689 samples per category for which the exact calendar lag is available.

All three methods were also compared on this identical matched subset.

## 4. Overall results

The following table reports full-sample performance against persistence.

| Category | Frozen model MAE | Persistence MAE | Frozen model RMSE | Persistence RMSE | Frozen model WAPE (%) | Persistence WAPE (%) |
|---|---:|---:|---:|---:|---:|---:|
| Adult critical care | 2.1185 | 2.4361 | 3.1805 | 3.7202 | 8.9640 | 10.3081 |
| General acute | 18.0866 | 22.0896 | 36.9460 | 45.1280 | 2.5307 | 3.0909 |
| Neonatal ICU | 1.4385 | 1.3344 | 2.7952 | 2.3342 | 16.0553 | 14.8931 |
| Paediatric ICU | 0.2723 | 0.2822 | 0.8656 | 0.9733 | 12.6491 | 13.1096 |

Bias, defined as mean prediction minus actual occupancy:

| Category | Frozen model bias | Persistence bias |
|---|---:|---:|
| Adult critical care | +0.2744 | -0.6807 |
| General acute | -2.7654 | -12.9310 |
| Neonatal ICU | -0.2274 | +0.0097 |
| Paediatric ICU | -0.0066 | -0.0409 |

### Interpretation

**General acute:** XGBoost improves on persistence across MAE, RMSE and WAPE. It is the strongest overall candidate.

**Adult critical care:** LightGBM improves on persistence across all three aggregate error metrics.

**Neonatal ICU:** Persistence performs better across all three aggregate error metrics.

**Paediatric ICU:** LightGBM has a small aggregate advantage over persistence, but the provider-level results indicate that the improvement is not sufficiently consistent.

## 5. Matched seasonal-naive comparison

The matched subset contains 3,689 samples per category.

| Category | Frozen model MAE | Persistence MAE | Seasonal naive MAE |
|---|---:|---:|---:|
| Adult critical care | 2.1198 | 2.4375 | 2.8208 |
| General acute | 17.9863 | 22.1046 | 23.3161 |
| Neonatal ICU | 1.4412 | 1.3369 | 1.7135 |
| Paediatric ICU | 0.2711 | 0.2811 | 0.3773 |

The frozen model outperforms both baselines for general acute and adult critical care on the matched subset.

For neonatal ICU, persistence remains preferable.

For paediatric ICU, the frozen model has a small aggregate MAE advantage, but this does not translate into consistent provider-level wins.

## 6. Provider-level evaluation

Each category contains 132 providers and seven horizons, giving 924 provider-horizon comparisons.

Improvement is defined as:

Persistence MAE − Frozen model MAE.

Positive values favour the frozen model.

| Category | Comparisons | Wins | Losses | Mean improvement | Median improvement |
|---|---:|---:|---:|---:|---:|
| Adult critical care | 924 | 539 | 384 | +0.3176 | +0.1473 |
| General acute | 924 | 625 | 299 | +4.0030 | +2.9227 |
| Neonatal ICU | 924 | 356 | 567 | -0.1041 | -0.0268 |
| Paediatric ICU | 924 | 86 | 838 | +0.0099 | -0.0025 |

One adult critical care comparison was tied and is not counted as either a win or a loss.

### Interpretation

General acute has the strongest provider-level evidence, with 625 wins against 299 losses.

Adult critical care also demonstrates a favourable provider-level distribution.

Neonatal ICU has more provider-horizon losses than wins.

Paediatric ICU has only 86 wins against 838 losses, indicating that the small aggregate improvement is not representative of most provider-horizon comparisons.

## 7. Performance by forecast origin

Improvement is persistence MAE minus frozen-model MAE.

| Category | 1 March | 8 March | 15 March | 22 March |
|---|---:|---:|---:|---:|
| Adult critical care | +0.3414 | +0.4728 | +0.2280 | +0.2285 |
| General acute | +1.7995 | +3.4586 | +6.7272 | +4.0266 |
| Neonatal ICU | -0.0618 | -0.0986 | -0.2050 | -0.0511 |
| Paediatric ICU | -0.0442 | +0.0706 | +0.0215 | -0.0082 |

Adult critical care and general acute improve over persistence at all four origins.

Neonatal ICU underperforms persistence at all four origins.

Paediatric ICU has mixed results, with two origins favouring the frozen model and two favouring persistence.

This supports the overall model-selection conclusions, although the four origins are not independent experiments.

## 8. Forecast horizon × origin analysis

There are 112 origin-horizon-category groups:

4 categories × 4 origins × 7 horizons.

Every group contains 132 provider samples.

Number of origins favouring the frozen model out of four:

| Category | H1 | H2 | H3 | H4 | H5 | H6 | H7 |
|---|---:|---:|---:|---:|---:|---:|---:|
| Adult critical care | 0 | 3 | 4 | 4 | 4 | 4 | 4 |
| General acute | 3 | 4 | 4 | 4 | 3 | 3 | 1 |
| Neonatal ICU | 0 | 0 | 0 | 1 | 1 | 1 | 1 |
| Paediatric ICU | 0 | 2 | 2 | 2 | 2 | 3 | 3 |

### Interpretation

Adult critical care: the strongest consistency appears from horizon 3 onward. Persistence is preferable at horizon 1 across all four origins.

General acute: the strongest consistency appears at horizons 2–4, where the frozen model wins at all four origins. Its advantage is less consistent at horizon 7.

Neonatal ICU: persistence is preferable at every horizon overall.

Paediatric ICU: the frozen model shows some improvements at medium and longer horizons, but its provider-level consistency remains weak.

## 9. Model-selection recommendations

| Resource category | Research recommendation | Reason |
|---|---|---|
| General acute | Retain XGBoost as preferred candidate | Strongest aggregate and provider-level improvements; consistent across origins |
| Adult critical care | Retain LightGBM as preferred candidate | Positive aggregate and provider-level improvements; stable across origins |
| Neonatal ICU | Prefer persistence | Frozen model loses at aggregate, provider and origin levels |
| Paediatric ICU | Prefer persistence | Frozen model has weak provider-level consistency despite small aggregate improvement |

These are research-stage model-selection decisions. They are not deployment approvals.

A production system should preserve a baseline fallback and monitor actual performance before using a learned model for operational decision support.

## 10. Limitations

1. **Same-provider evaluation:** the 132 provider identities were represented in the frozen model feature schema. This is not an unseen-hospital generalization experiment.

2. **Limited temporal coverage:** the evaluation covers four weekly forecast origins in one NHS reporting period.

3. **Overlapping forecasts:** seven-day forecast windows from consecutive origins overlap. The resulting observations are not independent experiments.

4. **Missing observations:** exact seasonal lags were unavailable for seven samples per category. Missing values were preserved rather than fabricated.

5. **Reporting characteristics:** NHS operational management data may contain revisions, reporting inconsistencies and provider-specific practices.

6. **Resource scope:** this evaluation covers bed occupancy categories. It does not validate oxygen-consumption or medicine-demand forecasting.

7. **External validity:** the results do not establish performance on Indian hospital data or the eventual ResourceSync partner hospital.

8. **Operational adaptation:** these frozen research models have not been adapted or calibrated using partner-hospital genuine observations.

9. **Clinical and operational authority:** forecasts are decision-support information, not autonomous allocation or patient-transfer decisions.

## 11. Reproducibility and artifact preservation

The following reproducibility files are maintained alongside the evaluation outputs:

- `nhs_2526_evaluation_metadata.json`
- `nhs_2526_reproducibility_manifest.json`

The manifest records:

- Eight candidate model artifacts and their SHA-256 hashes.
- The feature dataset and source data identities.
- Four workflow scripts and their hashes.
- Seven evaluation output files and their hashes.
- The selected model mapping and inference configuration.

The selected models were not retrained or modified during this experiment.

The evaluation output files are preserved separately from the frozen model artifacts.

## 12. Evaluation conclusion

The 2025–26 NHS out-of-time evaluation provides evidence that the frozen general acute XGBoost and adult critical care LightGBM models can outperform persistence for the evaluated provider cohort.

The results also demonstrate why model selection should be resource-specific: a model that improves general acute forecasting does not necessarily improve neonatal or paediatric ICU forecasting.

The recommended research configuration is therefore:

- General acute: XGBoost candidate.
- Adult critical care: LightGBM candidate.
- Neonatal ICU: persistence baseline.
- Paediatric ICU: persistence baseline.

The next major research step is to evaluate the feasibility of adapting these frozen research models to genuine partner-hospital data, while preserving hospital-data isolation and ensuring that routine operational observations do not trigger automatic foundation-model retraining.

---

**Report status:** Research evaluation completed; deployment validation remains outstanding.

**Project:** ResourceSync
**Experiment:** NHS 2025–26 Frozen Model Evaluation
