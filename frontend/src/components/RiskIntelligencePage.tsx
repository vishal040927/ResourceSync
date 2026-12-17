
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  Clock,
  RefreshCw,
  Search,
  ShieldCheck,
} from "lucide-react";

import { getShortageRiskAssessment } from "../api/shortageRiskApi";
import type {
  ResourceRiskAssessment,
  RiskLevel,
  ShortageRiskResponse,
} from "../types/shortageRisk";

import "./RiskIntelligencePage.css";

const riskCards: {
  key: RiskLevel;
  label: string;
  field: keyof ShortageRiskResponse;
}[] = [
  { key: "NORMAL", label: "Normal risk", field: "normalRiskResources" },
  { key: "MEDIUM", label: "Medium risk", field: "mediumRiskResources" },
  { key: "HIGH", label: "High risk", field: "highRiskResources" },
  { key: "CRITICAL", label: "Critical risk", field: "criticalRiskResources" },
  {
    key: "INSUFFICIENT_DATA",
    label: "Insufficient data",
    field: "insufficientDataResources",
  },
];

function RiskIntelligencePage() {
  const [result, setResult] = useState<ShortageRiskResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [selectedRisk, setSelectedRisk] = useState("ALL");

  const loadAssessment = useCallback(async () => {
    setLoading(true);
    setError(null);

    try {
      const response = await getShortageRiskAssessment();
      setResult(response);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Unable to retrieve shortage risk assessment.",
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadAssessment();
  }, [loadAssessment]);

  const assessments = result?.assessments ?? [];

  const filteredAssessments = useMemo(() => {
    const term = search.trim().toLowerCase();

    return assessments.filter((item) => {
      const matchesSearch =
        !term ||
        item.resourceName?.toLowerCase().includes(term) ||
        item.resourceCode?.toLowerCase().includes(term) ||
        String(item.resourceId).includes(term);

      const matchesRisk =
        selectedRisk === "ALL" || item.riskLevel === selectedRisk;

      return matchesSearch && matchesRisk;
    });
  }, [assessments, search, selectedRisk]);

  return (
    <div className="risk-page">
      <div className="risk-notice">
        <AlertTriangle size={19} />
        <div>
          <strong>Experimental risk assessment</strong>
          <p>
            These classifications use synthetic forecasts and provisional
            rule-based thresholds. They are not clinically validated and
            should not be used alone for operational decisions.
          </p>
        </div>
      </div>

      <div className="risk-page-heading">
        <div>
          <h3>Shortage risk overview</h3>
          <p>
            Resource-level risk assessment based on predicted availability.
          </p>
        </div>

        <button
          className="risk-refresh"
          onClick={() => void loadAssessment()}
          disabled={loading}
        >
          <RefreshCw size={16} />
          {loading ? "Assessing..." : "Run assessment"}
        </button>
      </div>

      {error && (
        <div className="risk-error" role="alert">
          <AlertTriangle size={18} />
          {error}
        </div>
      )}

      <div className="risk-total-card">
        <div className="risk-total-icon">
          <ShieldCheck size={24} />
        </div>
        <div>
          <span>Total resources assessed</span>
          <strong>
            {loading ? "..." : result?.totalResourcesAssessed ?? "—"}
          </strong>
          <small>
            {result?.assessedAt
              ? `Last assessed: ${new Date(result.assessedAt).toLocaleString()}`
              : "Waiting for assessment"}
          </small>
        </div>
      </div>

      <div className="risk-card-grid">
        {riskCards.map((card) => (
          <section
            className={`risk-stat-card risk-${card.key.toLowerCase()}`}
            key={card.key}
          >
            <span>{card.label}</span>
            <strong>
              {loading ? "..." : result ? (result[card.field] as number) : "—"}
            </strong>
            <small>Resources</small>
          </section>
        ))}
      </div>

      <section className="risk-table-panel">
        <div className="risk-table-heading">
          <div>
            <h3>Resource risk classifications</h3>
            <p>Individual risk scores, reasons and recommended attention</p>
          </div>

          <div className="risk-search">
            <Search size={16} />
            <input
              type="search"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Search resources..."
            />
          </div>
        </div>

        <div className="risk-filters">
          {[
            "ALL",
            "NORMAL",
            "MEDIUM",
            "HIGH",
            "CRITICAL",
            "INSUFFICIENT_DATA",
          ].map((level) => (
            <button
              key={level}
              className={selectedRisk === level ? "selected" : ""}
              onClick={() => setSelectedRisk(level)}
            >
              {level.replace("_", " ")}
            </button>
          ))}
        </div>

        <div className="risk-table-wrapper">
          <table className="risk-table">
            <thead>
              <tr>
                <th>Resource</th>
                <th>Code</th>
                <th>Available</th>
                <th>Availability %</th>
                <th>Risk score</th>
                <th>Risk level</th>
                <th>Reason</th>
                <th>Recommended attention</th>
              </tr>
            </thead>

            <tbody>
              {filteredAssessments.map((item: ResourceRiskAssessment) => (
                <tr key={item.resourceId}>
                  <td>{item.resourceName || "Unnamed resource"}</td>
                  <td>{item.resourceCode || "—"}</td>
                  <td>
                    {Number(item.predictedAvailableQuantity).toFixed(2)}
                  </td>
                  <td>{Number(item.availabilityPercentage).toFixed(2)}%</td>
                  <td>{Number(item.riskScore).toFixed(2)}</td>
                  <td>
                    <span
                      className={`risk-badge risk-badge-${item.riskLevel.toLowerCase()}`}
                    >
                      {item.riskLevel.replace("_", " ")}
                    </span>
                  </td>
                  <td>{item.riskReason || "—"}</td>
                  <td>{item.recommendedAttention || "—"}</td>
                </tr>
              ))}

              {!loading && filteredAssessments.length === 0 && (
                <tr>
                  <td colSpan={8} className="risk-no-results">
                    {assessments.length === 0
                      ? "No risk assessments loaded."
                      : "No matching resources found."}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>

      <section className="risk-method-panel">
        <div className="risk-method-heading">
          <Clock size={19} />
          <h3>Assessment methodology</h3>
        </div>

        <p>
          {result?.assessmentMethod ??
            "Assessment methodology will appear after the first successful run."}
        </p>

        {result?.thresholdDescription.map((description, index) => (
          <p key={index} className="risk-threshold">
            {description}
          </p>
        ))}
      </section>
    </div>
  );
}

export default RiskIntelligencePage;
