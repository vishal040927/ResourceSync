-- Phase 12.5: Shared category-wide numeric threshold for Medicines.
-- Uses unit-invariant Days of Cover (closing_stock / 7-day avg daily issued) in 'days',
-- preserving the existing stockout/unmet-demand check as an additional safety condition.

UPDATE category_safety_thresholds
SET
    rule_type = 'MIN_DAYS_OF_COVER',
    comparison_operator = 'LT',
    threshold_value = 7.0,
    measurement_unit = 'days',
    updated_by = 'system',
    updated_at = NOW()
WHERE asset_class = 'MEDICINE'
  AND configuration_scope = 'SYNTHETIC_EXPERIMENT';
