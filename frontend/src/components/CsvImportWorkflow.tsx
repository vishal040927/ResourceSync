import { useCallback, useEffect, useRef, useState } from "react";

import { ApiError } from "../api/client";
import {
  getImportBatchById,
  getImportBatches,
  getImportBatchesByStatus,
  getImportBatchSummary,
  importCsvBatch,
  searchImportBatches,
  uploadCsvBatch,
  validateCsvBatch,
} from "../api/importBatchApi";
import { getCsvTemplates } from "../api/phase7Api";
import { useAuth } from "../context/useAuth";
import type { CsvTemplateSpec, CsvTemplateType } from "../types/phase7";
import {
  CSV_MAX_FILE_SIZE_BYTES,
  EXPECTED_CSV_HEADERS,
  OPERATIONAL_DATASET_MODE,
  type CsvImportResponse,
  type CsvValidationResponse,
  type ImportBatchResponse,
  type ImportBatchSummaryResponse,
  type ImportStatus,
} from "../types/importBatch";

type ActiveAction = "upload" | "validate" | "import" | null;

interface ActiveBatchState {
  id: number;
  fileName: string;
  fileSizeBytes: number;
  status: ImportStatus;
  sha256Checksum: string | null;
  uploadedAt: string;
}

const IMPORT_STATUS_OPTIONS: ImportStatus[] = [
  "UPLOADED",
  "VALIDATING",
  "VALIDATED",
  "IMPORTED",
  "REJECTED",
  "FAILED",
];

function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return "Unknown size";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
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

function formatNullableCount(value: number | null): string {
  return value === null || value === undefined ? "—" : value.toLocaleString();
}

function getStatusClass(status: ImportStatus): string {
  switch (status) {
    case "VALIDATED":
    case "IMPORTED":
      return "csv-status-badge status-positive";
    case "REJECTED":
    case "FAILED":
      return "csv-status-badge status-negative";
    case "VALIDATING":
      return "csv-status-badge status-progress";
    default:
      return "csv-status-badge status-neutral";
  }
}

function getErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      return "Your session is no longer authorised. Please sign in again.";
    }
    if (error.status === 403) {
      return "Your account does not have permission to perform this CSV operation.";
    }
    if (error.status === 0) {
      return error.message;
    }
    return error.message || fallback;
  }

  return error instanceof Error ? error.message : fallback;
}

function validateSelectedCsvFile(file: File): string | null {
  if (!file.name.toLowerCase().endsWith(".csv")) {
    return "Only .csv files are accepted.";
  }
  if (file.size === 0) {
    return "The selected CSV file is empty.";
  }
  if (file.size > CSV_MAX_FILE_SIZE_BYTES) {
    return "The selected CSV file exceeds the maximum allowed size of 10 MB.";
  }
  return null;
}

function CsvImportWorkflow({ onImported }: { onImported: () => void }) {
  const { user } = useAuth();

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const actionInFlightRef = useRef(false);

  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [fileError, setFileError] = useState("");
  const [activeAction, setActiveAction] = useState<ActiveAction>(null);
  const [workflowError, setWorkflowError] = useState("");
  const [workflowSuccess, setWorkflowSuccess] = useState("");

  const [activeBatch, setActiveBatch] = useState<ActiveBatchState | null>(null);
  const [validationResult, setValidationResult] =
    useState<CsvValidationResponse | null>(null);
  const [importResult, setImportResult] = useState<CsvImportResponse | null>(
    null,
  );
  const [confirmingImport, setConfirmingImport] = useState(false);

  const [summary, setSummary] = useState<ImportBatchSummaryResponse | null>(
    null,
  );
  const [batches, setBatches] = useState<ImportBatchResponse[]>([]);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [historyError, setHistoryError] = useState("");
  const [statusFilter, setStatusFilter] = useState<ImportStatus | "">("");
  const [searchTerm, setSearchTerm] = useState("");
  const [appliedSearchTerm, setAppliedSearchTerm] = useState("");

  const [selectedDetailId, setSelectedDetailId] = useState<number | null>(null);
  const [detailBatch, setDetailBatch] = useState<ImportBatchResponse | null>(
    null,
  );
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState("");
  const [templates, setTemplates] = useState<CsvTemplateSpec[]>([]);
  const [selectedTemplate, setSelectedTemplate] =
    useState<CsvTemplateType>("BED_SNAPSHOT_V1");

  const loadHistory = useCallback(
    async (
      nextStatus: ImportStatus | "" = statusFilter,
      nextSearch: string = appliedSearchTerm,
    ) => {
      setHistoryLoading(true);
      setHistoryError("");

      try {
        const trimmedSearch = nextSearch.trim();
        const batchPromise = trimmedSearch
          ? searchImportBatches({
              fileName: trimmedSearch,
              ...(nextStatus ? { status: nextStatus } : {}),
            })
          : nextStatus
            ? getImportBatchesByStatus(nextStatus)
            : getImportBatches();

        const [batchList, batchSummary] = await Promise.all([
          batchPromise,
          getImportBatchSummary(),
        ]);

        setBatches(batchList);
        setSummary(batchSummary);
      } catch (error) {
        setHistoryError(
          getErrorMessage(error, "Unable to load CSV import batch history."),
        );
      } finally {
        setHistoryLoading(false);
      }
    },
    [appliedSearchTerm, statusFilter],
  );

  useEffect(() => {
    void Promise.resolve().then(() => loadHistory());
  }, [loadHistory]);

  useEffect(() => {
    void getCsvTemplates()
      .then((list) => setTemplates(list))
      .catch(() => setTemplates([]));
  }, []);

  if (!user) return null;

  const isBusy = activeAction !== null;

  const canValidateActiveBatch =
    activeBatch !== null &&
    (activeBatch.status === "UPLOADED" ||
      activeBatch.status === "REJECTED" ||
      activeBatch.status === "FAILED");

  const canImportActiveBatch =
    activeBatch !== null && activeBatch.status === "VALIDATED";

  function handleFileChange(event: React.ChangeEvent<HTMLInputElement>) {
    setFileError("");
    setWorkflowError("");
    setWorkflowSuccess("");

    const file = event.target.files?.[0] ?? null;

    if (!file) {
      setSelectedFile(null);
      return;
    }

    const validationProblem = validateSelectedCsvFile(file);
    if (validationProblem) {
      setSelectedFile(null);
      setFileError(validationProblem);
      if (fileInputRef.current) {
        fileInputRef.current.value = "";
      }
      return;
    }

    setSelectedFile(file);
  }

  function clearSelectedFile() {
    setSelectedFile(null);
    setFileError("");
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  }

  async function handleUpload(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();

    if (actionInFlightRef.current) return;

    setFileError("");
    setWorkflowError("");
    setWorkflowSuccess("");

    if (!selectedFile) {
      setFileError("Select a .csv file to upload.");
      return;
    }

    const validationProblem = validateSelectedCsvFile(selectedFile);
    if (validationProblem) {
      setFileError(validationProblem);
      return;
    }

    actionInFlightRef.current = true;
    setActiveAction("upload");
    setConfirmingImport(false);
    setValidationResult(null);
    setImportResult(null);

    try {
      const uploaded = await uploadCsvBatch(selectedFile, selectedTemplate);

      setActiveBatch({
        id: uploaded.importBatchId,
        fileName: uploaded.originalFileName,
        fileSizeBytes: uploaded.fileSizeBytes,
        status: uploaded.status,
        sha256Checksum: uploaded.sha256Checksum,
        uploadedAt: uploaded.uploadedAt,
      });

      setWorkflowSuccess(
        `Batch #${uploaded.importBatchId} uploaded successfully. Validate the batch before importing.`,
      );
      clearSelectedFile();
      await loadHistory();
    } catch (error) {
      setWorkflowError(
        getErrorMessage(error, "The CSV file could not be uploaded."),
      );
    } finally {
      actionInFlightRef.current = false;
      setActiveAction(null);
    }
  }

  async function handleValidate() {
    if (!activeBatch || !canValidateActiveBatch || actionInFlightRef.current) {
      return;
    }

    actionInFlightRef.current = true;
    setActiveAction("validate");
    setWorkflowError("");
    setWorkflowSuccess("");
    setImportResult(null);
    setConfirmingImport(false);

    try {
      const result = await validateCsvBatch(activeBatch.id);

      setValidationResult(result);
      setActiveBatch((current) =>
        current
          ? {
              ...current,
              status: result.status,
            }
          : current,
      );

      if (result.status === "VALIDATED") {
        setWorkflowSuccess(
          result.warnings.length > 0
            ? `Batch #${result.importBatchId} validated with ${result.warnings.length} warning(s). Review warnings before importing.`
            : `Batch #${result.importBatchId} validated successfully and is ready for import.`,
        );
      } else {
        setWorkflowError(
          `Batch #${result.importBatchId} was rejected during validation. Review the reported errors before re-uploading.`,
        );
      }

      await loadHistory();
      if (selectedDetailId === activeBatch.id) {
        await handleViewDetails(activeBatch.id);
      }
    } catch (error) {
      setWorkflowError(
        getErrorMessage(error, "The CSV batch could not be validated."),
      );
      await loadHistory();
      if (selectedDetailId === activeBatch.id) {
        await handleViewDetails(activeBatch.id);
      }
    } finally {
      actionInFlightRef.current = false;
      setActiveAction(null);
    }
  }

  async function handleConfirmImport() {
    if (!activeBatch || !canImportActiveBatch || actionInFlightRef.current) {
      return;
    }

    actionInFlightRef.current = true;
    setActiveAction("import");
    setWorkflowError("");
    setWorkflowSuccess("");

    try {
      const result = await importCsvBatch(activeBatch.id);

      setImportResult(result);
      setConfirmingImport(false);
      setActiveBatch((current) =>
        current
          ? {
              ...current,
              status: result.status,
            }
          : current,
      );

      if (result.status === "IMPORTED") {
        setWorkflowSuccess(
          `Batch #${result.importBatchId} imported ${result.importedRows} observation(s) as PENDING verification. Review and approve them in Data verification.`,
        );
        onImported();
      } else {
        setWorkflowError(
          result.message ||
            `Batch #${result.importBatchId} was rejected during import. No snapshots were saved.`,
        );
      }

      await loadHistory();
      if (selectedDetailId === activeBatch.id) {
        await handleViewDetails(activeBatch.id);
      }
    } catch (error) {
      setConfirmingImport(false);
      setWorkflowError(
        getErrorMessage(error, "The CSV batch could not be imported."),
      );
      await loadHistory();
      if (selectedDetailId === activeBatch.id) {
        await handleViewDetails(activeBatch.id);
      }
    } finally {
      actionInFlightRef.current = false;
      setActiveAction(null);
    }
  }

  async function handleViewDetails(batchId: number) {
    setSelectedDetailId(batchId);
    setDetailLoading(true);
    setDetailError("");

    try {
      const details = await getImportBatchById(batchId);
      setDetailBatch(details);
    } catch (error) {
      setDetailBatch(null);
      setDetailError(
        getErrorMessage(error, "Unable to load batch details."),
      );
    } finally {
      setDetailLoading(false);
    }
  }

  function handleLoadIntoWorkflow(batch: ImportBatchResponse) {
    setActiveBatch({
      id: batch.id,
      fileName: batch.originalFileName,
      fileSizeBytes: batch.fileSizeBytes,
      status: batch.status,
      sha256Checksum: null,
      uploadedAt: batch.uploadedAt,
    });
    setValidationResult(null);
    setImportResult(null);
    setConfirmingImport(false);
    setWorkflowError("");
    setWorkflowSuccess("");
  }

  function handleSearchSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = searchTerm.trim();
    setAppliedSearchTerm(trimmed);
    void loadHistory(statusFilter, trimmed);
  }

  function handleStatusFilterChange(
    event: React.ChangeEvent<HTMLSelectElement>,
  ) {
    const nextStatus = event.target.value as ImportStatus | "";
    setStatusFilter(nextStatus);
    void loadHistory(nextStatus, appliedSearchTerm);
  }

  function handleClearFilters() {
    setSearchTerm("");
    setAppliedSearchTerm("");
    setStatusFilter("");
    void loadHistory("", "");
  }

  const hasActiveFilters = Boolean(statusFilter || appliedSearchTerm);

  return (
    <section
      id="csv-import-section"
      className="workspace-section csv-workflow-section"
      aria-labelledby="csv-workflow-heading"
    >
      <div className="section-heading csv-workflow-heading">
        <div>
          <div className="eyebrow form-eyebrow">DATA INGESTION</div>
          <h2 id="csv-workflow-heading">CSV batch import</h2>
          <p>
            Upload, validate, and import genuine hospital resource CSV files
            for review. All imported observations require verification before
            updating live operational status.
          </p>
        </div>

        <span className="csv-mode-pill" title="Fixed operational dataset mode">
          Dataset mode: {OPERATIONAL_DATASET_MODE}
        </span>
      </div>

      <div className="csv-policy-box">
        <strong>Operational ingestion safeguards</strong>
        <p>
          Files must be <code>.csv</code>, no larger than 10 MB, and use{" "}
          <code>{OPERATIONAL_DATASET_MODE}</code>. Initial historical uploads
          require at least 90 inclusive calendar days of valid observations.
          Missing dates produce warnings rather than automatic rejection.
          Importing creates <strong>PENDING</strong> observations only and does{" "}
          <strong>not</strong> approve records, modify current resource status,
          or train ML models.
        </p>
        <p className="csv-header-hint">
          Required header ({selectedTemplate}):{" "}
          <code>
            {templates.find((t) => t.templateType === selectedTemplate)?.headers.join(",") ??
              EXPECTED_CSV_HEADERS}
          </code>{" "}
          <span>(optional columns may be left blank)</span>
        </p>
      </div>

      {summary && (
        <div
          className="dashboard-summary-grid csv-summary-grid"
          aria-label="Import batch status summary"
        >
          <article className="dashboard-summary-card">
            <span>Total batches</span>
            <strong>{summary.totalBatches}</strong>
            <small>All genuine uploads</small>
          </article>
          <article className="dashboard-summary-card">
            <span>Uploaded</span>
            <strong>{summary.uploaded}</strong>
            <small>Awaiting validation</small>
          </article>
          <article className="dashboard-summary-card">
            <span>Validated</span>
            <strong>{summary.validated}</strong>
            <small>Ready to import</small>
          </article>
          <article className="dashboard-summary-card">
            <span>Imported</span>
            <strong>{summary.imported}</strong>
            <small>Snapshots created pending</small>
          </article>
          <article className="dashboard-summary-card">
            <span>Rejected / Failed</span>
            <strong>{summary.rejected + summary.failed}</strong>
            <small>
              {summary.rejected} rejected · {summary.failed} failed
            </small>
          </article>
        </div>
      )}

      {workflowError && (
        <div className="csv-alert csv-alert-error" role="alert">
          {workflowError}
        </div>
      )}

      {workflowSuccess && (
        <div className="csv-alert csv-alert-success" role="status">
          {workflowSuccess}
        </div>
      )}

      <div className="csv-step-grid">
        {/* STEP 1: UPLOAD */}
        <article className="csv-panel">
          <div className="csv-panel-header">
            <span className="csv-step-label">STEP 01</span>
            <h3>Upload CSV file</h3>
            <p>Select a hospital observation CSV file to create a batch.</p>
          </div>

          <form className="csv-upload-form" onSubmit={handleUpload}>
            <label htmlFor="csv-template-select" className="csv-field-label">
              CSV template
            </label>
            <select
              id="csv-template-select"
              value={selectedTemplate}
              onChange={(event) =>
                setSelectedTemplate(event.target.value as CsvTemplateType)
              }
              disabled={isBusy}
              className="csv-file-input"
            >
              {templates.length > 0 ? (
                templates.map((t) => (
                  <option key={t.templateType} value={t.templateType}>
                    {t.templateType} — {t.displayName}
                  </option>
                ))
              ) : (
                <option value="BED_SNAPSHOT_V1">
                  BED_SNAPSHOT_V1 — Beds Daily Snapshot (v1)
                </option>
              )}
            </select>

            <label htmlFor="csv-file-input" className="csv-field-label">
              CSV file (.csv, max 10 MB)
            </label>
            <input
              ref={fileInputRef}
              id="csv-file-input"
              type="file"
              accept=".csv,text/csv"
              className="csv-file-input"
              onChange={handleFileChange}
              disabled={isBusy}
            />

            {fileError && (
              <div className="csv-inline-error" role="alert">
                {fileError}
              </div>
            )}

            {selectedFile && (
              <div className="csv-selected-file">
                <div>
                  <strong>{selectedFile.name}</strong>
                  <span>{formatFileSize(selectedFile.size)}</span>
                </div>
                <button
                  type="button"
                  className="csv-btn csv-btn-secondary"
                  onClick={clearSelectedFile}
                  disabled={isBusy}
                >
                  Clear
                </button>
              </div>
            )}

            <div className="csv-upload-actions">
              <button
                type="submit"
                className="csv-btn csv-btn-primary"
                disabled={isBusy || !selectedFile}
              >
                {activeAction === "upload" ? "Uploading..." : "Upload CSV"}
              </button>
            </div>
          </form>
        </article>

        {/* STEP 2 & 3: ACTIVE BATCH, VALIDATION, AND IMPORT */}
        <article className="csv-panel">
          <div className="csv-panel-header">
            <span className="csv-step-label">STEP 02 & 03</span>
            <h3>Validate and import</h3>
            <p>
              Validate the active batch before importing observations as{" "}
              <strong>PENDING</strong>.
            </p>
          </div>

          {!activeBatch ? (
            <div className="csv-empty-inline">
              Upload a CSV file or choose <strong>Load into workflow</strong>{" "}
              from batch history details to validate or import a batch.
            </div>
          ) : (
            <div className="csv-active-batch">
              <div className="csv-active-batch-top">
                <div>
                  <span className="csv-meta-label">BATCH #{activeBatch.id}</span>
                  <h4>{activeBatch.fileName}</h4>
                  <p>
                    {formatFileSize(activeBatch.fileSizeBytes)} · Uploaded{" "}
                    {formatDateTime(activeBatch.uploadedAt)}
                  </p>
                </div>
                <span className={getStatusClass(activeBatch.status)}>
                  {activeBatch.status}
                </span>
              </div>

              {activeBatch.sha256Checksum && (
                <div className="csv-checksum">
                  <span>SHA-256 checksum</span>
                  <code>{activeBatch.sha256Checksum}</code>
                </div>
              )}

              <div className="csv-action-row">
                {canValidateActiveBatch && (
                  <button
                    type="button"
                    className="csv-btn csv-btn-primary"
                    onClick={() => void handleValidate()}
                    disabled={isBusy}
                  >
                    {activeAction === "validate"
                      ? "Validating..."
                      : "Validate batch"}
                  </button>
                )}

                {canImportActiveBatch && !confirmingImport && (
                  <button
                    type="button"
                    className="csv-btn csv-btn-primary"
                    onClick={() => setConfirmingImport(true)}
                    disabled={isBusy}
                  >
                    Import validated batch
                  </button>
                )}

                {activeBatch.status === "IMPORTED" && (
                  <span className="csv-status-note">
                    This batch has already been imported. Observations are
                    reviewed in Data verification.
                  </span>
                )}

                {activeBatch.status === "REJECTED" && (
                  <span className="csv-status-note csv-status-note-error">
                    Rejected batches cannot be imported. Fix the CSV file and
                    upload a new batch.
                  </span>
                )}
              </div>

              {canImportActiveBatch && confirmingImport && (
                <div
                  className="csv-confirm-box"
                  role="region"
                  aria-label="Confirm CSV import"
                >
                  <strong>Confirm import of batch #{activeBatch.id}</strong>
                  <p>
                    All validated rows will be imported with verification status{" "}
                    <strong>PENDING</strong>. Importing does{" "}
                    <strong>not</strong> approve observations and does{" "}
                    <strong>not</strong> update current resource status. An
                    authorised manager or administrator must approve them in
                    Data verification.
                  </p>
                  <div className="csv-confirm-actions">
                    <button
                      type="button"
                      className="csv-btn csv-btn-secondary"
                      onClick={() => setConfirmingImport(false)}
                      disabled={isBusy}
                    >
                      Cancel
                    </button>
                    <button
                      type="button"
                      className="csv-btn csv-btn-primary"
                      onClick={() => void handleConfirmImport()}
                      disabled={isBusy}
                    >
                      {activeAction === "import"
                        ? "Importing..."
                        : "Confirm import"}
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}
        </article>
      </div>

      {/* VALIDATION RESULTS */}
      {validationResult && (
        <section
          className={`csv-panel csv-result-panel ${
            validationResult.status === "VALIDATED"
              ? "csv-result-valid"
              : "csv-result-rejected"
          }`}
          aria-label="CSV validation results"
        >
          <div className="csv-result-header">
            <div>
              <span className="csv-step-label">VALIDATION RESULTS</span>
              <h3>
                Batch #{validationResult.importBatchId} —{" "}
                {validationResult.fileName}
              </h3>
              <p>{validationResult.validationSummary}</p>
            </div>
            <span className={getStatusClass(validationResult.status)}>
              {validationResult.status}
            </span>
          </div>

          <div className="csv-counts-grid">
            <div>
              <span>Total rows</span>
              <strong>{validationResult.totalRows}</strong>
            </div>
            <div>
              <span>Valid rows</span>
              <strong>{validationResult.validRows}</strong>
            </div>
            <div>
              <span>Invalid rows</span>
              <strong>{validationResult.invalidRows}</strong>
            </div>
            <div>
              <span>Duplicate rows</span>
              <strong>{validationResult.duplicateRows}</strong>
            </div>
          </div>

          {validationResult.warnings.length > 0 && (
            <div className="csv-warning-box" role="status">
              <strong>
                Validation warnings ({validationResult.warnings.length})
              </strong>
              <ul>
                {validationResult.warnings.map((warning, index) => (
                  <li key={`${index}-${warning}`}>{warning}</li>
                ))}
              </ul>
            </div>
          )}

          {validationResult.errors.length > 0 && (
            <div className="csv-errors-box" role="alert">
              <strong>
                Validation errors ({validationResult.errors.length})
              </strong>
              <p className="csv-error-hint">
                Note: The backend error payload returns row number, resource
                code, and description (department code is not included in the
                API response).
              </p>
              <div className="dashboard-table-wrapper">
                <table className="dashboard-table csv-table">
                  <thead>
                    <tr>
                      <th>Row #</th>
                      <th>Resource code</th>
                      <th>Error description</th>
                    </tr>
                  </thead>
                  <tbody>
                    {validationResult.errors.map((error, index) => (
                      <tr
                        key={`${error.rowNumber}-${error.resourceCode}-${index}`}
                      >
                        <td>
                          {error.rowNumber === 0 ? "Batch" : error.rowNumber}
                        </td>
                        <td>{error.resourceCode || "—"}</td>
                        <td>{error.errorMessage}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </section>
      )}

      {/* IMPORT RESULTS */}
      {importResult && (
        <section
          className={`csv-panel csv-result-panel ${
            importResult.status === "IMPORTED"
              ? "csv-result-valid"
              : "csv-result-rejected"
          }`}
          aria-label="CSV import results"
        >
          <div className="csv-result-header">
            <div>
              <span className="csv-step-label">IMPORT RESULTS</span>
              <h3>
                Batch #{importResult.importBatchId} — {importResult.fileName}
              </h3>
              <p>{importResult.message}</p>
            </div>
            <span className={getStatusClass(importResult.status)}>
              {importResult.status}
            </span>
          </div>

          <div className="csv-counts-grid">
            <div>
              <span>Batch ID</span>
              <strong>#{importResult.importBatchId}</strong>
            </div>
            <div>
              <span>Total rows</span>
              <strong>{importResult.totalRows}</strong>
            </div>
            <div>
              <span>Imported rows</span>
              <strong>{importResult.importedRows}</strong>
            </div>
            <div>
              <span>Failed rows</span>
              <strong>{importResult.failedRows}</strong>
            </div>
          </div>

          {importResult.status === "IMPORTED" && (
            <div className="csv-policy-box csv-pending-notice">
              <strong>Pending verification required</strong>
              <p>
                {importResult.importedRows} observation(s) were saved with{" "}
                <strong>PENDING</strong> verification status. Current resource
                status has not been modified. Review these observations in the{" "}
                <strong>Data verification</strong> section below.
              </p>
            </div>
          )}

          {importResult.errors.length > 0 && (
            <div className="csv-errors-box" role="alert">
              <strong>Import errors ({importResult.errors.length})</strong>
              <ul>
                {importResult.errors.map((message, index) => (
                  <li key={`${index}-${message}`}>{message}</li>
                ))}
              </ul>
            </div>
          )}
        </section>
      )}

      {/* BATCH HISTORY */}
      <section
        className="csv-panel csv-history-panel"
        aria-label="CSV import batch history"
      >
        <div className="csv-history-header">
          <div>
            <h3>Import batch history</h3>
            <p>
              Uploaded genuine hospital batches returned by the server (no
              server-side pagination).
            </p>
          </div>
          <button
            type="button"
            className="csv-btn csv-btn-secondary"
            onClick={() => void loadHistory()}
            disabled={historyLoading}
          >
            {historyLoading ? "Refreshing..." : "Refresh history"}
          </button>
        </div>

        <div className="csv-history-filters">
          <form
            className="csv-search-form"
            onSubmit={handleSearchSubmit}
            role="search"
          >
            <label htmlFor="csv-history-search" className="csv-sr-only">
              Search batches by filename
            </label>
            <input
              id="csv-history-search"
              type="search"
              value={searchTerm}
              onChange={(event) => setSearchTerm(event.target.value)}
              placeholder="Search by filename..."
            />
            <button type="submit" className="csv-btn csv-btn-secondary">
              Search
            </button>
          </form>

          <div className="csv-status-filter">
            <label htmlFor="csv-history-status" className="csv-sr-only">
              Filter batches by status
            </label>
            <select
              id="csv-history-status"
              value={statusFilter}
              onChange={handleStatusFilterChange}
            >
              <option value="">All statuses</option>
              {IMPORT_STATUS_OPTIONS.map((status) => (
                <option key={status} value={status}>
                  {status}
                </option>
              ))}
            </select>
          </div>

          {hasActiveFilters && (
            <button
              type="button"
              className="csv-btn csv-btn-secondary"
              onClick={handleClearFilters}
            >
              Clear filters
            </button>
          )}
        </div>

        {historyError && (
          <div className="csv-alert csv-alert-error" role="alert">
            {historyError}
          </div>
        )}

        {historyLoading ? (
          <div className="csv-empty-inline" role="status">
            Loading import batch history...
          </div>
        ) : batches.length === 0 ? (
          <div className="csv-empty-inline">
            {hasActiveFilters
              ? "No import batches matched your current filters."
              : "No CSV import batches have been uploaded yet."}
          </div>
        ) : (
          <div className="dashboard-table-wrapper">
            <table className="dashboard-table csv-table">
              <thead>
                <tr>
                  <th>Batch ID</th>
                  <th>Filename</th>
                  <th>Uploaded</th>
                  <th>Status</th>
                  <th>Total rows</th>
                  <th>Valid / Invalid</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {batches.map((batch) => (
                  <tr key={batch.id}>
                    <td>
                      <strong>#{batch.id}</strong>
                    </td>
                    <td>
                      <strong>{batch.originalFileName}</strong>
                      <small>
                        {formatFileSize(batch.fileSizeBytes)} ·{" "}
                        {batch.templateType || "BED_SNAPSHOT_V1"}
                      </small>
                    </td>
                    <td>{formatDateTime(batch.uploadedAt)}</td>
                    <td>
                      <span className={getStatusClass(batch.status)}>
                        {batch.status}
                      </span>
                    </td>
                    <td>{formatNullableCount(batch.totalRows)}</td>
                    <td>
                      {formatNullableCount(batch.validRows)} /{" "}
                      {formatNullableCount(batch.invalidRows)}
                    </td>
                    <td>
                      <button
                        type="button"
                        className="csv-btn csv-btn-secondary csv-btn-sm"
                        onClick={() => void handleViewDetails(batch.id)}
                      >
                        View details
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* BATCH DETAILS */}
      {selectedDetailId !== null && (
        <section
          className="csv-panel csv-detail-panel"
          aria-label={`Details for import batch ${selectedDetailId}`}
        >
          <div className="csv-history-header">
            <div>
              <span className="csv-step-label">BATCH DETAILS</span>
              <h3>Batch #{selectedDetailId}</h3>
            </div>
            <button
              type="button"
              className="csv-btn csv-btn-secondary"
              aria-label="Close batch details"
              onClick={() => {
                setSelectedDetailId(null);
                setDetailBatch(null);
                setDetailError("");
              }}
            >
              Close
            </button>
          </div>

          {detailLoading ? (
            <div className="csv-empty-inline" role="status">
              Loading batch details...
            </div>
          ) : detailError ? (
            <div className="csv-alert csv-alert-error" role="alert">
              {detailError}
            </div>
          ) : detailBatch ? (
            <div className="csv-detail-body">
              <div className="verification-metadata">
                <div>
                  <span>Original filename</span>
                  <strong>{detailBatch.originalFileName}</strong>
                </div>
                <div>
                  <span>Status</span>
                  <strong>
                    <span className={getStatusClass(detailBatch.status)}>
                      {detailBatch.status}
                    </span>
                  </strong>
                </div>
                <div>
                  <span>File size</span>
                  <strong>{formatFileSize(detailBatch.fileSizeBytes)}</strong>
                </div>
                <div>
                  <span>Content type</span>
                  <strong>{detailBatch.contentType || "Not recorded"}</strong>
                </div>
                <div>
                  <span>Uploaded at</span>
                  <strong>{formatDateTime(detailBatch.uploadedAt)}</strong>
                </div>
                <div>
                  <span>Completed at</span>
                  <strong>{formatDateTime(detailBatch.completedAt)}</strong>
                </div>
                <div>
                  <span>Template type</span>
                  <strong>{detailBatch.templateType || "BED_SNAPSHOT_V1"}</strong>
                </div>
                <div>
                  <span>Uploaded by</span>
                  <strong>{detailBatch.uploadedBy || "Legacy / unrecorded"}</strong>
                </div>
              </div>

              <div className="csv-counts-grid">
                <div>
                  <span>Total rows</span>
                  <strong>{formatNullableCount(detailBatch.totalRows)}</strong>
                </div>
                <div>
                  <span>Valid rows</span>
                  <strong>{formatNullableCount(detailBatch.validRows)}</strong>
                </div>
                <div>
                  <span>Invalid rows</span>
                  <strong>
                    {formatNullableCount(detailBatch.invalidRows)}
                  </strong>
                </div>
                <div>
                  <span>Duplicate rows</span>
                  <strong>
                    {formatNullableCount(detailBatch.duplicateRows)}
                  </strong>
                </div>
              </div>

              {detailBatch.validationSummary && (
                <div className="csv-detail-summary">
                  <span>Summary</span>
                  <p>{detailBatch.validationSummary}</p>
                </div>
              )}

              <div className="csv-action-row">
                <button
                  type="button"
                  className="csv-btn csv-btn-primary"
                  onClick={() => handleLoadIntoWorkflow(detailBatch)}
                  disabled={isBusy}
                >
                  Load into workflow
                </button>
              </div>
            </div>
          ) : null}
        </section>
      )}
    </section>
  );
}

export default CsvImportWorkflow;
