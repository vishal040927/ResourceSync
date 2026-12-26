-- ResourceSync Phase 7 — V3: Resource profiles, oxygen/medicine observations, batch movements, DQ-V2, audit log.
-- Preserves existing data_quality_assessments table unchanged.

-- 1. Bed profiles
CREATE TABLE IF NOT EXISTS resource_bed_profiles (
    resource_id BIGINT PRIMARY KEY REFERENCES resources(id),
    bed_subtype VARCHAR(60) NOT NULL,
    care_level VARCHAR(40),
    oxygen_piped_capable BOOLEAN,
    ventilator_equipped_count INTEGER,
    verified_physical_capacity INTEGER,
    capacity_verified_by VARCHAR(100),
    capacity_verified_at TIMESTAMP(6) WITHOUT TIME ZONE,
    capacity_verification_remarks VARCHAR(500),
    canonical_unit VARCHAR(30) NOT NULL DEFAULT 'beds',
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_bed_profile_unit CHECK (LOWER(canonical_unit) = 'beds'),
    CONSTRAINT chk_bed_profile_vent_nonneg CHECK (ventilator_equipped_count IS NULL OR ventilator_equipped_count >= 0),
    CONSTRAINT chk_bed_profile_cap_nonneg CHECK (verified_physical_capacity IS NULL OR verified_physical_capacity >= 0),
    CONSTRAINT chk_bed_profile_cap_attest CHECK (
        verified_physical_capacity IS NULL
        OR (capacity_verified_by IS NOT NULL AND capacity_verified_at IS NOT NULL)
    )
);

-- Seed exactly one profile for existing ICU-BED-001 with unverified subtype and NULL capacity.
INSERT INTO resource_bed_profiles (
    resource_id,
    bed_subtype,
    verified_physical_capacity,
    canonical_unit,
    created_at,
    updated_at
)
SELECT
    r.id,
    'UNSPECIFIED_PENDING_VERIFICATION',
    NULL,
    'beds',
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
FROM resources r
WHERE r.resource_code = 'ICU-BED-001'
ON CONFLICT (resource_id) DO NOTHING;

-- 2. Oxygen profiles
CREATE TABLE IF NOT EXISTS resource_oxygen_profiles (
    resource_id BIGINT PRIMARY KEY REFERENCES resources(id),
    oxygen_asset_type VARCHAR(40) NOT NULL,
    cylinder_size_code VARCHAR(40),
    gas_volume_per_cylinder_m3 DOUBLE PRECISION,
    storage_capacity DOUBLE PRECISION,
    rated_flow_capacity DOUBLE PRECISION,
    capacity_verified_by VARCHAR(100),
    capacity_verified_at TIMESTAMP(6) WITHOUT TIME ZONE,
    capacity_verification_remarks VARCHAR(500),
    canonical_unit VARCHAR(30) NOT NULL,
    flow_unit VARCHAR(30),
    supplier_name VARCHAR(150),
    nominal_lead_time_days DOUBLE PRECISION,
    safety_reserve_quantity DOUBLE PRECISION,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_oxygen_asset_type CHECK (oxygen_asset_type IN (
        'CYLINDER_POOL', 'LMO_TANK', 'PSA_PLANT', 'CONCENTRATOR_BANK', 'PIPELINE_SUPPLY'
    )),
    CONSTRAINT chk_oxygen_canonical_unit CHECK (LOWER(canonical_unit) IN (
        'cylinders', 'litres_lmo', 'm3_gas', 'lpm', 'nm3_per_hour'
    )),
    CONSTRAINT chk_oxygen_flow_unit CHECK (flow_unit IS NULL OR LOWER(flow_unit) IN ('lpm', 'nm3_per_hour')),
    CONSTRAINT chk_oxygen_cylinder_code CHECK (
        oxygen_asset_type <> 'CYLINDER_POOL' OR (cylinder_size_code IS NOT NULL AND btrim(cylinder_size_code) <> '')
    ),
    CONSTRAINT chk_oxygen_nonneg_gas_vol CHECK (gas_volume_per_cylinder_m3 IS NULL OR gas_volume_per_cylinder_m3 > 0),
    CONSTRAINT chk_oxygen_nonneg_storage CHECK (storage_capacity IS NULL OR storage_capacity >= 0),
    CONSTRAINT chk_oxygen_nonneg_flow CHECK (rated_flow_capacity IS NULL OR rated_flow_capacity >= 0),
    CONSTRAINT chk_oxygen_nonneg_lead_time CHECK (nominal_lead_time_days IS NULL OR nominal_lead_time_days >= 0),
    CONSTRAINT chk_oxygen_nonneg_reserve CHECK (safety_reserve_quantity IS NULL OR safety_reserve_quantity >= 0),
    CONSTRAINT chk_oxygen_cap_attest CHECK (
        (storage_capacity IS NULL AND rated_flow_capacity IS NULL)
        OR (capacity_verified_by IS NOT NULL AND capacity_verified_at IS NOT NULL)
    )
);

-- 3. Medicine profiles
CREATE TABLE IF NOT EXISTS resource_medicine_profiles (
    resource_id BIGINT PRIMARY KEY REFERENCES resources(id),
    medicine_code VARCHAR(60) NOT NULL,
    external_standard_code VARCHAR(60),
    external_code_system VARCHAR(40),
    generic_name VARCHAR(150) NOT NULL,
    brand_name VARCHAR(150),
    strength VARCHAR(60) NOT NULL,
    formulation VARCHAR(60) NOT NULL,
    route_of_administration VARCHAR(40),
    canonical_unit VARCHAR(30) NOT NULL,
    pack_size INTEGER,
    storage_requirement VARCHAR(40),
    nominal_lead_time_days DOUBLE PRECISION,
    criticality_tier VARCHAR(30),
    max_storage_capacity DOUBLE PRECISION,
    capacity_verified_by VARCHAR(100),
    capacity_verified_at TIMESTAMP(6) WITHOUT TIME ZONE,
    capacity_verification_remarks VARCHAR(500),
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_medicine_canonical_unit CHECK (LOWER(canonical_unit) IN (
        'tablets', 'capsules', 'vials', 'ampoules', 'bottles', 'bags',
        'sachets', 'syringes', 'units', 'ml', 'grams'
    )),
    CONSTRAINT chk_medicine_pack_size CHECK (pack_size IS NULL OR pack_size >= 1),
    CONSTRAINT chk_medicine_lead_time CHECK (nominal_lead_time_days IS NULL OR nominal_lead_time_days >= 0),
    CONSTRAINT chk_medicine_max_cap CHECK (max_storage_capacity IS NULL OR max_storage_capacity >= 0),
    CONSTRAINT chk_medicine_criticality CHECK (criticality_tier IS NULL OR criticality_tier IN ('VITAL', 'ESSENTIAL', 'NON_ESSENTIAL')),
    CONSTRAINT chk_medicine_storage_req CHECK (storage_requirement IS NULL OR storage_requirement IN ('AMBIENT', 'COLD_CHAIN_2_8C', 'CONTROLLED')),
    CONSTRAINT chk_medicine_cap_attest CHECK (
        max_storage_capacity IS NULL
        OR (capacity_verified_by IS NOT NULL AND capacity_verified_at IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS idx_medicine_profile_code
    ON resource_medicine_profiles (UPPER(medicine_code));

-- 4. Oxygen daily observations
CREATE TABLE IF NOT EXISTS oxygen_daily_observations (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    resource_id BIGINT NOT NULL REFERENCES resources(id),
    observation_date DATE NOT NULL,
    dataset_mode VARCHAR(30) NOT NULL DEFAULT 'GENUINE_HOSPITAL',
    unit_of_measurement VARCHAR(30) NOT NULL,
    opening_stock DOUBLE PRECISION,
    replenishment_received DOUBLE PRECISION,
    consumption_quantity DOUBLE PRECISION,
    demand_quantity DOUBLE PRECISION,
    unmet_demand_quantity DOUBLE PRECISION,
    loss_quantity DOUBLE PRECISION,
    audit_adjustment_signed DOUBLE PRECISION,
    closing_stock DOUBLE PRECISION,
    empty_cylinders_on_hand INTEGER,
    flow_unit VARCHAR(30),
    avg_flow_rate DOUBLE PRECISION,
    peak_flow_rate DOUBLE PRECISION,
    uptime_hours DOUBLE PRECISION,
    supplier_order_placed_qty DOUBLE PRECISION,
    expected_delivery_date DATE,
    actual_lead_time_days DOUBLE PRECISION,
    data_reliability VARCHAR(30) NOT NULL,
    data_source VARCHAR(150) NOT NULL,
    remarks VARCHAR(500),
    import_batch_id BIGINT REFERENCES import_batches(id),
    verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    verified_by VARCHAR(100),
    verified_at TIMESTAMP(6) WITHOUT TIME ZONE,
    rejection_reason_code VARCHAR(40),
    verification_remarks VARCHAR(500),
    recorded_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_oxygen_obs_res_date_mode UNIQUE (resource_id, observation_date, dataset_mode),
    CONSTRAINT chk_oxygen_obs_dataset_mode CHECK (dataset_mode = 'GENUINE_HOSPITAL'),
    CONSTRAINT chk_oxygen_obs_verification CHECK (verification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_oxygen_obs_reliability CHECK (data_reliability IN ('CONFIRMED', 'ESTIMATED', 'UNKNOWN')),
    CONSTRAINT chk_oxygen_obs_rejection_reason CHECK (rejection_reason_code IS NULL OR rejection_reason_code IN (
        'UNIT_MISMATCH', 'RECONCILIATION_ERROR', 'SOURCE_UNVERIFIED', 'POSSIBLE_DUPLICATE',
        'IMPLAUSIBLE_VALUE', 'WRONG_ASSET_IDENTITY', 'DATA_QUALITY_INSUFFICIENT', 'OTHER'
    )),
    CONSTRAINT chk_oxygen_obs_nonneg CHECK (
        (opening_stock IS NULL OR opening_stock >= 0) AND
        (replenishment_received IS NULL OR replenishment_received >= 0) AND
        (consumption_quantity IS NULL OR consumption_quantity >= 0) AND
        (demand_quantity IS NULL OR demand_quantity >= 0) AND
        (unmet_demand_quantity IS NULL OR unmet_demand_quantity >= 0) AND
        (loss_quantity IS NULL OR loss_quantity >= 0) AND
        (closing_stock IS NULL OR closing_stock >= 0) AND
        (empty_cylinders_on_hand IS NULL OR empty_cylinders_on_hand >= 0) AND
        (avg_flow_rate IS NULL OR avg_flow_rate >= 0) AND
        (peak_flow_rate IS NULL OR peak_flow_rate >= 0) AND
        (uptime_hours IS NULL OR (uptime_hours >= 0 AND uptime_hours <= 24)) AND
        (supplier_order_placed_qty IS NULL OR supplier_order_placed_qty >= 0) AND
        (actual_lead_time_days IS NULL OR actual_lead_time_days >= 0)
    )
);

CREATE INDEX IF NOT EXISTS idx_oxygen_obs_resource ON oxygen_daily_observations (resource_id);
CREATE INDEX IF NOT EXISTS idx_oxygen_obs_date ON oxygen_daily_observations (observation_date);
CREATE INDEX IF NOT EXISTS idx_oxygen_obs_verification ON oxygen_daily_observations (verification_status);
CREATE INDEX IF NOT EXISTS idx_oxygen_obs_batch ON oxygen_daily_observations (import_batch_id);

-- 5. Medicine daily observations
CREATE TABLE IF NOT EXISTS medicine_daily_observations (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    resource_id BIGINT NOT NULL REFERENCES resources(id),
    observation_date DATE NOT NULL,
    dataset_mode VARCHAR(30) NOT NULL DEFAULT 'GENUINE_HOSPITAL',
    unit_of_measurement VARCHAR(30) NOT NULL,
    opening_stock DOUBLE PRECISION NOT NULL,
    replenishment_received DOUBLE PRECISION NOT NULL,
    quantity_issued_dispensed DOUBLE PRECISION NOT NULL,
    consumption_quantity DOUBLE PRECISION,
    demand_quantity DOUBLE PRECISION,
    unmet_demand_quantity DOUBLE PRECISION,
    return_to_stock_quantity DOUBLE PRECISION,
    expired_quantity DOUBLE PRECISION NOT NULL,
    write_off_damaged_quantity DOUBLE PRECISION NOT NULL,
    audit_adjustment_signed DOUBLE PRECISION,
    adjustment_remarks VARCHAR(500),
    closing_stock DOUBLE PRECISION NOT NULL,
    stockout_flag BOOLEAN NOT NULL,
    supplier_order_placed_qty DOUBLE PRECISION,
    expected_delivery_date DATE,
    actual_lead_time_days DOUBLE PRECISION,
    primary_batch_reference VARCHAR(100),
    data_reliability VARCHAR(30) NOT NULL,
    data_source VARCHAR(150) NOT NULL,
    remarks VARCHAR(500),
    import_batch_id BIGINT REFERENCES import_batches(id),
    verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    verified_by VARCHAR(100),
    verified_at TIMESTAMP(6) WITHOUT TIME ZONE,
    rejection_reason_code VARCHAR(40),
    verification_remarks VARCHAR(500),
    recorded_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_medicine_obs_res_date_mode UNIQUE (resource_id, observation_date, dataset_mode),
    CONSTRAINT chk_medicine_obs_dataset_mode CHECK (dataset_mode = 'GENUINE_HOSPITAL'),
    CONSTRAINT chk_medicine_obs_verification CHECK (verification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_medicine_obs_reliability CHECK (data_reliability IN ('CONFIRMED', 'ESTIMATED', 'UNKNOWN')),
    CONSTRAINT chk_medicine_obs_rejection_reason CHECK (rejection_reason_code IS NULL OR rejection_reason_code IN (
        'UNIT_MISMATCH', 'RECONCILIATION_ERROR', 'SOURCE_UNVERIFIED', 'POSSIBLE_DUPLICATE',
        'IMPLAUSIBLE_VALUE', 'WRONG_ASSET_IDENTITY', 'DATA_QUALITY_INSUFFICIENT', 'OTHER'
    )),
    CONSTRAINT chk_medicine_obs_nonneg CHECK (
        opening_stock >= 0 AND
        replenishment_received >= 0 AND
        quantity_issued_dispensed >= 0 AND
        (consumption_quantity IS NULL OR consumption_quantity >= 0) AND
        (demand_quantity IS NULL OR demand_quantity >= 0) AND
        (unmet_demand_quantity IS NULL OR unmet_demand_quantity >= 0) AND
        (return_to_stock_quantity IS NULL OR return_to_stock_quantity >= 0) AND
        expired_quantity >= 0 AND
        write_off_damaged_quantity >= 0 AND
        closing_stock >= 0 AND
        (supplier_order_placed_qty IS NULL OR supplier_order_placed_qty >= 0) AND
        (actual_lead_time_days IS NULL OR actual_lead_time_days >= 0)
    )
);

CREATE INDEX IF NOT EXISTS idx_medicine_obs_resource ON medicine_daily_observations (resource_id);
CREATE INDEX IF NOT EXISTS idx_medicine_obs_date ON medicine_daily_observations (observation_date);
CREATE INDEX IF NOT EXISTS idx_medicine_obs_verification ON medicine_daily_observations (verification_status);
CREATE INDEX IF NOT EXISTS idx_medicine_obs_batch ON medicine_daily_observations (import_batch_id);

-- 6. Medicine batch movements
CREATE TABLE IF NOT EXISTS medicine_batch_movements (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    medicine_observation_id BIGINT REFERENCES medicine_daily_observations(id),
    resource_id BIGINT NOT NULL REFERENCES resources(id),
    observation_date DATE NOT NULL,
    batch_number VARCHAR(100) NOT NULL,
    expiry_date DATE,
    supplier_name VARCHAR(150),
    movement_type VARCHAR(30) NOT NULL,
    quantity DOUBLE PRECISION NOT NULL,
    unit_of_measurement VARCHAR(30) NOT NULL,
    actual_lead_time_days DOUBLE PRECISION,
    data_reliability VARCHAR(30) NOT NULL,
    data_source VARCHAR(150) NOT NULL,
    remarks VARCHAR(500),
    import_batch_id BIGINT REFERENCES import_batches(id),
    verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    recorded_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_med_batch_movement_type CHECK (movement_type IN (
        'RECEIPT', 'DISPENSE', 'RETURN', 'EXPIRY', 'WRITE_OFF',
        'OPENING_AUDIT', 'CLOSING_AUDIT', 'ADJUSTMENT'
    )),
    CONSTRAINT chk_med_batch_verification CHECK (verification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_med_batch_reliability CHECK (data_reliability IN ('CONFIRMED', 'ESTIMATED', 'UNKNOWN')),
    CONSTRAINT chk_med_batch_qty_nonneg CHECK (quantity >= 0),
    CONSTRAINT chk_med_batch_lead_time CHECK (actual_lead_time_days IS NULL OR actual_lead_time_days >= 0)
);

CREATE INDEX IF NOT EXISTS idx_med_batch_obs ON medicine_batch_movements (medicine_observation_id);
CREATE INDEX IF NOT EXISTS idx_med_batch_res_date ON medicine_batch_movements (resource_id, observation_date);
CREATE INDEX IF NOT EXISTS idx_med_batch_import ON medicine_batch_movements (import_batch_id);

-- 7. Asset-specific DQ-V2 assessments (separate from legacy bed data_quality_assessments)
CREATE TABLE IF NOT EXISTS asset_dq_assessments (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    observation_type VARCHAR(20) NOT NULL,
    observation_id BIGINT NOT NULL,
    resource_id BIGINT NOT NULL REFERENCES resources(id),
    quality_score DOUBLE PRECISION NOT NULL,
    quality_level VARCHAR(30) NOT NULL,
    completeness_score DOUBLE PRECISION NOT NULL,
    consistency_score DOUBLE PRECISION NOT NULL,
    reliability_score DOUBLE PRECISION NOT NULL,
    freshness_score DOUBLE PRECISION NOT NULL,
    wall_clock_freshness_score DOUBLE PRECISION NOT NULL,
    series_gap_days INTEGER,
    missing_fields VARCHAR(1000),
    quality_issues VARCHAR(2000),
    assessment_version VARCHAR(30) NOT NULL DEFAULT 'DQ-V2',
    assessed_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_asset_dq_obs UNIQUE (observation_type, observation_id),
    CONSTRAINT chk_asset_dq_type CHECK (observation_type IN ('BED', 'OXYGEN', 'MEDICINE')),
    CONSTRAINT chk_asset_dq_level CHECK (quality_level IN ('HIGH', 'MEDIUM', 'LOW', 'INSUFFICIENT')),
    CONSTRAINT chk_asset_dq_scores CHECK (
        quality_score >= 0 AND quality_score <= 100 AND
        completeness_score >= 0 AND completeness_score <= 100 AND
        consistency_score >= 0 AND consistency_score <= 100 AND
        reliability_score >= 0 AND reliability_score <= 100 AND
        freshness_score >= 0 AND freshness_score <= 100 AND
        wall_clock_freshness_score >= 0 AND wall_clock_freshness_score <= 100
    )
);

CREATE INDEX IF NOT EXISTS idx_asset_dq_resource ON asset_dq_assessments (resource_id);
CREATE INDEX IF NOT EXISTS idx_asset_dq_level ON asset_dq_assessments (quality_level);

-- 8. Append-only audit events
CREATE TABLE IF NOT EXISTS observation_audit_events (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    entity_type VARCHAR(50) NOT NULL,
    entity_id BIGINT NOT NULL,
    action VARCHAR(60) NOT NULL,
    previous_status VARCHAR(60),
    new_status VARCHAR(60),
    actor_username VARCHAR(100) NOT NULL,
    actor_role VARCHAR(40) NOT NULL,
    reason_code VARCHAR(60),
    remarks VARCHAR(1000),
    details_json TEXT,
    occurred_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_entity ON observation_audit_events (entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_audit_occurred_at ON observation_audit_events (occurred_at);
CREATE INDEX IF NOT EXISTS idx_audit_actor ON observation_audit_events (actor_username);
