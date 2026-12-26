import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  approveUnifiedObservation,
  getEntityAuditEvents,
  getUnifiedVerificationQueue,
  rejectUnifiedObservation,
} from "../api/phase7Api";
import { useAuth } from "../context/useAuth";
import {
  REJECTION_REASON_CODES,
  type AssetClass,
  type ObservationAuditEvent,
  type RejectionReasonCode,
  type UnifiedQueueItem,
} from "../types/phase7";

function entityTypeFor(assetClass: UnifiedQueueItem["assetClass"]): string {
  switch (assetClass) {
    case "BED":
      return "BED_SNAPSHOT";
    case "OXYGEN":
      return "OXYGEN_OBSERVATION";
    case "MEDICINE":
      return "MEDICINE_OBSERVATION";
  }
}

export default function UnifiedVerificationPanel({
  refreshSignal = 0,
  onVerified,
}: {
  refreshSignal?: number;
  onVerified: () => void;
}) {
  const { user } = useAuth();
  const canVerify = user?.role === "ADMIN" || user?.role === "MANAGER";

  const [tab, setTab] = useState<"PENDING" | "APPROVED" | "REJECTED">("PENDING");
  const [assetFilter, setAssetFilter] = useState<"ALL" | AssetClass>("ALL");
  const [items, setItems] = useState<UnifiedQueueItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  const [selected, setSelected] = useState<UnifiedQueueItem | null>(null);
  const [mode, setMode] = useState<"APPROVE" | "REJECT" | null>(null);
  const [reasonCode, setReasonCode] = useState<RejectionReasonCode>("RECONCILIATION_ERROR");
  const [remarks, setRemarks] = useState("");
  const [busy, setBusy] = useState(false);

  const [auditKey, setAuditKey] = useState<string | null>(null);
  const [auditEvents, setAuditEvents] = useState<ObservationAuditEvent[]>([]);

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setItems(await getUnifiedVerificationQueue(tab));
    } catch (err) {
      setError(
        err instanceof ApiError ? err.message : "Failed to load verification queue.",
      );
    } finally {
      setLoading(false);
    }
  }, [tab]);

  useEffect(() => {
    void Promise.resolve().then(() => load());
  }, [load, refreshSignal]);

  async function handleConfirm() {
    if (!selected || !mode || !canVerify) return;
    setBusy(true);
    setError("");
    setSuccess("");
    try {
      if (mode === "APPROVE") {
        await approveUnifiedObservation(selected.assetClass, selected.id, remarks.trim());
        setSuccess(
          `Approved ${selected.assetClass} #${selected.id} (reviewer recorded from JWT identity).`,
        );
      } else {
        await rejectUnifiedObservation(
          selected.assetClass,
          selected.id,
          reasonCode,
          remarks.trim(),
        );
        setSuccess(
          `Rejected ${selected.assetClass} #${selected.id} (${reasonCode}).`,
        );
      }
      setSelected(null);
      setMode(null);
      setRemarks("");
      await load();
      onVerified();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Verification failed.");
    } finally {
      setBusy(false);
    }
  }

  async function toggleAudit(item: UnifiedQueueItem) {
    const key = `${item.assetClass}-${item.id}`;
    if (auditKey === key) {
      setAuditKey(null);
      setAuditEvents([]);
      return;
    }
    setAuditKey(key);
    try {
      setAuditEvents(
        await getEntityAuditEvents(entityTypeFor(item.assetClass), item.id),
      );
    } catch {
      setAuditEvents([]);
    }
  }

  return (
    <section
      id="unified-verification-section"
      className="workspace-section workspace-anchor"
    >
      <div className="section-heading">
        <div>
          <h2>Data verification</h2>
          <p>
            Unified PENDING / APPROVED / REJECTED review for beds, oxygen, and
            medicines. Approval requires verified source provenance.
          </p>
        </div>
        <div className="p7-actions" style={{ marginTop: 0 }}>
          <select
            aria-label="Filter by resource type"
            value={assetFilter}
            onChange={(e) => setAssetFilter(e.target.value as "ALL" | AssetClass)}
          >
            <option value="ALL">All resource types</option>
            <option value="BED">Beds</option>
            <option value="OXYGEN">Oxygen</option>
            <option value="MEDICINE">Medicines</option>
          </select>
          {(["PENDING", "APPROVED", "REJECTED"] as const).map((t) => (
            <button
              key={t}
              type="button"
              className={tab === t ? "p7-btn-primary" : "p7-btn-secondary"}
              onClick={() => setTab(t)}
            >
              {t}
            </button>
          ))}
        </div>
      </div>

      {!canVerify && (
        <div className="p7-note">
          Read-only access. Only ADMIN and MANAGER roles may approve or reject
          observations.
        </div>
      )}

      {error && <div className="p7-alert p7-alert-error">{error}</div>}
      {success && <div className="p7-alert p7-alert-ok">{success}</div>}

      {loading ? (
        <div className="p7-empty">Loading {tab.toLowerCase()} queue...</div>
      ) : items.length === 0 ? (
        <div className="p7-empty">No {tab.toLowerCase()} observations found.</div>
      ) : (
        <div className="p7-table-wrap">
          <table className="p7-table">
            <thead>
              <tr>
                <th>Asset / ID</th>
                <th>Resource &amp; date</th>
                <th>Source / Batch</th>
                <th>DQ</th>
                <th>Reconciliation summary</th>
                <th>Reviewer</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {items
                .filter((i) => assetFilter === "ALL" || i.assetClass === assetFilter)
                .map((item) => {
                const key = `${item.assetClass}-${item.id}`;
                return (
                  <tr key={key}>
                    <td>
                      <strong>{item.assetClass}</strong> #{item.id}
                      {item.quarantined && (
                        <div className="p7-note" style={{ color: "#991b1b", fontWeight: 700 }}>
                          Unverified source — this observation is excluded from operational calculations until its source is verified.
                        </div>
                      )}
                    </td>
                    <td>
                      <div>{item.resourceCode} ({item.unitOfMeasurement})</div>
                      <div className="p7-note">{item.observationDate}</div>
                    </td>
                    <td>
                      <div>{item.dataSource}</div>
                      <div className="p7-note">
                        {item.importBatchId ? `Batch #${item.importBatchId}` : "Manual entry"} ·{" "}
                        {item.dataReliability}
                      </div>
                    </td>
                    <td>
                      {item.dqScore !== null ? (
                        <span>
                          {item.dqScore} ({item.dqLevel})
                          <div className="p7-note">{item.dqVersion}</div>
                        </span>
                      ) : (
                        "—"
                      )}
                    </td>
                    <td>{item.summaryLine}</td>
                    <td>
                      {item.verifiedBy ? (
                        <>
                          <div>{item.verifiedBy}</div>
                          {item.rejectionReasonCode && (
                            <div className="p7-note">{item.rejectionReasonCode}</div>
                          )}
                        </>
                      ) : (
                        "Pending"
                      )}
                    </td>
                    <td>
                      <div className="p7-actions" style={{ marginTop: 0 }}>
                        {canVerify && item.verificationStatus === "PENDING" && (
                          <>
                            <button
                              type="button"
                              className="p7-btn-primary"
                              disabled={Boolean(item.quarantined)}
                              title={
                                item.quarantined
                                  ? "Unverified source — this observation is excluded from operational calculations until its source is verified."
                                  : undefined
                              }
                              onClick={() => {
                                setSelected(item);
                                setMode("APPROVE");
                                setRemarks("");
                              }}
                            >
                              Approve
                            </button>
                            <button
                              type="button"
                              className="p7-btn-danger"
                              onClick={() => {
                                setSelected(item);
                                setMode("REJECT");
                                setRemarks("");
                              }}
                            >
                              Reject
                            </button>
                          </>
                        )}
                        <button
                          type="button"
                          className="p7-btn-secondary"
                          onClick={() => void toggleAudit(item)}
                        >
                          {auditKey === key ? "Hide audit" : "Audit"}
                        </button>
                      </div>
                      {auditKey === key && (
                        <div className="p7-note" style={{ marginTop: "0.45rem" }}>
                          {auditEvents.length === 0
                            ? "No Phase 7 audit events recorded for this legacy entry."
                            : auditEvents.map((ev) => (
                                <div key={ev.id}>
                                  {ev.action} by {ev.actorUsername} ({ev.actorRole})
                                  {ev.reasonCode ? ` [${ev.reasonCode}]` : ""}
                                </div>
                              ))}
                        </div>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {selected && mode && (
        <div className="p7-card" style={{ marginTop: "0.9rem" }}>
          <h3>
            {mode === "APPROVE" ? "Approve" : "Reject"} {selected.assetClass} #
            {selected.id} ({selected.resourceCode} · {selected.observationDate})
          </h3>
          <div className="p7-form-grid" style={{ marginTop: "0.6rem" }}>
            {mode === "REJECT" && (
              <label className="p7-field">
                <span>Structured rejection reason code *</span>
                <select
                  value={reasonCode}
                  onChange={(e) =>
                    setReasonCode(e.target.value as RejectionReasonCode)
                  }
                >
                  {REJECTION_REASON_CODES.map((code) => (
                    <option key={code} value={code}>
                      {code}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label className="p7-field">
              <span>
                {mode === "REJECT" ? "Rejection remarks *" : "Approval remarks (optional)"}
              </span>
              <input
                value={remarks}
                onChange={(e) => setRemarks(e.target.value)}
                required={mode === "REJECT"}
              />
            </label>
          </div>
          <div className="p7-actions">
            <button
              type="button"
              className={mode === "APPROVE" ? "p7-btn-primary" : "p7-btn-danger"}
              disabled={busy || (mode === "REJECT" && !remarks.trim())}
              onClick={() => void handleConfirm()}
            >
              {busy ? "Processing..." : `Confirm ${mode.toLowerCase()}`}
            </button>
            <button
              type="button"
              className="p7-btn-secondary"
              onClick={() => {
                setSelected(null);
                setMode(null);
              }}
            >
              Cancel
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
