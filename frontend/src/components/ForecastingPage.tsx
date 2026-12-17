
import { useCallback, useEffect, useMemo, useState } from "react";
import {
  Activity,
  AlertCircle,
  BarChart3,
  RefreshCw,
  Search,
  TrendingUp,
} from "lucide-react";

import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

import { getBatchForecasts } from "../api/forecastApi";
import type { ForecastPrediction } from "../types/forecast";
import "./ForecastingPage.css";

function ForecastingPage() {
  const [predictions, setPredictions] = useState<ForecastPrediction[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");

  const loadForecasts = useCallback(async () => {
    setLoading(true);
    setError(null);

    try {
      const result = await getBatchForecasts();
      setPredictions(result);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Unable to retrieve resource forecasts.",
      );
      setPredictions([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadForecasts();
  }, [loadForecasts]);

  const summary = useMemo(() => {
    return predictions.reduce(
      (totals, item) => ({
        available:
          totals.available + Number(item.predictedAvailableQuantity || 0),
        inUse: totals.inUse + Number(item.predictedInUseQuantity || 0),
        capacity: totals.capacity + Number(item.assumedTotalQuantity || 0),
      }),
      { available: 0, inUse: 0, capacity: 0 },
    );
  }, [predictions]);

  const filteredPredictions = useMemo(() => {
    const term = search.trim().toLowerCase();

    if (!term) {
      return predictions;
    }

    return predictions.filter(
      (item) =>
        item.resourceName?.toLowerCase().includes(term) ||
        item.resourceCode?.toLowerCase().includes(term) ||
        String(item.resourceId).includes(term),
    );
  }, [predictions, search]);

  const chartData = useMemo(() => {
    return [...predictions]
      .sort(
        (a, b) =>
          Number(b.predictedInUseQuantity) -
          Number(a.predictedInUseQuantity),
      )
      .slice(0, 10)
      .map((item) => ({
        name: item.resourceName || item.resourceCode,
        Available: Number(item.predictedAvailableQuantity),
        InUse: Number(item.predictedInUseQuantity),
      }));
  }, [predictions]);

  const forecastDate = predictions[0]?.forecastDate || "—";

  return (
    <div className="forecast-page">
      <div className="forecast-notice">
        <AlertCircle size={18} />
        <div>
          <strong>Experimental synthetic forecasts</strong>
          <p>
            These predictions use simulated historical data. They are not
            confirmed hospital availability and must not be used alone for
            operational or clinical decisions.
          </p>
        </div>
      </div>

      <div className="forecast-heading">
        <div>
          <h3>Forecast overview</h3>
          <p>
            Random Forest predictions for the next forecast date: {forecastDate}
          </p>
        </div>

        <button
          className="forecast-refresh"
          onClick={() => void loadForecasts()}
          disabled={loading}
        >
          <RefreshCw size={16} />
          {loading ? "Generating..." : "Generate forecasts"}
        </button>
      </div>

      {error && (
        <div className="forecast-error" role="alert">
          <AlertCircle size={18} />
          <span>{error}</span>
        </div>
      )}

      <div className="forecast-summary-grid">
        <section className="forecast-summary-card">
          <div className="forecast-summary-icon">
            <Activity size={20} />
          </div>
          <span>Total forecasted resources</span>
          <strong>{loading ? "..." : predictions.length}</strong>
          <small>Successfully retrieved predictions</small>
        </section>

        <section className="forecast-summary-card">
          <div className="forecast-summary-icon">
            <TrendingUp size={20} />
          </div>
          <span>Predicted available quantity</span>
          <strong>{loading ? "..." : summary.available.toFixed(2)}</strong>
          <small>Sum of resource-level estimates</small>
        </section>

        <section className="forecast-summary-card">
          <div className="forecast-summary-icon">
            <BarChart3 size={20} />
          </div>
          <span>Predicted in-use quantity</span>
          <strong>{loading ? "..." : summary.inUse.toFixed(2)}</strong>
          <small>Sum of resource-level estimates</small>
        </section>

        <section className="forecast-summary-card">
          <div className="forecast-summary-icon">
            <Activity size={20} />
          </div>
          <span>Assumed total capacity</span>
          <strong>{loading ? "..." : summary.capacity.toFixed(2)}</strong>
          <small>Based on latest observed capacity</small>
        </section>
      </div>

      <section className="forecast-panel">
        <div className="forecast-panel-heading">
          <div>
            <h3>Resource availability comparison</h3>
            <p>Top 10 resources by predicted in-use quantity</p>
          </div>
          <span className="forecast-model-tag">Random Forest</span>
        </div>

        {loading ? (
          <div className="forecast-empty">Generating forecast data...</div>
        ) : chartData.length === 0 ? (
          <div className="forecast-empty">
            No forecast data available to display.
          </div>
        ) : (
          <div className="forecast-chart">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={chartData}
                margin={{ top: 15, right: 15, left: 0, bottom: 55 }}
              >
                <CartesianGrid strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="name"
                  angle={-30}
                  textAnchor="end"
                  interval={0}
                  height={75}
                  tick={{ fontSize: 11 }}
                />
                <YAxis />
                <Tooltip />
                <Legend />
                <Bar
                  dataKey="Available"
                  fill="#238b70"
                  radius={[4, 4, 0, 0]}
                />
                <Bar
                  dataKey="InUse"
                  fill="#4779c7"
                  radius={[4, 4, 0, 0]}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        )}
      </section>

      <section className="forecast-panel forecast-table-panel">
        <div className="forecast-panel-heading">
          <div>
            <h3>Resource-wise forecasts</h3>
            <p>Individual predicted quantities and model information</p>
          </div>

          <div className="forecast-search">
            <Search size={16} />
            <input
              type="search"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Search resources..."
              aria-label="Search forecast resources"
            />
          </div>
        </div>

        <div className="forecast-table-wrapper">
          <table className="forecast-table">
            <thead>
              <tr>
                <th>Resource</th>
                <th>Code</th>
                <th>Available</th>
                <th>In use</th>
                <th>Total capacity</th>
                <th>Forecast date</th>
                <th>Model</th>
              </tr>
            </thead>

            <tbody>
              {filteredPredictions.map((item) => (
                <tr key={`${item.resourceId}-${item.resourceCode}`}>
                  <td>{item.resourceName || "Unnamed resource"}</td>
                  <td>{item.resourceCode || "—"}</td>
                  <td>
                    {Number(item.predictedAvailableQuantity).toFixed(2)}
                  </td>
                  <td>{Number(item.predictedInUseQuantity).toFixed(2)}</td>
                  <td>{Number(item.assumedTotalQuantity).toFixed(2)}</td>
                  <td>{item.forecastDate || "—"}</td>
                  <td>{item.modelType || "—"}</td>
                </tr>
              ))}

              {!loading && filteredPredictions.length === 0 && (
                <tr>
                  <td colSpan={7} className="forecast-no-results">
                    {predictions.length === 0
                      ? "No forecast records loaded."
                      : "No matching resources found."}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

export default ForecastingPage;
