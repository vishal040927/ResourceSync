import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  submitMedicineObservation,
  submitOxygenObservation,
} from "../api/phase7Api";
import { getActiveResources } from "../api/resourceApi";
import type { Resource } from "../types/resource";

function parseNullable(value: string): number | null {
  const trimmed = value.trim();
  if (trimmed === "") return null;
  const num = Number(trimmed);
  return Number.isFinite(num) ? num : null;
}

export default function MultiAssetEntryPanel({
  onSubmitted,
}: {
  onSubmitted: () => void;
}) {
  const [tab, setTab] = useState<"OXYGEN" | "MEDICINE">("OXYGEN");
  const [resources, setResources] = useState<Resource[]>([]);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [submitting, setSubmitting] = useState(false);

  // Oxygen state (no silent defaults to 0!)
  const [oxyResId, setOxyResId] = useState("");
  const [oxyDate, setOxyDate] = useState("");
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
  const [oxyRel, setOxyRel] = useState("CONFIRMED");
  const [oxySource, setOxySource] = useState("");
  const [oxyRemarks, setOxyRemarks] = useState("");

  // Medicine state
  const [medResId, setMedResId] = useState("");
  const [medDate, setMedDate] = useState("");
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
  const [medRel, setMedRel] = useState("CONFIRMED");
  const [medSource, setMedSource] = useState("");
  const [medRemarks, setMedRemarks] = useState("");

  const load = useCallback(async () => {
    try {
      setResources(await getActiveResources());
    } catch {
      // handled in UI empty state
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => load());
  }, [load]);

  const oxygenResources = resources.filter((r) => r.assetClass === "OXYGEN");
  const medicineResources = resources.filter((r) => r.assetClass === "MEDICINE");
  const selectedOxy = oxygenResources.find((r) => String(r.id) === oxyResId);
  const selectedMed = medicineResources.find((r) => String(r.id) === medResId);

  async function handleOxygenSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedOxy) return;
    setSubmitting(true);
    setError("");
    setSuccess("");
    try {
      const res = await submitOxygenObservation({
        resourceId: selectedOxy.id,
        observationDate: oxyDate,
        unitOfMeasurement: selectedOxy.unitOfMeasurement,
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
        dataReliability: oxyRel,
        dataSource: oxySource.trim(),
        remarks: oxyRemarks.trim() || null,
      });
      setSuccess(
        `Oxygen observation #${res.id} submitted with status ${res.verificationStatus}. Human approval required.`,
      );
      onSubmitted();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to submit oxygen observation.");
    } finally {
      setSubmitting(false);
    }
  }

  async function handleMedicineSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedMed) return;
    setSubmitting(true);
    setError("");
    setSuccess("");
    try {
      const res = await submitMedicineObservation({
        resourceId: selectedMed.id,
        observationDate: medDate,
        unitOfMeasurement: selectedMed.unitOfMeasurement,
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
        dataReliability: medRel,
        dataSource: medSource.trim(),
        remarks: medRemarks.trim() || null,
        batchMovements: [],
      });
      setSuccess(
        `Medicine observation #${res.id} submitted with status ${res.verificationStatus}. Human approval required.`,
      );
      onSubmitted();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to submit medicine observation.");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section
      id="multi-asset-entry-section"
      className="workspace-section workspace-anchor"
    >
      <div className="section-heading">
        <div>
          <h2>Oxygen &amp; medicine daily entry</h2>
          <p>
            All submissions remain PENDING until human verification. Blank
            optional fields are sent as null (never defaulted to zero).
          </p>
        </div>
        <div className="p7-actions" style={{ marginTop: 0 }}>
          <button
            type="button"
            className={tab === "OXYGEN" ? "p7-btn-primary" : "p7-btn-secondary"}
            onClick={() => setTab("OXYGEN")}
          >
            Oxygen ({oxygenResources.length})
          </button>
          <button
            type="button"
            className={tab === "MEDICINE" ? "p7-btn-primary" : "p7-btn-secondary"}
            onClick={() => setTab("MEDICINE")}
          >
            Medicines ({medicineResources.length})
          </button>
        </div>
      </div>

      {error && <div className="p7-alert p7-alert-error">{error}</div>}
      {success && <div className="p7-alert p7-alert-ok">{success}</div>}

      {tab === "OXYGEN" ? (
        oxygenResources.length === 0 ? (
          <div className="p7-empty">
            No oxygen resources registered yet. Register an oxygen asset and
            profile before submitting daily observations.
          </div>
        ) : (
          <form className="p7-card" onSubmit={(e) => void handleOxygenSubmit(e)}>
            <div className="p7-form-grid">
              <label className="p7-field">
                <span>Oxygen resource</span>
                <select value={oxyResId} onChange={(e) => setOxyResId(e.target.value)} required>
                  <option value="">Select oxygen asset</option>
                  {oxygenResources.map((r) => (
                    <option key={r.id} value={r.id}>
                      {r.resourceCode} ({r.unitOfMeasurement})
                    </option>
                  ))}
                </select>
              </label>
              <label className="p7-field">
                <span>Observation date</span>
                <input type="date" value={oxyDate} onChange={(e) => setOxyDate(e.target.value)} required />
              </label>
              <label className="p7-field">
                <span>Mode</span>
                <select value={oxyMode} onChange={(e) => setOxyMode(e.target.value as "STOCK" | "FLOW")}>
                  <option value="STOCK">Stock-bearing (cylinders / LMO)</option>
                  <option value="FLOW">Flow-based (PSA / pipeline)</option>
                </select>
              </label>
              <label className="p7-field">
                <span>Data reliability</span>
                <select value={oxyRel} onChange={(e) => setOxyRel(e.target.value)}>
                  <option value="CONFIRMED">CONFIRMED</option>
                  <option value="ESTIMATED">ESTIMATED</option>
                  <option value="UNKNOWN">UNKNOWN</option>
                </select>
              </label>
              <label className="p7-field">
                <span>Data source (required)</span>
                <input value={oxySource} onChange={(e) => setOxySource(e.target.value)} required />
              </label>
            </div>
            {oxyMode === "STOCK" ? (
              <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
                <label className="p7-field"><span>Opening stock *</span><input type="number" step="any" min="0" value={oxyOpen} onChange={(e) => setOxyOpen(e.target.value)} required /></label>
                <label className="p7-field"><span>Replenishment *</span><input type="number" step="any" min="0" value={oxyRepl} onChange={(e) => setOxyRepl(e.target.value)} required /></label>
                <label className="p7-field"><span>Consumption *</span><input type="number" step="any" min="0" value={oxyCons} onChange={(e) => setOxyCons(e.target.value)} required /></label>
                <label className="p7-field"><span>Loss (optional)</span><input type="number" step="any" min="0" value={oxyLoss} onChange={(e) => setOxyLoss(e.target.value)} /></label>
                <label className="p7-field"><span>Signed adjustment (optional)</span><input type="number" step="any" value={oxyAdj} onChange={(e) => setOxyAdj(e.target.value)} /></label>
                <label className="p7-field"><span>Closing stock *</span><input type="number" step="any" min="0" value={oxyClose} onChange={(e) => setOxyClose(e.target.value)} required /></label>
              </div>
            ) : (
              <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
                <label className="p7-field"><span>Flow unit *</span><select value={oxyFlowUnit} onChange={(e) => setOxyFlowUnit(e.target.value)}><option value="lpm">lpm</option><option value="nm3_per_hour">nm3_per_hour</option></select></label>
                <label className="p7-field"><span>Average flow rate *</span><input type="number" step="any" min="0" value={oxyAvgFlow} onChange={(e) => setOxyAvgFlow(e.target.value)} required /></label>
                <label className="p7-field"><span>Peak flow rate (optional)</span><input type="number" step="any" min="0" value={oxyPeakFlow} onChange={(e) => setOxyPeakFlow(e.target.value)} /></label>
                <label className="p7-field"><span>Uptime hours (0–24) *</span><input type="number" step="any" min="0" max="24" value={oxyUptime} onChange={(e) => setOxyUptime(e.target.value)} required /></label>
              </div>
            )}
            <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
              <label className="p7-field"><span>Remarks (required for non-zero adjustment)</span><input value={oxyRemarks} onChange={(e) => setOxyRemarks(e.target.value)} /></label>
            </div>
            <div className="p7-actions">
              <button type="submit" className="p7-btn-primary" disabled={submitting}>
                {submitting ? "Submitting..." : "Submit oxygen observation as PENDING"}
              </button>
            </div>
          </form>
        )
      ) : medicineResources.length === 0 ? (
        <div className="p7-empty">
          No individual medicine SKUs registered yet. Register each medicine SKU
          separately before submitting daily observations.
        </div>
      ) : (
        <form className="p7-card" onSubmit={(e) => void handleMedicineSubmit(e)}>
          <div className="p7-form-grid">
            <label className="p7-field">
              <span>Medicine SKU</span>
              <select value={medResId} onChange={(e) => setMedResId(e.target.value)} required>
                <option value="">Select medicine SKU</option>
                {medicineResources.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.resourceCode} ({r.unitOfMeasurement})
                  </option>
                ))}
              </select>
            </label>
            <label className="p7-field"><span>Observation date *</span><input type="date" value={medDate} onChange={(e) => setMedDate(e.target.value)} required /></label>
            <label className="p7-field"><span>Opening stock *</span><input type="number" step="any" min="0" value={medOpen} onChange={(e) => setMedOpen(e.target.value)} required /></label>
            <label className="p7-field"><span>Receipts / replenishment *</span><input type="number" step="any" min="0" value={medRec} onChange={(e) => setMedRec(e.target.value)} required /></label>
            <label className="p7-field"><span>Issued / dispensed *</span><input type="number" step="any" min="0" value={medIssued} onChange={(e) => setMedIssued(e.target.value)} required /></label>
            <label className="p7-field"><span>Returns (optional)</span><input type="number" step="any" min="0" value={medRet} onChange={(e) => setMedRet(e.target.value)} /></label>
            <label className="p7-field"><span>Expired *</span><input type="number" step="any" min="0" value={medExp} onChange={(e) => setMedExp(e.target.value)} required /></label>
            <label className="p7-field"><span>Write-off / damaged *</span><input type="number" step="any" min="0" value={medWo} onChange={(e) => setMedWo(e.target.value)} required /></label>
            <label className="p7-field"><span>Signed adjustment (optional)</span><input type="number" step="any" value={medAdj} onChange={(e) => setMedAdj(e.target.value)} /></label>
            <label className="p7-field"><span>Adjustment remarks</span><input value={medAdjRemarks} onChange={(e) => setMedAdjRemarks(e.target.value)} /></label>
            <label className="p7-field"><span>Closing stock *</span><input type="number" step="any" min="0" value={medClose} onChange={(e) => setMedClose(e.target.value)} required /></label>
            <label className="p7-field"><span>Stockout flag *</span><select value={medStockout} onChange={(e) => setMedStockout(e.target.value)}><option value="false">No stockout</option><option value="true">Stockout occurred</option></select></label>
            <label className="p7-field"><span>Data reliability *</span><select value={medRel} onChange={(e) => setMedRel(e.target.value)}><option value="CONFIRMED">CONFIRMED</option><option value="ESTIMATED">ESTIMATED</option><option value="UNKNOWN">UNKNOWN</option></select></label>
            <label className="p7-field"><span>Data source *</span><input value={medSource} onChange={(e) => setMedSource(e.target.value)} required /></label>
            <label className="p7-field"><span>Remarks</span><input value={medRemarks} onChange={(e) => setMedRemarks(e.target.value)} /></label>
          </div>
          <p className="p7-note">
            Reconciliation: closing = opening + receipts + returns − issued −
            expired − write-offs + approved adjustment.
          </p>
          <div className="p7-actions">
            <button type="submit" className="p7-btn-primary" disabled={submitting}>
              {submitting ? "Submitting..." : "Submit medicine observation as PENDING"}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
