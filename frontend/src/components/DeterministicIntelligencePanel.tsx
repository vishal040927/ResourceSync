import { useCallback, useEffect, useState } from "react";
import { useAuth } from "../context/useAuth";
import { getActiveResources } from "../api/resourceApi";
import { getAllResourceReadiness } from "../api/phase7Api";
import type { ResourceReadinessSummary } from "../types/phase7";
import type { Resource } from "../types/resource";
import {
  createDependency,
  decideAllocationRecommendation,
  decideRedistribution,
  generateAllocationRecommendations,
  getAllAssetDqIntelligence,
  getAllBottlenecks,
  getAllDependencies,
  getAllocationRecommendations,
  getCrisisWindows,
  getDemonstrationIntelligence,
  getRecentSimulations,
  getRedistributions,
  getUtilizationDashboard,
  proposeRedistribution,
  runRecoverySimulation,
  verifyDependencyRatio,
} from "../api/phase8Api";
import type {
  CrisisWindowResult,
  DemonstrationIntelligenceResponse,
  DependencyEvaluationResult,
  DependencyResponse,
  RecommendationResponse,
  RecoveryScenarioType,
  RedistributionResponse,
  ResourceDqIntelligence,
  SavedSimulationResponse,
  SimulationResult,
  UtilizationDashboardResponse,
} from "../types/phase8";
import {
  filterEligibleOperationalResources,
  formatFreshnessLabel,
} from "../utils/operationalFilter";
import "./DeterministicIntelligencePanel.css";

type TabId =
  | "utilization"
  | "bottlenecks"
  | "recovery"
  | "crisis"
  | "redistribution"
  | "recommendations"
  | "dq";

interface Props {
  refreshSignal?: number;
}

function statusBadgeClass(status: string): string {
  const s = status.toUpperCase();
  if (s === "QUARANTINED" || s === "CRITICAL" || s === "UNACHIEVABLE" || s === "REJECTED") {
    return "p8-badge p8-badge-red";
  }
  if (s === "HIGH" || s === "STALE_DATA" || s === "NOT_APPROVED" || s === "OUTLIERS_DETECTED" || s === "CONSTRAINED") {
    return "p8-badge p8-badge-amber";
  }
  if (s === "VALID_DATA" || s === "RECOVERED" || s === "ALREADY_ABOVE_TARGET" || s === "APPROVED" || s === "NONE" || s === "NO_OUTLIERS") {
    return "p8-badge p8-badge-green";
  }
  return "p8-badge p8-badge-muted";
}

function SimulationSparkline({ result }: { result: SimulationResult }) {
  if (!result.series || result.series.length < 2) return null;
  const values = result.series.map((p) => p.value);
  const target = result.safetyTargetQuantity ?? 0;
  const maxVal = Math.max(...values, target, 1);
  const w = 520;
  const h = 110;
  const pad = 12;
  const points = result.series
    .map((p, i) => {
      const x = pad + (i / (result.series.length - 1)) * (w - pad * 2);
      const y = h - pad - (p.value / maxVal) * (h - pad * 2);
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(" ");
  const targetY = h - pad - (target / maxVal) * (h - pad * 2);

  return (
    <div className="p8-chart-wrap" aria-label="Deterministic trajectory preview">
      <svg viewBox={`0 0 ${w} ${h}`} className="p8-sparkline" role="img">
        <line
          x1={pad}
          y1={targetY}
          x2={w - pad}
          y2={targetY}
          stroke="#b91c1c"
          strokeDasharray="4 4"
          strokeWidth="1.5"
        />
        <polyline
          fill="none"
          stroke="#0f766e"
          strokeWidth="2.5"
          points={points}
        />
      </svg>
      <div className="p8-chart-legend">
        <span><span className="p8-dot-teal" /> Projected quantity ({result.unitOfMeasurement})</span>
        <span><span className="p8-dot-red" /> Safety target ({target} {result.unitOfMeasurement})</span>
        <span>Basis: <strong>{result.dataBasis}</strong></span>
      </div>
    </div>
  );
}

export default function DeterministicIntelligencePanel({ refreshSignal = 0 }: Props) {
  const { user } = useAuth();
  const isAdmin = user?.role === "ADMIN";
  const canManage = user?.role === "ADMIN" || user?.role === "MANAGER";

  const [activeTab, setActiveTab] = useState<TabId>("utilization");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const [resources, setResources] = useState<Resource[]>([]);
  const [readiness, setReadiness] = useState<ResourceReadinessSummary[]>([]);
  const [lastRefreshedAt, setLastRefreshedAt] = useState<string | null>(null);
  const [utilization, setUtilization] = useState<UtilizationDashboardResponse | null>(null);
  const [dependencies, setDependencies] = useState<DependencyResponse[]>([]);
  const [bottlenecks, setBottlenecks] = useState<DependencyEvaluationResult[]>([]);
  const [simulations, setSimulations] = useState<SavedSimulationResponse[]>([]);
  const [latestSim, setLatestSim] = useState<SimulationResult | null>(null);
  const [crisisWindows, setCrisisWindows] = useState<CrisisWindowResult[]>([]);
  const [redistributions, setRedistributions] = useState<RedistributionResponse[]>([]);
  const [recommendations, setRecommendations] = useState<RecommendationResponse[]>([]);
  const [dqItems, setDqItems] = useState<ResourceDqIntelligence[]>([]);
  const [demoIntel, setDemoIntel] = useState<DemonstrationIntelligenceResponse | null>(null);

  // Dependency form state
  const [depSourceId, setDepSourceId] = useState("");
  const [depRequiredId, setDepRequiredId] = useState("");
  const [depType, setDepType] = useState("OXYGEN_SUPPLY");
  const [verifyRatioId, setVerifyRatioId] = useState<number | null>(null);
  const [verifyRatioValue, setVerifyRatioValue] = useState("");
  const [verifyRatioBasis, setVerifyRatioBasis] = useState("");

  // Simulation form state
  const [simResourceId, setSimResourceId] = useState("");
  const [simScenario, setSimScenario] = useState<RecoveryScenarioType>("NORMAL_REPLENISHMENT");
  const [simHorizon, setSimHorizon] = useState("14");
  const [simHypothetical, setSimHypothetical] = useState(false);
  const [simOpening, setSimOpening] = useState("");
  const [simConsumption, setSimConsumption] = useState("");
  const [simReplenishment, setSimReplenishment] = useState("");
  const [simDelay, setSimDelay] = useState("0");
  const [simTarget, setSimTarget] = useState("");
  const [simTotalCap, setSimTotalCap] = useState("");
  const [simUnavail, setSimUnavail] = useState("0");
  const [simAdmissions, setSimAdmissions] = useState("");
  const [simDischarges, setSimDischarges] = useState("");

  // Redistribution form state
  const [redSrcId, setRedSrcId] = useState("");
  const [redDstId, setRedDstId] = useState("");
  const [redQty, setRedQty] = useState("");
  const [redStaffing, setRedStaffing] = useState("UNVERIFIED_REQUIRED");
  const [redEquipment, setRedEquipment] = useState("UNVERIFIED_REQUIRED");
  const [redRationale, setRedRationale] = useState("");
  const [decisionRemarks, setDecisionRemarks] = useState<Record<string, string>>({});

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [resList, util, deps, bns, sims, cws, reds, recs, dq, readyList, demo] = await Promise.all([
        getActiveResources(),
        getUtilizationDashboard(),
        getAllDependencies(),
        getAllBottlenecks(),
        getRecentSimulations(),
        getCrisisWindows(),
        getRedistributions(),
        getAllocationRecommendations(),
        getAllAssetDqIntelligence(),
        getAllResourceReadiness().catch(() => []),
        getDemonstrationIntelligence().catch(() => null),
      ]);
      const eligibleResources = filterEligibleOperationalResources(resList);
      const eligibleIds = new Set(eligibleResources.map((r) => r.id));
      setResources(eligibleResources);
      setDemoIntel(demo);
      setReadiness(readyList.filter((r) => eligibleIds.has(r.resourceId)));
      setLastRefreshedAt(new Date().toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit" }));
      setUtilization(
        util
          ? {
              ...util,
              resources: util.resources.filter(
                (r) => eligibleIds.has(r.resourceId) && r.dataStatus !== "QUARANTINED",
              ),
            }
          : null,
      );
      setDependencies(deps);
      setBottlenecks(
        bns.filter((b) => b.dataStatus !== "QUARANTINED"),
      );
      setSimulations(
        sims.filter((s) => eligibleIds.has(s.resourceId) && s.dataStatus !== "QUARANTINED"),
      );
      setCrisisWindows(
        cws.filter((c) => eligibleIds.has(c.resourceId) && c.dataStatus !== "QUARANTINED"),
      );
      setRedistributions(reds);
      setRecommendations(
        recs.filter((r) => eligibleIds.has(r.resourceId)),
      );
      setDqItems(
        dq.filter((d) => eligibleIds.has(d.resourceId) && !d.quarantined),
      );
      if (eligibleResources.length > 0) {
        setSimResourceId((prev) => prev || String(eligibleResources[0].id));
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Failed to load deterministic intelligence.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      if (active) {
        void loadAll();
      }
    }, 0);
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [loadAll, refreshSignal]);

  const selectedSimResource = resources.find((r) => String(r.id) === simResourceId);

  async function handleCreateDependency(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setNotice("");
    try {
      await createDependency({
        sourceResourceId: Number(depSourceId),
        requiredResourceId: Number(depRequiredId),
        dependencyType: depType,
        requiredPerSourceUnit: null,
        ratioUnitDescription: null,
        ratioBasisNote: null,
      });
      setNotice("Dependency registered (ratio remains unverified until clinical attestation).");
      setDepSourceId("");
      setDepRequiredId("");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not create dependency.");
    }
  }

  async function handleVerifyRatio(depId: number) {
    setError("");
    setNotice("");
    try {
      await verifyDependencyRatio(depId, {
        requiredPerSourceUnit: Number(verifyRatioValue),
        ratioUnitDescription: "Clinically verified dependency ratio",
        ratioBasisNote: verifyRatioBasis,
      });
      setNotice("Dependency ratio clinically verified and audited.");
      setVerifyRatioId(null);
      setVerifyRatioValue("");
      setVerifyRatioBasis("");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not verify dependency ratio.");
    }
  }

  async function handleRunSimulation(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setNotice("");
    try {
      const res = await runRecoverySimulation({
        resourceId: Number(simResourceId),
        scenarioType: simScenario,
        scenarioLabel: `${simScenario} (${simHypothetical ? "What-If" : "Baseline"})`,
        horizonDays: Number(simHorizon),
        openingQuantity: simOpening ? Number(simOpening) : null,
        dailyConsumption: simConsumption ? Number(simConsumption) : null,
        dailyReplenishment: simReplenishment ? Number(simReplenishment) : null,
        replenishmentDelayDays: simDelay ? Number(simDelay) : 0,
        safetyTargetQuantity: simTarget ? Number(simTarget) : null,
        totalCapacity: simTotalCap ? Number(simTotalCap) : null,
        unavailableBeds: simUnavail ? Number(simUnavail) : null,
        dailyAdmissions: simAdmissions ? Number(simAdmissions) : null,
        dailyDischarges: simDischarges ? Number(simDischarges) : null,
        hypotheticalOverride: simHypothetical,
      });
      setLatestSim(res);
      setNotice(`Simulation saved (#${res.simulationId ?? "—"}) — status: ${res.recoveryStatus}.`);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not run recovery simulation.");
    }
  }

  async function handleProposeRedistribution(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    setNotice("");
    try {
      await proposeRedistribution({
        sourceResourceId: Number(redSrcId),
        destinationResourceId: Number(redDstId),
        proposedQuantity: Number(redQty),
        staffingConstraintStatus: redStaffing,
        equipmentConstraintStatus: redEquipment,
        rationale: redRationale,
      });
      setNotice("Intra-hospital redistribution proposal saved as PENDING_APPROVAL.");
      setRedQty("");
      setRedRationale("");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not propose redistribution.");
    }
  }

  async function handleDecideRedistribution(id: number, action: "approve" | "reject") {
    const remarks = (decisionRemarks[`red-${id}`] || "").trim();
    if (!remarks) {
      setError("Decision remarks are required.");
      return;
    }
    setError("");
    setNotice("");
    try {
      await decideRedistribution(id, action, remarks);
      setNotice(`Redistribution #${id} ${action === "approve" ? "APPROVED" : "REJECTED"} (advisory only; no stock auto-transferred).`);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Redistribution decision failed.");
    }
  }

  async function handleGenerateRecs() {
    setError("");
    setNotice("");
    try {
      const created = await generateAllocationRecommendations();
      setNotice(`Generated ${created.length} new explainable PENDING_APPROVAL recommendation(s).`);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not generate recommendations.");
    }
  }

  async function handleDecideRec(id: number, action: "approve" | "reject" | "dismiss") {
    const remarks = (decisionRemarks[`rec-${id}`] || "").trim();
    if (!remarks) {
      setError("Decision remarks are required.");
      return;
    }
    setError("");
    setNotice("");
    try {
      await decideAllocationRecommendation(id, action, remarks);
      setNotice(`Recommendation #${id} marked ${action.toUpperCase()}.`);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Recommendation decision failed.");
    }
  }

  return (
    <section
      id="intelligence-section"
      className="workspace-section workspace-anchor p8-section"
      aria-labelledby="p8-heading"
    >
      <div className="section-heading">
        <div>
          <h2 id="p8-heading">Operational intelligence &amp; decision support</h2>
          <p>
            Automatically evaluates eligible hospital observations, capacity
            utilization, resource dependencies, shortage risk windows,
            intra-hospital alternatives, and human-approved recommendations.
          </p>
        </div>
        <div className="p8-refresh-meta">
          {lastRefreshedAt && (
            <span className="p8-sub">Last refreshed: {lastRefreshedAt}</span>
          )}
          <button
            type="button"
            className="csv-btn csv-btn-secondary"
            onClick={() => void loadAll()}
            disabled={loading}
          >
            {loading ? "Refreshing..." : "Refresh"}
          </button>
        </div>
      </div>

      {error && <div className="csv-alert csv-alert-error" role="alert">{error}</div>}
      {notice && <div className="csv-alert csv-alert-success" role="status">{notice}</div>}

      {/* Automatic Resource-Specific Intelligence Report Cards */}
      <div className="p8-panel p8-mb" aria-label="Resource intelligence report cards">
        <div className="p8-row-between p8-mb">
          <div>
            <h3 style={{ margin: 0, fontSize: "1rem" }}>Resource intelligence reports</h3>
            <p className="p8-hint" style={{ margin: "4px 0 0" }}>
              Automatically generated from verified observations across Beds, Oxygen, and Medicines.
            </p>
          </div>
        </div>
        {resources.length === 0 && demoIntel?.available ? (
          <>
            <div className="p8-report-grid">
              {demoIntel.resources.map((d) => (
                <article key={d.resourceId} className="p8-report-card">
                  <div className="p8-row-between">
                    <div>
                      <strong>{d.resourceName}</strong>
                      <div className="p8-sub">
                        {d.resourceCode} · {d.assetClass === "OXYGEN" ? "Oxygen" : d.assetClass === "MEDICINE" ? "Medicines" : "Beds"} · {d.departmentCode}
                      </div>
                    </div>
                    <span className={statusBadgeClass(d.riskLevel)}>{d.riskLevel}</span>
                  </div>
                  <dl className="p8-report-metrics">
                    <div>
                      <dt>Latest observation</dt>
                      <dd>{d.latestDate}</dd>
                    </div>
                    <div>
                      <dt>{d.assetClass === "BED" ? "Availability / occupancy" : "Closing stock"}</dt>
                      <dd>
                        {d.assetClass === "BED"
                          ? `${d.latestAvailableOrClosing} avail (${d.occupancyPercent}% occupied)`
                          : `${d.latestAvailableOrClosing} ${d.unitOfMeasurement}`}
                      </dd>
                    </div>
                    <div>
                      <dt>{d.assetClass === "BED" ? "7-day avg occupied" : "7-day avg burn"}</dt>
                      <dd>
                        {d.recent7DayAvg !== null
                          ? `${d.recent7DayAvg} ${d.unitOfMeasurement}`
                          : "—"}
                      </dd>
                    </div>
                    <div>
                      <dt>{d.assetClass === "BED" ? "Threshold breach days" : "Days of cover"}</dt>
                      <dd>
                        {d.assetClass === "BED"
                          ? `${d.stockoutOrThresholdDays ?? 0} day(s) (${d.earliestDate} to ${d.latestDate})`
                          : d.estimatedDaysOfCover !== null
                            ? `${d.estimatedDaysOfCover} day(s)`
                            : "—"}
                      </dd>
                    </div>
                  </dl>
                </article>
              ))}
            </div>
          </>
        ) : resources.length === 0 ? (
          <div className="csv-empty-inline">
            No forecast is currently available — register eligible operational resources and approve daily observations to generate Bed, Oxygen, and Medicine intelligence reports.
          </div>
        ) : (
          <div className="p8-report-grid">
            {resources.map((res) => {
              const u = utilization?.resources.find((x) => x.resourceId === res.id);
              const c = crisisWindows.find((x) => x.resourceId === res.id);
              const d = dqItems.find((x) => x.resourceId === res.id);
              const rd = readiness.find((x) => x.resourceId === res.id);
              const bn = bottlenecks.find((x) => x.sourceResourceId === res.id);
              const rec = recommendations.find((x) => x.resourceId === res.id && x.approvalStatus === "PENDING_APPROVAL");
              const altCount = redistributions.filter(
                (x) => (x.sourceResourceId === res.id || x.destinationResourceId === res.id) && x.approvalStatus === "PENDING_APPROVAL",
              ).length;

              const approvedCount = rd?.approvedObservationCount ?? d?.approvedObservations ?? 0;
              const minDays = rd?.minimumHistoryDays ?? 90;
              const forecastStatusText =
                approvedCount === 0
                  ? "No forecast is currently available for this resource."
                  : approvedCount < minDays
                    ? "More validated observations are needed to generate a reliable forecast."
                    : "Currently monitoring-only — deterministic analytics active; no operational forecast artifact is enabled.";

              const assetLabel =
                res.assetClass === "OXYGEN"
                  ? "Oxygen"
                  : res.assetClass === "MEDICINE"
                    ? "Medicines"
                    : "Beds";

              return (
                <article key={res.id} className="p8-report-card">
                  <div className="p8-row-between">
                    <div>
                      <span className="p8-badge p8-badge-muted">{assetLabel}</span>
                      <h4 style={{ margin: "6px 0 2px" }}>{res.resourceName}</h4>
                      <div className="p8-sub">{res.resourceCode} · {res.departmentName}</div>
                    </div>
                    <span className={statusBadgeClass(c?.riskLevel ?? u?.dataStatus ?? "INSUFFICIENT_DATA")}>
                      {c?.riskLevel ?? u?.dataStatus ?? "Awaiting data"}
                    </span>
                  </div>

                  <dl className="p8-report-metrics">
                    <div>
                      <dt>Latest observation</dt>
                      <dd>{u?.latestObservationDate ?? "None"}</dd>
                    </div>
                    <div>
                      <dt>Availability / utilization</dt>
                      <dd>
                        {u?.occupancyPercent !== null && u?.occupancyPercent !== undefined
                          ? `${u.occupancyPercent}% occupied`
                          : u?.latestClosingStock !== null && u?.latestClosingStock !== undefined
                            ? `${u.latestClosingStock} ${res.unitOfMeasurement}`
                            : u?.avgDailyFlowRate !== null && u?.avgDailyFlowRate !== undefined
                              ? `${u.avgDailyFlowRate} ${u.unitOfMeasurement}`
                              : "—"}
                      </dd>
                    </div>
                    <div>
                      <dt>Expected demand / burn</dt>
                      <dd>
                        {c?.averageDailyBurnRate !== null && c?.averageDailyBurnRate !== undefined
                          ? `${c.averageDailyBurnRate} ${res.unitOfMeasurement}/day`
                          : "—"}
                      </dd>
                    </div>
                    <div>
                      <dt>Risk window</dt>
                      <dd>
                        {c?.daysRemaining !== null && c?.daysRemaining !== undefined
                          ? `${c.daysRemaining} day(s)`
                          : "—"}
                      </dd>
                    </div>
                    <div>
                      <dt>Data coverage &amp; quality</dt>
                      <dd>
                        {approvedCount} approved · {d?.seriesCompleteness.completenessPercent !== null && d?.seriesCompleteness.completenessPercent !== undefined ? `${d.seriesCompleteness.completenessPercent}%` : "—"} · DQ {d?.meanQualityScore ?? "—"}
                      </dd>
                    </div>
                    <div>
                      <dt>Bottlenecks / alternatives</dt>
                      <dd>
                        {bn ? `${bn.bottleneckSeverity}${bn.limitingResourceCode ? ` (${bn.limitingResourceCode})` : ""}` : "None"} · {altCount} pending
                      </dd>
                    </div>
                  </dl>

                  {rec && (
                    <div className="p8-sub" style={{ marginTop: "8px", color: "#0f766e", fontWeight: 600 }}>
                      Recommended action: {rec.suggestedAction}
                    </div>
                  )}
                  <div className="p8-sub" style={{ marginTop: "8px" }}>
                    {forecastStatusText}
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </div>

      <div className="p8-tabs" role="tablist" aria-label="Deterministic intelligence modules">
        {(
          [
            ["utilization", "Utilization"],
            ["bottlenecks", "Bottlenecks"],
            ["recovery", "Recovery outlook"],
            ["crisis", "Risk window"],
            ["redistribution", "Alternatives"],
            ["recommendations", "Recommendations"],
            ["dq", "Data quality"],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={activeTab === id}
            className={`p8-tab ${activeTab === id ? "p8-tab-active" : ""}`}
            onClick={() => setActiveTab(id)}
          >
            {label}
          </button>
        ))}
      </div>

      {activeTab === "utilization" && (
        <div className="p8-panel">
          <p className="p8-hint">
            Calculated automatically from approved, verified operational
            observations.
          </p>
          {(!utilization || utilization.resources.length === 0) && demoIntel?.available ? (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Class / Type</th>
                    <th>Observations</th>
                    <th>Primary Metric</th>
                    <th>Unit</th>
                    <th>7d vs Prior 7d</th>
                    <th>Calculation Note</th>
                  </tr>
                </thead>
                <tbody>
                  {demoIntel.resources.map((r) => (
                    <tr key={r.resourceId}>
                      <td>
                        <strong>{r.resourceCode}</strong>
                        <div className="p8-sub">{r.departmentCode} · {r.resourceName}</div>
                      </td>
                      <td>{r.assetClass} · {r.subtypeOrType}</td>
                      <td>{r.observationCount} ({r.completenessPercent}%)</td>
                      <td>
                        {r.occupancyPercent !== null
                          ? `${r.occupancyPercent}% occupied (${r.latestAvailableOrClosing} avail)`
                          : `${r.recent7DayAvg ?? "—"} /day · Close ${r.latestAvailableOrClosing}`}
                      </td>
                      <td>{r.unitOfMeasurement}</td>
                      <td>{r.deltaPercent !== null ? `${r.deltaPercent > 0 ? "+" : ""}${r.deltaPercent}%` : "—"}</td>
                      <td className="p8-explain">{r.deterministicNote}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : !utilization || utilization.resources.length === 0 ? (
            <div className="csv-empty-inline">
              No eligible operational resources with verified observations yet.
            </div>
          ) : (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Class / Type</th>
                    <th>Status</th>
                    <th>Primary Metric</th>
                    <th>Unit</th>
                    <th>7d vs Prior 7d</th>
                    <th>Explanation</th>
                  </tr>
                </thead>
                <tbody>
                  {utilization.resources.map((r) => (
                    <tr key={r.resourceId}>
                      <td>
                        <strong>{r.resourceCode}</strong>
                        <div className="p8-sub">{r.departmentCode} · {r.resourceName}</div>
                      </td>
                      <td>{r.assetClass}{r.assetSubtypeOrType ? ` · ${r.assetSubtypeOrType}` : ""}</td>
                      <td><span className={statusBadgeClass(r.dataStatus)}>{r.dataStatus}</span></td>
                      <td>
                        {r.occupancyPercent !== null ? `${r.occupancyPercent}% occ` : ""}
                        {r.avgDailyConsumptionOrIssue !== null ? `${r.avgDailyConsumptionOrIssue}/d avg` : ""}
                        {r.avgDailyFlowRate !== null ? `${r.avgDailyFlowRate} avg flow` : ""}
                        {r.occupancyPercent === null && r.avgDailyConsumptionOrIssue === null && r.avgDailyFlowRate === null ? "—" : ""}
                      </td>
                      <td>{r.unitOfMeasurement}</td>
                      <td>
                        {r.historicalDeltaPercent !== null ? `${r.historicalDeltaPercent > 0 ? "+" : ""}${r.historicalDeltaPercent}%` : "—"}
                      </td>
                      <td className="p8-explain">{r.statusExplanation}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {activeTab === "bottlenecks" && (
        <div className="p8-panel">
          <p className="p8-hint">
            Cross-resource bottlenecks never invent clinical ratios or oxygen-to-patient conversions.
            Unverified ratios always report <strong>INSUFFICIENT_DATA</strong>.
          </p>
          {bottlenecks.length === 0 ? (
            <div className="csv-empty-inline">
              {demoIntel?.available
                ? demoIntel.bottleneckNote
                : "No active resource dependencies configured yet."}
            </div>
          ) : (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Dependency</th>
                    <th>Type</th>
                    <th>Ratio</th>
                    <th>Data Status</th>
                    <th>Severity</th>
                    <th>Supportable</th>
                    <th>Explanation &amp; Assumptions</th>
                    {canManage && <th>Action</th>}
                  </tr>
                </thead>
                <tbody>
                  {bottlenecks.map((b) => (
                    <tr key={b.dependencyId}>
                      <td><strong>{b.sourceResourceCode}</strong> → {b.requiredResourceCode}</td>
                      <td>{b.dependencyType}</td>
                      <td>
                        {b.requiredPerSourceUnit !== null
                          ? `${b.requiredPerSourceUnit} (${b.ratioClinicallyVerified ? "verified" : "unverified"})`
                          : "Unconfigured"}
                      </td>
                      <td><span className={statusBadgeClass(b.dataStatus)}>{b.dataStatus}</span></td>
                      <td><span className={statusBadgeClass(b.bottleneckSeverity)}>{b.bottleneckSeverity}</span></td>
                      <td>{b.supportableSourceUnits !== null ? `${b.supportableSourceUnits} ${b.sourceUnit}` : "—"}</td>
                      <td className="p8-explain">
                        {b.explanation}
                        <div className="p8-sub">{b.evidence}</div>
                      </td>
                      {canManage && (
                        <td>
                          <button
                            type="button"
                            className="csv-btn csv-btn-secondary csv-btn-sm"
                            onClick={() => setVerifyRatioId(b.dependencyId)}
                          >
                            Verify ratio
                          </button>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {canManage && verifyRatioId !== null && (
            <div className="p8-form-box">
              <h4>Clinically verify ratio for dependency #{verifyRatioId}</h4>
              <div className="p8-form-grid">
                <input
                  type="number"
                  step="any"
                  min="0.0001"
                  placeholder="Required per source unit"
                  value={verifyRatioValue}
                  onChange={(e) => setVerifyRatioValue(e.target.value)}
                />
                <input
                  type="text"
                  placeholder="Clinical / operational basis note"
                  value={verifyRatioBasis}
                  onChange={(e) => setVerifyRatioBasis(e.target.value)}
                />
                <button
                  type="button"
                  className="csv-btn csv-btn-primary"
                  onClick={() => void handleVerifyRatio(verifyRatioId)}
                >
                  Save verified ratio
                </button>
                <button
                  type="button"
                  className="csv-btn csv-btn-secondary"
                  onClick={() => setVerifyRatioId(null)}
                >
                  Cancel
                </button>
              </div>
            </div>
          )}

          {isAdmin && (
            <form className="p8-form-box" onSubmit={handleCreateDependency}>
              <h4>Configure dependency (ADMIN only)</h4>
              <div className="p8-form-grid">
                <select value={depSourceId} onChange={(e) => setDepSourceId(e.target.value)} required>
                  <option value="">Source resource...</option>
                  {resources.map((r) => (
                    <option key={r.id} value={r.id}>{r.resourceCode} ({r.unitOfMeasurement})</option>
                  ))}
                </select>
                <select value={depRequiredId} onChange={(e) => setDepRequiredId(e.target.value)} required>
                  <option value="">Required resource...</option>
                  {resources.map((r) => (
                    <option key={r.id} value={r.id}>{r.resourceCode} ({r.unitOfMeasurement})</option>
                  ))}
                </select>
                <select value={depType} onChange={(e) => setDepType(e.target.value)}>
                  <option value="OXYGEN_SUPPLY">OXYGEN_SUPPLY</option>
                  <option value="STAFFING">STAFFING</option>
                  <option value="EQUIPMENT">EQUIPMENT</option>
                  <option value="MEDICINE_PROTOCOL">MEDICINE_PROTOCOL</option>
                  <option value="OTHER">OTHER</option>
                </select>
                <button type="submit" className="csv-btn csv-btn-primary">Add dependency</button>
              </div>
            </form>
          )}
          <div className="p8-sub">Total configured dependencies: {dependencies.length}</div>
        </div>
      )}

      {activeTab === "recovery" && (
        <div className="p8-panel">
          <p className="p8-hint">
            Recovery outlook is computed from verified operational balances and
            approved flow rates. Optional what-if checks below never alter live
            hospital records.
          </p>
          {simulations.length === 0 && demoIntel?.available ? (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Latest Balance / Availability</th>
                    <th>Safety Target</th>
                    <th>7-Day Avg Rate</th>
                    <th>Estimated Days of Cover</th>
                    <th>Outlook Note</th>
                  </tr>
                </thead>
                <tbody>
                  {demoIntel.resources.map((d) => (
                    <tr key={d.resourceId}>
                      <td><strong>{d.resourceCode}</strong><div className="p8-sub">{d.unitOfMeasurement}</div></td>
                      <td>{d.latestAvailableOrClosing} {d.unitOfMeasurement}</td>
                      <td>{d.safetyTargetQuantity !== null ? `${d.safetyTargetQuantity} ${d.unitOfMeasurement}` : "—"}</td>
                      <td>{d.recent7DayAvg ?? "—"} {d.unitOfMeasurement}/day</td>
                      <td>{d.estimatedDaysOfCover !== null ? `${d.estimatedDaysOfCover} day(s)` : "N/A (capacity-based)"}</td>
                      <td className="p8-explain">{d.deterministicNote}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : simulations.length === 0 ? (
            <div className="csv-empty-inline">
              No recovery projections recorded yet for eligible operational
              resources.
            </div>
          ) : null}
          {resources.length > 0 && (
          <details className="p8-form-box">
            <summary style={{ cursor: "pointer", fontWeight: 700 }}>
              Optional what-if recovery check
            </summary>
          <form onSubmit={handleRunSimulation} style={{ marginTop: "12px" }}>
            <div className="p8-form-grid">
              <label>
                Resource
                <select value={simResourceId} onChange={(e) => setSimResourceId(e.target.value)} required>
                  {resources.map((r) => (
                    <option key={r.id} value={r.id}>{r.resourceCode} ({r.assetClass} · {r.unitOfMeasurement})</option>
                  ))}
                </select>
              </label>
              <label>
                Scenario
                <select value={simScenario} onChange={(e) => setSimScenario(e.target.value as RecoveryScenarioType)}>
                  <option value="NORMAL_REPLENISHMENT">NORMAL_REPLENISHMENT</option>
                  <option value="INCREASED_REPLENISHMENT">INCREASED_REPLENISHMENT</option>
                  <option value="INCREASED_CONSUMPTION">INCREASED_CONSUMPTION</option>
                  <option value="DELAYED_REPLENISHMENT">DELAYED_REPLENISHMENT</option>
                  <option value="ZERO_REPLENISHMENT">ZERO_REPLENISHMENT</option>
                  <option value="CUSTOM">CUSTOM</option>
                </select>
              </label>
              <label>
                Horizon (days)
                <input type="number" min="1" max="365" value={simHorizon} onChange={(e) => setSimHorizon(e.target.value)} />
              </label>
              <label className="p8-check-label">
                <input
                  type="checkbox"
                  checked={simHypothetical}
                  onChange={(e) => setSimHypothetical(e.target.checked)}
                />
                Hypothetical what-if inputs (scenario simulation only)
              </label>
            </div>

            {simHypothetical && selectedSimResource?.assetClass !== "BED" && (
              <div className="p8-form-grid p8-mt">
                <input type="number" step="any" min="0" placeholder="Opening stock" value={simOpening} onChange={(e) => setSimOpening(e.target.value)} required />
                <input type="number" step="any" min="0" placeholder="Daily consumption" value={simConsumption} onChange={(e) => setSimConsumption(e.target.value)} required />
                <input type="number" step="any" min="0" placeholder="Daily replenishment" value={simReplenishment} onChange={(e) => setSimReplenishment(e.target.value)} required />
                <input type="number" min="0" placeholder="Delay days" value={simDelay} onChange={(e) => setSimDelay(e.target.value)} />
                <input type="number" step="any" min="0" placeholder="Safety target" value={simTarget} onChange={(e) => setSimTarget(e.target.value)} required />
              </div>
            )}

            {simHypothetical && selectedSimResource?.assetClass === "BED" && (
              <div className="p8-form-grid p8-mt">
                <input type="number" step="any" min="1" placeholder="Total capacity" value={simTotalCap} onChange={(e) => setSimTotalCap(e.target.value)} required />
                <input type="number" step="any" min="0" placeholder="Unavailable beds" value={simUnavail} onChange={(e) => setSimUnavail(e.target.value)} />
                <input type="number" step="any" min="0" placeholder="Opening occupied" value={simOpening} onChange={(e) => setSimOpening(e.target.value)} required />
                <input type="number" step="any" min="0" placeholder="Daily admissions" value={simAdmissions} onChange={(e) => setSimAdmissions(e.target.value)} required />
                <input type="number" step="any" min="0" placeholder="Daily discharges" value={simDischarges} onChange={(e) => setSimDischarges(e.target.value)} required />
                <input type="number" step="any" min="0" placeholder="Target available beds" value={simTarget} onChange={(e) => setSimTarget(e.target.value)} required />
              </div>
            )}

            <div className="p8-mt">
              <button type="submit" className="csv-btn csv-btn-primary">Run recovery check</button>
            </div>
          </form>
          </details>
          )}

          {latestSim && (
            <div className="p8-result-card">
              <div className="p8-row-between">
                <strong>{latestSim.scenarioLabel} — {latestSim.resourceCode}</strong>
                <span className={statusBadgeClass(latestSim.recoveryStatus)}>{latestSim.recoveryStatus}</span>
              </div>
              <p>{latestSim.explanation}</p>
              <SimulationSparkline result={latestSim} />
            </div>
          )}

          {simulations.length > 0 && (
            <div className="dashboard-table-wrapper p8-mt">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Resource</th>
                    <th>Scenario</th>
                    <th>Status</th>
                    <th>Recovery Day</th>
                    <th>Data Basis</th>
                  </tr>
                </thead>
                <tbody>
                  {simulations.slice(0, 15).map((s) => (
                    <tr key={s.id}>
                      <td>#{s.id}</td>
                      <td>{s.resourceCode}</td>
                      <td>{s.scenarioLabel}</td>
                      <td><span className={statusBadgeClass(s.recoveryStatus)}>{s.recoveryStatus}</span></td>
                      <td>{s.recoveryDay ?? "—"}</td>
                      <td>{s.dataBasis}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {activeTab === "crisis" && (
        <div className="p8-panel">
          <p className="p8-hint">
            Calculated from recent verified consumption or availability trends
            and configured supplier lead times.
          </p>
          {(crisisWindows.length === 0 && demoIntel?.available) ? (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Calculation Method</th>
                    <th>Risk Level</th>
                    <th>Days of Cover</th>
                    <th>Threshold / Stockout Days</th>
                    <th>Unmet Demand</th>
                    <th>Explanation</th>
                  </tr>
                </thead>
                <tbody>
                  {demoIntel.resources.map((d) => (
                    <tr key={d.resourceId}>
                      <td><strong>{d.resourceCode}</strong><div className="p8-sub">{d.departmentCode} · {d.unitOfMeasurement}</div></td>
                      <td>Deterministic (not ML)</td>
                      <td><span className={statusBadgeClass(d.riskLevel)}>{d.riskLevel}</span></td>
                      <td>{d.estimatedDaysOfCover ?? "—"}</td>
                      <td>{d.stockoutOrThresholdDays ?? 0}</td>
                      <td>{d.totalUnmetDemand ?? 0} {d.unitOfMeasurement}</td>
                      <td className="p8-explain">{d.deterministicNote}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : crisisWindows.length === 0 ? (
            <div className="csv-empty-inline">No eligible operational resources found.</div>
          ) : (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Data Status</th>
                    <th>Risk Level</th>
                    <th>Days Remaining</th>
                    <th>Crossing Date</th>
                    <th>Intervention Deadline</th>
                    <th>Priority</th>
                    <th>Explanation</th>
                  </tr>
                </thead>
                <tbody>
                  {crisisWindows.map((c) => (
                    <tr key={c.resourceId}>
                      <td><strong>{c.resourceCode}</strong><div className="p8-sub">{c.departmentCode} · {c.unitOfMeasurement}</div></td>
                      <td><span className={statusBadgeClass(c.dataStatus)}>{c.dataStatus}</span></td>
                      <td><span className={statusBadgeClass(c.riskLevel)}>{c.riskLevel}</span></td>
                      <td>{c.daysRemaining ?? "—"}</td>
                      <td>{c.projectedThresholdCrossingDate ?? "—"}</td>
                      <td>{c.interventionDeadlineDate ?? "—"}</td>
                      <td>{c.priorityScore}</td>
                      <td className="p8-explain">{c.explanation}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {activeTab === "redistribution" && (
        <div className="p8-panel">
          <p className="p8-hint">
            Intra-hospital redistribution only (single hospital deployment). Requires <strong>ADMIN</strong> approval;
            never executes patient transfers or automatic stock updates.
          </p>
          <form className="p8-form-box" onSubmit={handleProposeRedistribution}>
            <h4>Propose internal transfer</h4>
            <div className="p8-form-grid">
              <select value={redSrcId} onChange={(e) => setRedSrcId(e.target.value)} required>
                <option value="">Source resource...</option>
                {resources.map((r) => (
                  <option key={r.id} value={r.id}>{r.resourceCode} ({r.departmentName})</option>
                ))}
              </select>
              <select value={redDstId} onChange={(e) => setRedDstId(e.target.value)} required>
                <option value="">Destination resource...</option>
                {resources.map((r) => (
                  <option key={r.id} value={r.id}>{r.resourceCode} ({r.departmentName})</option>
                ))}
              </select>
              <input type="number" step="any" min="0.01" placeholder="Proposed quantity" value={redQty} onChange={(e) => setRedQty(e.target.value)} required />
              <select value={redStaffing} onChange={(e) => setRedStaffing(e.target.value)}>
                <option value="UNVERIFIED_REQUIRED">Staffing: UNVERIFIED</option>
                <option value="VERIFIED_COMPATIBLE">Staffing: COMPATIBLE</option>
                <option value="CONSTRAINED">Staffing: CONSTRAINED</option>
              </select>
              <select value={redEquipment} onChange={(e) => setRedEquipment(e.target.value)}>
                <option value="UNVERIFIED_REQUIRED">Equipment: UNVERIFIED</option>
                <option value="VERIFIED_COMPATIBLE">Equipment: COMPATIBLE</option>
                <option value="CONSTRAINED">Equipment: CONSTRAINED</option>
              </select>
              <input type="text" placeholder="Rationale" value={redRationale} onChange={(e) => setRedRationale(e.target.value)} />
              <button type="submit" className="csv-btn csv-btn-primary">Propose transfer</button>
            </div>
          </form>

          {redistributions.length === 0 ? (
            <div className="csv-empty-inline">
              {demoIntel?.available
                ? demoIntel.redistributionNote
                : "No intra-hospital redistribution proposals recorded yet."}
            </div>
          ) : (
            <div className="dashboard-table-wrapper p8-mt">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Route</th>
                    <th>Quantity</th>
                    <th>Impact (Src / Dst)</th>
                    <th>Constraints</th>
                    <th>Status</th>
                    <th>Decision</th>
                  </tr>
                </thead>
                <tbody>
                  {redistributions.map((r) => (
                    <tr key={r.id}>
                      <td>{r.sourceResourceCode} ({r.sourceDepartmentCode}) → {r.destinationResourceCode} ({r.destinationDepartmentCode})</td>
                      <td>{r.proposedQuantity} {r.unitOfMeasurement}</td>
                      <td>{r.sourceAvailableBefore}→{r.sourceAvailableAfter} / {r.destinationAvailableBefore}→{r.destinationAvailableAfter}</td>
                      <td>Staff: {r.staffingConstraintStatus}<br />Equip: {r.equipmentConstraintStatus}</td>
                      <td><span className={statusBadgeClass(r.approvalStatus)}>{r.approvalStatus}</span></td>
                      <td>
                        {r.approvalStatus === "PENDING_APPROVAL" && isAdmin ? (
                          <div className="p8-inline-actions">
                            <input
                              type="text"
                              placeholder="Remarks"
                              value={decisionRemarks[`red-${r.id}`] || ""}
                              onChange={(e) => setDecisionRemarks((p) => ({ ...p, [`red-${r.id}`]: e.target.value }))}
                            />
                            <button type="button" className="csv-btn csv-btn-primary csv-btn-sm" onClick={() => void handleDecideRedistribution(r.id, "approve")}>Approve</button>
                            <button type="button" className="csv-btn csv-btn-secondary csv-btn-sm" onClick={() => void handleDecideRedistribution(r.id, "reject")}>Reject</button>
                          </div>
                        ) : (
                          <span>{r.reviewedBy ? `${r.reviewedBy} (${r.reviewedRole})` : "ADMIN approval required"}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {activeTab === "recommendations" && (
        <div className="p8-panel">
          <div className="p8-row-between p8-mb">
            <p className="p8-hint">Explainable recommendations derived strictly from deterministic engines. Human approval required.</p>
            <button type="button" className="csv-btn csv-btn-primary" onClick={() => void handleGenerateRecs()}>
              Generate recommendations
            </button>
          </div>

          {recommendations.length === 0 ? (
            <div className="csv-empty-inline">
              {demoIntel?.available
                ? demoIntel.recommendationsNote
                : "No allocation recommendations generated yet (quarantined and insufficient-data resources are safely excluded)."}
            </div>
          ) : (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Priority</th>
                    <th>Resource &amp; Type</th>
                    <th>Reason &amp; Action</th>
                    <th>Status</th>
                    <th>Decision</th>
                  </tr>
                </thead>
                <tbody>
                  {recommendations.map((rec) => (
                    <tr key={rec.id}>
                      <td><span className={statusBadgeClass(rec.priority)}>{rec.priority} ({rec.priorityScore})</span></td>
                      <td><strong>{rec.resourceCode}</strong><div className="p8-sub">{rec.recommendationType}</div></td>
                      <td className="p8-explain">
                        {rec.reason}
                        <div className="p8-sub"><strong>Action:</strong> {rec.suggestedAction}</div>
                      </td>
                      <td><span className={statusBadgeClass(rec.approvalStatus)}>{rec.approvalStatus}</span></td>
                      <td>
                        {rec.approvalStatus === "PENDING_APPROVAL" && canManage ? (
                          rec.recommendationType === "INTERNAL_REDISTRIBUTION" && !isAdmin ? (
                            <div className="p8-inline-actions">
                              <span className="p8-sub">ADMIN approval required</span>
                              <input
                                type="text"
                                placeholder="Dismiss remarks"
                                value={decisionRemarks[`rec-${rec.id}`] || ""}
                                onChange={(e) => setDecisionRemarks((p) => ({ ...p, [`rec-${rec.id}`]: e.target.value }))}
                              />
                              <button type="button" className="csv-btn csv-btn-secondary csv-btn-sm" onClick={() => void handleDecideRec(rec.id, "dismiss")}>Dismiss</button>
                            </div>
                          ) : (
                            <div className="p8-inline-actions">
                              <input
                                type="text"
                                placeholder="Remarks"
                                value={decisionRemarks[`rec-${rec.id}`] || ""}
                                onChange={(e) => setDecisionRemarks((p) => ({ ...p, [`rec-${rec.id}`]: e.target.value }))}
                              />
                              <button type="button" className="csv-btn csv-btn-primary csv-btn-sm" onClick={() => void handleDecideRec(rec.id, "approve")}>Approve</button>
                              <button type="button" className="csv-btn csv-btn-secondary csv-btn-sm" onClick={() => void handleDecideRec(rec.id, "reject")}>Reject</button>
                              <button type="button" className="csv-btn csv-btn-secondary csv-btn-sm" onClick={() => void handleDecideRec(rec.id, "dismiss")}>Dismiss</button>
                            </div>
                          )
                        ) : (
                          <span>{rec.reviewedBy ? `${rec.reviewedBy} (${rec.reviewedRole})` : "Read-only"}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {activeTab === "dq" && (
        <div className="p8-panel">
          <p className="p8-hint">
            Tracks observation completeness, duplicate detection, arithmetic and
            unit consistency, and freshness for eligible resources.
          </p>
          {dqItems.length === 0 && demoIntel?.available ? (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Operational Eligibility</th>
                    <th>Date Coverage</th>
                    <th>Observations</th>
                    <th>Completeness</th>
                    <th>Mean DQ</th>
                  </tr>
                </thead>
                <tbody>
                  {demoIntel.resources.map((d) => (
                    <tr key={d.resourceId}>
                      <td><strong>{d.resourceCode}</strong><div className="p8-sub">{d.departmentCode} · {d.unitOfMeasurement}</div></td>
                      <td>Quarantined / Demonstration only</td>
                      <td>{d.earliestDate} → {d.latestDate}</td>
                      <td>{d.observationCount}</td>
                      <td>{d.completenessPercent}%</td>
                      <td>{d.meanQualityScore ?? "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : dqItems.length === 0 ? (
            <div className="csv-empty-inline">No eligible resources available for data quality reporting.</div>
          ) : (
            <div className="dashboard-table-wrapper">
              <table className="dashboard-table">
                <thead>
                  <tr>
                    <th>Resource</th>
                    <th>Provenance</th>
                    <th>Freshness</th>
                    <th>Obs (A/P/R)</th>
                    <th>Completeness</th>
                    <th>Issues (Dup/Unit/Arith)</th>
                    <th>IQR Outliers</th>
                    <th>Mean DQ</th>
                  </tr>
                </thead>
                <tbody>
                  {dqItems.map((d) => (
                    <tr key={d.resourceId}>
                      <td className="p8-wrap"><strong>{d.resourceCode}</strong><div className="p8-sub">{d.assetClass} · {d.canonicalUnit}</div></td>
                      <td><span className={statusBadgeClass(d.quarantined ? "QUARANTINED" : "VALID_DATA")}>{d.quarantined ? `QUARANTINED · ${d.provenanceStatus}` : d.provenanceStatus}</span></td>
                      <td>{formatFreshnessLabel(d.freshnessStatus)}</td>
                      <td>{d.totalObservations} ({d.approvedObservations}/{d.pendingObservations}/{d.rejectedObservations})</td>
                      <td className="p8-wrap">
                        {d.seriesCompleteness.completenessPercent !== null
                          ? `${d.seriesCompleteness.completenessPercent}% (gap max ${d.seriesCompleteness.maxGapDays}d)`
                          : "—"}
                      </td>
                      <td>{d.duplicateKeysDetected} / {d.unitMismatchCount} / {d.arithmeticIssueCount}</td>
                      <td><span className={statusBadgeClass(d.outlierReport.status)}>{d.outlierReport.status}</span></td>
                      <td
                        className="p8-wrap"
                        title={
                          d.quarantined && d.meanQualityScore !== null
                            ? "Historical mean of quarantined observations; excluded from genuine data quality and forecasting."
                            : undefined
                        }
                      >
                        {d.meanQualityScore ?? "—"}
                        {d.quarantined && d.meanQualityScore !== null && (
                          <div className="p8-sub p8-historical-note">
                            Historical (quarantined — excluded)
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
