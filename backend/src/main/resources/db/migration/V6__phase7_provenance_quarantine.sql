-- ResourceSync Phase 7 — V6: Additive provenance classification and quarantine flags.
-- Non-destructive: preserves all existing rows, verification statuses, safety_threshold_percentage=20,
-- alert #29 historical threshold=25, DQ-V1 records, and audit history.
-- Never deletes historical snapshots or unknown-provenance records.

-- 1. resources
ALTER TABLE resources
    ADD COLUMN IF NOT EXISTS provenance_status VARCHAR(30) NOT NULL DEFAULT 'UNVERIFIED_PENDING_REVIEW',
    ADD COLUMN IF NOT EXISTS quarantined BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS provenance_notes VARCHAR(1000);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_resources_provenance_status') THEN
        ALTER TABLE resources
            ADD CONSTRAINT chk_resources_provenance_status
            CHECK (provenance_status IN (
                'CONFIRMED_GENUINE',
                'CONFIRMED_SYNTHETIC',
                'UNKNOWN_PROVENANCE',
                'UNVERIFIED_PENDING_REVIEW'
            ));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_resources_quarantined ON resources (quarantined);
CREATE INDEX IF NOT EXISTS idx_resources_provenance_status ON resources (provenance_status);

-- 2. resource_daily_snapshots
ALTER TABLE resource_daily_snapshots
    ADD COLUMN IF NOT EXISTS provenance_status VARCHAR(30) NOT NULL DEFAULT 'UNVERIFIED_PENDING_REVIEW',
    ADD COLUMN IF NOT EXISTS quarantined BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS provenance_notes VARCHAR(1000);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_snapshots_provenance_status') THEN
        ALTER TABLE resource_daily_snapshots
            ADD CONSTRAINT chk_snapshots_provenance_status
            CHECK (provenance_status IN (
                'CONFIRMED_GENUINE',
                'CONFIRMED_SYNTHETIC',
                'UNKNOWN_PROVENANCE',
                'UNVERIFIED_PENDING_REVIEW'
            ));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_snapshots_quarantined ON resource_daily_snapshots (quarantined);
CREATE INDEX IF NOT EXISTS idx_snapshots_provenance_status ON resource_daily_snapshots (provenance_status);

-- 3. resource_current_status
ALTER TABLE resource_current_status
    ADD COLUMN IF NOT EXISTS provenance_status VARCHAR(30) NOT NULL DEFAULT 'UNVERIFIED_PENDING_REVIEW',
    ADD COLUMN IF NOT EXISTS quarantined BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS provenance_notes VARCHAR(1000);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_current_status_provenance_status') THEN
        ALTER TABLE resource_current_status
            ADD CONSTRAINT chk_current_status_provenance_status
            CHECK (provenance_status IN (
                'CONFIRMED_GENUINE',
                'CONFIRMED_SYNTHETIC',
                'UNKNOWN_PROVENANCE',
                'UNVERIFIED_PENDING_REVIEW'
            ));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_current_status_quarantined ON resource_current_status (quarantined);

-- 4. resource_shortage_alerts
ALTER TABLE resource_shortage_alerts
    ADD COLUMN IF NOT EXISTS provenance_status VARCHAR(30) NOT NULL DEFAULT 'UNVERIFIED_PENDING_REVIEW',
    ADD COLUMN IF NOT EXISTS quarantined BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS provenance_notes VARCHAR(1000);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_alerts_provenance_status') THEN
        ALTER TABLE resource_shortage_alerts
            ADD CONSTRAINT chk_alerts_provenance_status
            CHECK (provenance_status IN (
                'CONFIRMED_GENUINE',
                'CONFIRMED_SYNTHETIC',
                'UNKNOWN_PROVENANCE',
                'UNVERIFIED_PENDING_REVIEW'
            ));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_alerts_quarantined ON resource_shortage_alerts (quarantined);

-- 5. Evidence-based quarantine of ICU-BED-001 and its associated legacy records.
-- Classification: UNKNOWN_PROVENANCE (strong dev/demo indicators; not explicitly tagged SYNTHETIC_SIMULATION,
-- and zero documentary evidence of genuine partner-hospital origin).
-- Preserves active=TRUE, safety_threshold_percentage=20, verification statuses, quantities, and DQ-V1 rows.

UPDATE resources
SET provenance_status = 'UNKNOWN_PROVENANCE',
    quarantined = TRUE,
    provenance_notes = 'Phase 7 provenance investigation (2026-12-25): created 2026-11-06 11:12:47 during initial setup under placeholder hospital profile (hospital@example.com, 9876543210); reused in synthetic CSV batches #4/#6/#9; lacks hospital asset register, verified subtype, and attested capacity. Quarantined from genuine-data readiness until documented hospital verification.'
WHERE id = 1
  AND resource_code = 'ICU-BED-001'
  AND provenance_status = 'UNVERIFIED_PENDING_REVIEW';

UPDATE resource_daily_snapshots
SET provenance_status = 'UNKNOWN_PROVENANCE',
    quarantined = TRUE,
    provenance_notes = 'Phase 7 provenance investigation (2026-12-25): entered 2026-11-09 01:07:13 (7m47s after synthetic batch #9 resourcesync_upload_test.csv) with identical 44/12/28/4 tuple to illustrative test snapshot #36004; approved 2026-11-10 without documentary evidence. Historical APPROVED status preserved; excluded from genuine readiness and ML datasets.'
WHERE id = 36007
  AND resource_id = 1
  AND provenance_status = 'UNVERIFIED_PENDING_REVIEW';

UPDATE resource_daily_snapshots
SET provenance_status = 'UNKNOWN_PROVENANCE',
    quarantined = TRUE,
    provenance_notes = 'Phase 7 provenance investigation (2026-12-25): entered 2026-11-10 12:17:54 (40/15/20/5, ESTIMATED, blank remarks, no hospital document); rejected 2026-12-24 with non-clinical remark "nothing to say". Historical REJECTED status preserved; quarantined from genuine readiness and ML datasets.'
WHERE id = 36008
  AND resource_id = 1
  AND provenance_status = 'UNVERIFIED_PENDING_REVIEW';

UPDATE resource_daily_snapshots
SET provenance_status = 'UNKNOWN_PROVENANCE',
    quarantined = TRUE,
    provenance_notes = 'Phase 7 provenance investigation (2026-12-25): entered 2026-12-25 08:01:29 with round figures 50/20/10/20, blank remarks, and no source document on quarantined ICU-BED-001. Historical PENDING status preserved; quarantined pending documentary hospital evidence.'
WHERE id = 36009
  AND resource_id = 1
  AND provenance_status = 'UNVERIFIED_PENDING_REVIEW';

UPDATE resource_current_status
SET provenance_status = 'UNKNOWN_PROVENANCE',
    quarantined = TRUE,
    provenance_notes = 'Phase 7 provenance investigation (2026-12-25): last_updated_at (2026-11-10 12:17:54.906856) is 50 ms after snapshot #36008 (later REJECTED on 2026-12-24) with identical 40/15/20/5 ESTIMATED quantities. Values preserved for audit; quarantined and must not be treated as genuine current operational stock.'
WHERE id = 1
  AND resource_id = 1
  AND provenance_status = 'UNVERIFIED_PENDING_REVIEW';

UPDATE resource_shortage_alerts
SET provenance_status = 'UNKNOWN_PROVENANCE',
    quarantined = TRUE,
    provenance_notes = 'Phase 7 provenance investigation (2026-12-25): generated 2026-12-15 from unverified ICU-BED-001 total=40 (matching REJECTED snapshot #36008 / current status #1; 5.62/40=14.05%) and threshold 25% with unverified forecast provenance. Historical NEW status and threshold 25% preserved; quarantined and not a genuine current operational warning.'
WHERE id = 29
  AND resource_id = 1
  AND provenance_status = 'UNVERIFIED_PENDING_REVIEW';

-- 6. Append-only audit events documenting the exact pre-remediation values and quarantine actions.
INSERT INTO observation_audit_events (
    entity_type, entity_id, action, previous_status, new_status,
    actor_username, actor_role, reason_code, remarks, details_json, occurred_at
)
SELECT
    'RESOURCE', 1, 'PROVENANCE_QUARANTINED', 'UNVERIFIED_PENDING_REVIEW', 'UNKNOWN_PROVENANCE',
    'system', 'SYSTEM', 'UNKNOWN_PROVENANCE',
    'Quarantined ICU-BED-001 pending documentary hospital evidence; safety_threshold_percentage=20 and active=TRUE preserved.',
    '{"resourceCode":"ICU-BED-001","createdAt":"2026-11-06T11:12:47.710497","safetyThresholdPercentage":20,"hospitalEmail":"hospital@example.com","reusedInSyntheticBatches":[4,6,9],"quarantined":true}',
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM resources WHERE id = 1 AND resource_code = 'ICU-BED-001')
  AND NOT EXISTS (
      SELECT 1 FROM observation_audit_events
      WHERE entity_type = 'RESOURCE' AND entity_id = 1 AND action = 'PROVENANCE_QUARANTINED'
  );

INSERT INTO observation_audit_events (
    entity_type, entity_id, action, previous_status, new_status,
    actor_username, actor_role, reason_code, remarks, details_json, occurred_at
)
SELECT
    'BED_SNAPSHOT', 36007, 'PROVENANCE_QUARANTINED', 'APPROVED/UNVERIFIED_PENDING_REVIEW', 'APPROVED/UNKNOWN_PROVENANCE',
    'system', 'SYSTEM', 'UNKNOWN_PROVENANCE',
    'Quarantined snapshot #36007 (44/12/28/4) — identical quantities entered 7m47s after synthetic batch #9 #36004; excluded from readiness and ML datasets.',
    '{"snapshotDate":"2026-11-09","total":44,"available":12,"inUse":28,"unavailable":4,"verificationStatus":"APPROVED","verifiedBy":"admin","correlatedSyntheticSnapshot":36004,"quarantined":true}',
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM resource_daily_snapshots WHERE id = 36007 AND resource_id = 1)
  AND NOT EXISTS (
      SELECT 1 FROM observation_audit_events
      WHERE entity_type = 'BED_SNAPSHOT' AND entity_id = 36007 AND action = 'PROVENANCE_QUARANTINED'
  );

INSERT INTO observation_audit_events (
    entity_type, entity_id, action, previous_status, new_status,
    actor_username, actor_role, reason_code, remarks, details_json, occurred_at
)
SELECT
    'BED_SNAPSHOT', 36008, 'PROVENANCE_QUARANTINED', 'REJECTED/UNVERIFIED_PENDING_REVIEW', 'REJECTED/UNKNOWN_PROVENANCE',
    'system', 'SYSTEM', 'UNKNOWN_PROVENANCE',
    'Quarantined rejected snapshot #36008 (40/15/20/5, ESTIMATED); historical REJECTED status preserved.',
    '{"snapshotDate":"2026-11-10","total":40,"available":15,"inUse":20,"unavailable":5,"verificationStatus":"REJECTED","verifiedBy":"admin","verificationRemarks":"nothing to say","quarantined":true}',
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM resource_daily_snapshots WHERE id = 36008 AND resource_id = 1)
  AND NOT EXISTS (
      SELECT 1 FROM observation_audit_events
      WHERE entity_type = 'BED_SNAPSHOT' AND entity_id = 36008 AND action = 'PROVENANCE_QUARANTINED'
  );

INSERT INTO observation_audit_events (
    entity_type, entity_id, action, previous_status, new_status,
    actor_username, actor_role, reason_code, remarks, details_json, occurred_at
)
SELECT
    'BED_SNAPSHOT', 36009, 'PROVENANCE_QUARANTINED', 'PENDING/UNVERIFIED_PENDING_REVIEW', 'PENDING/UNKNOWN_PROVENANCE',
    'system', 'SYSTEM', 'UNKNOWN_PROVENANCE',
    'Quarantined pending snapshot #36009 (50/20/10/20); excluded from approval and genuine readiness pending documentary hospital evidence.',
    '{"snapshotDate":"2026-12-25","total":50,"available":20,"inUse":10,"unavailable":20,"verificationStatus":"PENDING","quarantined":true}',
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM resource_daily_snapshots WHERE id = 36009 AND resource_id = 1)
  AND NOT EXISTS (
      SELECT 1 FROM observation_audit_events
      WHERE entity_type = 'BED_SNAPSHOT' AND entity_id = 36009 AND action = 'PROVENANCE_QUARANTINED'
  );

INSERT INTO observation_audit_events (
    entity_type, entity_id, action, previous_status, new_status,
    actor_username, actor_role, reason_code, remarks, details_json, occurred_at
)
SELECT
    'CURRENT_STATUS', 1, 'PROVENANCE_QUARANTINED', 'UNVERIFIED_PENDING_REVIEW', 'UNKNOWN_PROVENANCE',
    'system', 'SYSTEM', 'UNKNOWN_PROVENANCE',
    'Quarantined current status #1 derived 50 ms after rejected snapshot #36008 (40/15/20/5, ESTIMATED). Pre-remediation quantities retained in audit record.',
    '{"resourceId":1,"total":40,"available":15,"inUse":20,"unavailable":5,"dataReliability":"ESTIMATED","dataSource":"HOSPITAL_MANUAL_ENTRY","lastUpdatedAt":"2026-11-10T12:17:54.906856","correlatedRejectedSnapshotId":36008,"quarantined":true}',
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM resource_current_status WHERE id = 1 AND resource_id = 1)
  AND NOT EXISTS (
      SELECT 1 FROM observation_audit_events
      WHERE entity_type = 'CURRENT_STATUS' AND entity_id = 1 AND action = 'PROVENANCE_QUARANTINED'
  );

INSERT INTO observation_audit_events (
    entity_type, entity_id, action, previous_status, new_status,
    actor_username, actor_role, reason_code, remarks, details_json, occurred_at
)
SELECT
    'SHORTAGE_ALERT', 29, 'PROVENANCE_QUARANTINED', 'NEW/UNVERIFIED_PENDING_REVIEW', 'NEW/UNKNOWN_PROVENANCE',
    'system', 'SYSTEM', 'UNKNOWN_PROVENANCE',
    'Quarantined alert #29 (computed from unverified total=40 and threshold=25%); historical NEW status and threshold 25% preserved.',
    '{"alertKey":"GENUINE_HOSPITAL:1:2026-11-11","severity":"CRITICAL","predictedShortageDate":"2026-11-11","predictedAvailableQuantity":5.62,"availabilityPercentage":14.05,"safetyThresholdPercentage":25,"createdAt":"2026-12-15T17:16:41.256735","quarantined":true}',
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM resource_shortage_alerts WHERE id = 29 AND resource_id = 1)
  AND NOT EXISTS (
      SELECT 1 FROM observation_audit_events
      WHERE entity_type = 'SHORTAGE_ALERT' AND entity_id = 29 AND action = 'PROVENANCE_QUARANTINED'
  );
