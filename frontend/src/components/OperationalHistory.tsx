import { useCallback, useEffect, useMemo, useState } from "react";

import { ApiError } from "../api/client";
import { getActiveResources } from "../api/resourceApi";
import {
  getUnifiedObservationHistory,
  type HistoryCategory,
  type UnifiedHistoryRecord,
} from "../api/snapshotApi";
import type { Resource } from "../types/resource";

type HistoryFilterMode = "ALL" | "RESOURCE" | "DATE" | "RANGE";
type CategoryFilter = "ALL" | HistoryCategory;

const PAGE_SIZE = 50;

function formatDateTime(value: string | null): string {
  if (!value) return "Not recorded";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("en-IN", {
    dateStyle: "medium",
    timeStyle: "short",
  });
}

function getErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return "Your session is no longer authorised. Please sign in again.";
    }
    if (error.status === 403) {
      return "Your account does not have permission to view observation history.";
    }
    return error.message || fallback;
  }
  return error instanceof Error ? error.message : fallback;
}

function formatValidationStatus(record: UnifiedHistoryRecord): {
  label: string;
  cssClass: string;
} {
  const status = (record.verificationStatus || "").toUpperCase();
  if (status === "APPROVED") {
    return { label: "Accepted", cssClass: "status-approved" };
  }
  if (status === "REJECTED") {
    return { label: "Rejected", cssClass: "status-rejected" };
  }
  return { label: "Historical unverified", cssClass: "status-pending" };
}

function OperationalHistory({
  refreshSignal = 0,
}: {
  refreshSignal?: number;
}) {
  const [resources, setResources] = useState<Resource[]>([]);
  const [allRecords, setAllRecords] = useState<UnifiedHistoryRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const [categoryFilter, setCategoryFilter] = useState<CategoryFilter>("ALL");
  const [filterMode, setFilterMode] = useState<HistoryFilterMode>("ALL");
  const [selectedResourceId, setSelectedResourceId] = useState("");
  const [singleDate, setSingleDate] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [page, setPage] = useState(1);

  const loadData = useCallback(async () => {
    setError("");
    setLoading(true);
    try {
      const [resourceList, historyRows] = await Promise.all([
        getActiveResources().catch(() => [] as Resource[]),
        getUnifiedObservationHistory(),
      ]);
      setResources(resourceList);
      setAllRecords(historyRows);
      setPage(1);
    } catch (loadError) {
      setAllRecords([]);
      setError(
        getErrorMessage(loadError, "Unable to load observation history."),
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => void loadData());
  }, [loadData, refreshSignal]);

  const filteredRecords = useMemo(() => {
    return allRecords.filter((rec) => {
      if (categoryFilter !== "ALL" && rec.category !== categoryFilter) {
        return false;
      }
      if (filterMode === "RESOURCE" && selectedResourceId) {
        if (String(rec.resourceId) !== selectedResourceId) return false;
      }
      if (filterMode === "DATE" && singleDate) {
        if (rec.observationDate !== singleDate) return false;
      }
      if (filterMode === "RANGE") {
        if (selectedResourceId && String(rec.resourceId) !== selectedResourceId) {
          return false;
        }
        if (startDate && rec.observationDate < startDate) return false;
        if (endDate && rec.observationDate > endDate) return false;
      }
      return true;
    });
  }, [
    allRecords,
    categoryFilter,
    endDate,
    filterMode,
    selectedResourceId,
    singleDate,
    startDate,
  ]);

  const counts = useMemo(() => {
    let accepted = 0;
    let rejected = 0;
    let unverified = 0;
    let eligible = 0;
    for (const rec of filteredRecords) {
      if (rec.verificationStatus === "APPROVED") accepted += 1;
      else if (rec.verificationStatus === "REJECTED") rejected += 1;
      else unverified += 1;
      if (rec.operationallyEligible) eligible += 1;
    }
    return {
      total: filteredRecords.length,
      accepted,
      rejected,
      unverified,
      eligible,
    };
  }, [filteredRecords]);

  const totalPages = Math.max(1, Math.ceil(filteredRecords.length / PAGE_SIZE));
  const safePage = Math.min(page, totalPages);
  const pageRecords = useMemo(() => {
    const start = (safePage - 1) * PAGE_SIZE;
    return filteredRecords.slice(start, start + PAGE_SIZE);
  }, [filteredRecords, safePage]);

  function handleApply(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    if (filterMode === "RESOURCE" && !selectedResourceId) {
      setError("Select a resource to filter observation history.");
      return;
    }
    if (filterMode === "DATE" && !singleDate) {
      setError("Select an observation date to filter observation history.");
      return;
    }
    if (filterMode === "RANGE") {
      if (!startDate || !endDate) {
        setError("Select both start date and end date.");
        return;
      }
      if (startDate > endDate) {
        setError("Start date cannot be after end date.");
        return;
      }
    }
    setPage(1);
  }

  function handleReset() {
    setCategoryFilter("ALL");
    setFilterMode("ALL");
    setSelectedResourceId("");
    setSingleDate("");
    setStartDate("");
    setEndDate("");
    setError("");
    setPage(1);
  }

  return (
    <section
      id="history-section"
      className="workspace-section history-section"
      aria-labelledby="history-heading"
    >
      <div className="section-heading history-heading">
        <div>
          <h2 id="history-heading">Observation history</h2>
          <p>
            Read-only record of daily resource observations, validation status,
            operational eligibility, and source details.
          </p>
        </div>

        <button
          type="button"
          className="history-btn history-btn-secondary"
          onClick={() => void loadData()}
          disabled={loading}
        >
          {loading ? "Refreshing..." : "Refresh history"}
        </button>
      </div>

      <form className="history-filter-panel" onSubmit={handleApply}>
        <div className="history-filter-grid">
          <div className="history-field">
            <label htmlFor="history-category-filter">Category</label>
            <select
              id="history-category-filter"
              value={categoryFilter}
              onChange={(e) => {
                setCategoryFilter(e.target.value as CategoryFilter);
                setPage(1);
              }}
            >
              <option value="ALL">All categories</option>
              <option value="Beds">Beds</option>
              <option value="Oxygen">Oxygen</option>
              <option value="Medicines">Medicines</option>
            </select>
          </div>

          <div className="history-field">
            <label htmlFor="history-filter-mode">Filter mode</label>
            <select
              id="history-filter-mode"
              value={filterMode}
              onChange={(e) => {
                setFilterMode(e.target.value as HistoryFilterMode);
                setError("");
                setPage(1);
              }}
            >
              <option value="ALL">All observations</option>
              <option value="RESOURCE">By resource</option>
              <option value="DATE">By date</option>
              <option value="RANGE">By date range</option>
            </select>
          </div>

          {(filterMode === "RESOURCE" || filterMode === "RANGE") && (
            <div className="history-field">
              <label htmlFor="history-resource-select">
                Resource {filterMode === "RANGE" ? "(optional)" : ""}
              </label>
              <select
                id="history-resource-select"
                value={selectedResourceId}
                onChange={(e) => {
                  setSelectedResourceId(e.target.value);
                  setPage(1);
                }}
              >
                <option value="">All resources</option>
                {resources.map((resource) => (
                  <option key={resource.id} value={resource.id}>
                    {resource.resourceName} ({resource.resourceCode})
                  </option>
                ))}
              </select>
            </div>
          )}

          {filterMode === "DATE" && (
            <div className="history-field">
              <label htmlFor="history-single-date">Observation date</label>
              <input
                id="history-single-date"
                type="date"
                value={singleDate}
                onChange={(e) => {
                  setSingleDate(e.target.value);
                  setPage(1);
                }}
              />
            </div>
          )}

          {filterMode === "RANGE" && (
            <>
              <div className="history-field">
                <label htmlFor="history-start-date">Start date</label>
                <input
                  id="history-start-date"
                  type="date"
                  value={startDate}
                  onChange={(e) => {
                    setStartDate(e.target.value);
                    setPage(1);
                  }}
                />
              </div>

              <div className="history-field">
                <label htmlFor="history-end-date">End date</label>
                <input
                  id="history-end-date"
                  type="date"
                  value={endDate}
                  onChange={(e) => {
                    setEndDate(e.target.value);
                    setPage(1);
                  }}
                />
              </div>
            </>
          )}
        </div>

        <div className="history-filter-actions">
          <button
            type="submit"
            className="history-btn history-btn-primary"
            disabled={loading}
          >
            Apply filter
          </button>
          <button
            type="button"
            className="history-btn history-btn-secondary"
            onClick={handleReset}
            disabled={loading}
          >
            Reset
          </button>
        </div>
      </form>

      <div className="history-summary-grid" aria-label="Observation summary counts">
        <article className="history-summary-card">
          <span>Recorded observations</span>
          <strong>{counts.total}</strong>
        </article>
        <article className="history-summary-card history-sum-approved">
          <span>Validation accepted</span>
          <strong>{counts.accepted}</strong>
        </article>
        <article className="history-summary-card history-sum-rejected">
          <span>Validation rejected</span>
          <strong>{counts.rejected}</strong>
        </article>
        <article className="history-summary-card history-sum-pending">
          <span>Operationally eligible</span>
          <strong>{counts.eligible}</strong>
        </article>
      </div>

      {error && (
        <div className="history-error" role="alert">
          {error}
        </div>
      )}

      {loading ? (
        <div className="history-empty" role="status">
          Loading observation history...
        </div>
      ) : filteredRecords.length === 0 ? (
        <div className="history-empty">
          <strong>No recorded observations found</strong>
          <p>No stored resource observations matched the selected criteria.</p>
        </div>
      ) : (
        <div className="history-table-panel">
          <div className="dashboard-table-wrapper">
            <table className="dashboard-table history-table">
              <thead>
                <tr>
                  <th>Date / ID</th>
                  <th>Resource</th>
                  <th>Category</th>
                  <th>Recorded Quantities</th>
                  <th>Validation &amp; Eligibility</th>
                  <th>Source &amp; Reliability</th>
                  <th>Timestamps</th>
                  <th>Remarks</th>
                </tr>
              </thead>
              <tbody>
                {pageRecords.map((rec) => {
                  const outcome = formatValidationStatus(rec);
                  return (
                    <tr key={rec.uid}>
                      <td>
                        <strong>{rec.observationDate}</strong>
                        <small>#{rec.id}</small>
                      </td>
                      <td>
                        <strong>{rec.resourceName}</strong>
                        <small>{rec.resourceCode}</small>
                      </td>
                      <td>{rec.category}</td>
                      <td>{rec.quantitySummary}</td>
                      <td>
                        <span
                          className={`verification-status ${outcome.cssClass}`}
                        >
                          {outcome.label}
                        </span>
                        <small
                          style={{
                            display: "block",
                            color: rec.operationallyEligible
                              ? "#166534"
                              : "#991b1b",
                            fontWeight: 700,
                            marginTop: "0.2rem",
                          }}
                        >
                          {rec.operationallyEligible
                            ? "Operationally eligible"
                            : "Quarantined / Ineligible for operational use"}
                        </small>
                      </td>
                      <td>
                        <strong>{rec.dataSource || "Not recorded"}</strong>
                        <small>{rec.dataReliability || "Unknown"}</small>
                      </td>
                      <td>
                        <small>Rec: {formatDateTime(rec.recordedAt)}</small>
                        {rec.verifiedAt ? (
                          <small>
                            Val: {rec.verifiedBy || "Backend"} (
                            {formatDateTime(rec.verifiedAt)})
                          </small>
                        ) : (
                          <small>Val: Historical record</small>
                        )}
                      </td>
                      <td className="history-remarks-cell">
                        {rec.remarks || "—"}
                        {rec.verificationRemarks && (
                          <small>Outcome: {rec.verificationRemarks}</small>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {totalPages > 1 && (
            <div
              className="history-pagination"
              style={{
                display: "flex",
                justifyContent: "space-between",
                alignItems: "center",
                padding: "12px 16px",
                borderTop: "1px solid #e2e8f0",
              }}
            >
              <span className="rs-muted">
                Showing {(safePage - 1) * PAGE_SIZE + 1}–
                {Math.min(safePage * PAGE_SIZE, filteredRecords.length)} of{" "}
                {filteredRecords.length} records (Page {safePage} of {totalPages})
              </span>
              <div style={{ display: "flex", gap: "8px" }}>
                <button
                  type="button"
                  className="history-btn history-btn-secondary"
                  disabled={safePage <= 1}
                  onClick={() => setPage((p) => Math.max(1, p - 1))}
                >
                  Previous
                </button>
                <button
                  type="button"
                  className="history-btn history-btn-secondary"
                  disabled={safePage >= totalPages}
                  onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
                >
                  Next
                </button>
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  );
}

export default OperationalHistory;
