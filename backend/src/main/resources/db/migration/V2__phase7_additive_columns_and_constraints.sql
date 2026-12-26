-- ResourceSync Phase 7 — V2: Additive columns and core invariants on existing baseline tables.
-- V1 represents the pre-Phase-7 10-table baseline schema (resourcesync_pre_phase7_20261225_190148.dump).
-- Preserves all existing operational records and live ICU-BED-001 safety_threshold_percentage = 20.

-- 1. resources: add asset_class and backfill ICU-BED-001 only after verifying identity and category.
ALTER TABLE resources
    ADD COLUMN IF NOT EXISTS asset_class VARCHAR(20);

UPDATE resources r
SET asset_class = 'BED'
WHERE r.resource_code = 'ICU-BED-001'
  AND r.asset_class IS NULL
  AND EXISTS (
      SELECT 1
      FROM resource_categories rc
      WHERE rc.id = r.category_id
        AND rc.category_code = 'ICU_BED'
  );

DO $$
DECLARE
    null_asset_count INTEGER;
BEGIN
    SELECT count(*) INTO null_asset_count FROM resources WHERE asset_class IS NULL;
    IF null_asset_count > 0 THEN
        RAISE EXCEPTION 'Cannot enforce NOT NULL on resources.asset_class: % row(s) have unverified asset_class', null_asset_count;
    END IF;
END $$;

ALTER TABLE resources
    ALTER COLUMN asset_class SET NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_resources_asset_class'
    ) THEN
        ALTER TABLE resources
            ADD CONSTRAINT chk_resources_asset_class
            CHECK (asset_class IN ('BED', 'OXYGEN', 'MEDICINE'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_resource_asset_class
    ON resources (asset_class);

-- 2. departments: case-insensitive unique code per hospital after pre-flight validation.
DO $$
DECLARE
    null_code_count INTEGER;
    dup_code_count INTEGER;
BEGIN
    SELECT count(*) INTO null_code_count
    FROM departments
    WHERE department_code IS NULL OR btrim(department_code) = '';

    IF null_code_count > 0 THEN
        RAISE EXCEPTION 'Cannot enforce unique department_code: % row(s) have NULL/blank department_code', null_code_count;
    END IF;

    SELECT count(*) INTO dup_code_count
    FROM (
        SELECT hospital_id, UPPER(department_code)
        FROM departments
        GROUP BY hospital_id, UPPER(department_code)
        HAVING count(*) > 1
    ) d;

    IF dup_code_count > 0 THEN
        RAISE EXCEPTION 'Cannot enforce unique department_code: % duplicate (hospital_id, UPPER(department_code)) group(s)', dup_code_count;
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uk_department_hospital_code
    ON departments (hospital_id, UPPER(department_code));

-- 3. hospitals: enforce at most one active partner hospital per deployment.
DO $$
DECLARE
    active_hosp_count INTEGER;
BEGIN
    SELECT count(*) INTO active_hosp_count
    FROM hospitals
    WHERE active = TRUE;

    IF active_hosp_count <> 1 THEN
        RAISE EXCEPTION 'Expected exactly 1 active hospital, found %', active_hosp_count;
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uk_single_active_hospital
    ON hospitals ((TRUE))
    WHERE active = TRUE;

-- 4. import_batches: template_type and uploaded_by provenance columns.
ALTER TABLE import_batches
    ADD COLUMN IF NOT EXISTS template_type VARCHAR(40) NOT NULL DEFAULT 'BED_SNAPSHOT_V1',
    ADD COLUMN IF NOT EXISTS uploaded_by VARCHAR(100);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_import_batch_template_type'
    ) THEN
        ALTER TABLE import_batches
            ADD CONSTRAINT chk_import_batch_template_type
            CHECK (template_type IN (
                'BED_SNAPSHOT_V1',
                'BED_SNAPSHOT_V2',
                'OXYGEN_DAILY_V1',
                'MEDICINE_DAILY_V1',
                'MEDICINE_BATCH_V1'
            ));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_import_batch_template_type
    ON import_batches (template_type);

-- 5. resource_daily_snapshots: batch provenance, census cutoff time, structured rejection reason code.
ALTER TABLE resource_daily_snapshots
    ADD COLUMN IF NOT EXISTS import_batch_id BIGINT,
    ADD COLUMN IF NOT EXISTS census_cutoff_time TIME WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS rejection_reason_code VARCHAR(40);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_snapshot_import_batch'
    ) THEN
        ALTER TABLE resource_daily_snapshots
            ADD CONSTRAINT fk_snapshot_import_batch
            FOREIGN KEY (import_batch_id) REFERENCES import_batches(id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_snapshot_rejection_reason'
    ) THEN
        ALTER TABLE resource_daily_snapshots
            ADD CONSTRAINT chk_snapshot_rejection_reason
            CHECK (rejection_reason_code IS NULL OR rejection_reason_code IN (
                'UNIT_MISMATCH',
                'RECONCILIATION_ERROR',
                'SOURCE_UNVERIFIED',
                'POSSIBLE_DUPLICATE',
                'IMPLAUSIBLE_VALUE',
                'WRONG_ASSET_IDENTITY',
                'DATA_QUALITY_INSUFFICIENT',
                'OTHER'
            ));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_snapshot_import_batch
    ON resource_daily_snapshots (import_batch_id);

-- 6. resource_current_status: authoritative snapshot provenance.
ALTER TABLE resource_current_status
    ADD COLUMN IF NOT EXISTS source_snapshot_id BIGINT,
    ADD COLUMN IF NOT EXISTS as_of_date DATE,
    ADD COLUMN IF NOT EXISTS verified_by VARCHAR(100);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_current_status_source_snapshot'
    ) THEN
        ALTER TABLE resource_current_status
            ADD CONSTRAINT fk_current_status_source_snapshot
            FOREIGN KEY (source_snapshot_id) REFERENCES resource_daily_snapshots(id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_current_status_source_snapshot
    ON resource_current_status (source_snapshot_id);
