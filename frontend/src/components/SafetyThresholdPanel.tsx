import { useCallback, useEffect, useState } from "react";

import { ApiError } from "../api/client";
import {
  getActiveResources,
  getCategorySafetyThresholds,
  updateCategorySafetyThreshold,
  updateResourceSafetyThreshold,
  type CategorySafetyThreshold,
} from "../api/resourceApi";
import { useAuth } from "../context/useAuth";
import type { Resource } from "../types/resource";
import { filterEligibleOperationalResources } from "../utils/operationalFilter";

function getErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return "Your session is no longer authorised. Please sign in again.";
    }
    if (error.status === 403) {
      return "Your account does not have permission to update safety thresholds.";
    }
    return error.message || fallback;
  }
  return error instanceof Error ? error.message : fallback;
}

function formatDateTime(value: string | null): string {
  if (!value) return "Not recorded";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("en-IN", {
    dateStyle: "medium",
    timeStyle: "short",
  });
}

function formatCategoryValue(rule: CategorySafetyThreshold): string {
  if (rule.thresholdValue === null) {
    return "Configuration required";
  }
  if (rule.assetClass === "BED") {
    return `${rule.thresholdValue}%`;
  }
  if (rule.assetClass === "MEDICINE") {
    return `${rule.thresholdValue} days (+ stockout / unmet demand check)`;
  }
  return `${rule.thresholdValue.toLocaleString()} ${rule.measurementUnit}`;
}

function SafetyThresholdPanel({
  onUpdated,
}: {
  onUpdated?: () => void;
}) {
  const { user } = useAuth();

  const [operationalResources, setOperationalResources] = useState<Resource[]>([]);
  const [categoryRules, setCategoryRules] = useState<CategorySafetyThreshold[]>([]);
  const [opDraftValues, setOpDraftValues] = useState<Record<number, string>>({});
  const [catDraftValues, setCatDraftValues] = useState<Record<string, string>>({});
  const [catEnabledValues, setCatEnabledValues] = useState<Record<string, boolean>>({});
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [savingKey, setSavingKey] = useState<string | null>(null);
  const [actionError, setActionError] = useState("");
  const [actionSuccess, setActionSuccess] = useState("");

  const canEdit = user?.role === "ADMIN" || user?.role === "MANAGER";

  const loadThresholds = useCallback(async () => {
    setLoading(true);
    setLoadError("");

    try {
      const [activeList, categories] = await Promise.all([
        getActiveResources(),
        getCategorySafetyThresholds(),
      ]);
      const opList = filterEligibleOperationalResources(activeList);
      setOperationalResources(opList);
      setCategoryRules(categories);

      const nextOpDrafts: Record<number, string> = {};
      for (const r of opList) {
        nextOpDrafts[r.id] =
          r.safetyThresholdPercentage !== null &&
          Number.isFinite(r.safetyThresholdPercentage)
            ? String(r.safetyThresholdPercentage)
            : "";
      }
      setOpDraftValues(nextOpDrafts);

      const nextCatDrafts: Record<string, string> = {};
      const nextCatEnabled: Record<string, boolean> = {};
      for (const c of categories) {
        nextCatDrafts[c.assetClass] =
          c.thresholdValue !== null && Number.isFinite(c.thresholdValue)
            ? String(c.thresholdValue)
            : "";
        nextCatEnabled[c.assetClass] = c.enabled;
      }
      setCatDraftValues(nextCatDrafts);
      setCatEnabledValues(nextCatEnabled);
    } catch (error) {
      setOperationalResources([]);
      setCategoryRules([]);
      setLoadError(
        getErrorMessage(error, "Unable to load safety thresholds."),
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => loadThresholds());
  }, [loadThresholds]);

  if (!user) return null;

  async function handleSaveOperational(resource: Resource) {
    if (!canEdit || savingKey !== null) return;
    setActionError("");
    setActionSuccess("");

    const raw = (opDraftValues[resource.id] ?? "").trim();
    const parsed = Number(raw);
    if (raw === "" || !Number.isFinite(parsed) || parsed < 0 || parsed > 100) {
      setActionError("Safety threshold must be a finite number between 0 and 100.");
      return;
    }

    setSavingKey(`op-${resource.id}`);
    try {
      const updated = await updateResourceSafetyThreshold(resource.id, parsed);
      setActionSuccess(
        `Safety threshold for ${updated.resourceName} updated to ${updated.safetyThresholdPercentage}%.`,
      );
      await loadThresholds();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "Could not update safety threshold."),
      );
    } finally {
      setSavingKey(null);
    }
  }

  async function handleSaveCategory(rule: CategorySafetyThreshold) {
    if (!canEdit || savingKey !== null) return;
    setActionError("");
    setActionSuccess("");

    let thresholdValue: number | null = null;
    if (rule.numericEditable) {
      const raw = (catDraftValues[rule.assetClass] ?? "").trim();
      if (raw === "") {
        setActionError(`${rule.categoryLabel} threshold value is required.`);
        return;
      }
      const parsed = Number(raw);
      if (!Number.isFinite(parsed)) {
        setActionError(`${rule.categoryLabel} threshold must be a valid number.`);
        return;
      }
      if (rule.assetClass === "BED" && (parsed < 0 || parsed > 100)) {
        setActionError("Beds threshold must be between 0 and 100%.");
        return;
      }
      if (rule.assetClass === "OXYGEN" && parsed < 0) {
        setActionError("Oxygen safety reserve must be non-negative.");
        return;
      }
      if (rule.assetClass === "MEDICINE" && (parsed < 0 || parsed > 365)) {
        setActionError("Medicines minimum days of cover must be between 0 and 365 days.");
        return;
      }
      thresholdValue = parsed;
    }

    const enabled = catEnabledValues[rule.assetClass] ?? rule.enabled;

    setSavingKey(`cat-${rule.assetClass}`);
    try {
      const updated = await updateCategorySafetyThreshold(rule.assetClass, {
        thresholdValue,
        enabled,
      });
      setActionSuccess(
        `${updated.categoryLabel} category threshold updated (${formatCategoryValue(updated)}, ${updated.enabled ? "Enabled" : "Disabled"}).`,
      );
      await loadThresholds();
      onUpdated?.();
    } catch (error) {
      setActionError(
        getErrorMessage(error, "Could not update category threshold."),
      );
    } finally {
      setSavingKey(null);
    }
  }

  return (
    <section
      id="thresholds-section"
      className="workspace-section threshold-section"
      aria-labelledby="thresholds-heading"
    >
      <div className="section-heading threshold-heading">
        <div>
          <h2 id="thresholds-heading">Safety Thresholds</h2>
          <p style={{ margin: "4px 0 0", color: "#475569", fontSize: "14px" }}>
            Shared category-wide threshold rules applied consistently across all
            Beds, Oxygen, and Medicines resources.
          </p>
        </div>

        <button
          type="button"
          className="threshold-btn threshold-btn-secondary"
          onClick={() => void loadThresholds()}
          disabled={loading}
        >
          {loading ? "Refreshing..." : "Refresh"}
        </button>
      </div>

      {!canEdit && (
        <div className="threshold-readonly-note">
          Read-only access. Your role ({user.role}) can inspect configured
          safety thresholds but cannot modify them.
        </div>
      )}

      {actionSuccess && (
        <div className="threshold-feedback threshold-feedback-success" role="status">
          {actionSuccess}
        </div>
      )}

      {actionError && (
        <div className="threshold-feedback threshold-feedback-error" role="alert">
          {actionError}
        </div>
      )}

      {loadError && (
        <div className="threshold-feedback threshold-feedback-error" role="alert">
          {loadError}
        </div>
      )}

      {loading ? (
        <div className="threshold-empty" role="status">
          Loading safety thresholds...
        </div>
      ) : (
        <>
          {operationalResources.length > 0 && (
            <div className="threshold-list" style={{ marginBottom: "18px" }}>
              {operationalResources.map((resource) => (
                <article className="threshold-card" key={resource.id}>
                  <div className="threshold-meta">
                    <strong>{resource.resourceName}</strong>
                    <span>
                      {resource.resourceCode} · {resource.departmentName} ·{" "}
                      {resource.unitOfMeasurement}
                    </span>
                    <small>
                      Current threshold:{" "}
                      {resource.safetyThresholdPercentage !== null &&
                      Number.isFinite(resource.safetyThresholdPercentage)
                        ? `${resource.safetyThresholdPercentage}%`
                        : "Configuration required"}{" "}
                      · Updated {formatDateTime(resource.updatedAt)}
                    </small>
                  </div>

                  {canEdit && (
                    <div className="threshold-editor">
                      <label htmlFor={`threshold-op-${resource.id}`}>
                        Threshold (%)
                      </label>
                      <input
                        id={`threshold-op-${resource.id}`}
                        type="number"
                        min={0}
                        max={100}
                        step="any"
                        value={opDraftValues[resource.id] ?? ""}
                        onChange={(event) =>
                          setOpDraftValues((current) => ({
                            ...current,
                            [resource.id]: event.target.value,
                          }))
                        }
                        disabled={savingKey !== null}
                      />
                      <button
                        type="button"
                        className="threshold-btn threshold-btn-primary"
                        onClick={() => void handleSaveOperational(resource)}
                        disabled={savingKey !== null}
                      >
                        {savingKey === `op-${resource.id}`
                          ? "Saving..."
                          : "Update threshold"}
                      </button>
                    </div>
                  )}
                </article>
              ))}
            </div>
          )}

          {categoryRules.length === 0 ? (
            <div className="threshold-empty">
              <strong>No category threshold configurations found</strong>
            </div>
          ) : (
            <div className="threshold-list">
              {categoryRules.map((rule) => {
                const isSaving = savingKey === `cat-${rule.assetClass}`;
                const unitLabel =
                  rule.assetClass === "BED"
                    ? "Percentage (%)"
                    : rule.assetClass === "OXYGEN"
                      ? rule.measurementUnit
                      : "Days of cover (days)";

                return (
                  <article className="threshold-card" key={rule.assetClass}>
                    <div className="threshold-meta">
                      <strong>{rule.categoryLabel}</strong>
                      <span>
                        Rule: {rule.ruleDescription} · Unit: {unitLabel}
                      </span>
                      <small>
                        Current value: {formatCategoryValue(rule)} · Status:{" "}
                        {rule.enabled ? "Enabled" : "Disabled"} · Updated{" "}
                        {formatDateTime(rule.updatedAt)}
                      </small>
                    </div>

                    {canEdit && (
                      <div className="threshold-editor threshold-editor-grid">
                        <label
                          className="threshold-grid-label"
                          htmlFor={`cat-threshold-${rule.assetClass}`}
                        >
                          {rule.assetClass === "BED"
                            ? "Threshold (%)"
                            : rule.assetClass === "OXYGEN"
                              ? `Safety reserve (${rule.measurementUnit})`
                              : "Min cover (days)"}
                        </label>
                        <input
                          id={`cat-threshold-${rule.assetClass}`}
                          className="threshold-grid-input"
                          type="number"
                          min={0}
                          max={
                            rule.assetClass === "BED"
                              ? 100
                              : rule.assetClass === "MEDICINE"
                                ? 365
                                : undefined
                          }
                          step="any"
                          value={catDraftValues[rule.assetClass] ?? ""}
                          onChange={(event) =>
                            setCatDraftValues((current) => ({
                              ...current,
                              [rule.assetClass]: event.target.value,
                            }))
                          }
                          disabled={savingKey !== null || !rule.numericEditable}
                        />

                        <label className="threshold-enabled-label">
                          <input
                            type="checkbox"
                            checked={catEnabledValues[rule.assetClass] ?? rule.enabled}
                            onChange={(event) =>
                              setCatEnabledValues((current) => ({
                                ...current,
                                [rule.assetClass]: event.target.checked,
                              }))
                            }
                            disabled={savingKey !== null}
                          />
                          <span>Enabled</span>
                        </label>

                        <button
                          type="button"
                          className="threshold-btn threshold-btn-primary threshold-grid-btn"
                          onClick={() => void handleSaveCategory(rule)}
                          disabled={savingKey !== null}
                        >
                          {isSaving ? "Saving..." : "Update threshold"}
                        </button>
                      </div>
                    )}
                  </article>
                );
              })}
            </div>
          )}
        </>
      )}
    </section>
  );
}

export default SafetyThresholdPanel;
