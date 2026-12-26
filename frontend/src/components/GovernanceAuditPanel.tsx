import { useCallback, useEffect, useMemo, useState } from "react";
import { ApiError } from "../api/client";
import { getRecentAuditEvents } from "../api/phase7Api";
import type { ObservationAuditEvent } from "../types/phase7";

export default function GovernanceAuditPanel({
  refreshSignal = 0,
}: {
  refreshSignal?: number;
}) {
  const [events, setEvents] = useState<ObservationAuditEvent[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [search, setSearch] = useState("");
  const [entityFilter, setEntityFilter] = useState("ALL");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setEvents(await getRecentAuditEvents());
    } catch (err) {
      setError(
        err instanceof ApiError
          ? err.message
          : "Unable to load audit trail.",
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => load());
  }, [load, refreshSignal]);

  const entityTypes = useMemo(() => {
    const set = new Set(events.map((e) => e.entityType));
    return ["ALL", ...Array.from(set).sort()];
  }, [events]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return events.filter((ev) => {
      if (entityFilter !== "ALL" && ev.entityType !== entityFilter) {
        return false;
      }
      if (!q) return true;
      return (
        ev.action.toLowerCase().includes(q) ||
        ev.actorUsername.toLowerCase().includes(q) ||
        ev.entityType.toLowerCase().includes(q) ||
        (ev.remarks ?? "").toLowerCase().includes(q) ||
        String(ev.entityId).includes(q)
      );
    });
  }, [entityFilter, events, search]);

  return (
    <section
      id="governance-audit-section"
      className="workspace-section"
      aria-labelledby="audit-heading"
    >
      <div className="section-heading">
        <div>
          <h2 id="audit-heading">Governance &amp; audit trail</h2>
          <p>
            Append-only operational audit history of observations, verification
            decisions, profile updates, and provenance checks.
          </p>
        </div>
        <button
          type="button"
          className="rs-btn rs-btn-secondary"
          onClick={() => void load()}
          disabled={loading}
        >
          {loading ? "Refreshing..." : "Refresh"}
        </button>
      </div>

      {error && (
        <div className="rs-alert rs-alert-error" role="alert">
          {error}
        </div>
      )}

      <div className="rs-card">
        <div className="rs-filter-bar">
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search action, user, entity, or remarks..."
            aria-label="Search audit events"
          />
          <select
            aria-label="Filter by entity type"
            value={entityFilter}
            onChange={(e) => setEntityFilter(e.target.value)}
          >
            {entityTypes.map((t) => (
              <option key={t} value={t}>
                {t === "ALL" ? "All record types" : t}
              </option>
            ))}
          </select>
        </div>

        {loading ? (
          <div className="rs-empty">Loading audit events...</div>
        ) : filtered.length === 0 ? (
          <div className="rs-empty">No matching audit events recorded.</div>
        ) : (
          <div className="dashboard-table-wrapper">
            <table className="dashboard-table">
              <thead>
                <tr>
                  <th>Time</th>
                  <th>Record</th>
                  <th>Action</th>
                  <th>Status transition</th>
                  <th>User (Role)</th>
                  <th>Details</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((ev) => (
                  <tr key={ev.id}>
                    <td>
                      {new Date(ev.occurredAt).toLocaleString("en-IN", {
                        dateStyle: "medium",
                        timeStyle: "short",
                      })}
                    </td>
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
                    <td className="p8-wrap">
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
