import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import { getAllResourceReadiness } from "../api/phase7Api";
import type { ReadinessState, ResourceReadinessSummary } from "../types/phase7";
import {
  formatFreshnessLabel,
  isOperationallyEligibleResource,
} from "../utils/operationalFilter";
import "./ResourceReadinessPanel.css";

function badgeClass(state: ReadinessState): string {
  switch (state) {
    case "APPROVED_FOR_READ_ONLY_FORECAST":
      return "p7-badge p7-badge-ok";
    case "DATA_READY_MODEL_UNVERIFIED":
    case "EVALUATED_AWAITING_APPROVAL":
    case "MIN_HISTORY_MET_PENDING_AUDIT":
      return "p7-badge p7-badge-warn";
    case "SUSPENDED_STALE_OR_DRIFT":
      return "p7-badge p7-badge-bad";
    default:
      return "p7-badge p7-badge-neutral";
  }
}

function formatReadinessLabel(state: ReadinessState): string {
  switch (state) {
    case "NO_PROFILE":
      return "Profile setup required";
    case "COLLECTING_INITIAL_DATA":
      return "Collecting baseline history";
    case "MIN_HISTORY_MET_PENDING_AUDIT":
      return "Minimum history met (review pending)";
    case "DATA_READY_MODEL_UNVERIFIED":
      return "Data ready (outlook calibration pending)";
    case "EVALUATED_AWAITING_APPROVAL":
      return "Awaiting administrator sign-off";
    case "APPROVED_FOR_READ_ONLY_FORECAST":
      return "Ready for operational outlook";
    case "SUSPENDED_STALE_OR_DRIFT":
      return "Paused — recent observations needed";
  }
}

export default function ResourceReadinessPanel({
  refreshSignal = 0,
}: {
  refreshSignal?: number;
}) {
  const [items, setItems] = useState<ResourceReadinessSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const list = await getAllResourceReadiness();
      setItems(list.filter(isOperationallyEligibleResource));
    } catch (err) {
      setError(
        err instanceof ApiError
          ? err.message
          : "Unable to load resource readiness status.",
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => load());
  }, [load, refreshSignal]);

  return (
    <section
      id="readiness-section"
      className="workspace-section workspace-anchor"
    >
      <div className="section-heading">
        <div>
          <h2>Operational readiness</h2>
          <p>
            Tracks verified observation history, profile completion, capacity
            attestation, and data freshness for eligible hospital resources.
          </p>
        </div>
        <button
          type="button"
          className="p7-btn-secondary"
          onClick={() => void load()}
          disabled={loading}
        >
          {loading ? "Refreshing..." : "Refresh"}
        </button>
      </div>

      {error && <div className="p7-alert p7-alert-error">{error}</div>}

      {!loading && !error && items.length === 0 && (
        <div className="p7-empty">
          No eligible operational resources registered yet. Register and verify
          a hospital resource to track operational readiness.
        </div>
      )}

      <div className="p7-readiness-grid">
        {items.map((item) => (
          <article key={item.resourceId} className="p7-card">
            <div className="p7-card-head">
              <div>
                <div className="p7-eyebrow">
                  {item.departmentCode} · {item.canonicalUnit}
                </div>
                <h3>
                  {item.resourceName}{" "}
                  <span className="p7-code">{item.resourceCode}</span>
                </h3>
              </div>
              <span className={badgeClass(item.readinessState)}>
                {formatReadinessLabel(item.readinessState)}
              </span>
            </div>

            <dl className="p7-metrics">
              <div>
                <dt>Approved days</dt>
                <dd>
                  {item.approvedObservationCount} / {item.minimumHistoryDays} min
                  (target {item.targetHistoryDays})
                </dd>
              </div>
              <div>
                <dt>Missing days</dt>
                <dd>{item.missingDaysInWindow}</dd>
              </div>
              <div>
                <dt>Latest observation</dt>
                <dd>{item.latestApprovedDate ?? "None"}</dd>
              </div>
              <div>
                <dt>Freshness</dt>
                <dd>{formatFreshnessLabel(item.freshnessStatus)}</dd>
              </div>
              <div>
                <dt>Data quality</dt>
                <dd>{item.meanQualityScore ?? "—"}</dd>
              </div>
              <div>
                <dt>Profile &amp; capacity</dt>
                <dd>
                  {item.subtypeVerified
                    ? "Resource details verified"
                    : "Resource details not verified"}{" "}
                  ·{" "}
                  {item.capacityVerified
                    ? "Capacity verified"
                    : "Capacity not yet verified"}
                </dd>
              </div>
            </dl>

            {item.blockingReasons.length > 0 && (
              <div className="p7-blockers">
                <strong>Remaining requirements ({item.blockingReasons.length}):</strong>
                <ul>
                  {item.blockingReasons.map((reason) => (
                    <li key={reason}>{reason}</li>
                  ))}
                </ul>
              </div>
            )}
          </article>
        ))}
      </div>
    </section>
  );
}
