import { useCallback, useEffect, useRef, useState } from "react";

import { ApiError } from "../api/client";
import {
  getDemonstrationIntelligence,
  reviewDemonstrationEvaluation,
} from "../api/phase8Api";
import {
  evaluateOperationalThresholds,
  getShortageAlerts,
  getShortageAlertsByStatus,
  markShortageAlertViewed,
  recordShortageAlertAction,
  resolveShortageAlert,
} from "../api/resourceApi";
import { useAuth } from "../context/useAuth";
import type { DemonstrationAlertCondition } from "../types/phase8";
import type {
  ShortageAlert,
  ShortageAlertStatus,
} from "../types/resource";

type AlertFilter = "ALL" | ShortageAlertStatus;
type AlertActionMode = "ACTION" | "RESOLVE";

const STALE_AFTER_HOURS = 24;

const ALERT_FILTER_OPTIONS: { value: AlertFilter; label: string }[] = [
  { value: "ALL", label: "All statuses" },
  { value: "NEW", label: "New" },
  { value: "VIEWED", label: "Viewed" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "RESOLVED", label: "Resolved" },
];

function formatDateTime(value: string | null): string {
  if (!value) return "Not recorded";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("en-IN", {
    dateStyle: "medium",
    timeStyle: "short",
  });
}

function isHistoricalAlert(alert: ShortageAlert): boolean {
  if (!alert.createdAt) return true;
  const createdMs = new Date(alert.createdAt).getTime();
  if (
    !Number.isFinite(createdMs) ||
    Date.now() - createdMs > STALE_AFTER_HOURS * 60 * 60 * 1000
  ) {
    return true;
  }

  if (alert.predictedShortageDate) {
    const predicted = new Date(`${alert.predictedShortageDate}T00:00:00`);
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    if (
      !Number.isNaN(predicted.getTime()) &&
      predicted.getTime() < today.getTime()
    ) {
      return true;
    }
  }

  return false;
}

function getAlertAgeLabel(createdAt: string | null): string {
  if (!createdAt) return "Age unknown";
  const timestamp = new Date(createdAt).getTime();
  if (!Number.isFinite(timestamp)) return "Age unknown";
  const ageDays = Math.max(
    0,
    Math.floor((Date.now() - timestamp) / (24 * 60 * 60 * 1000)),
  );
  return ageDays === 0 ? "Created today" : `${ageDays} day(s) old`;
}

function getErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return "Your session is no longer authorised. Please sign in again.";
    }
    if (error.status === 403) {
      return "Your account does not have permission to perform this alert action.";
    }
    return error.message || fallback;
  }
  return error instanceof Error ? error.message : fallback;
}

function getStatusBadgeClass(status: string): string {
  switch (status.toUpperCase()) {
    case "RESOLVED":
      return "alert-status-pill alert-status-resolved";
    case "IN_PROGRESS":
    case "ACTION_RECORDED":
      return "alert-status-pill alert-status-progress";
    case "VIEWED":
    case "REVIEWED":
      return "alert-status-pill alert-status-viewed";
    default:
      return "alert-status-pill alert-status-new";
  }
}

function matchesDemoStatusFilter(
  reviewStatus: DemonstrationAlertCondition["reviewStatus"],
  filter: AlertFilter,
): boolean {
  switch (filter) {
    case "ALL":
      return true;
    case "NEW":
      return reviewStatus === "NEW";
    case "VIEWED":
      return reviewStatus === "REVIEWED";
    case "IN_PROGRESS":
      return reviewStatus === "ACTION_RECORDED";
    case "RESOLVED":
      return reviewStatus === "RESOLVED";
  }
}

function ShortageAlertsPanel({
  refreshSignal = 0,
  onUpdated,
  showFullPageLink = false,
  onOpenFullPage,
}: {
  refreshSignal?: number;
  onUpdated?: () => void;
  showFullPageLink?: boolean;
  onOpenFullPage?: () => void;
}) {
  const { user } = useAuth();
  const actionInFlightRef = useRef(false);

  const [statusFilter, setStatusFilter] = useState<AlertFilter>("ALL");
  const [alerts, setAlerts] = useState<ShortageAlert[]>([]);
  const [demoAlerts, setDemoAlerts] = useState<DemonstrationAlertCondition[]>([]);
  const [loading, setLoading] = useState(true);
  const [evaluating, setEvaluating] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [actionError, setActionError] = useState("");
  const [actionSuccess, setActionSuccess] = useState("");
  const [busyAlertId, setBusyAlertId] = useState<number | null>(null);

  const [activeAlertId, setActiveAlertId] = useState<number | null>(null);
  const [activeMode, setActiveMode] = useState<AlertActionMode | null>(null);
  const [activeDemoResourceId, setActiveDemoResourceId] = useState<number | null>(null);
  const [activeDemoMode, setActiveDemoMode] = useState<AlertActionMode | null>(null);
  const [remarks, setRemarks] = useState("");
  const [confirmResolve, setConfirmResolve] = useState(false);

  const canManageActions = user?.role === "ADMIN" || user?.role === "MANAGER";

  const loadAlerts = useCallback(
    async (nextFilter: AlertFilter = statusFilter) => {
      setLoading(true);
      setLoadError("");

      try {
        const [result, demoSummary] = await Promise.all([
          nextFilter === "ALL"
            ? getShortageAlerts()
            : getShortageAlertsByStatus(nextFilter),
          getDemonstrationIntelligence().catch(() => null),
        ]);
        setAlerts(result);
        setDemoAlerts(demoSummary?.demonstrationAlerts ?? []);
      } catch (error) {
        setAlerts([]);
        setDemoAlerts([]);
        setLoadError(
          getErrorMessage(error, "Unable to load shortage alerts."),
        );
      } finally {
        setLoading(false);
      }
    },
    [statusFilter],
  );

  useEffect(() => {
    void Promise.resolve().then(() => loadAlerts());
  }, [loadAlerts, refreshSignal]);

  if (!user) return null;

  function openActionForm(alertId: number, mode: AlertActionMode) {
    setActiveDemoResourceId(null);
    setActiveDemoMode(null);
    setActiveAlertId(alertId);
    setActiveMode(mode);
    setRemarks("");
    setConfirmResolve(false);
    setActionError("");
    setActionSuccess("");
  }

  function openDemoActionForm(resourceId: number, mode: AlertActionMode) {
    setActiveAlertId(null);
    setActiveMode(null);
    setActiveDemoResourceId(resourceId);
    setActiveDemoMode(mode);
    setRemarks("");
    setConfirmResolve(false);
    setActionError("");
    setActionSuccess("");
  }

  function closeActionForm() {
    setActiveAlertId(null);
    setActiveMode(null);
    setActiveDemoResourceId(null);
    setActiveDemoMode(null);
    setRemarks("");
    setConfirmResolve(false);
  }

  async function handleDemoMarkReviewed(item: DemonstrationAlertCondition) {
    if (!canManageActions || actionInFlightRef.current) return;
    actionInFlightRef.current = true;
    setBusyAlertId(item.resourceId);
    setActionError("");
    setActionSuccess("");
    try {
      await reviewDemonstrationEvaluation(item.resourceId, {
        actionType: "REVIEW",
      });
      setActionSuccess(
        `Demonstration evaluation for ${item.resourceCode} marked as reviewed.`,
      );
      closeActionForm();
      await loadAlerts();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "Could not mark demonstration evaluation reviewed."),
      );
    } finally {
      actionInFlightRef.current = false;
      setBusyAlertId(null);
    }
  }

  async function handleSubmitDemoAction() {
    if (
      !canManageActions ||
      actionInFlightRef.current ||
      activeDemoResourceId === null ||
      activeDemoMode === null
    ) {
      return;
    }

    const trimmed = remarks.trim();
    if (!trimmed) {
      setActionError("Remarks are required.");
      return;
    }
    if (trimmed.length > 1000) {
      setActionError("Remarks cannot exceed 1000 characters.");
      return;
    }
    if (activeDemoMode === "RESOLVE" && !confirmResolve) {
      setActionError("Please confirm that you want to resolve this demonstration evaluation.");
      return;
    }

    actionInFlightRef.current = true;
    setBusyAlertId(activeDemoResourceId);
    setActionError("");
    setActionSuccess("");

    try {
      const updated = await reviewDemonstrationEvaluation(activeDemoResourceId, {
        actionType: activeDemoMode === "ACTION" ? "ACTION" : "RESOLVE",
        remarks: trimmed,
      });
      setActionSuccess(
        activeDemoMode === "ACTION"
          ? `Investigation action recorded for ${updated.resourceCode}.`
          : `Demonstration evaluation for ${updated.resourceCode} resolved.`,
      );
      closeActionForm();
      await loadAlerts();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "The demonstration evaluation update failed."),
      );
    } finally {
      actionInFlightRef.current = false;
      setBusyAlertId(null);
    }
  }

  async function handleMarkViewed(alertId: number) {
    if (actionInFlightRef.current) return;
    actionInFlightRef.current = true;
    setBusyAlertId(alertId);
    setActionError("");
    setActionSuccess("");

    try {
      await markShortageAlertViewed(alertId);
      setActionSuccess(`Alert #${alertId} acknowledged.`);
      closeActionForm();
      await loadAlerts();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "Could not acknowledge the alert."),
      );
    } finally {
      actionInFlightRef.current = false;
      setBusyAlertId(null);
    }
  }

  async function handleEvaluateOperational() {
    if (!canManageActions || evaluating) return;
    setEvaluating(true);
    setActionError("");
    setActionSuccess("");
    try {
      const result = await evaluateOperationalThresholds();
      setActionSuccess(result.message);
      await loadAlerts();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "Could not evaluate operational thresholds."),
      );
    } finally {
      setEvaluating(false);
    }
  }

  async function handleSubmitAction() {
    if (
      actionInFlightRef.current ||
      activeAlertId === null ||
      activeMode === null
    ) {
      return;
    }

    const trimmed = remarks.trim();
    if (!trimmed) {
      setActionError("Action remarks are required.");
      return;
    }
    if (trimmed.length > 1000) {
      setActionError("Action remarks cannot exceed 1000 characters.");
      return;
    }
    if (activeMode === "RESOLVE" && !confirmResolve) {
      setActionError("Please confirm that you want to resolve this alert.");
      return;
    }

    actionInFlightRef.current = true;
    setBusyAlertId(activeAlertId);
    setActionError("");
    setActionSuccess("");

    try {
      if (activeMode === "ACTION") {
        await recordShortageAlertAction(activeAlertId, { remarks: trimmed });
        setActionSuccess(`Corrective action recorded for alert #${activeAlertId}.`);
      } else {
        await resolveShortageAlert(activeAlertId, { remarks: trimmed });
        setActionSuccess(`Alert #${activeAlertId} resolved.`);
      }
      closeActionForm();
      await loadAlerts();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "The shortage alert update failed."),
      );
    } finally {
      actionInFlightRef.current = false;
      setBusyAlertId(null);
    }
  }

  return (
    <section
      id="shortage-alerts-section"
      className="workspace-section alerts-workflow-section"
      aria-labelledby="shortage-alerts-heading"
    >
      <div className="section-heading alerts-heading">
        <div>
          <h2 id="shortage-alerts-heading">Shortage alerts</h2>
          {showFullPageLink && (
            <p>
              <a
                href="#shortage-alerts-section"
                className="dashboard-inline-link"
                onClick={(e) => {
                  if (onOpenFullPage) {
                    e.preventDefault();
                    onOpenFullPage();
                  }
                }}
              >
                Open full alerts view →
              </a>
            </p>
          )}
        </div>

        <button
          type="button"
          className="alerts-btn alerts-btn-secondary"
          onClick={() => void loadAlerts()}
          disabled={loading}
        >
          {loading ? "Refreshing..." : "Refresh alerts"}
        </button>
      </div>

      <div className="alerts-toolbar">
        <div className="alerts-filter-tabs" role="tablist" aria-label="Filter shortage alerts by status">
          {ALERT_FILTER_OPTIONS.map((option) => (
            <button
              type="button"
              role="tab"
              aria-selected={statusFilter === option.value}
              key={option.value}
              className={
                statusFilter === option.value
                  ? "alerts-tab active"
                  : "alerts-tab"
              }
              onClick={() => {
                setStatusFilter(option.value);
                closeActionForm();
                setActionError("");
                setActionSuccess("");
                void loadAlerts(option.value);
              }}
            >
              {option.label}
            </button>
          ))}
        </div>
      </div>

      {actionSuccess && (
        <div className="alerts-feedback alerts-feedback-success" role="status">
          {actionSuccess}
        </div>
      )}

      {actionError && (
        <div className="alerts-feedback alerts-feedback-error" role="alert">
          {actionError}
        </div>
      )}

      {loadError && (
        <div className="alerts-feedback alerts-feedback-error" role="alert">
          {loadError}
        </div>
      )}

      {(() => {
        const filteredDemoAlerts = demoAlerts.filter((item) =>
          matchesDemoStatusFilter(item.reviewStatus, statusFilter),
        );

        if (loading) {
          return (
            <div className="alerts-empty" role="status">
              Loading shortage alerts...
            </div>
          );
        }

        if (alerts.length === 0 && filteredDemoAlerts.length === 0) {
          return (
            <div className="alerts-empty">
              <strong>No shortage alerts found</strong>
              <p>
                {statusFilter === "ALL"
                  ? "No operational shortage alerts or demonstration evaluations have been recorded."
                  : `No alerts or evaluations currently match status "${statusFilter}".`}
              </p>
            </div>
          );
        }

        return (
          <div className="alerts-card-list">
            {filteredDemoAlerts.map((item) => {
              const isResolved = item.reviewStatus === "RESOLVED";
              const isReviewed =
                item.reviewStatus === "REVIEWED" ||
                item.reviewStatus === "ACTION_RECORDED" ||
                isResolved;
              const hasAction =
                item.reviewStatus === "ACTION_RECORDED" || isResolved;
              const isBusy = busyAlertId !== null;
              const formOpen =
                activeDemoResourceId === item.resourceId &&
                activeDemoMode !== null;

              return (
                <article
                  key={`demo-eval-${item.resourceId}`}
                  className="alerts-card"
                >
                  <div className="alerts-card-header">
                    <div>
                      <span className="alerts-id">
                        THRESHOLD EVALUATION · {item.severity}
                      </span>
                      <h3>
                        {item.resourceName} — {item.resourceCode}
                      </h3>
                      <p>
                        {item.categoryLabel} · Latest observation:{" "}
                        {item.latestObservationDate} · {item.breachDays} breach
                        day(s)
                      </p>
                    </div>
                    <span className={getStatusBadgeClass(item.reviewStatus)}>
                      {item.reviewStatus}
                    </span>
                  </div>

                  <div className="alerts-historical-badge">
                    SYNTHETIC_EXPERIMENT · QUARANTINED — DEMONSTRATION EVALUATION, EXCLUDED FROM OPERATIONAL ALERTS
                  </div>

                  <p className="alerts-message">{item.conditionLabel}</p>

                  <div className="alerts-meta-grid">
                    <div>
                      <span>Resource category</span>
                      <strong>{item.categoryLabel}</strong>
                    </div>
                    <div>
                      <span>Observed value</span>
                      <strong>{item.observedValueLabel}</strong>
                    </div>
                    <div>
                      <span>Configured threshold</span>
                      <strong>{item.thresholdLabel}</strong>
                    </div>
                    <div>
                      <span>Breach days</span>
                      <strong>{item.breachDays}</strong>
                    </div>
                    <div>
                      <span>Latest observation date</span>
                      <strong>{item.latestObservationDate}</strong>
                    </div>
                    <div>
                      <span>Suggested investigation</span>
                      <strong>{item.suggestedAction}</strong>
                    </div>
                  </div>

                  <p className="alerts-message" style={{ marginTop: "8px" }}>
                    {item.explanation}
                  </p>

                  <div className="alerts-audit-trail">
                    <div>
                      <strong>1. Reviewed:</strong>{" "}
                      {isReviewed
                        ? `${item.reviewedBy || "Recorded"} (${formatDateTime(item.reviewedAt)})`
                        : "Pending review"}
                    </div>
                    <div>
                      <strong>2. Action:</strong>{" "}
                      {hasAction
                        ? `${item.actionTakenBy || "Recorded"} (${formatDateTime(item.actionTakenAt)})`
                        : "Not recorded"}
                    </div>
                    <div>
                      <strong>3. Resolved:</strong>{" "}
                      {item.resolvedAt
                        ? `${item.resolvedBy || "Recorded"} (${formatDateTime(item.resolvedAt)})`
                        : "Not resolved"}
                    </div>
                    {item.actionRemarks && (
                      <div className="alerts-audit-remarks">
                        <strong>Latest remarks:</strong> {item.actionRemarks}
                      </div>
                    )}
                    {item.reviewHistory.length > 0 && (
                      <div style={{ marginTop: "6px", fontSize: "12px" }}>
                        <strong>Review history ({item.reviewHistory.length}):</strong>
                        <ul style={{ margin: "4px 0 0 18px", padding: 0 }}>
                          {item.reviewHistory.map((ev) => (
                            <li key={ev.id}>
                              {ev.action} ({ev.previousStatus || "NEW"} →{" "}
                              {ev.newStatus}) by {ev.actorUsername} (
                              {ev.actorRole}) on {formatDateTime(ev.occurredAt)}
                              {ev.remarks ? ` — "${ev.remarks}"` : ""}
                            </li>
                          ))}
                        </ul>
                      </div>
                    )}
                  </div>

                  {!isResolved && (
                    <div className="alerts-actions">
                      {canManageActions ? (
                        <>
                          {!isReviewed && (
                            <button
                              type="button"
                              className="alerts-btn alerts-btn-secondary"
                              onClick={() => void handleDemoMarkReviewed(item)}
                              disabled={isBusy}
                            >
                              {busyAlertId === item.resourceId
                                ? "Saving..."
                                : "Mark reviewed"}
                            </button>
                          )}

                          {!formOpen && (
                            <button
                              type="button"
                              className="alerts-btn alerts-btn-primary"
                              onClick={() =>
                                openDemoActionForm(item.resourceId, "ACTION")
                              }
                              disabled={isBusy || !isReviewed}
                              title={
                                !isReviewed
                                  ? "Review the evaluation before recording an action"
                                  : undefined
                              }
                            >
                              Record action
                            </button>
                          )}

                          {!formOpen && (
                            <button
                              type="button"
                              className="alerts-btn alerts-btn-resolve"
                              onClick={() =>
                                openDemoActionForm(item.resourceId, "RESOLVE")
                              }
                              disabled={isBusy || !hasAction}
                              title={
                                !hasAction
                                  ? "Record an investigation action before resolving"
                                  : undefined
                              }
                            >
                              Resolve
                            </button>
                          )}

                          {!isReviewed && (
                            <span className="alerts-sequence-hint">
                              Mark reviewed first to record an action or resolve.
                            </span>
                          )}
                        </>
                      ) : (
                        <span className="alerts-sequence-hint">
                          Read-only (Manager or Admin required for review actions).
                        </span>
                      )}
                    </div>
                  )}

                  {canManageActions && formOpen && (
                    <div className="alerts-action-form">
                      <label htmlFor={`demo-remarks-${item.resourceId}`}>
                        {activeDemoMode === "ACTION"
                          ? "Investigation action remarks (required)"
                          : "Resolution remarks (required)"}
                      </label>
                      <textarea
                        id={`demo-remarks-${item.resourceId}`}
                        value={remarks}
                        onChange={(event) => setRemarks(event.target.value)}
                        maxLength={1000}
                        rows={3}
                        placeholder={
                          activeDemoMode === "ACTION"
                            ? "Describe the investigation decision or action..."
                            : "Describe how this demonstration evaluation was resolved..."
                        }
                        disabled={isBusy}
                      />
                      {activeDemoMode === "RESOLVE" && (
                        <label
                          style={{
                            display: "flex",
                            alignItems: "center",
                            gap: "8px",
                            marginTop: "8px",
                            fontSize: "12px",
                            fontWeight: 600,
                          }}
                        >
                          <input
                            type="checkbox"
                            checked={confirmResolve}
                            onChange={(e) => setConfirmResolve(e.target.checked)}
                            disabled={isBusy}
                          />
                          Confirm resolving demonstration evaluation for{" "}
                          {item.resourceCode} (kept separate from operational alerts)
                        </label>
                      )}
                      <div className="alerts-form-footer">
                        <span>{remarks.length}/1000 characters</span>
                        <div className="alerts-form-buttons">
                          <button
                            type="button"
                            className="alerts-btn alerts-btn-secondary"
                            onClick={closeActionForm}
                            disabled={isBusy}
                          >
                            Cancel
                          </button>
                          <button
                            type="button"
                            className={
                              activeDemoMode === "ACTION"
                                ? "alerts-btn alerts-btn-primary"
                                : "alerts-btn alerts-btn-resolve"
                            }
                            onClick={() => void handleSubmitDemoAction()}
                            disabled={
                              isBusy ||
                              (activeDemoMode === "RESOLVE" && !confirmResolve)
                            }
                          >
                            {busyAlertId === item.resourceId
                              ? "Saving..."
                              : activeDemoMode === "ACTION"
                                ? "Submit action"
                                : "Confirm resolve"}
                          </button>
                        </div>
                      </div>
                    </div>
                  )}
                </article>
              );
            })}

            {alerts.map((alert) => {
            const historical = isHistoricalAlert(alert);
            const isResolved = alert.alertStatus === "RESOLVED";
            const isViewed = Boolean(alert.viewedAt);
            const hasAction = Boolean(alert.actionTakenAt);
            const isBusy = busyAlertId !== null;
            const formOpen =
              activeAlertId === alert.id && activeMode !== null;

            return (
              <article
                key={alert.id}
                className={`alerts-card${historical ? " alerts-card-historical" : ""}`}
              >
                <div className="alerts-card-header">
                  <div>
                    <span className="alerts-id">
                      ALERT #{alert.id} · {alert.severity || "UNSPECIFIED"}
                    </span>
                    <h3>{alert.resourceName || "Unnamed resource"}</h3>
                    <p>
                      {alert.resourceCode || "—"} ·{" "}
                      {alert.departmentName || "Department not recorded"}
                    </p>
                  </div>
                  <span className={getStatusBadgeClass(alert.alertStatus)}>
                    {alert.alertStatus}
                  </span>
                </div>

                {alert.quarantined && (
                  <div className="alerts-historical-badge">
                    UNVERIFIED SOURCE — HISTORICAL ALERT, EXCLUDED FROM CURRENT OPERATIONAL CALCULATIONS
                  </div>
                )}

                {historical && (
                  <div className="alerts-historical-badge">
                    HISTORICAL — NOT A CURRENT RISK
                  </div>
                )}

                <p className="alerts-message">
                  {alert.message || "No alert description recorded."}
                </p>

                {historical && (
                  <div className="alerts-historical-note">
                    This alert is older than {STALE_AFTER_HOURS} hours or its
                    predicted shortage date has passed. An unresolved status
                    does not confirm an active current shortage.
                  </div>
                )}

                <div className="alerts-meta-grid">
                  <div>
                    <span>Alert type</span>
                    <strong>{alert.alertType || "Not recorded"}</strong>
                  </div>
                  <div>
                    <span>Predicted shortage date</span>
                    <strong>
                      {alert.predictedShortageDate || "Not recorded"}
                    </strong>
                  </div>
                  <div>
                    <span>Predicted available</span>
                    <strong>
                      {alert.predictedAvailableQuantity !== null &&
                      Number.isFinite(alert.predictedAvailableQuantity)
                        ? alert.predictedAvailableQuantity.toLocaleString()
                        : "Not recorded"}
                    </strong>
                  </div>
                  <div>
                    <span>Availability %</span>
                    <strong>
                      {alert.availabilityPercentage !== null &&
                      Number.isFinite(alert.availabilityPercentage)
                        ? `${alert.availabilityPercentage.toFixed(1)}%`
                        : "Not recorded"}
                    </strong>
                  </div>
                  <div>
                    <span>Threshold at alert</span>
                    <strong>
                      {alert.safetyThresholdPercentage !== null &&
                      Number.isFinite(alert.safetyThresholdPercentage)
                        ? `${alert.safetyThresholdPercentage}%`
                        : "Not recorded"}
                    </strong>
                  </div>
                  <div>
                    <span>Created</span>
                    <strong>
                      {formatDateTime(alert.createdAt)} (
                      {getAlertAgeLabel(alert.createdAt)})
                    </strong>
                  </div>
                  <div>
                    <span>Last updated</span>
                    <strong>{formatDateTime(alert.updatedAt)}</strong>
                  </div>
                </div>

                <div className="alerts-audit-trail">
                  <div>
                    <strong>1. Viewed:</strong>{" "}
                    {isViewed
                      ? `${alert.viewedBy || "Recorded"} (${formatDateTime(alert.viewedAt)})`
                      : "Pending review"}
                  </div>
                  <div>
                    <strong>2. Action:</strong>{" "}
                    {hasAction
                      ? `${alert.actionTakenBy || "Recorded"} (${formatDateTime(alert.actionTakenAt)})`
                      : "Not recorded"}
                  </div>
                  <div>
                    <strong>3. Resolved:</strong>{" "}
                    {alert.resolvedAt
                      ? `${alert.resolvedBy || "Recorded"} (${formatDateTime(alert.resolvedAt)})`
                      : "Not resolved"}
                  </div>
                  {alert.actionRemarks && (
                    <div className="alerts-remarks-display">
                      <strong>Latest remarks:</strong> {alert.actionRemarks}
                    </div>
                  )}
                </div>

                {!isResolved && (
                  <div className="alerts-actions">
                    {!isViewed && (
                      <button
                        type="button"
                        className="alerts-btn alerts-btn-secondary"
                        onClick={() => void handleMarkViewed(alert.id)}
                        disabled={isBusy}
                      >
                        {busyAlertId === alert.id
                          ? "Updating..."
                          : "Acknowledge"}
                      </button>
                    )}

                    {canManageActions ? (
                      <>
                        {!formOpen && (
                          <button
                            type="button"
                            className="alerts-btn alerts-btn-primary"
                            onClick={() => openActionForm(alert.id, "ACTION")}
                            disabled={isBusy || !isViewed}
                            title={
                              !isViewed
                                ? "Acknowledge the alert before taking action"
                                : undefined
                            }
                          >
                            Take action
                          </button>
                        )}

                        {!formOpen && (
                          <button
                            type="button"
                            className="alerts-btn alerts-btn-resolve"
                            onClick={() => openActionForm(alert.id, "RESOLVE")}
                            disabled={isBusy || !hasAction}
                            title={
                              !hasAction
                                ? "Record an action before resolving this alert"
                                : undefined
                            }
                          >
                            Resolve
                          </button>
                        )}

                        {!isViewed && (
                          <span className="alerts-sequence-hint">
                            Acknowledge first to enable Take action and Resolve.
                          </span>
                        )}
                      </>
                    ) : (
                      <span className="alerts-sequence-hint">
                        Read-only for Take action and Resolve (Manager or Admin
                        required).
                      </span>
                    )}
                  </div>
                )}

                {canManageActions && formOpen && (
                  <div className="alerts-action-form">
                    <label htmlFor={`alert-remarks-${alert.id}`}>
                      {activeMode === "ACTION"
                        ? "Corrective action remarks (required)"
                        : "Resolution remarks (required)"}
                    </label>
                    <textarea
                      id={`alert-remarks-${alert.id}`}
                      value={remarks}
                      onChange={(event) => setRemarks(event.target.value)}
                      maxLength={1000}
                      rows={3}
                      placeholder={
                        activeMode === "ACTION"
                          ? "Describe the corrective action taken..."
                          : "Describe how this alert was resolved..."
                      }
                      disabled={isBusy}
                    />
                    {activeMode === "RESOLVE" && (
                      <label
                        style={{
                          display: "flex",
                          alignItems: "center",
                          gap: "8px",
                          marginTop: "8px",
                          fontSize: "12px",
                          fontWeight: 600,
                        }}
                      >
                        <input
                          type="checkbox"
                          checked={confirmResolve}
                          onChange={(e) => setConfirmResolve(e.target.checked)}
                          disabled={isBusy}
                        />
                        Confirm resolving Alert #{alert.id} (status becomes RESOLVED)
                      </label>
                    )}
                    <div className="alerts-form-footer">
                      <span>{remarks.length}/1000 characters</span>
                      <div className="alerts-form-buttons">
                        <button
                          type="button"
                          className="alerts-btn alerts-btn-secondary"
                          onClick={closeActionForm}
                          disabled={isBusy}
                        >
                          Cancel
                        </button>
                        <button
                          type="button"
                          className={
                            activeMode === "ACTION"
                              ? "alerts-btn alerts-btn-primary"
                              : "alerts-btn alerts-btn-resolve"
                          }
                          onClick={() => void handleSubmitAction()}
                          disabled={
                            isBusy ||
                            (activeMode === "RESOLVE" && !confirmResolve)
                          }
                        >
                          {busyAlertId === alert.id
                            ? "Saving..."
                            : activeMode === "ACTION"
                              ? "Submit action"
                              : "Confirm resolve"}
                        </button>
                      </div>
                    </div>
                  </div>
                )}
              </article>
            );
          })}
        </div>
        );
      })()}

      {canManageActions && (
        <div style={{ marginTop: "14px" }}>
          <button
            type="button"
            className="alerts-btn alerts-btn-secondary"
            onClick={() => void handleEvaluateOperational()}
            disabled={evaluating || loading}
          >
            {evaluating ? "Evaluating..." : "Evaluate operational thresholds"}
          </button>
        </div>
      )}
    </section>
  );
}

export default ShortageAlertsPanel;
