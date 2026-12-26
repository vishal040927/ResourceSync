import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  approveResearchMapping,
  attestResearchMapping,
  getModelRegistry,
  getRecentAuditEvents,
  getResearchMappings,
  proposeResearchMapping,
  rejectResearchMapping,
  revokeResearchMapping,
} from "../api/phase7Api";
import { getActiveResources } from "../api/resourceApi";
import { useAuth } from "../context/useAuth";
import type { Resource } from "../types/resource";
import type {
  MlModelRegistryEntry,
  ObservationAuditEvent,
  ResearchMapping,
} from "../types/phase7";

export default function ResearchMappingAndAuditPanel({
  refreshSignal = 0,
}: {
  refreshSignal?: number;
}) {
  const { user } = useAuth();
  const isAdmin = user?.role === "ADMIN";
  const canAttest = user?.role === "ADMIN" || user?.role === "MANAGER";

  const [resources, setResources] = useState<Resource[]>([]);
  const [mappings, setMappings] = useState<ResearchMapping[]>([]);
  const [models, setModels] = useState<MlModelRegistryEntry[]>([]);
  const [auditEvents, setAuditEvents] = useState<ObservationAuditEvent[]>([]);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  const [resId, setResId] = useState("");
  const [catCode, setCatCode] = useState("ADULT_CRITICAL_CARE");
  const [rationale, setRationale] = useState("");
  const [expiresAt, setExpiresAt] = useState("");
  const [actionNotes, setActionNotes] = useState("");

  const load = useCallback(async () => {
    setError("");
    try {
      const [resList, mapList, regList, audList] = await Promise.all([
        getActiveResources(),
        getResearchMappings(),
        getModelRegistry(),
        getRecentAuditEvents(),
      ]);
      setResources(resList);
      setMappings(mapList);
      setModels(regList);
      setAuditEvents(audList);
    } catch (err) {
      setError(
        err instanceof ApiError
          ? err.message
          : "Unable to load governance & audit data.",
      );
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => load());
  }, [load, refreshSignal]);

  async function handlePropose(e: React.FormEvent) {
    e.preventDefault();
    if (!isAdmin) return;
    setError("");
    setSuccess("");
    try {
      await proposeResearchMapping({
        resourceId: Number(resId),
        researchCategoryCode: catCode,
        equivalenceRationale: rationale.trim(),
        expiresAt,
      });
      setRationale("");
      setSuccess("Mapping proposal created (PENDING_APPROVAL). Requires clinical attestation and ADMIN approval.");
      await load();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to propose mapping.");
    }
  }

  async function runMappingAction(
    fn: (id: number, notes: string) => Promise<unknown>,
    id: number,
    label: string,
  ) {
    setError("");
    setSuccess("");
    try {
      await fn(id, actionNotes.trim());
      setActionNotes("");
      setSuccess(`${label} recorded.`);
      await load();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : `${label} failed.`);
    }
  }

  return (
    <section
      id="governance-audit-section"
      className="workspace-section workspace-anchor"
    >
      <div className="section-heading">
        <div>
          <h2>Research mapping governance, model registry &amp; audit trail</h2>
          <p>
            NHS research categories stay unmapped by default. Frozen model
            artifacts are read-only metadata with operational approval set to
            FALSE. Audit events are append-only.
          </p>
        </div>
        <button type="button" className="p7-btn-secondary" onClick={() => void load()}>
          Refresh
        </button>
      </div>

      {error && <div className="p7-alert p7-alert-error">{error}</div>}
      {success && <div className="p7-alert p7-alert-ok">{success}</div>}

      <div className="p7-card" style={{ marginBottom: "1rem" }}>
        <h3>Immutable frozen NHS model registry (ML disabled)</h3>
        <div className="p7-table-wrap" style={{ marginTop: "0.5rem" }}>
          <table className="p7-table">
            <thead>
              <tr>
                <th>Model ID</th>
                <th>Category</th>
                <th>SHA-256 (prefix)</th>
                <th>Contract</th>
                <th>Unseen-hospital compatible</th>
                <th>Operational approval</th>
              </tr>
            </thead>
            <tbody>
              {models.map((m) => (
                <tr key={m.modelId}>
                  <td>
                    <strong>{m.modelId}</strong>
                    <div className="p7-note">{m.artifactFileName}</div>
                  </td>
                  <td>{m.researchCategoryCode ?? "—"}</td>
                  <td className="p7-code">{m.artifactSha256.slice(0, 16)}…</td>
                  <td>{m.featureContractVersion}</td>
                  <td>{m.unseenHospitalCompatible ? "YES" : "NO"}</td>
                  <td>
                    <span className={m.approvedForOperationalUse ? "p7-badge p7-badge-ok" : "p7-badge p7-badge-bad"}>
                      {m.approvedForOperationalUse ? "APPROVED" : "NOT APPROVED"}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="p7-card" style={{ marginBottom: "1rem" }}>
        <h3>Operational-to-NHS research mappings</h3>
        {mappings.length === 0 ? (
          <div className="p7-empty" style={{ marginTop: "0.5rem" }}>
            No research mappings exist. All operational resources remain
            explicitly UNMAPPED.
          </div>
        ) : (
          <div className="p7-table-wrap" style={{ marginTop: "0.5rem" }}>
            <table className="p7-table">
              <thead>
                <tr>
                  <th>Resource → NHS category</th>
                  <th>Status / expiry</th>
                  <th>Clinical attestation</th>
                  <th>ADMIN approval</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {mappings.map((m) => (
                  <tr key={m.id}>
                    <td>
                      <strong>{m.resourceCode}</strong> → {m.researchCategoryCode}
                      <div className="p7-note">{m.equivalenceRationale}</div>
                    </td>
                    <td>
                      {m.approvalStatus} (exp {m.expiresAt})
                    </td>
                    <td>
                      {m.clinicalAttestedBy
                        ? `${m.clinicalAttestedBy} (${m.clinicalAttestedRole})`
                        : "Pending"}
                    </td>
                    <td>{m.adminApprovedBy ?? "Pending"}</td>
                    <td>
                      <div className="p7-actions" style={{ marginTop: 0 }}>
                        {canAttest && m.approvalStatus === "PENDING_APPROVAL" && (
                          <button
                            type="button"
                            className="p7-btn-secondary"
                            onClick={() =>
                              void runMappingAction(attestResearchMapping, m.id, "Clinical attestation")
                            }
                          >
                            Attest
                          </button>
                        )}
                        {isAdmin && m.approvalStatus === "PENDING_APPROVAL" && (
                          <>
                            <button
                              type="button"
                              className="p7-btn-primary"
                              onClick={() =>
                                void runMappingAction(approveResearchMapping, m.id, "ADMIN approval")
                              }
                            >
                              Approve
                            </button>
                            <button
                              type="button"
                              className="p7-btn-danger"
                              onClick={() =>
                                void runMappingAction(rejectResearchMapping, m.id, "Rejection")
                              }
                            >
                              Reject
                            </button>
                          </>
                        )}
                        {isAdmin && m.active && (
                          <button
                            type="button"
                            className="p7-btn-danger"
                            onClick={() =>
                              void runMappingAction(revokeResearchMapping, m.id, "Revocation")
                            }
                          >
                            Revoke
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {(isAdmin || canAttest) && (
          <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
            <label className="p7-field">
              <span>Attestation / approval / rejection remarks</span>
              <input
                value={actionNotes}
                onChange={(e) => setActionNotes(e.target.value)}
                placeholder="Required before clicking Attest / Approve / Reject / Revoke"
              />
            </label>
          </div>
        )}

        {isAdmin && (
          <form onSubmit={(e) => void handlePropose(e)} style={{ marginTop: "0.9rem" }}>
            <div className="p7-form-grid">
              <label className="p7-field">
                <span>Resource</span>
                <select value={resId} onChange={(e) => setResId(e.target.value)} required>
                  <option value="">Select resource</option>
                  {resources.map((r) => (
                    <option key={r.id} value={r.id}>
                      {r.resourceCode} ({r.assetClass ?? "BED"})
                    </option>
                  ))}
                </select>
              </label>
              <label className="p7-field">
                <span>NHS research category</span>
                <select value={catCode} onChange={(e) => setCatCode(e.target.value)}>
                  <option value="GENERAL_ACUTE">GENERAL_ACUTE</option>
                  <option value="ADULT_CRITICAL_CARE">ADULT_CRITICAL_CARE</option>
                  <option value="NEONATAL_ICU">NEONATAL_ICU</option>
                  <option value="PAEDIATRIC_ICU">PAEDIATRIC_ICU</option>
                </select>
              </label>
              <label className="p7-field">
                <span>Expiry / review date</span>
                <input type="date" value={expiresAt} onChange={(e) => setExpiresAt(e.target.value)} required />
              </label>
              <label className="p7-field">
                <span>Equivalence rationale</span>
                <input value={rationale} onChange={(e) => setRationale(e.target.value)} required />
              </label>
            </div>
            <div className="p7-actions">
              <button type="submit" className="p7-btn-secondary">
                Propose research mapping (remains unapproved)
              </button>
            </div>
          </form>
        )}
      </div>

      <div className="p7-card">
        <h3>Recent append-only audit trail</h3>
        {auditEvents.length === 0 ? (
          <div className="p7-empty" style={{ marginTop: "0.5rem" }}>
            No Phase 7 audit events recorded yet.
          </div>
        ) : (
          <div className="p7-table-wrap" style={{ marginTop: "0.5rem" }}>
            <table className="p7-table">
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Entity</th>
                  <th>Action</th>
                  <th>State transition</th>
                  <th>Actor (Role)</th>
                  <th>Reason / Remarks</th>
                </tr>
              </thead>
              <tbody>
                {auditEvents.map((ev) => (
                  <tr key={ev.id}>
                    <td>{ev.occurredAt}</td>
                    <td>
                      {ev.entityType} #{ev.entityId}
                    </td>
                    <td>{ev.action}</td>
                    <td>
                      {ev.previousStatus ?? "—"} → {ev.newStatus ?? "—"}
                    </td>
                    <td>
                      {ev.actorUsername} ({ev.actorRole})
                    </td>
                    <td>
                      {ev.reasonCode ? `[${ev.reasonCode}] ` : ""}
                      {ev.remarks ?? "—"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}
