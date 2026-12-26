-- Phase 12.4: Category-wide safety threshold configuration (one shared rule per category and scope).
-- Preserves existing resources, historical observations, audit records, and Alert #29.

CREATE TABLE IF NOT EXISTS category_safety_thresholds (
    id BIGSERIAL PRIMARY KEY,
    hospital_id BIGINT NOT NULL REFERENCES hospitals(id),
    asset_class VARCHAR(30) NOT NULL,
    configuration_scope VARCHAR(30) NOT NULL,
    rule_type VARCHAR(50) NOT NULL,
    comparison_operator VARCHAR(20) NOT NULL,
    threshold_value DOUBLE PRECISION NULL,
    measurement_unit VARCHAR(50) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by VARCHAR(100) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_category_threshold_hospital_class_scope
        UNIQUE (hospital_id, asset_class, configuration_scope),
    CONSTRAINT chk_category_threshold_asset_class
        CHECK (asset_class IN ('BED', 'OXYGEN', 'MEDICINE')),
    CONSTRAINT chk_category_threshold_scope
        CHECK (configuration_scope IN ('SYNTHETIC_EXPERIMENT', 'GENUINE_HOSPITAL'))
);

-- Seed deterministic category-wide rules for SYNTHETIC_EXPERIMENT using verified existing values:
-- BED: all 3 DEMO-* bed resources have safety_threshold_percentage = 20
-- OXYGEN: DEMO-OXY-LMO-001 has safety_reserve_quantity = 50000 litres_lmo
-- MEDICINE: Boolean/event-based stockout (closing <= 0) or unmet demand > 0 (no numeric threshold)
INSERT INTO category_safety_thresholds (
    hospital_id, asset_class, configuration_scope, rule_type,
    comparison_operator, threshold_value, measurement_unit, enabled, updated_by
)
SELECT
    h.id,
    v.asset_class,
    'SYNTHETIC_EXPERIMENT',
    v.rule_type,
    v.comparison_operator,
    v.threshold_value,
    v.measurement_unit,
    TRUE,
    'system'
FROM (
    SELECT id FROM hospitals WHERE active = TRUE ORDER BY id LIMIT 1
) h
CROSS JOIN (
    VALUES
        ('BED', 'MIN_AVAILABLE_PERCENTAGE', 'LT', 20.0::double precision, '%'),
        ('OXYGEN', 'MIN_CLOSING_STOCK_RESERVE', 'LTE', 50000.0::double precision, 'litres_lmo'),
        ('MEDICINE', 'STOCKOUT_OR_UNMET_DEMAND', 'EVENT', NULL::double precision, 'stockout_or_unmet_demand')
) AS v(asset_class, rule_type, comparison_operator, threshold_value, measurement_unit)
ON CONFLICT (hospital_id, asset_class, configuration_scope) DO NOTHING;
