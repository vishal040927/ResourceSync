import { useCallback, useEffect, useMemo, useState } from "react";

import {
  Activity,
  AlertCircle,
  CheckCircle2,
  ClipboardList,
  Database,
  RefreshCw,
  Save,
} from "lucide-react";

import {
  createDailyResourceEntry,
  getEntryResources,
  getResourceEntriesByDate,
} from "../api/dailyResourceEntryApi";

import type {
  HospitalResource,
  DailyResourceEntryRequest,
  DailyResourceEntryResponse,
} from "../types/dailyResourceEntry";

import "./DailyResourceEntryPage.css";

function localDateString(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");

  return `${year}-${month}-${day}`;
}

function getErrorMessage(error: unknown): string {
  if (
    typeof error === "object" &&
    error !== null &&
    "response" in error
  ) {
    const response = (
      error as {
        response?: {
          data?: {
            message?: string;
            error?: string;
            detail?: string;
          } | string;
        };
      }
    ).response?.data;

    if (typeof response === "string") return response;
    if (response?.message) return response.message;
    if (response?.error) return response.error;
    if (response?.detail) return response.detail;
  }

  return error instanceof Error
    ? error.message
    : "Unable to complete the operation.";
}

function formatDate(value: string): string {
  if (!value) return "—";

  const parts = value.split("-");
  if (parts.length !== 3) return value;

  return new Date(
    Number(parts[0]),
    Number(parts[1]) - 1,
    Number(parts[2])
  ).toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
}

function formatDateTime(value: string): string {
  if (!value) return "—";

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) return value;

  return date.toLocaleString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function getAvailabilityStatus(
  available: number,
  total: number
): string {
  if (available === 0) return "UNAVAILABLE";
  if (available === total) return "AVAILABLE";
  return "PARTIALLY_AVAILABLE";
}

export default function DailyResourceEntryPage() {
  const [resources, setResources] = useState<HospitalResource[]>([]);
  const [dateEntries, setDateEntries] =
    useState<DailyResourceEntryResponse[]>([]);

  const [selectedDate, setSelectedDate] = useState(localDateString());

  const [resourceId, setResourceId] = useState("");
  const [totalQuantity, setTotalQuantity] = useState("");
  const [availableQuantity, setAvailableQuantity] = useState("");
  const [inUseQuantity, setInUseQuantity] = useState("");
  const [unavailableQuantity, setUnavailableQuantity] = useState("");

  const [dataReliability, setDataReliability] =
    useState<"ESTIMATED" | "UNKNOWN">("ESTIMATED");

  const [dataSource, setDataSource] = useState("HOSPITAL_MANUAL_ENTRY");
  const [remarks, setRemarks] = useState("");

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const loadPageData = useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const [resourceData, entryData] = await Promise.all([
        getEntryResources(),
        getResourceEntriesByDate(selectedDate),
      ]);

      setResources(resourceData.filter((resource) => resource.active));

      setDateEntries(
        entryData.filter(
          (entry) =>
            entry.datasetMode === "GENUINE_HOSPITAL" &&
            entry.snapshotDate === selectedDate
        )
      );
    } catch (e) {
      setError(getErrorMessage(e));
    } finally {
      setLoading(false);
    }
  }, [selectedDate]);

  useEffect(() => {
    void loadPageData();
  }, [loadPageData]);

  const selectedResource = useMemo(
    () =>
      resources.find(
        (resource) => String(resource.id) === resourceId
      ),
    [resources, resourceId]
  );

  const alreadyEntered = useMemo(
    () =>
      dateEntries.some(
        (entry) => entry.resourceId === Number(resourceId)
      ),
    [dateEntries, resourceId]
  );

  const total = Number(totalQuantity);
  const available = Number(availableQuantity);
  const inUse = Number(inUseQuantity);
  const unavailable = Number(unavailableQuantity);

  const quantitiesFilled =
    totalQuantity !== "" &&
    availableQuantity !== "" &&
    inUseQuantity !== "" &&
    unavailableQuantity !== "";

  const quantitiesValid =
    quantitiesFilled &&
    [total, available, inUse, unavailable].every(
      (value) => Number.isFinite(value) && value >= 0
    ) &&
    Math.abs(total - (available + inUse + unavailable)) < 0.000001;

  const availabilityStatus = quantitiesValid
    ? getAvailabilityStatus(available, total)
    : "";

  const resetForm = () => {
    setResourceId("");
    setTotalQuantity("");
    setAvailableQuantity("");
    setInUseQuantity("");
    setUnavailableQuantity("");
    setDataReliability("ESTIMATED");
    setDataSource("HOSPITAL_MANUAL_ENTRY");
    setRemarks("");
  };

  const handleSubmit = async (
    event: React.FormEvent<HTMLFormElement>
  ) => {
    event.preventDefault();

    setError("");
    setNotice("");

    if (!selectedDate) {
      setError("Please select an observation date.");
      return;
    }

    if (selectedDate > localDateString()) {
      setError("Future-dated observations are not allowed.");
      return;
    }

    if (!selectedResource) {
      setError("Please select a hospital resource.");
      return;
    }

    if (alreadyEntered) {
      setError(
        "An observation for this resource already exists on the selected date."
      );
      return;
    }

    if (!quantitiesValid) {
      setError(
        "Please enter valid quantities. Total must equal available + in-use + unavailable."
      );
      return;
    }

    if (!dataSource.trim()) {
      setError("Data source is required.");
      return;
    }

    if (dataSource.trim().length > 150) {
      setError("Data source cannot exceed 150 characters.");
      return;
    }

    if (remarks.length > 500) {
      setError("Remarks cannot exceed 500 characters.");
      return;
    }

    const request: DailyResourceEntryRequest = {
      resourceId: selectedResource.id,
      snapshotDate: selectedDate,
      totalQuantity: total,
      availableQuantity: available,
      inUseQuantity: inUse,
      unavailableQuantity: unavailable,
      availabilityStatus,
      dataReliability,
      dataSource: dataSource.trim(),
      remarks: remarks.trim(),
    };

    setSaving(true);

    try {
      const result = await createDailyResourceEntry(request);

      setNotice(
        `Observation #${result.id} saved for ${formatDate(selectedDate)}.`
      );

      resetForm();
      await loadPageData();
    } catch (e) {
      setError(getErrorMessage(e));
    } finally {
      setSaving(false);
    }
  };

  const quantityMismatch =
    quantitiesFilled && !quantitiesValid;

  return (
    <div className="dre-page">
      <div className="dre-intro">
        <div className="dre-intro-icon">
          <ClipboardList size={24} />
        </div>

        <div>
          <h3>Hospital resource entry</h3>
          <p>
            Record actual hospital resource availability for the selected
            date. Validated observations are saved immediately and retained
            in hospital data history.
          </p>
        </div>
      </div>

      <div className="dre-summary">
        <div className="dre-summary-card">
          <div className="dre-summary-icon">
            <Database size={20} />
          </div>
          <div>
            <strong>{resources.length}</strong>
            <span>Active resources</span>
          </div>
        </div>

        <div className="dre-summary-card">
          <div className="dre-summary-icon">
            <ClipboardList size={20} />
          </div>
          <div>
            <strong>{dateEntries.length}</strong>
            <span>Entries for selected date</span>
          </div>
        </div>

        <div className="dre-summary-card">
          <div className="dre-summary-icon">
            <Activity size={20} />
          </div>
          <div>
            <strong>
              {Math.max(0, resources.length - dateEntries.length)}
            </strong>
            <span>Resources without an entry</span>
          </div>
        </div>
      </div>

      {error && (
        <div className="dre-message error" role="alert">
          <AlertCircle size={18} />
          <span>{error}</span>
          <button onClick={() => setError("")}>×</button>
        </div>
      )}

      {notice && (
        <div className="dre-message success" role="status">
          <CheckCircle2 size={18} />
          <span>{notice}</span>
          <button onClick={() => setNotice("")}>×</button>
        </div>
      )}

      <section className="dre-panel">
        <div className="dre-panel-heading">
          <div>
            <small>OBSERVATION DATE</small>
            <h3>Select date and enter resource availability</h3>
            <p>
              Select one date at a time. All entries below will be saved
              against this date.
            </p>
          </div>
        </div>

        <div className="dre-field">
          <label htmlFor="dre-date">Observation date *</label>
          <input
            id="dre-date"
            type="date"
            value={selectedDate}
            max={localDateString()}
            onChange={(event) => {
              setSelectedDate(event.target.value);
              setError("");
              setNotice("");
              resetForm();
            }}
            required
          />
          <small>
            Selected date: {formatDate(selectedDate)}
          </small>
        </div>

        {loading ? (
          <div className="dre-loading">
            <RefreshCw className="dre-spin" size={22} />
            <p>Loading hospital resources...</p>
          </div>
        ) : (
          <form onSubmit={handleSubmit}>
            <div className="dre-form-grid">
              <div className="dre-field full">
                <label htmlFor="dre-resource">
                  Hospital resource *
                </label>

                <select
                  id="dre-resource"
                  value={resourceId}
                  onChange={(event) =>
                    setResourceId(event.target.value)
                  }
                  required
                >
                  <option value="">Select a resource</option>

                  {resources.map((resource) => (
                    <option
                      key={resource.id}
                      value={resource.id}
                    >
                      {resource.resourceName} ({resource.resourceCode})
                      {" — "}
                      {resource.departmentName}
                    </option>
                  ))}
                </select>

                {selectedResource && (
                  <div className="dre-resource-info">
                    <span>
                      Department:{" "}
                      <strong>{selectedResource.departmentName}</strong>
                    </span>
                    <span>
                      Category:{" "}
                      <strong>{selectedResource.categoryName}</strong>
                    </span>
                    <span>
                      Unit:{" "}
                      <strong>
                        {selectedResource.unitOfMeasurement || "Units"}
                      </strong>
                    </span>
                  </div>
                )}

                {alreadyEntered && (
                  <p className="dre-field-error">
                    An entry already exists for this resource on{" "}
                    {formatDate(selectedDate)}.
                  </p>
                )}
              </div>

              <div className="dre-field">
                <label htmlFor="dre-total">Total quantity *</label>
                <input
                  id="dre-total"
                  type="number"
                  min="0"
                  step="any"
                  value={totalQuantity}
                  onChange={(event) =>
                    setTotalQuantity(event.target.value)
                  }
                  required
                />
              </div>

              <div className="dre-field">
                <label htmlFor="dre-available">Available quantity *</label>
                <input
                  id="dre-available"
                  type="number"
                  min="0"
                  step="any"
                  value={availableQuantity}
                  onChange={(event) =>
                    setAvailableQuantity(event.target.value)
                  }
                  required
                />
              </div>

              <div className="dre-field">
                <label htmlFor="dre-inuse">In-use quantity *</label>
                <input
                  id="dre-inuse"
                  type="number"
                  min="0"
                  step="any"
                  value={inUseQuantity}
                  onChange={(event) =>
                    setInUseQuantity(event.target.value)
                  }
                  required
                />
              </div>

              <div className="dre-field">
                <label htmlFor="dre-unavailable">
                  Unavailable quantity *
                </label>
                <input
                  id="dre-unavailable"
                  type="number"
                  min="0"
                  step="any"
                  value={unavailableQuantity}
                  onChange={(event) =>
                    setUnavailableQuantity(event.target.value)
                  }
                  required
                />
              </div>
            </div>

            {quantitiesFilled && (
              <div
                className={`dre-balance ${
                  quantityMismatch ? "invalid" : "valid"
                }`}
              >
                {quantityMismatch ? (
                  <AlertCircle size={18} />
                ) : (
                  <CheckCircle2 size={18} />
                )}

                <span>
                  {quantityMismatch
                    ? `Quantity mismatch: total ${total}; calculated total ${
                        available + inUse + unavailable
                      }.`
                    : `Quantity balance verified: ${total} ${
                        selectedResource?.unitOfMeasurement || "units"
                      }.`}
                </span>
              </div>
            )}

            <div className="dre-form-grid">
              <div className="dre-field">
                <label htmlFor="dre-reliability">
                  Data reliability *
                </label>
                <select
                  id="dre-reliability"
                  value={dataReliability}
                  onChange={(event) =>
                    setDataReliability(
                      event.target.value as "ESTIMATED" | "UNKNOWN"
                    )
                  }
                >
                  <option value="ESTIMATED">Estimated</option>
                  <option value="UNKNOWN">Unknown</option>
                </select>
              </div>

              <div className="dre-field">
                <label htmlFor="dre-source">Data source *</label>
                <input
                  id="dre-source"
                  type="text"
                  maxLength={150}
                  value={dataSource}
                  onChange={(event) =>
                    setDataSource(event.target.value)
                  }
                  required
                />
              </div>

              <div className="dre-field full">
                <label htmlFor="dre-remarks">
                  Remarks (optional)
                </label>
                <textarea
                  id="dre-remarks"
                  rows={3}
                  maxLength={500}
                  value={remarks}
                  onChange={(event) =>
                    setRemarks(event.target.value)
                  }
                  placeholder="Add relevant observation details..."
                />
                <span className="dre-character-count">
                  {remarks.length}/500
                </span>
              </div>
            </div>

            <div className="dre-status-preview">
              <span>Calculated availability status</span>
              <strong>
                {availabilityStatus
                  ? availabilityStatus.replaceAll("_", " ")
                  : "Waiting for valid quantities"}
              </strong>
            </div>

            <div className="dre-submit-row">
              <button
                type="button"
                className="dre-reset"
                onClick={resetForm}
                disabled={saving}
              >
                Clear form
              </button>

              <button
                type="submit"
                className="dre-submit"
                disabled={
                  saving ||
                  !selectedResource ||
                  alreadyEntered ||
                  !quantitiesValid
                }
              >
                <Save size={17} />
                {saving ? "Saving observation..." : "Save observation"}
              </button>
            </div>
          </form>
        )}
      </section>

      <section className="dre-panel dre-history">
        <div className="dre-panel-heading">
          <div>
            <small>SELECTED DATE RECORDS</small>
            <h3>Saved resource observations</h3>
            <p>
              Genuine hospital records for {formatDate(selectedDate)}.
            </p>
          </div>

          <button
            className="dre-refresh"
            onClick={() => void loadPageData()}
            disabled={loading}
          >
            <RefreshCw
              size={16}
              className={loading ? "dre-spin" : ""}
            />
            Refresh
          </button>
        </div>

        {dateEntries.length === 0 ? (
          <div className="dre-empty">
            <ClipboardList size={26} />
            <h4>No entries for this date</h4>
            <p>
              Saved hospital observations for the selected date will
              appear here.
            </p>
          </div>
        ) : (
          <div className="dre-table-wrap">
            <table className="dre-table">
              <thead>
                <tr>
                  <th>Resource</th>
                  <th>Department</th>
                  <th>Total</th>
                  <th>Available</th>
                  <th>In use</th>
                  <th>Unavailable</th>
                  <th>Recorded at</th>
                </tr>
              </thead>

              <tbody>
                {dateEntries.map((entry) => {
                  const resource = resources.find(
                    (item) => item.id === entry.resourceId
                  );

                  return (
                    <tr key={entry.id}>
                      <td>
                        <strong>{entry.resourceName}</strong>
                        <small>{entry.resourceCode}</small>
                      </td>
                      <td>{resource?.departmentName || "—"}</td>
                      <td>{entry.totalQuantity}</td>
                      <td>{entry.availableQuantity}</td>
                      <td>{entry.inUseQuantity}</td>
                      <td>{entry.unavailableQuantity}</td>
                      <td>{formatDateTime(entry.recordedAt)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <div className="dre-note">
        <CheckCircle2 size={17} />
        Validated observations are saved as genuine hospital records.
        Historical observations are retained and are not overwritten.
      </div>
    </div>
  );
}