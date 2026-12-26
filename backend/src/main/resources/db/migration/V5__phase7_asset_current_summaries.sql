-- ResourceSync Phase 7 — V5: Asset-specific current-state summaries for oxygen and medicines (unit-isolated).
-- Keeps resource_current_status dedicated to beds without mixing incompatible units.

CREATE TABLE IF NOT EXISTS asset_current_summaries (
    resource_id BIGINT PRIMARY KEY REFERENCES resources(id),
    asset_class VARCHAR(20) NOT NULL,
    unit_of_measurement VARCHAR(30) NOT NULL,
    as_of_date DATE NOT NULL,
    source_observation_id BIGINT NOT NULL,
    verified_by VARCHAR(100) NOT NULL,
    closing_stock DOUBLE PRECISION,
    latest_flow_rate DOUBLE PRECISION,
    flow_unit VARCHAR(30),
    uptime_hours DOUBLE PRECISION,
    stockout_flag BOOLEAN,
    data_reliability VARCHAR(30) NOT NULL,
    data_source VARCHAR(150) NOT NULL,
    last_updated_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_asset_summary_class CHECK (asset_class IN ('OXYGEN', 'MEDICINE')),
    CONSTRAINT chk_asset_summary_reliability CHECK (data_reliability IN ('CONFIRMED', 'ESTIMATED', 'UNKNOWN'))
);
