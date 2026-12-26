import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  getCrisisWindows,
  getDemonstrationIntelligence,
  getUtilizationDashboard,
} from "../api/phase8Api";
import {
  getActiveResources,
  getCurrentResourceStatuses,
} from "../api/resourceApi";
import type {
  CrisisWindowResult,
  DemonstrationIntelligenceResponse,
  ResourceUtilizationResult,
} from "../types/phase8";
import type { Resource, ResourceCurrentStatus } from "../types/resource";
import { filterEligibleOperationalResources } from "../utils/operationalFilter";
import ShortageAlertsPanel from "./ShortageAlertsPanel";
import SafetyThresholdPanel from "./SafetyThresholdPanel";

interface Props {
  refreshSignal?: number;
  alertsRefreshSignal?: number;
  onAlertsUpdated?: () => void;
  onThresholdsUpdated?: () => void;
  onNavigate?: (page: string) => void;
}

function formatQty(value: number | null | undefined, unit: string): string {
  if (value === null || value === undefined || !Number.isFinite(value)) {
    return "Not recorded";
  }
  return `${new Intl.NumberFormat("en-IN", { maximumFractionDigits: 2 }).format(value)} ${unit}`.trim();
}

export default function ResourceDashboard({
  refreshSignal = 0,
  alertsRefreshSignal = 0,
  onAlertsUpdated,
  onThresholdsUpdated,
  onNavigate,
}: Props) {
  const [resources, setResources] = useState<Resource[]>([]);
  const [statuses, setStatuses] = useState<ResourceCurrentStatus[]>([]);
  const [utilization, setUtilization] = useState<ResourceUtilizationResult[]>([]);
  const [crisisWindows, setCrisisWindows] = useState<CrisisWindowResult[]>([]);
  const [demoIntel, setDemoIntel] =
    useState<DemonstrationIntelligenceResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadOverview = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [resList, statusList, utilDash, crisisList, demo] = await Promise.all([
        getActiveResources(),
        getCurrentResourceStatuses(),
        getUtilizationDashboard().catch(() => null),
        getCrisisWindows().catch(() => []),
        getDemonstrationIntelligence().catch(() => null),
      ]);
      const eligible = filterEligibleOperationalResources(resList);
      const eligibleIds = new Set(eligible.map((r) => r.id));

      setResources(eligible);
      setStatuses(statusList.filter((s) => eligibleIds.has(s.resourceId)));
      setUtilization(
        (utilDash?.resources ?? []).filter(
          (u) => eligibleIds.has(u.resourceId) && u.dataStatus !== "QUARANTINED",
        ),
      );
      setCrisisWindows(
        crisisList.filter(
          (c) => eligibleIds.has(c.resourceId) && c.dataStatus !== "QUARANTINED",
        ),
      );
      setDemoIntel(demo);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        setError("Your session has expired. Please sign in again.");
      } else {
        setError(
          err instanceof Error
            ? err.message
            : "Unable to load operational outlook.",
        );
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => loadOverview());
  }, [loadOverview, refreshSignal]);

  const statusByResource = new Map(statuses.map((s) => [s.resourceId, s]));
  const utilByResource = new Map(utilization.map((u) => [u.resourceId, u]));
  const crisisByResource = new Map(crisisWindows.map((c) => [c.resourceId, c]));

  return (
    <section className="resource-dashboard" aria-label="Operational overview">
      {/* 1. Resource forecast & outlook cards */}
      <div className="dashboard-panel">
        <div className="dashboard-panel-heading">
          <div>
            <h2>Resource forecast &amp; outlook</h2>
            <p>
              Current operational availability and calculated outlook for
              verified hospital resources.
            </p>
          </div>
          <button
            type="button"
            className="dashboard-refresh"
            onClick={() => void loadOverview()}
            disabled={loading}
          >
            {loading ? "Refreshing..." : "Refresh"}
          </button>
        </div>

        {error && (
          <div className="dashboard-error" role="alert">
            <p>{error}</p>
          </div>
        )}

        {loading ? (
          <div className="dashboard-state" role="status">
            Loading resource outlook...
          </div>
        ) : resources.length === 0 && demoIntel?.available ? (
          <>
            {(
              [
                { key: "BED", label: "Beds" },
                { key: "OXYGEN", label: "Oxygen" },
                { key: "MEDICINE", label: "Medicines" },
              ] as const
            ).map((cat) => {
              const catItems = demoIntel.resources.filter(
                (d) => d.assetClass === cat.key,
              );
              if (catItems.length === 0) return null;
              const catObs = catItems.reduce(
                (sum, d) => sum + d.observationCount,
                0,
              );

              return (
                <div key={cat.key} style={{ marginBottom: "22px" }}>
                  <div
                    style={{
                      display: "flex",
                      justifyContent: "space-between",
                      alignItems: "baseline",
                      marginBottom: "10px",
                      borderBottom: "1px solid #e2e8f0",
                      paddingBottom: "6px",
                    }}
                  >
                    <h3 style={{ margin: 0, fontSize: "16px" }}>{cat.label}</h3>
                    <span style={{ fontSize: "13px", color: "#475569" }}>
                      {catItems.length} resource(s) ·{" "}
                      {catObs.toLocaleString()} observations
                    </span>
                  </div>

                  <div className="outlook-grid">
                    {catItems.map((d) => {
                      const cleanName = d.resourceName.replace(/\s*\(Demo\)\s*$/i, "");
                      return (
                        <article key={d.resourceId} className="outlook-card">
                          <div className="outlook-card-head">
                            <div>
                              <span className="outlook-category">
                                {d.departmentCode} · {cat.label} · SYNTHETIC_EXPERIMENT
                              </span>
                              <h3>{cleanName}</h3>
                              <small>{d.resourceCode}</small>
                            </div>
                            <span
                              className={`risk-pill risk-${d.riskLevel.toLowerCase()}`}
                            >
                              {d.riskLevel}
                            </span>
                          </div>
                          <div className="outlook-metrics">
                            <div>
                              <span>
                                {d.assetClass === "BED"
                                  ? "Latest available"
                                  : "Latest closing"}
                              </span>
                              <strong>
                                {formatQty(
                                  d.latestAvailableOrClosing,
                                  d.unitOfMeasurement,
                                )}
                              </strong>
                            </div>
                            <div>
                              <span>
                                {d.assetClass === "BED"
                                  ? "Occupancy"
                                  : "7-day avg burn"}
                              </span>
                              <strong>
                                {d.occupancyPercent !== null
                                  ? `${d.occupancyPercent}%`
                                  : d.recent7DayAvg !== null
                                    ? `${d.recent7DayAvg} ${d.unitOfMeasurement}/day`
                                    : "—"}
                              </strong>
                            </div>
                            <div>
                              <span>
                                {d.assetClass === "BED"
                                  ? "Total capacity"
                                  : "Days of cover"}
                              </span>
                              <strong>
                                {d.assetClass === "BED"
                                  ? formatQty(
                                      d.latestTotalOrOpening,
                                      d.unitOfMeasurement,
                                    )
                                  : d.estimatedDaysOfCover !== null
                                    ? `${d.estimatedDaysOfCover} day(s)`
                                    : "—"}
                              </strong>
                            </div>
                          </div>
                          <p className="outlook-note">
                            Latest observation: {d.latestDate}
                          </p>
                        </article>
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </>
        ) : resources.length === 0 ? (
          <div className="dashboard-empty">
            <strong>No eligible operational resources available</strong>
            <p>
              Outlook and forecast cards will appear automatically once verified
              hospital resources and approved daily observations are recorded.
            </p>
          </div>
        ) : (
          <div className="outlook-grid">
            {resources.map((resource) => {
              const status = statusByResource.get(resource.id);
              const util = utilByResource.get(resource.id);
              const crisis = crisisByResource.get(resource.id);
              const unit = resource.unitOfMeasurement || "";

              return (
                <article key={resource.id} className="outlook-card">
                  <div className="outlook-card-top">
                    <div>
                      <span className="outlook-dept">
                        {resource.departmentName}
                      </span>
                      <h3>{resource.resourceName}</h3>
                      <small>{resource.resourceCode}</small>
                    </div>
                    <span className="outlook-risk-pill">
                      {crisis?.riskLevel && crisis.dataStatus === "VALID_DATA"
                        ? crisis.riskLevel
                        : "Awaiting data"}
                    </span>
                  </div>

                  <div className="outlook-metrics">
                    <div>
                      <span>Available</span>
                      <strong>
                        {formatQty(status?.availableQuantity, unit)}
                      </strong>
                    </div>
                    <div>
                      <span>Total / Capacity</span>
                      <strong>{formatQty(status?.totalQuantity, unit)}</strong>
                    </div>
                    <div>
                      <span>Occupancy / Burn</span>
                      <strong>
                        {util?.occupancyPercent !== null &&
                        util?.occupancyPercent !== undefined
                          ? `${util.occupancyPercent}%`
                          : util?.avgDailyConsumptionOrIssue !== null &&
                              util?.avgDailyConsumptionOrIssue !== undefined
                            ? `${util.avgDailyConsumptionOrIssue} ${unit}/day`
                            : "—"}
                      </strong>
                    </div>
                    <div>
                      <span>Days remaining</span>
                      <strong>
                        {crisis?.daysRemaining !== null &&
                        crisis?.daysRemaining !== undefined
                          ? `${crisis.daysRemaining} day(s)`
                          : "—"}
                      </strong>
                    </div>
                  </div>

                  <p className="outlook-note">
                    {crisis?.explanation ||
                      util?.statusExplanation ||
                      "No recent verified observations available."}
                  </p>
                </article>
              );
            })}
          </div>
        )}
      </div>

      {/* 2. Shortage alerts workflow */}
      <ShortageAlertsPanel
        refreshSignal={alertsRefreshSignal}
        onUpdated={onAlertsUpdated}
        showFullPageLink={Boolean(onNavigate)}
        onOpenFullPage={() => onNavigate?.("alerts")}
      />

      {/* 3. Safety thresholds */}
      <SafetyThresholdPanel onUpdated={onThresholdsUpdated} />

      {/* 4. Small operational history entry point */}
      <div className="dashboard-panel history-entry-bar">
        <div>
          <h3>Operational history</h3>
          <p>
            Review historical daily observations, verification records, and
            source details.
          </p>
        </div>
        <a
          href="#history-section"
          className="dashboard-inline-link"
          onClick={(e) => {
            if (onNavigate) {
              e.preventDefault();
              onNavigate("history");
            }
          }}
        >
          Open operational history →
        </a>
      </div>
    </section>
  );
}
