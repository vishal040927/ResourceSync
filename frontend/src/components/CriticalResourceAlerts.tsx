
import { useState } from "react";

import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Eye,
  LoaderCircle,
  RefreshCw,
  ShieldAlert,
  X,
} from "lucide-react";

import {
  markShortageAlertAsViewed,
  recordShortageAlertAction,
  resolveShortageAlert,
} from "../api/shortageAlertsApi";

import type {
  ResourceShortageAlert,
} from "../types/shortageAlerts";

import { useCriticalResourceAlerts } from "../hooks/useCriticalResourceAlerts";

import "./CriticalResourceAlerts.css";

interface CriticalResourceAlertsProps {
  userRole: string;
}

function formatDate(value: string | null): string {
  if (!value) return "Not available";

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) return value;

  return date.toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
}

function formatQuantity(value: number | null): string {
  if (value === null || value === undefined) return "—";

  return Number(value).toLocaleString("en-IN", {
    maximumFractionDigits: 2,
  });
}

function CriticalResourceAlerts({
  userRole,
}: CriticalResourceAlertsProps) {
  const {
    loading,
    refreshing,
    error,
    newCriticalAlerts,
    activeAlerts,
    criticalAlerts,
    resolvedAlerts,
    refreshAlerts,
    dismissNotifications,
  } = useCriticalResourceAlerts();

  const [actionLoadingId, setActionLoadingId] =
    useState<number | null>(null);

  const [actionError, setActionError] = useState<string | null>(null);

  const canManageAlerts =
    userRole === "ADMIN" ||
    userRole === "HOSPITAL_ADMINISTRATOR";

  const otherAlerts = activeAlerts.filter(
    (alert) => alert.severity?.toUpperCase() !== "CRITICAL",
  );

  const runAction = async (
    alertId: number,
    action: () => Promise<unknown>,
  ) => {
    setActionLoadingId(alertId);
    setActionError(null);

    try {
      await action();
      await refreshAlerts();
    } catch (err) {
      setActionError(
        err instanceof Error
          ? err.message
          : "Unable to update the alert.",
      );
    } finally {
      setActionLoadingId(null);
    }
  };

  const handleMarkViewed = async (alertId: number) => {
    await runAction(
      alertId,
      () => markShortageAlertAsViewed(alertId),
    );
  };

  const handleRecordAction = async (alertId: number) => {
    const remarks = window.prompt(
      "Enter the corrective action taken or planned:",
    );

    if (!remarks || !remarks.trim()) return;

    await runAction(
      alertId,
      () =>
        recordShortageAlertAction(alertId, {
          remarks: remarks.trim(),
        }),
    );
  };

  const handleResolve = async (alertId: number) => {
    const remarks = window.prompt(
      "Enter the resolution remarks:",
    );

    if (!remarks || !remarks.trim()) return;

    const confirmed = window.confirm(
      "Are you sure you want to resolve this alert?",
    );

    if (!confirmed) return;

    await runAction(
      alertId,
      () =>
        resolveShortageAlert(alertId, {
          remarks: remarks.trim(),
        }),
    );
  };

  const renderAlert = (alert: ResourceShortageAlert) => {
    const isBusy = actionLoadingId === alert.id;

    const severity = alert.severity.toLowerCase();

    return (
      <article
        className={`critical-alert-card severity-${severity}`}
        key={alert.id}
      >
        <div className="critical-alert-main">
          <div className="critical-alert-icon">
            <AlertTriangle size={21} />
          </div>

          <div className="critical-alert-information">
            <div className="critical-alert-title-row">
              <h4>{alert.resourceName || "Unknown resource"}</h4>

              <span
                className={`alert-severity-badge ${severity}`}
              >
                {alert.severity}
              </span>
            </div>

            <p className="critical-alert-code">
              {alert.resourceCode || "No resource code"}
              {" · "}
              {alert.departmentName || "Department unavailable"}
              {alert.departmentCode
                ? ` (${alert.departmentCode})`
                : ""}
            </p>

            <p className="critical-alert-message">
              {alert.message || "Resource shortage risk detected."}
            </p>

            <div className="critical-alert-details">
              <span>
                <Clock size={14} />
                Predicted shortage:{" "}
                <strong>
                  {formatDate(alert.predictedShortageDate)}
                </strong>
              </span>

              <span>
                Availability:{" "}
                <strong>
                  {alert.availabilityPercentage === null
                    ? "—"
                    : `${alert.availabilityPercentage.toFixed(2)}%`}
                </strong>
              </span>

              <span>
                Predicted available:{" "}
                <strong>
                  {formatQuantity(alert.predictedAvailableQuantity)}
                </strong>
              </span>
            </div>
          </div>
        </div>

        <div className="critical-alert-footer">
          <span
            className={`alert-status-badge ${alert.alertStatus.toLowerCase()}`}
          >
            {alert.alertStatus.replaceAll("_", " ")}
          </span>

          <div className="critical-alert-actions">
            {canManageAlerts && alert.alertStatus !== "RESOLVED" && (
              <>
                {alert.alertStatus === "NEW" && (
                  <button
                    type="button"
                    className="alert-action-button"
                    onClick={() => void handleMarkViewed(alert.id)}
                    disabled={isBusy}
                  >
                    {isBusy ? (
                      <LoaderCircle size={15} />
                    ) : (
                      <Eye size={15} />
                    )}
                    Mark viewed
                  </button>
                )}

                {(alert.alertStatus === "VIEWED" ||
                  alert.alertStatus === "IN_PROGRESS") && (
                  <button
                    type="button"
                    className="alert-action-button"
                    onClick={() => void handleRecordAction(alert.id)}
                    disabled={isBusy}
                  >
                    {isBusy ? (
                      <LoaderCircle size={15} />
                    ) : (
                      <ShieldAlert size={15} />
                    )}
                    Record action
                  </button>
                )}

                {alert.alertStatus === "IN_PROGRESS" && (
                  <button
                    type="button"
                    className="alert-resolve-button"
                    onClick={() => void handleResolve(alert.id)}
                    disabled={isBusy}
                  >
                    <CheckCircle2 size={15} />
                    Resolve
                  </button>
                )}
              </>
            )}
          </div>
        </div>
      </article>
    );
  };

  if (loading) {
    return (
      <section className="panel critical-alerts-panel">
        <div className="critical-alerts-loading">
          <LoaderCircle size={22} />
          Loading genuine hospital alerts...
        </div>
      </section>
    );
  }

  return (
    <section className="panel critical-alerts-panel">
      <div className="critical-alerts-heading">
        <div>
          <div className="critical-alerts-title">
            <AlertTriangle size={20} />
            <h3>Critical Resource Alerts</h3>

            <span className="critical-alert-count">
              {criticalAlerts.length}
            </span>
          </div>

          <p>
            Genuine hospital alerts requiring operational attention.
            Automatic refresh every 30 seconds.
          </p>
        </div>

        <button
          type="button"
          className="back-dashboard"
          onClick={() => void refreshAlerts()}
          disabled={refreshing}
        >
          <RefreshCw
            size={15}
            className={refreshing ? "alert-refresh-spinning" : ""}
          />
          {refreshing ? "Refreshing..." : "Refresh alerts"}
        </button>
      </div>

      {newCriticalAlerts.length > 0 && (
        <div
          className="critical-alert-notification"
          role="status"
          aria-live="polite"
        >
          <div className="critical-alert-notification-icon">
            <AlertTriangle size={20} />
          </div>

          <div className="critical-alert-notification-content">
            <strong>
              {newCriticalAlerts.length === 1
                ? "New critical resource alert!"
                : `${newCriticalAlerts.length} new critical resource alerts!`}
            </strong>

            {newCriticalAlerts.map((alert) => (
              <span key={alert.id}>
                {alert.resourceName || "Unknown resource"}
                {alert.departmentName
                  ? ` — ${alert.departmentName}`
                  : ""}
              </span>
            ))}
          </div>

          <button
            type="button"
            onClick={dismissNotifications}
            aria-label="Dismiss new critical alerts notification"
          >
            <X size={18} />
          </button>
        </div>
      )}

      {error && (
        <div className="critical-alert-error" role="alert">
          <AlertTriangle size={17} />
          {error}
        </div>
      )}

      {actionError && (
        <div className="critical-alert-error" role="alert">
          <AlertTriangle size={17} />
          {actionError}
        </div>
      )}

      {criticalAlerts.length > 0 && (
        <div className="critical-alert-group">
          <div className="critical-alert-group-heading">
            <AlertTriangle size={17} />
            <h4>Critical shortages</h4>
            <span>{criticalAlerts.length}</span>
          </div>

          {criticalAlerts.map(renderAlert)}
        </div>
      )}

      {otherAlerts.length > 0 && (
        <div className="critical-alert-group other-alert-group">
          <div className="critical-alert-group-heading">
            <Clock size={17} />
            <h4>Other active alerts</h4>
            <span>{otherAlerts.length}</span>
          </div>

          {otherAlerts.map(renderAlert)}
        </div>
      )}

      {activeAlerts.length === 0 && !error && (
        <div className="critical-alerts-empty">
          <CheckCircle2 size={28} />
          <strong>No active shortage alerts</strong>
          <span>
            There are currently no unresolved genuine hospital alerts.
          </span>
        </div>
      )}

      {!canManageAlerts && activeAlerts.length > 0 && (
        <p className="critical-alerts-readonly-note">
          You have read-only access. Alert management is restricted to
          hospital administrators.
        </p>
      )}

      <div className="critical-alerts-summary">
        <span>
          Active alerts: <strong>{activeAlerts.length}</strong>
        </span>

        <span>
          Critical: <strong>{criticalAlerts.length}</strong>
        </span>

        <span>
          Resolved: <strong>{resolvedAlerts.length}</strong>
        </span>
      </div>
    </section>
  );
}

export default CriticalResourceAlerts;
