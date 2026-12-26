-- Allow isolated SYNTHETIC_EXPERIMENT dataset_mode on oxygen and medicine daily observations
-- while preserving GENUINE_HOSPITAL as the default and operational scope.

ALTER TABLE oxygen_daily_observations
    DROP CONSTRAINT IF EXISTS chk_oxygen_obs_dataset_mode;

ALTER TABLE oxygen_daily_observations
    ADD CONSTRAINT chk_oxygen_obs_dataset_mode
    CHECK (dataset_mode IN ('GENUINE_HOSPITAL', 'SYNTHETIC_EXPERIMENT'));

ALTER TABLE medicine_daily_observations
    DROP CONSTRAINT IF EXISTS chk_medicine_obs_dataset_mode;

ALTER TABLE medicine_daily_observations
    ADD CONSTRAINT chk_medicine_obs_dataset_mode
    CHECK (dataset_mode IN ('GENUINE_HOSPITAL', 'SYNTHETIC_EXPERIMENT'));
