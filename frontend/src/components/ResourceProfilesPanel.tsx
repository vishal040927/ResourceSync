import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  attestResourceCapacity,
  getResourceProfile,
  saveBedProfile,
  saveMedicineProfile,
  saveOxygenProfile,
} from "../api/phase7Api";
import { getActiveResources } from "../api/resourceApi";
import { useAuth } from "../context/useAuth";
import type { Resource } from "../types/resource";
import { filterEligibleOperationalResources } from "../utils/operationalFilter";
import type {
  BedProfile,
  MedicineProfile,
  OxygenAssetType,
  OxygenProfile,
  ResourceProfileEnvelope,
} from "../types/phase7";

export default function ResourceProfilesPanel({
  onUpdated,
}: {
  onUpdated: () => void;
}) {
  const { user } = useAuth();
  const isAdmin = user?.role === "ADMIN";

  const [resources, setResources] = useState<Resource[]>([]);
  const [demoResources, setDemoResources] = useState<Resource[]>([]);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [envelope, setEnvelope] = useState<ResourceProfileEnvelope | null>(null);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [saving, setSaving] = useState(false);

  // Bed fields
  const [bedSubtype, setBedSubtype] = useState("UNSPECIFIED_PENDING_VERIFICATION");
  const [careLevel, setCareLevel] = useState("");
  const [ventilators, setVentilators] = useState("");
  const [pipedOxygen, setPipedOxygen] = useState("");

  // Oxygen fields
  const [oxyType, setOxyType] = useState<OxygenAssetType>("CYLINDER_POOL");
  const [cylinderSizeCode, setCylinderSizeCode] = useState("");
  const [flowUnit, setFlowUnit] = useState("");
  const [supplierName, setSupplierName] = useState("");
  const [oxyLeadTime, setOxyLeadTime] = useState("");
  const [safetyReserve, setSafetyReserve] = useState("");

  // Medicine fields
  const [medicineCode, setMedicineCode] = useState("");
  const [genericName, setGenericName] = useState("");
  const [brandName, setBrandName] = useState("");
  const [strength, setStrength] = useState("");
  const [formulation, setFormulation] = useState("");
  const [route, setRoute] = useState("");
  const [packSize, setPackSize] = useState("");
  const [storageReq, setStorageReq] = useState("");
  const [criticality, setCriticality] = useState("");

  // Capacity attestation fields
  const [attestCap, setAttestCap] = useState("");
  const [attestFlow, setAttestFlow] = useState("");
  const [attestRemarks, setAttestRemarks] = useState("");

  const loadResources = useCallback(async () => {
    try {
      const allActive = await getActiveResources();
      const list = filterEligibleOperationalResources(allActive);
      setResources(list);
      setDemoResources(
        allActive.filter(
          (r) => r.provenanceStatus === "CONFIRMED_SYNTHETIC",
        ),
      );
      if (list.length > 0) {
        setSelectedId((prev) => (prev === null ? list[0].id : prev));
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to load resources.");
    }
  }, []);

  const loadProfile = useCallback(async (id: number) => {
    setError("");
    try {
      const env = await getResourceProfile(id);
      setEnvelope(env);
      if (env.assetClass === "BED" && env.profile) {
        const p = env.profile as BedProfile;
        setBedSubtype(p.bedSubtype);
        setCareLevel(p.careLevel ?? "");
        setVentilators(p.ventilatorEquippedCount?.toString() ?? "");
        setPipedOxygen(
          p.oxygenPipedCapable === null ? "" : String(p.oxygenPipedCapable),
        );
      } else if (env.assetClass === "OXYGEN" && env.profile) {
        const p = env.profile as OxygenProfile;
        setOxyType(p.oxygenAssetType);
        setCylinderSizeCode(p.cylinderSizeCode ?? "");
        setFlowUnit(p.flowUnit ?? "");
        setSupplierName(p.supplierName ?? "");
        setOxyLeadTime(p.nominalLeadTimeDays?.toString() ?? "");
        setSafetyReserve(p.safetyReserveQuantity?.toString() ?? "");
      } else if (env.assetClass === "MEDICINE" && env.profile) {
        const p = env.profile as MedicineProfile;
        setMedicineCode(p.medicineCode);
        setGenericName(p.genericName);
        setBrandName(p.brandName ?? "");
        setStrength(p.strength);
        setFormulation(p.formulation);
        setRoute(p.routeOfAdministration ?? "");
        setPackSize(p.packSize?.toString() ?? "");
        setStorageReq(p.storageRequirement ?? "");
        setCriticality(p.criticalityTier ?? "");
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to load profile.");
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => loadResources());
  }, [loadResources]);

  useEffect(() => {
    if (selectedId !== null) {
      void Promise.resolve().then(() => loadProfile(selectedId));
    }
  }, [selectedId, loadProfile]);

  async function handleSaveProfile() {
    if (!envelope || !isAdmin) return;
    setSaving(true);
    setError("");
    setSuccess("");
    try {
      if (envelope.assetClass === "BED") {
        await saveBedProfile(envelope.resourceId, {
          bedSubtype: bedSubtype.trim(),
          careLevel: careLevel.trim() || null,
          oxygenPipedCapable:
            pipedOxygen === "" ? null : pipedOxygen === "true",
          ventilatorEquippedCount:
            ventilators === "" ? null : Number(ventilators),
        });
      } else if (envelope.assetClass === "OXYGEN") {
        await saveOxygenProfile(envelope.resourceId, {
          oxygenAssetType: oxyType,
          cylinderSizeCode: cylinderSizeCode.trim() || null,
          gasVolumePerCylinderM3: null,
          canonicalUnit: envelope.canonicalUnit,
          flowUnit: flowUnit.trim() || null,
          supplierName: supplierName.trim() || null,
          nominalLeadTimeDays: oxyLeadTime === "" ? null : Number(oxyLeadTime),
          safetyReserveQuantity:
            safetyReserve === "" ? null : Number(safetyReserve),
        });
      } else {
        await saveMedicineProfile(envelope.resourceId, {
          medicineCode: medicineCode.trim(),
          externalStandardCode: null,
          externalCodeSystem: null,
          genericName: genericName.trim(),
          brandName: brandName.trim() || null,
          strength: strength.trim(),
          formulation: formulation.trim(),
          routeOfAdministration: route.trim() || null,
          canonicalUnit: envelope.canonicalUnit,
          packSize: packSize === "" ? null : Number(packSize),
          storageRequirement: storageReq.trim() || null,
          nominalLeadTimeDays: null,
          criticalityTier: criticality.trim() || null,
        });
      }
      setSuccess("Resource profile saved and audit event recorded.");
      await loadProfile(envelope.resourceId);
      onUpdated();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to save profile.");
    } finally {
      setSaving(false);
    }
  }

  async function handleAttest() {
    if (!envelope || !isAdmin) return;
    setSaving(true);
    setError("");
    setSuccess("");
    try {
      await attestResourceCapacity(envelope.resourceId, {
        verifiedCapacity: attestCap === "" ? null : Number(attestCap),
        ratedFlowCapacity: attestFlow === "" ? null : Number(attestFlow),
        remarks: attestRemarks.trim(),
      });
      setAttestRemarks("");
      setSuccess("Capacity attestation recorded.");
      await loadProfile(envelope.resourceId);
      onUpdated();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Attestation failed.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <section
      id="profiles-section"
      className="workspace-section workspace-anchor"
    >
      <div className="section-heading">
        <div>
          <h2>Resource profiles &amp; capacity attestation</h2>
        </div>
      </div>

      {!isAdmin && (
        <div className="p7-note">
          Read-only access. Only ADMIN accounts may modify resource profiles or
          attest physical capacity.
        </div>
      )}

      {error && <div className="p7-alert p7-alert-error">{error}</div>}
      {success && <div className="p7-alert p7-alert-ok">{success}</div>}

      {resources.length === 0 ? (
        <div className="p7-card">
          {demoResources.length === 0 ? (
            <div className="p7-empty" style={{ marginBottom: "12px" }}>
              No operationally eligible hospital resources registered yet.
            </div>
          ) : (
            <>
              <h3 style={{ marginBottom: "8px" }}>
                Registered resource profiles ({demoResources.length} · Read-only)
              </h3>
              <p className="p7-note" style={{ marginBottom: "10px" }}>
                Provenance: SYNTHETIC_EXPERIMENT (quarantined; excluded from genuine
                hospital operational summaries and decisions).
              </p>
              <div className="dashboard-table-wrapper">
                <table className="dashboard-table">
                  <thead>
                    <tr>
                      <th>Code</th>
                      <th>Name</th>
                      <th>Category</th>
                      <th>Department</th>
                      <th>Canonical unit</th>
                      <th>Operational eligibility</th>
                    </tr>
                  </thead>
                  <tbody>
                    {demoResources.map((r) => (
                      <tr key={r.id}>
                        <td><strong>{r.resourceCode}</strong></td>
                        <td>{r.resourceName.replace(/\s*\(Demo\)\s*$/i, "")}</td>
                        <td>{r.assetClass ?? "BED"}</td>
                        <td>{r.departmentName}</td>
                        <td>{r.unitOfMeasurement}</td>
                        <td>SYNTHETIC_EXPERIMENT · Quarantined (Read-only)</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </div>
      ) : (
      <div className="p7-card">
        <div className="p7-form-grid">
          <label className="p7-field">
            <span>Select active resource</span>
            <select
              value={selectedId ?? ""}
              onChange={(e) => setSelectedId(Number(e.target.value))}
            >
              {resources.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.resourceCode} — {r.resourceName} ({r.assetClass ?? "BED"} ·{" "}
                  {r.unitOfMeasurement})
                </option>
              ))}
            </select>
          </label>
          {envelope && (
            <div className="p7-field">
              <span>Canonical unit</span>
              <strong>
                {envelope.canonicalUnit}{" "}
                {envelope.unitLocked ? "(LOCKED — observations exist)" : "(editable)"}
              </strong>
            </div>
          )}
        </div>

        {envelope && envelope.assetClass === "BED" && (
          <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
            <label className="p7-field">
              <span>Bed subtype</span>
              <input
                value={bedSubtype}
                onChange={(e) => setBedSubtype(e.target.value)}
                disabled={!isAdmin}
                placeholder="UNSPECIFIED_PENDING_VERIFICATION"
              />
            </label>
            <label className="p7-field">
              <span>Care level (optional)</span>
              <input
                value={careLevel}
                onChange={(e) => setCareLevel(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
            <label className="p7-field">
              <span>Oxygen piped capable</span>
              <select
                value={pipedOxygen}
                onChange={(e) => setPipedOxygen(e.target.value)}
                disabled={!isAdmin}
              >
                <option value="">Unknown / not recorded</option>
                <option value="true">Yes</option>
                <option value="false">No</option>
              </select>
            </label>
            <label className="p7-field">
              <span>Ventilator-equipped count</span>
              <input
                type="number"
                min="0"
                value={ventilators}
                onChange={(e) => setVentilators(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
          </div>
        )}

        {envelope && envelope.assetClass === "OXYGEN" && (
          <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
            <label className="p7-field">
              <span>Oxygen asset type</span>
              <select
                value={oxyType}
                onChange={(e) => setOxyType(e.target.value as OxygenAssetType)}
                disabled={!isAdmin}
              >
                <option value="CYLINDER_POOL">CYLINDER_POOL</option>
                <option value="LMO_TANK">LMO_TANK</option>
                <option value="PSA_PLANT">PSA_PLANT</option>
                <option value="CONCENTRATOR_BANK">CONCENTRATOR_BANK</option>
                <option value="PIPELINE_SUPPLY">PIPELINE_SUPPLY</option>
              </select>
            </label>
            <label className="p7-field">
              <span>Cylinder size code (for CYLINDER_POOL)</span>
              <input
                value={cylinderSizeCode}
                onChange={(e) => setCylinderSizeCode(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
            <label className="p7-field">
              <span>Flow unit (for flow assets)</span>
              <select
                value={flowUnit}
                onChange={(e) => setFlowUnit(e.target.value)}
                disabled={!isAdmin}
              >
                <option value="">None (stock-bearing)</option>
                <option value="lpm">lpm</option>
                <option value="nm3_per_hour">nm3_per_hour</option>
              </select>
            </label>
            <label className="p7-field">
              <span>Supplier name</span>
              <input
                value={supplierName}
                onChange={(e) => setSupplierName(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
          </div>
        )}

        {envelope && envelope.assetClass === "MEDICINE" && (
          <div className="p7-form-grid" style={{ marginTop: "0.75rem" }}>
            <label className="p7-field">
              <span>Medicine code</span>
              <input
                value={medicineCode}
                onChange={(e) => setMedicineCode(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
            <label className="p7-field">
              <span>Generic name</span>
              <input
                value={genericName}
                onChange={(e) => setGenericName(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
            <label className="p7-field">
              <span>Strength</span>
              <input
                value={strength}
                onChange={(e) => setStrength(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
            <label className="p7-field">
              <span>Formulation</span>
              <input
                value={formulation}
                onChange={(e) => setFormulation(e.target.value)}
                disabled={!isAdmin}
              />
            </label>
          </div>
        )}

        {isAdmin && envelope && (
          <>
            <div className="p7-actions">
              <button
                type="button"
                className="p7-btn-primary"
                onClick={() => void handleSaveProfile()}
                disabled={saving}
              >
                {saving ? "Saving..." : "Save profile"}
              </button>
            </div>

            <hr style={{ margin: "1rem 0", borderColor: "#e6ecf2" }} />
            <div className="p7-form-grid">
              <label className="p7-field">
                <span>
                  Verified capacity ({envelope.canonicalUnit}) — ADMIN attestation
                </span>
                <input
                  type="number"
                  min="0"
                  step="any"
                  value={attestCap}
                  onChange={(e) => setAttestCap(e.target.value)}
                  placeholder="Leave blank if unverified"
                />
              </label>
              {envelope.assetClass === "OXYGEN" && (
                <label className="p7-field">
                  <span>Rated flow capacity (flow assets)</span>
                  <input
                    type="number"
                    min="0"
                    step="any"
                    value={attestFlow}
                    onChange={(e) => setAttestFlow(e.target.value)}
                  />
                </label>
              )}
              <label className="p7-field">
                <span>Attestation supporting remarks (required)</span>
                <input
                  value={attestRemarks}
                  onChange={(e) => setAttestRemarks(e.target.value)}
                  placeholder="Document source register / engineering check"
                />
              </label>
            </div>
            <div className="p7-actions">
              <button
                type="button"
                className="p7-btn-secondary"
                onClick={() => void handleAttest()}
                disabled={saving || !attestRemarks.trim()}
              >
                Attest verified capacity
              </button>
            </div>
          </>
        )}
      </div>
      )}
    </section>
  );
}
