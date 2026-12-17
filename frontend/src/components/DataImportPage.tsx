
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertCircle,
  CheckCircle2,
  RefreshCw,
  Search,
  ShieldCheck,
  Upload,
  CalendarDays,
} from "lucide-react";

import {
  getImportBatches,
  getImportBatchSummary,
  uploadImportBatch,
  validateImportBatch,
  importValidatedBatch,
  type ImportBatch,
  type ImportBatchSummary,
  type CsvValidationResponse,
  type CsvImportResponse,
} from "../api/importBatchApi";

import "./DataImportPage.css";

const blankSummary: ImportBatchSummary = {
  totalBatches: 0,
  uploaded: 0,
  validating: 0,
  validated: 0,
  imported: 0,
  rejected: 0,
  failed: 0,
};

function getLocalDate(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");

  return `${year}-${month}-${day}`;
}

function errorText(error: unknown): string {
  if (
    typeof error === "object" &&
    error !== null &&
    "response" in error
  ) {
    const data = (
      error as {
        response?: {
          data?: { message?: string; error?: string } | string;
        };
      }
    ).response?.data;

    if (typeof data === "string") return data;
    if (data?.message) return data.message;
    if (data?.error) return data.error;
  }

  return error instanceof Error
    ? error.message
    : "Request failed. Please try again.";
}

function dateText(value: string | null): string {
  if (!value) return "—";

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString();
}

function observationDateText(value: string): string {
  if (!value) return "—";

  const parts = value.split("-");
  if (parts.length !== 3) return value;

  return `${parts[2]}-${parts[1]}-${parts[0]}`;
}

function badge(status: string): string {
  const normalized = status.toUpperCase();

  if (normalized === "IMPORTED") return "good";
  if (normalized === "VALIDATED") return "info";

  if (
    normalized === "FAILED" ||
    normalized === "REJECTED"
  ) {
    return "bad";
  }

  return "muted";
}

export default function DataImportPage() {
  const [file, setFile] = useState<File | null>(null);
  const [snapshotDate, setSnapshotDate] = useState(getLocalDate);

  const [batches, setBatches] = useState<ImportBatch[]>([]);

  const [summary, setSummary] =
    useState<ImportBatchSummary>(blankSummary);

  const [batchId, setBatchId] = useState<number | null>(null);

  const [validation, setValidation] =
    useState<CsvValidationResponse | null>(null);

  const [result, setResult] =
    useState<CsvImportResponse | null>(null);

  const [status, setStatus] = useState("ALL");
  const [query, setQuery] = useState("");

  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const today = getLocalDate();

  const refresh = useCallback(async () => {
    setBusy("history");

    try {
      const [list, counts] = await Promise.all([
        getImportBatches(),
        getImportBatchSummary(),
      ]);

      setBatches(list);
      setSummary(counts);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy("");
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const filtered = useMemo(
    () =>
      batches.filter(
        (batch) =>
          (
            status === "ALL" ||
            batch.status.toUpperCase() === status
          ) &&
          batch.originalFileName
            .toLowerCase()
            .includes(query.trim().toLowerCase())
      ),
    [batches, status, query]
  );

  const canImport =
    !!validation &&
    validation.status.toUpperCase() === "VALIDATED" &&
    validation.invalidRows === 0 &&
    validation.importBatchId === batchId;

  async function upload() {
    if (!file) {
      setError("Choose a CSV file first.");
      return;
    }

    if (!file.name.toLowerCase().endsWith(".csv")) {
      setError("Please select a .csv file.");
      return;
    }

    if (!snapshotDate) {
      setError("Select an observation date first.");
      return;
    }

    if (snapshotDate > today) {
      setError("Future observation dates are not allowed.");
      return;
    }

    setError("");
    setNotice("");
    setValidation(null);
    setResult(null);
    setBusy("upload");

    try {
      const response = await uploadImportBatch(
        file,
        "GENUINE_HOSPITAL",
        snapshotDate
      );

      setBatchId(response.importBatchId);

      setNotice(
        `Uploaded ${response.originalFileName}. Observation date: ${observationDateText(snapshotDate)}. Batch ID: ${response.importBatchId}.`
      );

      await refresh();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy("");
    }
  }

  async function validate() {
    if (batchId === null) return;

    setError("");
    setNotice("");
    setBusy("validate");

    try {
      const response = await validateImportBatch(batchId);

      setValidation(response);

      setNotice(
        response.validationSummary ||
          "Validation completed."
      );

      await refresh();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy("");
    }
  }

  async function runImport() {
    if (!canImport || batchId === null) return;

    const confirmed = window.confirm(
      `Import this validated CSV for observation date ${observationDateText(snapshotDate)}?`
    );

    if (!confirmed) return;

    setError("");
    setNotice("");
    setBusy("import");

    try {
      const response = await importValidatedBatch(batchId);

      setResult(response);

      setNotice(
        response.message || "Import completed."
      );

      await refresh();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy("");
    }
  }

  function reset() {
    setFile(null);
    setSnapshotDate(getLocalDate());
    setBatchId(null);
    setValidation(null);
    setResult(null);
    setNotice("");
    setError("");
  }

  const cards = [
    ["Total batches", summary.totalBatches],
    ["Uploaded", summary.uploaded],
    ["Validating", summary.validating],
    ["Validated", summary.validated],
    ["Imported", summary.imported],
    [
      "Rejected / failed",
      summary.rejected + summary.failed,
    ],
  ];

  return (
    <div className="di-page">
      <div className="di-hospital-notice">
        <ShieldCheck size={22} />

        <div>
          <b>Hospital resource data</b>
          <small>
            Upload actual hospital observations. Each CSV batch
            uses one selected observation date.
          </small>
        </div>
      </div>

      <div className="di-stats">
        {cards.map(([label, value]) => (
          <div className="di-stat" key={label as string}>
            <strong>
              {busy === "history" ? "…" : value}
            </strong>
            <span>{label}</span>
          </div>
        ))}
      </div>

      {error && (
        <div className="di-message error">
          <AlertCircle size={17} />
          <span>{error}</span>
          <button onClick={() => setError("")}>×</button>
        </div>
      )}

      {notice && (
        <div className="di-message success">
          <CheckCircle2 size={17} />
          <span>{notice}</span>
          <button onClick={() => setNotice("")}>×</button>
        </div>
      )}

      <section className="di-panel">
        <header>
          <div>
            <small>CSV WORKFLOW</small>
            <h3>Upload hospital resource data</h3>
            <p>
              Select one observation date, upload the CSV,
              validate the rows, then import the records.
            </p>
          </div>

          <Upload size={24} />
        </header>

        <div className="di-date-field">
          <label htmlFor="di-snapshot-date">
            <CalendarDays size={17} />
            Observation date
          </label>

          <input
            id="di-snapshot-date"
            type="date"
            value={snapshotDate}
            max={today}
            disabled={batchId !== null || !!busy}
            onChange={(e) => {
              setSnapshotDate(e.target.value);
              setError("");
              setValidation(null);
              setResult(null);
            }}
            required
          />

          <small>
            This date will be applied to every resource row
            in this CSV batch.
          </small>
        </div>

        <div className="di-file">
          <Upload size={22} />

          <div>
            <b>
              {file?.name || "Choose a CSV file"}
            </b>

            <small>
              {file
                ? `${(file.size / 1024).toFixed(1)} KB`
                : "CSV format only"}
            </small>
          </div>

          <label className="di-browse">
            Browse

            <input
              type="file"
              accept=".csv,text/csv"
              disabled={batchId !== null || !!busy}
              onChange={(e) => {
                setFile(e.target.files?.[0] || null);
                setError("");
                setValidation(null);
                setResult(null);
              }}
            />
          </label>
        </div>

        {batchId !== null && (
          <div className="di-batch-id">
            Current batch: <b>#{batchId}</b>
            {" · "}Observation date:{" "}
            <b>{observationDateText(snapshotDate)}</b>
          </div>
        )}

        <div className="di-actions">
          <button
            className="primary"
            disabled={
              !file ||
              !snapshotDate ||
              snapshotDate > today ||
              !!busy ||
              batchId !== null
            }
            onClick={() => void upload()}
          >
            {busy === "upload"
              ? "Uploading…"
              : "Upload CSV"}
          </button>

          <button
            disabled={batchId === null || !!busy}
            onClick={() => void validate()}
          >
            {busy === "validate"
              ? "Validating…"
              : "Validate CSV"}
          </button>

          <button
            className="import"
            disabled={!canImport || !!busy}
            onClick={() => void runImport()}
          >
            {busy === "import"
              ? "Importing…"
              : "Import validated data"}
          </button>

          {batchId !== null && (
            <button
              className="link"
              onClick={reset}
              disabled={!!busy}
            >
              Start another upload
            </button>
          )}
        </div>

        {validation && (
          <div className="di-result">
            <div className="di-result-head">
              <div>
                <h4>Validation results</h4>
                <small>
                  {validation.fileName}
                  {" · "}
                  Batch #{validation.importBatchId}
                  {" · "}
                  {observationDateText(snapshotDate)}
                </small>
              </div>

              <span
                className={`di-badge ${badge(validation.status)}`}
              >
                {validation.status}
              </span>
            </div>

            <div className="di-counts">
              <div>
                <b>{validation.totalRows}</b>
                <small>Total rows</small>
              </div>

              <div>
                <b>{validation.validRows}</b>
                <small>Valid</small>
              </div>

              <div>
                <b>{validation.invalidRows}</b>
                <small>Invalid</small>
              </div>

              <div>
                <b>{validation.duplicateRows}</b>
                <small>Duplicates</small>
              </div>
            </div>

            <p>{validation.validationSummary}</p>

            {validation.errors?.length > 0 && (
              <div className="di-table-wrap">
                <h5>Validation errors</h5>

                <table>
                  <thead>
                    <tr>
                      <th>Row</th>
                      <th>Resource code</th>
                      <th>Error</th>
                    </tr>
                  </thead>

                  <tbody>
                    {validation.errors.map((e, i) => (
                      <tr key={`${e.rowNumber}-${i}`}>
                        <td>{e.rowNumber}</td>
                        <td>{e.resourceCode || "—"}</td>
                        <td>{e.errorMessage}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            {validation.invalidRows > 0 && (
              <p className="di-warning">
                Import is disabled because invalid rows
                were reported.
              </p>
            )}
          </div>
        )}

        {result && (
          <div className="di-result">
            <div className="di-result-head">
              <div>
                <h4>Import result</h4>
                <small>
                  {result.fileName}
                  {" · "}
                  Batch #{result.importBatchId}
                  {" · "}
                  {observationDateText(snapshotDate)}
                </small>
              </div>

              <span
                className={`di-badge ${badge(result.status)}`}
              >
                {result.status}
              </span>
            </div>

            <div className="di-counts">
              <div>
                <b>{result.totalRows}</b>
                <small>Total</small>
              </div>

              <div>
                <b>{result.importedRows}</b>
                <small>Imported</small>
              </div>

              <div>
                <b>{result.failedRows}</b>
                <small>Failed</small>
              </div>
            </div>

            <p>{result.message}</p>

            {result.errors?.length > 0 && (
              <ul>
                {result.errors.map((e, i) => (
                  <li key={i}>{e}</li>
                ))}
              </ul>
            )}
          </div>
        )}
      </section>

      <section className="di-panel">
        <header>
          <div>
            <small>DATA MANAGEMENT</small>
            <h3>Hospital data import history</h3>
            <p>
              Review previously uploaded hospital CSV batches.
            </p>
          </div>

          <button
            onClick={() => void refresh()}
            disabled={busy === "history"}
          >
            <RefreshCw size={15} />
            Refresh
          </button>
        </header>

        <div className="di-filters">
          <label>
            <Search size={16} />

            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search file name…"
            />
          </label>

          <select
            value={status}
            onChange={(e) => setStatus(e.target.value)}
          >
            <option value="ALL">All statuses</option>

            {[
              "UPLOADED",
              "VALIDATING",
              "VALIDATED",
              "IMPORTED",
              "REJECTED",
              "FAILED",
            ].map((s) => (
              <option key={s}>{s}</option>
            ))}
          </select>
        </div>

        <div className="di-table-wrap">
          <table>
            <thead>
              <tr>
                <th>File</th>
                <th>Status</th>
                <th>Rows</th>
                <th>Valid</th>
                <th>Invalid</th>
                <th>Duplicates</th>
                <th>Uploaded</th>
                <th>Completed</th>
              </tr>
            </thead>

            <tbody>
              {busy === "history" ? (
                <tr>
                  <td colSpan={8}>Loading…</td>
                </tr>
              ) : filtered.length === 0 ? (
                <tr>
                  <td colSpan={8}>
                    No matching hospital import batches.
                  </td>
                </tr>
              ) : (
                filtered.map((b: ImportBatch) => (
                  <tr key={b.id}>
                    <td>
                      <b>{b.originalFileName}</b>
                      <small className="di-sub">
                        Batch #{b.id}
                      </small>
                    </td>

                    <td>
                      <span
                        className={`di-badge ${badge(b.status)}`}
                      >
                        {b.status}
                      </span>
                    </td>

                    <td>{b.totalRows ?? "—"}</td>
                    <td>{b.validRows ?? "—"}</td>
                    <td>{b.invalidRows ?? "—"}</td>
                    <td>{b.duplicateRows ?? "—"}</td>
                    <td>{dateText(b.uploadedAt)}</td>
                    <td>{dateText(b.completedAt)}</td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <div className="di-foot">
          Showing {filtered.length} of {batches.length} batches
          {" · "}No pagination
        </div>
      </section>
    </div>
  );
}
