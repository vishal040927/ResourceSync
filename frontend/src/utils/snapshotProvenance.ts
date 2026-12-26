import type { ResourceDailySnapshot } from "../types/snapshot";

const BLOCKED_PROVENANCE_STATUSES = new Set([
  "UNKNOWN_PROVENANCE",
  "CONFIRMED_SYNTHETIC",
]);

const PERMITTED_NON_QUARANTINED_PROVENANCE = new Set([
  "CONFIRMED_GENUINE",
  "UNVERIFIED_PENDING_REVIEW",
]);

export interface SnapshotProvenanceState {
  statusLabel: string | null;
  quarantined: boolean;
  approvalBlocked: boolean;
  warningTitle: string | null;
  warningMessage: string | null;
  approveDisabledReason: string | null;
}

export function getSnapshotProvenanceState(
  snapshot: Pick<ResourceDailySnapshot, "provenanceStatus" | "quarantined">,
): SnapshotProvenanceState {
  const rawStatus = snapshot.provenanceStatus?.trim().toUpperCase() || null;
  const isQuarantined =
    snapshot.quarantined === true ||
    (rawStatus !== null && BLOCKED_PROVENANCE_STATUSES.has(rawStatus));

  if (isQuarantined) {
    const label = rawStatus ?? "UNKNOWN_PROVENANCE";
    const isSynthetic = rawStatus === "CONFIRMED_SYNTHETIC";
    return {
      statusLabel: `QUARANTINED · ${label}`,
      quarantined: true,
      approvalBlocked: true,
      warningTitle: `QUARANTINED · ${label}`,
      warningMessage: isSynthetic
        ? "Confirmed synthetic or test-origin record. This observation cannot be approved or treated as genuine operational hospital data."
        : "Quarantined provenance. This observation cannot be approved or treated as verified genuine hospital data until provenance is verified.",
      approveDisabledReason: isSynthetic
        ? "Cannot approve a confirmed synthetic record"
        : "Cannot approve a quarantined record pending provenance verification",
    };
  }

  if (
    rawStatus === null ||
    !PERMITTED_NON_QUARANTINED_PROVENANCE.has(rawStatus)
  ) {
    const label = rawStatus
      ? `UNVERIFIED · ${rawStatus}`
      : "PROVENANCE NOT RECORDED";
    return {
      statusLabel: label,
      quarantined: false,
      approvalBlocked: true,
      warningTitle: label,
      warningMessage:
        "Provenance metadata is missing or unrecognized. Do not treat this observation as verified genuine hospital data; approval is disabled.",
      approveDisabledReason:
        "Cannot approve an observation with missing or unrecognized provenance metadata",
    };
  }

  return {
    statusLabel: null,
    quarantined: false,
    approvalBlocked: false,
    warningTitle: null,
    warningMessage: null,
    approveDisabledReason: null,
  };
}
