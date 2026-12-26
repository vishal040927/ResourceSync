import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../api/client";
import { getActiveResources } from "../api/resourceApi";
import { submitManualObservation } from "../api/manualObservationApi";
import {
  getCsvTemplates,
  submitMedicineObservation,
  submitOxygenObservation,
} from "../api/phase7Api";
import {
  getImportBatchById,
  getImportBatches,
  getImportBatchesByStatus,
  importCsvBatch,
  searchImportBatches,
  uploadCsvBatch,
  validateCsvBatch,
} from "../api/importBatchApi";
import { useAuth } from "../context/useAuth";
import type { Resource } from "../types/resource";
import type { CsvTemplateSpec, CsvTemplateType } from "../types/phase7";
import {
  CSV_MAX_FILE_SIZE_BYTES,
  type CsvImportResponse,
  type CsvValidationResponse,
  type ImportBatchResponse,
  type ImportStatus,
} from "../types/importBatch";
import { filterEligibleOperationalResources } from "../utils/operationalFilter";
import {
  validateCsvDatesAgainstRange,
  validateDateRange,
} from "../utils/csvDateRange";

export type EntryMethod = "MANUAL" | "CSV";
export type PermanentResourceCategory = "BED" | "OXYGEN" | "MEDICINE";

const PERMANENT_CATEGORIES: {
  id: PermanentResourceCategory;
  label: string;
  description: string;
}[] = [
  { id: "BED", label: "Beds", description: "General, ICU, and ward bed capacity" },
  { id: "OXYGEN", label: "Oxygen", description: "Cylinders, LMO tanks, and flow supply" },
  { id: "MEDICINE", label: "Medicines", description: "SKU stock, issues, and batches" },
];

interface Props {
  initialMethod?: EntryMethod;
  onSubmitted: () => void;
}

const IMPORT_STATUS_OPTIONS: ImportStatus[] = [
  "UPLOADED",
  "VALIDATING",
  "VALIDATED",
  "IMPORTED",
  "REJECTED",
  "FAILED",
];

function getLocalDate(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
}

function parseNullable(value: string): number | null {
  const t = value.trim();
  if (!t) return null;
  const n = Number(t);
  return Number.isFinite(n) ? n : null;
}

function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return "Unknown";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function formatDateTime(value: string | null): string {
  if (!value) return "Not recorded";
  const d = new Date(value);
  return Number.isNaN(d.getTime())
    ? value
    : d.toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" });
}

function templatesForCategory(
  category: PermanentResourceCategory,
  templates: CsvTemplateSpec[],
): CsvTemplateType[] {
  if (category === "OXYGEN") {
    return ["OXYGEN_DAILY_V1"];
  }
  if (category === "MEDICINE") {
    const available = templates.map((t) => t.templateType);
    return available.includes("MEDICINE_BATCH_V1")
      ? ["MEDICINE_DAILY_V1", "MEDICINE_BATCH_V1"]
      : ["MEDICINE_DAILY_V1", "MEDICINE_BATCH_V1"];
  }
  return ["BED_SNAPSHOT_V2", "BED_SNAPSHOT_V1"];
}

function defaultTemplateForCategory(
  category: PermanentResourceCategory,
): CsvTemplateType {
  if (category === "OXYGEN") return "OXYGEN_DAILY_V1";
  if (category === "MEDICINE") return "MEDICINE_DAILY_V1";
  return "BED_SNAPSHOT_V2";
}

function formatValidationStatusLabel(status: ImportStatus | string): string {
  const s = (status || "").toUpperCase();
  if (s === "IMPORTED" || s === "VALIDATED") return "Accepted";
  if (s === "REJECTED" || s === "FAILED") return "Rejected";
  if (s === "QUARANTINED") return "Quarantined / Ineligible";
  return "In progress";
}

export default function UnifiedResourceEntryPanel({
  initialMethod = "MANUAL",
  onSubmitted,
}: Props) {
  const { user } = useAuth();
  const [resources, setResources] = useState<Resource[]>([]);
  const [loadingResources, setLoadingResources] = useState(true);
  const [category, setCategory] = useState<PermanentResourceCategory>("BED");
  const [selectedResourceId, setSelectedResourceId] = useState("");
  const [method, setMethod] = useState<EntryMethod>(initialMethod);
  const [selectedTemplate, setSelectedTemplate] = useState<CsvTemplateType>("BED_SNAPSHOT_V2");

  useEffect(() => {
    void Promise.resolve().then(() => setMethod(initialMethod));
  }, [initialMethod]);

  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [submitting, setSubmitting] = useState(false);

  // Shared manual fields
  const [obsDate, setObsDate] = useState(getLocalDate());
  const [remarks, setRemarks] = useState("");

  // Bed fields (Available = Total - Occupied - Unavailable)
  const [bedTotal, setBedTotal] = useState("");
  const [bedInUse, setBedInUse] = useState("");
  const [bedUnavail, setBedUnavail] = useState("0");

  // Oxygen fields
  const [oxyMode, setOxyMode] = useState<"STOCK" | "FLOW">("STOCK");
  const [oxyOpen, setOxyOpen] = useState("");
  const [oxyRepl, setOxyRepl] = useState("");
  const [oxyCons, setOxyCons] = useState("");
  const [oxyLoss, setOxyLoss] = useState("");
  const [oxyAdj, setOxyAdj] = useState("");
  const [oxyClose, setOxyClose] = useState("");
  const [oxyFlowUnit, setOxyFlowUnit] = useState("lpm");
  const [oxyAvgFlow, setOxyAvgFlow] = useState("");
  const [oxyPeakFlow, setOxyPeakFlow] = useState("");
  const [oxyUptime, setOxyUptime] = useState("");
  const [oxySource, setOxySource] = useState("Hospital oxygen log");

  // Medicine fields
  const [medOpen, setMedOpen] = useState("");
  const [medRec, setMedRec] = useState("");
  const [medIssued, setMedIssued] = useState("");
  const [medRet, setMedRet] = useState("");
  const [medExp, setMedExp] = useState("");
  const [medWo, setMedWo] = useState("");
  const [medAdj, setMedAdj] = useState("");
  const [medAdjRemarks, setMedAdjRemarks] = useState("");
  const [medClose, setMedClose] = useState("");
  const [medStockout, setMedStockout] = useState("false");
  const [medSource, setMedSource] = useState("Hospital pharmacy ledger");

  // CSV state
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [templates, setTemplates] = useState<CsvTemplateSpec[]>([]);
  const [csvStartDate, setCsvStartDate] = useState(getLocalDate());
  const [csvEndDate, setCsvEndDate] = useState(getLocalDate());
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [activeBatch, setActiveBatch] = useState<{
    id: number;
    fileName: string;
    fileSizeBytes: number;
    status: ImportStatus;
  } | null>(null);
  const [validationResult, setValidationResult] =
    useState<CsvValidationResponse | null>(null);
  const [importResult, setImportResult] = useState<CsvImportResponse | null>(null);
  const [confirmingImport, setConfirmingImport] = useState(false);
  const [csvBusy, setCsvBusy] = useState<"upload" | "validate" | "import" | null>(
    null,
  );

  // Batch history
  const [batches, setBatches] = useState<ImportBatchResponse[]>([]);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [historyError, setHistoryError] = useState("");
  const [statusFilter, setStatusFilter] = useState<ImportStatus | "">("");
  const [searchTerm, setSearchTerm] = useState("");
  const [appliedSearch, setAppliedSearch] = useState("");
  const [detailBatch, setDetailBatch] = useState<ImportBatchResponse | null>(null);

  const loadResources = useCallback(async () => {
    setLoadingResources(true);
    try {
      const list = filterEligibleOperationalResources(await getActiveResources());
      setResources(list);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Unable to load resources.");
    } finally {
      setLoadingResources(false);
    }
  }, []);

  const loadHistory = useCallback(
    async (
      nextStatus: ImportStatus | "" = statusFilter,
      nextSearch: string = appliedSearch,
    ) => {
      setHistoryLoading(true);
      setHistoryError("");
      try {
        const trimmed = nextSearch.trim();
        const data = trimmed
          ? await searchImportBatches({
              fileName: trimmed,
              ...(nextStatus ? { status: nextStatus } : {}),
            })
          : nextStatus
            ? await getImportBatchesByStatus(nextStatus)
            : await getImportBatches();
        setBatches(data);
      } catch (err) {
        setHistoryError(
          err instanceof Error ? err.message : "Unable to load batch history.",
        );
      } finally {
        setHistoryLoading(false);
      }
    },
    [appliedSearch, statusFilter],
  );

  useEffect(() => {
    void Promise.resolve().then(() => {
      void loadResources();
      void getCsvTemplates()
        .then(setTemplates)
        .catch(() => setTemplates([]));
    });
  }, [loadResources]);

  useEffect(() => {
    void Promise.resolve().then(() => loadHistory());
  }, [loadHistory]);

  if (!user) return null;

  const categoryResources = resources.filter((r) => r.assetClass === category);
  const selectedResource =
    categoryResources.find((r) => String(r.id) === selectedResourceId) ??
    categoryResources[0];
  const assetClass = category;
  const availableTemplates = templatesForCategory(category, templates);
  const resolvedTemplate = availableTemplates.includes(selectedTemplate)
    ? selectedTemplate
    : defaultTemplateForCategory(category);

  const bedTotalNum = Number(bedTotal);
  const bedInUseNum = Number(bedInUse);
  const bedUnavailNum = bedUnavail.trim() === "" ? 0 : Number(bedUnavail);
  const bedAllFilled =
    bedTotal.trim() !== "" &&
    bedInUse.trim() !== "" &&
    [bedTotalNum, bedInUseNum, bedUnavailNum].every(
      (n) => Number.isFinite(n) && n >= 0,
    );
  const bedAvailNum = bedAllFilled
    ? bedTotalNum - bedInUseNum - bedUnavailNum
    : NaN;
  const bedSumMatches = bedAllFilled && Number.isFinite(bedAvailNum) && bedAvailNum >= 0;

  function handleSelectCategory(next: PermanentResourceCategory) {
    setCategory(next);
    setError("");
    setSuccess("");
    setValidationResult(null);
    setImportResult(null);
    setSelectedTemplate(defaultTemplateForCategory(next));
    const firstMatch = resources.find((r) => r.assetClass === next);
    setSelectedResourceId(firstMatch ? String(firstMatch.id) : "");
  }

  async function handleManualSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedResource) return;
    setError("");
    setSuccess("");
    setSubmitting(true);

    try {
      if (assetClass === "BED") {
        if (!bedSumMatches) {
          setError(
            "Occupied + Unavailable beds cannot exceed Total capacity (Available beds cannot be negative).",
          );
          setSubmitting(false);
          return;
        }
        const res = await submitManualObservation({
          resourceId: selectedResource.id,
          snapshotDate: obsDate,
          totalQuantity: bedTotalNum,
          availableQuantity: bedAvailNum,
          inUseQuantity: bedInUseNum,
          unavailableQuantity: bedUnavailNum,
          availabilityStatus:
            bedAvailNum <= 0
              ? "UNAVAILABLE"
              : Math.abs(bedAvailNum - bedTotalNum) <= 1e-6
                ? "AVAILABLE"
                : "PARTIALLY_AVAILABLE",
          dataReliability: "CONFIRMED",
          dataSource: "HOSPITAL_MANUAL_ENTRY",
          remarks: remarks.trim(),
        });
        setSuccess(
          `Accepted — Bed observation #${res.id} passed automatic backend validation (Available: ${bedAvailNum}).`,
        );
        setBedTotal("");
        setBedInUse("");
        setBedUnavail("0");
        setRemarks("");
      } else if (assetClass === "OXYGEN") {
        const res = await submitOxygenObservation({
          resourceId: selectedResource.id,
          observationDate: obsDate,
          unitOfMeasurement: selectedResource.unitOfMeasurement,
          openingStock: oxyMode === "STOCK" ? parseNullable(oxyOpen) : null,
          replenishmentReceived: oxyMode === "STOCK" ? parseNullable(oxyRepl) : null,
          consumptionQuantity: oxyMode === "STOCK" ? parseNullable(oxyCons) : null,
          demandQuantity: null,
          unmetDemandQuantity: null,
          lossQuantity: oxyMode === "STOCK" ? parseNullable(oxyLoss) : null,
          auditAdjustmentSigned: oxyMode === "STOCK" ? parseNullable(oxyAdj) : null,
          closingStock: oxyMode === "STOCK" ? parseNullable(oxyClose) : null,
          emptyCylindersOnHand: null,
          flowUnit: oxyMode === "FLOW" ? oxyFlowUnit : null,
          avgFlowRate: oxyMode === "FLOW" ? parseNullable(oxyAvgFlow) : null,
          peakFlowRate: oxyMode === "FLOW" ? parseNullable(oxyPeakFlow) : null,
          uptimeHours: oxyMode === "FLOW" ? parseNullable(oxyUptime) : null,
          supplierOrderPlacedQty: null,
          expectedDeliveryDate: null,
          actualLeadTimeDays: null,
          dataReliability: "UNKNOWN",
          dataSource: oxySource.trim() || "Hospital oxygen log",
          remarks: remarks.trim() || null,
        });
        setSuccess(
          `Accepted — Oxygen observation #${res.id} passed automatic backend validation.`,
        );
      } else {
        const res = await submitMedicineObservation({
          resourceId: selectedResource.id,
          observationDate: obsDate,
          unitOfMeasurement: selectedResource.unitOfMeasurement,
          openingStock: Number(medOpen),
          replenishmentReceived: Number(medRec),
          quantityIssuedDispensed: Number(medIssued),
          consumptionQuantity: null,
          demandQuantity: null,
          unmetDemandQuantity: null,
          returnToStockQuantity: parseNullable(medRet),
          expiredQuantity: Number(medExp),
          writeOffDamagedQuantity: Number(medWo),
          auditAdjustmentSigned: parseNullable(medAdj),
          adjustmentRemarks: medAdjRemarks.trim() || null,
          closingStock: Number(medClose),
          stockoutFlag: medStockout === "true",
          supplierOrderPlacedQty: null,
          expectedDeliveryDate: null,
          actualLeadTimeDays: null,
          primaryBatchReference: null,
          dataReliability: "UNKNOWN",
          dataSource: medSource.trim() || "Hospital pharmacy ledger",
          remarks: remarks.trim() || null,
          batchMovements: [],
        });
        setSuccess(
          `Accepted — Medicine observation #${res.id} passed automatic backend validation.`,
        );
      }
      onSubmitted();
    } catch (err) {
      setError(
        err instanceof ApiError
          ? err.message
          : "Unable to submit resource observation.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  function handleFileSelect(e: React.ChangeEvent<HTMLInputElement>) {
    setError("");
    setSuccess("");
    const file = e.target.files?.[0] ?? null;
    if (!file) {
      setSelectedFile(null);
      return;
    }
    if (!file.name.toLowerCase().endsWith(".csv")) {
      setError("Only .csv files are accepted.");
      setSelectedFile(null);
      return;
    }
    if (file.size === 0) {
      setError("The selected CSV file is empty.");
      setSelectedFile(null);
      return;
    }
    if (file.size > CSV_MAX_FILE_SIZE_BYTES) {
      setError("The selected CSV file exceeds the 10 MB upload limit.");
      setSelectedFile(null);
      return;
    }
    setSelectedFile(file);
  }

  async function handleCsvUpload(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedFile) return;
    setError("");
    setSuccess("");
    setValidationResult(null);
    setImportResult(null);
    setConfirmingImport(false);

    const rangeErr = validateDateRange(csvStartDate, csvEndDate, getLocalDate());
    if (rangeErr) {
      setError(rangeErr);
      return;
    }

    const text = await selectedFile.text();
    const csvDateCheck = validateCsvDatesAgainstRange(
      text,
      csvStartDate,
      csvEndDate,
    );
    if (csvDateCheck.error) {
      setError(csvDateCheck.error);
      return;
    }

    setCsvBusy("upload");
    try {
      const uploaded = await uploadCsvBatch(selectedFile, resolvedTemplate);
      setActiveBatch({
        id: uploaded.importBatchId,
        fileName: uploaded.originalFileName,
        fileSizeBytes: uploaded.fileSizeBytes,
        status: uploaded.status,
      });
      setSelectedFile(null);
      if (fileInputRef.current) fileInputRef.current.value = "";

      setCsvBusy("validate");
      const valRes = await validateCsvBatch(uploaded.importBatchId);
      setValidationResult(valRes);
      setActiveBatch((cur) => (cur ? { ...cur, status: valRes.status } : null));

      if (valRes.status === "VALIDATED") {
        setCsvBusy("import");
        const impRes = await importCsvBatch(uploaded.importBatchId);
        setImportResult(impRes);
        setActiveBatch((cur) =>
          cur ? { ...cur, status: impRes.status } : null,
        );
        if (valRes.warnings.length > 0) {
          setSuccess(
            `Accepted with warnings — ${impRes.importedRows} observation(s) imported and accepted automatically.`,
          );
        } else {
          setSuccess(
            `Accepted — ${impRes.importedRows} observation(s) imported and accepted automatically.`,
          );
        }
        onSubmitted();
      } else {
        const hasQuarantine = valRes.errors.some((errItem) =>
          errItem.errorMessage.toLowerCase().includes("quarantined"),
        );
        setError(
          hasQuarantine
            ? `Quarantined / Ineligible — Validation rejected ${valRes.invalidRows} row(s). Review the row errors below.`
            : `Rejected — Validation found ${valRes.invalidRows} invalid row(s). Review the row errors below.`,
        );
      }
      await loadHistory();
    } catch (err) {
      setError(err instanceof Error ? err.message : "CSV upload or validation failed.");
    } finally {
      setCsvBusy(null);
    }
  }

  async function handleCsvValidate() {
    if (!activeBatch) return;
    setError("");
    setSuccess("");
    setCsvBusy("validate");
    try {
      const res = await validateCsvBatch(activeBatch.id);
      setValidationResult(res);
      setActiveBatch((cur) => (cur ? { ...cur, status: res.status } : null));
      if (res.status === "VALIDATED") {
        setSuccess(
          res.warnings.length > 0
            ? `Accepted with warnings (${res.validRows} valid row(s)). You may now import this batch.`
            : `Accepted (${res.validRows} valid row(s)). You may now import this batch.`,
        );
      } else {
        setError(
          `Rejected — Validation failed with ${res.invalidRows} invalid row(s). Review the errors below.`,
        );
      }
      await loadHistory();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Validation failed.");
    } finally {
      setCsvBusy(null);
    }
  }

  async function handleCsvImport() {
    if (!activeBatch) return;
    setError("");
    setSuccess("");
    setCsvBusy("import");
    try {
      const res = await importCsvBatch(activeBatch.id);
      setImportResult(res);
      setConfirmingImport(false);
      setActiveBatch((cur) => (cur ? { ...cur, status: res.status } : null));
      setSuccess(
        `Accepted — ${res.importedRows} observation(s) imported and accepted automatically.`,
      );
      await loadHistory();
      onSubmitted();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Import failed.");
    } finally {
      setCsvBusy(null);
    }
  }

  async function handleViewBatchDetails(batchId: number) {
    try {
      setDetailBatch(await getImportBatchById(batchId));
    } catch (err) {
      setHistoryError(
        err instanceof Error ? err.message : "Could not load batch details.",
      );
    }
  }

  return (
    <section
      id="resource-entry-section"
      className="workspace-section"
      aria-labelledby="unified-entry-heading"
    >
      <div className="section-heading">
        <div>
          <h2 id="unified-entry-heading">Resource entry</h2>
          <p>
            Select a resource category, choose manual entry or CSV upload, and
            submit observations for automatic backend validation.
          </p>
        </div>
      </div>

      {error && (
        <div className="rs-alert rs-alert-error" role="alert">
          {error}
        </div>
      )}
      {success && (
        <div className="rs-alert rs-alert-success" role="status">
          {success}
        </div>
      )}

      {/* STEP 1 & 2: Permanent 3-category selection and entry method */}
      <div className="rs-card">
        <div className="rs-step-grid">
          <div className="rs-field">
            <span>Step 1 — Select resource category</span>
            <div
              className="rs-segmented"
              role="group"
              aria-label="Resource category"
            >
              {PERMANENT_CATEGORIES.map((cat) => (
                <button
                  key={cat.id}
                  type="button"
                  className={
                    category === cat.id ? "rs-seg-btn active" : "rs-seg-btn"
                  }
                  onClick={() => handleSelectCategory(cat.id)}
                  title={cat.description}
                >
                  {cat.label}
                </button>
              ))}
            </div>
          </div>

          <div className="rs-field">
            <span>Step 2 — Entry method</span>
            <div className="rs-segmented" role="group" aria-label="Entry method">
              <button
                type="button"
                className={
                  method === "MANUAL"
                    ? "rs-seg-btn active"
                    : "rs-seg-btn"
                }
                onClick={() => setMethod("MANUAL")}
              >
                Manual entry
              </button>
              <button
                type="button"
                className={
                  method === "CSV" ? "rs-seg-btn active" : "rs-seg-btn"
                }
                onClick={() => setMethod("CSV")}
              >
                CSV upload
              </button>
            </div>
          </div>
        </div>

        {method === "MANUAL" ? (
          loadingResources ? (
            <div className="rs-empty" style={{ marginTop: "16px" }}>
              Loading registered resources...
            </div>
          ) : categoryResources.length === 0 || !selectedResource ? (
            <div className="rs-empty" style={{ marginTop: "16px" }}>
              <strong>
                {category === "BED"
                  ? "Beds observation requirements"
                  : category === "OXYGEN"
                    ? "Oxygen observation requirements"
                    : "Medicines observation requirements"}
              </strong>
              <p>
                {category === "BED"
                  ? "Requires an eligible verified Beds resource (Total capacity, Occupied, Unavailable; Available = Total - Occupied - Unavailable in beds). Register a verified resource in Profiles or upload a BED_SNAPSHOT_V2 CSV above."
                  : category === "OXYGEN"
                    ? "Requires an eligible verified Oxygen resource (Opening stock, Consumption, Replenishment, and Closing stock in canonical units). Register a verified resource in Profiles or upload an OXYGEN_DAILY_V1 CSV above."
                    : "Requires an eligible verified Medicine SKU resource (Opening stock, Quantity issued, Replenishment, Write-off, Closing stock, and Unmet demand in SKU units). Register a verified resource in Profiles or upload a MEDICINE_DAILY_V1 CSV above."}
              </p>
            </div>
          ) : (
            <form
              onSubmit={(e) => void handleManualSubmit(e)}
              style={{ marginTop: "20px" }}
            >
              <div className="rs-subhead">
                <strong>
                  Step 3 — {selectedResource.resourceName} (
                  {selectedResource.unitOfMeasurement})
                </strong>
                <span>{selectedResource.departmentName}</span>
              </div>

              <div className="rs-form-grid">
                <label className="rs-field">
                  <span>Registered resource</span>
                  <select
                    value={String(selectedResource.id)}
                    onChange={(e) => setSelectedResourceId(e.target.value)}
                  >
                    {categoryResources.map((r) => (
                      <option key={r.id} value={r.id}>
                        {r.resourceName} ({r.resourceCode}) — {r.departmentName} (
                        {r.unitOfMeasurement})
                      </option>
                    ))}
                  </select>
                </label>

                <label className="rs-field">
                  <span>Observation date</span>
                  <input
                    type="date"
                    value={obsDate}
                    max={getLocalDate()}
                    onChange={(e) => setObsDate(e.target.value)}
                    required
                  />
                </label>

                {assetClass === "BED" && (
                  <>
                    <label className="rs-field">
                      <span>Total capacity ({selectedResource.unitOfMeasurement})</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={bedTotal}
                        onChange={(e) => setBedTotal(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Occupied / in-use beds</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={bedInUse}
                        onChange={(e) => setBedInUse(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Unavailable beds (default 0)</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={bedUnavail}
                        onChange={(e) => setBedUnavail(e.target.value)}
                      />
                    </label>
                    <label className="rs-field">
                      <span>Available beds (Total − Occupied − Unavailable)</span>
                      <input
                        type="text"
                        readOnly
                        value={
                          bedAllFilled && Number.isFinite(bedAvailNum)
                            ? String(bedAvailNum)
                            : "—"
                        }
                      />
                    </label>
                  </>
                )}

                {assetClass === "OXYGEN" && (
                  <>
                    <label className="rs-field">
                      <span>Measurement mode</span>
                      <select
                        value={oxyMode}
                        onChange={(e) =>
                          setOxyMode(e.target.value as "STOCK" | "FLOW")
                        }
                      >
                        <option value="STOCK">Stock (cylinders / LMO)</option>
                        <option value="FLOW">Flow (PSA / pipeline)</option>
                      </select>
                    </label>
                    <label className="rs-field">
                      <span>Source / logbook</span>
                      <input
                        value={oxySource}
                        onChange={(e) => setOxySource(e.target.value)}
                        required
                      />
                    </label>
                    {oxyMode === "STOCK" ? (
                      <>
                        <label className="rs-field">
                          <span>Opening stock</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyOpen}
                            onChange={(e) => setOxyOpen(e.target.value)}
                            required
                          />
                        </label>
                        <label className="rs-field">
                          <span>Replenishment received</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyRepl}
                            onChange={(e) => setOxyRepl(e.target.value)}
                            required
                          />
                        </label>
                        <label className="rs-field">
                          <span>Consumption</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyCons}
                            onChange={(e) => setOxyCons(e.target.value)}
                            required
                          />
                        </label>
                        <label className="rs-field">
                          <span>Loss (optional)</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyLoss}
                            onChange={(e) => setOxyLoss(e.target.value)}
                          />
                        </label>
                        <label className="rs-field">
                          <span>Adjustment (optional)</span>
                          <input
                            type="number"
                            step="any"
                            value={oxyAdj}
                            onChange={(e) => setOxyAdj(e.target.value)}
                          />
                        </label>
                        <label className="rs-field">
                          <span>Closing stock</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyClose}
                            onChange={(e) => setOxyClose(e.target.value)}
                            required
                          />
                        </label>
                      </>
                    ) : (
                      <>
                        <label className="rs-field">
                          <span>Flow unit</span>
                          <select
                            value={oxyFlowUnit}
                            onChange={(e) => setOxyFlowUnit(e.target.value)}
                          >
                            <option value="lpm">lpm</option>
                            <option value="nm3_per_hour">nm3_per_hour</option>
                          </select>
                        </label>
                        <label className="rs-field">
                          <span>Average flow rate</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyAvgFlow}
                            onChange={(e) => setOxyAvgFlow(e.target.value)}
                            required
                          />
                        </label>
                        <label className="rs-field">
                          <span>Peak flow rate (optional)</span>
                          <input
                            type="number"
                            min="0"
                            step="any"
                            value={oxyPeakFlow}
                            onChange={(e) => setOxyPeakFlow(e.target.value)}
                          />
                        </label>
                        <label className="rs-field">
                          <span>Uptime hours (0–24)</span>
                          <input
                            type="number"
                            min="0"
                            max="24"
                            step="any"
                            value={oxyUptime}
                            onChange={(e) => setOxyUptime(e.target.value)}
                            required
                          />
                        </label>
                      </>
                    )}
                  </>
                )}

                {assetClass === "MEDICINE" && (
                  <>
                    <label className="rs-field">
                      <span>Opening stock</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medOpen}
                        onChange={(e) => setMedOpen(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Received quantity</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medRec}
                        onChange={(e) => setMedRec(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Issued quantity</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medIssued}
                        onChange={(e) => setMedIssued(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Returns (optional)</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medRet}
                        onChange={(e) => setMedRet(e.target.value)}
                      />
                    </label>
                    <label className="rs-field">
                      <span>Expired</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medExp}
                        onChange={(e) => setMedExp(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Write-off / damaged</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medWo}
                        onChange={(e) => setMedWo(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Adjustment (optional)</span>
                      <input
                        type="number"
                        step="any"
                        value={medAdj}
                        onChange={(e) => setMedAdj(e.target.value)}
                      />
                    </label>
                    <label className="rs-field">
                      <span>Adjustment remarks</span>
                      <input
                        value={medAdjRemarks}
                        onChange={(e) => setMedAdjRemarks(e.target.value)}
                      />
                    </label>
                    <label className="rs-field">
                      <span>Available / closing stock</span>
                      <input
                        type="number"
                        min="0"
                        step="any"
                        value={medClose}
                        onChange={(e) => setMedClose(e.target.value)}
                        required
                      />
                    </label>
                    <label className="rs-field">
                      <span>Stockout</span>
                      <select
                        value={medStockout}
                        onChange={(e) => setMedStockout(e.target.value)}
                      >
                        <option value="false">No stockout</option>
                        <option value="true">Stockout occurred</option>
                      </select>
                    </label>
                    <label className="rs-field">
                      <span>Source / ledger</span>
                      <input
                        value={medSource}
                        onChange={(e) => setMedSource(e.target.value)}
                        required
                      />
                    </label>
                  </>
                )}

                <label className="rs-field rs-field-wide">
                  <span>Remarks (optional)</span>
                  <input
                    value={remarks}
                    maxLength={500}
                    onChange={(e) => setRemarks(e.target.value)}
                    placeholder="Add ward register or operational context..."
                  />
                </label>
              </div>

              {assetClass === "BED" && bedAllFilled && !bedSumMatches && (
                <div className="rs-alert rs-alert-warn">
                  Occupied + Unavailable beds cannot exceed Total capacity.
                </div>
              )}

              <div className="rs-actions">
                <button
                  type="submit"
                  className="rs-btn rs-btn-primary"
                  disabled={
                    submitting || (assetClass === "BED" && !bedSumMatches)
                  }
                >
                  {submitting ? "Validating..." : "Submit & validate"}
                </button>
              </div>
            </form>
          )
        ) : (
            <div style={{ marginTop: "20px" }}>
              <div className="rs-subhead">
                <strong>
                  Step 3 — Upload{" "}
                  {PERMANENT_CATEGORIES.find((c) => c.id === category)?.label}{" "}
                  CSV
                </strong>
                <span>
                  Automatic backend schema, arithmetic, and provenance validation
                </span>
              </div>

              <form onSubmit={(e) => void handleCsvUpload(e)}>
                <div className="rs-form-grid">
                  <label className="rs-field">
                    <span>CSV template</span>
                    <select
                      value={resolvedTemplate}
                      onChange={(e) =>
                        setSelectedTemplate(e.target.value as CsvTemplateType)
                      }
                    >
                      {availableTemplates.map((tpl) => (
                        <option key={tpl} value={tpl}>
                          {tpl}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="rs-field">
                    <span>Start date</span>
                    <input
                      type="date"
                      value={csvStartDate}
                      max={getLocalDate()}
                      onChange={(e) => setCsvStartDate(e.target.value)}
                      required
                    />
                  </label>
                  <label className="rs-field">
                    <span>End date</span>
                    <input
                      type="date"
                      value={csvEndDate}
                      max={getLocalDate()}
                      onChange={(e) => setCsvEndDate(e.target.value)}
                      required
                    />
                  </label>
                  <label className="rs-field rs-field-wide">
                    <span>Select CSV file</span>
                    <input
                      ref={fileInputRef}
                      type="file"
                      accept=".csv,text/csv"
                      onChange={handleFileSelect}
                    />
                  </label>
                </div>
                <p className="rs-muted" style={{ marginTop: "8px" }}>
                  CSV dates are checked against the selected range and validated
                  on the server. Missing dates are never fabricated.
                </p>
                {selectedFile && (
                  <p className="rs-muted">
                    Selected: <strong>{selectedFile.name}</strong> (
                    {formatFileSize(selectedFile.size)})
                  </p>
                )}
                <div className="rs-actions">
                  <button
                    type="submit"
                    className="rs-btn rs-btn-primary"
                    disabled={!selectedFile || csvBusy !== null}
                  >
                    {csvBusy === "upload"
                      ? "Uploading..."
                      : csvBusy === "validate"
                        ? "Validating..."
                        : csvBusy === "import"
                          ? "Importing..."
                          : "Upload & validate CSV"}
                  </button>
                  {activeBatch &&
                    ["UPLOADED", "REJECTED", "FAILED"].includes(
                      activeBatch.status,
                    ) && (
                      <button
                        type="button"
                        className="rs-btn rs-btn-secondary"
                        disabled={csvBusy !== null}
                        onClick={() => void handleCsvValidate()}
                      >
                        {csvBusy === "validate"
                          ? "Validating..."
                          : "Re-validate batch"}
                      </button>
                    )}
                  {activeBatch &&
                    activeBatch.status === "VALIDATED" &&
                    !confirmingImport && (
                      <button
                        type="button"
                        className="rs-btn rs-btn-primary"
                        disabled={csvBusy !== null}
                        onClick={() => setConfirmingImport(true)}
                      >
                        Import batch
                      </button>
                    )}
                  {confirmingImport && (
                    <>
                      <button
                        type="button"
                        className="rs-btn rs-btn-primary"
                        disabled={csvBusy !== null}
                        onClick={() => void handleCsvImport()}
                      >
                        {csvBusy === "import"
                          ? "Importing..."
                          : "Confirm import"}
                      </button>
                      <button
                        type="button"
                        className="rs-btn rs-btn-secondary"
                        disabled={csvBusy !== null}
                        onClick={() => setConfirmingImport(false)}
                      >
                        Cancel
                      </button>
                    </>
                  )}
                </div>
              </form>

              {validationResult && (
                <div className="rs-subcard">
                  <strong>
                    Validation result —{" "}
                    {validationResult.status === "VALIDATED" &&
                    validationResult.warnings.length > 0
                      ? "Accepted with warnings"
                      : validationResult.errors.some((errItem) =>
                            errItem.errorMessage
                              .toLowerCase()
                              .includes("quarantined"),
                          )
                        ? "Quarantined / Ineligible"
                        : formatValidationStatusLabel(validationResult.status)}{" "}
                    ({validationResult.validRows} valid,{" "}
                    {validationResult.invalidRows} invalid,{" "}
                    {validationResult.duplicateRows} duplicate)
                  </strong>
                  {validationResult.warnings.length > 0 && (
                    <ul>
                      {validationResult.warnings.map((w, i) => (
                        <li key={i}>{w}</li>
                      ))}
                    </ul>
                  )}
                  {validationResult.errors.length > 0 && (
                    <ul className="rs-error-list">
                      {validationResult.errors.map((err, i) => (
                        <li key={i}>
                          Row {err.rowNumber}: {err.errorMessage}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}

              {importResult && (
                <div className="rs-subcard">
                  <strong>
                    Accepted — {importResult.importedRows} observation(s)
                    imported and accepted automatically by backend validation
                  </strong>
                </div>
              )}
            </div>
          )}
      </div>

      {/* IMPORT BATCH HISTORY AT BOTTOM */}
      <div className="rs-card" style={{ marginTop: "22px" }}>
        <div className="rs-row-between">
          <div>
            <h3>Import batch history</h3>
            <p className="rs-muted">
              Uploaded CSV batches, validation counts, and import status.
            </p>
          </div>
          <button
            type="button"
            className="rs-btn rs-btn-secondary"
            onClick={() => void loadHistory()}
            disabled={historyLoading}
          >
            {historyLoading ? "Refreshing..." : "Refresh history"}
          </button>
        </div>

        <div className="rs-filter-bar">
          <form
            className="rs-inline-form"
            onSubmit={(e) => {
              e.preventDefault();
              setAppliedSearch(searchTerm);
              void loadHistory(statusFilter, searchTerm);
            }}
          >
            <input
              type="search"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Search by filename..."
              aria-label="Search batches by filename"
            />
            <button type="submit" className="rs-btn rs-btn-secondary">
              Search
            </button>
          </form>

          <select
            aria-label="Filter batches by status"
            value={statusFilter}
            onChange={(e) => {
              const s = e.target.value as ImportStatus | "";
              setStatusFilter(s);
              void loadHistory(s, appliedSearch);
            }}
          >
            <option value="">All statuses</option>
            {IMPORT_STATUS_OPTIONS.map((s) => (
              <option key={s} value={s}>
                {s}
              </option>
            ))}
          </select>
        </div>

        {historyError && (
          <div className="rs-alert rs-alert-error">{historyError}</div>
        )}

        {historyLoading ? (
          <div className="rs-empty">Loading import batch history...</div>
        ) : batches.length === 0 ? (
          <div className="rs-empty">
            <strong>No CSV import batches have been uploaded yet.</strong>
            <p style={{ margin: "6px 0 0" }}>
              Uploading a CSV file in Step 2 creates an import batch record with
              SHA-256 verification, row-level validation counts, and automatic
              backend processing.
            </p>
          </div>
        ) : (
          <div className="dashboard-table-wrapper">
            <table className="dashboard-table">
              <thead>
                <tr>
                  <th>Batch</th>
                  <th>Filename</th>
                  <th>Uploaded</th>
                  <th>Status</th>
                  <th>Rows (Valid / Invalid)</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {batches.map((b) => (
                  <tr key={b.id}>
                    <td>#{b.id}</td>
                    <td>
                      <strong>{b.originalFileName}</strong>
                      <small>
                        {formatFileSize(b.fileSizeBytes)}
                        {b.templateType ? ` · ${b.templateType}` : ""}
                      </small>
                    </td>
                    <td>{formatDateTime(b.uploadedAt)}</td>
                    <td>{b.status}</td>
                    <td>
                      {b.totalRows ?? "—"} ({b.validRows ?? "—"} /{" "}
                      {b.invalidRows ?? "—"})
                    </td>
                    <td>
                      <button
                        type="button"
                        className="rs-btn rs-btn-secondary rs-btn-sm"
                        onClick={() => void handleViewBatchDetails(b.id)}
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

        {detailBatch && (
          <div className="rs-subcard" style={{ marginTop: "14px" }}>
            <div className="rs-row-between">
              <strong>
                Batch #{detailBatch.id} — {detailBatch.originalFileName}
              </strong>
              <button
                type="button"
                className="rs-btn rs-btn-secondary rs-btn-sm"
                onClick={() => setDetailBatch(null)}
              >
                Close
              </button>
            </div>
            <p className="rs-muted" style={{ marginTop: "6px" }}>
              Status: {detailBatch.status} · Uploaded by:{" "}
              {detailBatch.uploadedBy || "System"} · Summary:{" "}
              {detailBatch.validationSummary || "None"}
            </p>
          </div>
        )}
      </div>
    </section>
  );
}
