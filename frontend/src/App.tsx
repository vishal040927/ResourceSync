
import { useState } from "react";

import {
  Activity,
  AlertTriangle,
  ArrowUpRight,
  Boxes,
  Building2,
  CalendarDays,
  CheckCircle2,
  ClipboardList,
  Database,
  FileUp,
  Gauge,
  LayoutDashboard,
  LogOut,
  Menu,
  RefreshCw,
  Search,
  Settings,
  ShieldCheck,
  Users,
  X,
} from "lucide-react";

import type { NavigationItem } from "./types";

import { useAuth } from "./context/AuthContext";
import { useDashboardData } from "./hooks/useDashboardData";
import { assessShortageRisk } from "./api/mlIntegrationApi";

import ForecastingPage from "./components/ForecastingPage";
import RiskIntelligencePage from "./components/RiskIntelligencePage";
import DailyResourceEntryPage from "./components/DailyResourceEntryPage";
import DataImportPage from "./components/DataImportPage";
import CriticalResourceAlerts from "./components/CriticalResourceAlerts";

import "./App.css";

const navigation: {
  label: NavigationItem;
  icon: typeof LayoutDashboard;
}[] = [
  { label: "Dashboard", icon: LayoutDashboard },
  { label: "Hospital", icon: Building2 },
  { label: "Departments", icon: Users },
  { label: "Resources", icon: Boxes },
  { label: "Daily Resource Entry", icon: ClipboardList },
  { label: "Data Import", icon: FileUp },
  { label: "Forecasting", icon: Activity },
  { label: "Risk Intelligence", icon: AlertTriangle },
  { label: "Decision Support", icon: ShieldCheck },
  { label: "Settings", icon: Settings },
];

type RiskAssessment = {
  totalResourcesAssessed?: number;
  normalRiskResources?: number;
  mediumRiskResources?: number;
  highRiskResources?: number;
  criticalRiskResources?: number;
  insufficientDataResources?: number;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return (
    typeof value === "object" &&
    value !== null &&
    !Array.isArray(value)
  );
}

function getInitials(name: string): string {
  return (
    name
      .trim()
      .split(/\s+/)
      .slice(0, 2)
      .map((part) => part.charAt(0).toUpperCase())
      .join("") || "RS"
  );
}

function getRoleLabel(role: string): string {
  switch (role) {
    case "ADMIN":
      return "Administrator";
    case "HOSPITAL_ADMINISTRATOR":
      return "Hospital Administrator";
    case "DATA_ANALYST":
      return "Data Analyst";
    default:
      return role.replaceAll("_", " ");
  }
}

function App() {
  const { user, logout } = useAuth();

  const [activePage, setActivePage] =
    useState<NavigationItem>("Dashboard");

  const [sidebarOpen, setSidebarOpen] = useState(false);

  const [riskAssessment, setRiskAssessment] =
    useState<RiskAssessment | null>(null);

  const [riskLoading, setRiskLoading] = useState(false);
  const [riskError, setRiskError] = useState<string | null>(null);

  // Changing this key reloads the alerts component after assessment.
  const [alertsRefreshKey, setAlertsRefreshKey] = useState(0);

  const {
    data,
    loading,
    error,
    lastUpdated,
    refreshDashboard,
    totalResources,
    totalDepartments,
    totalResourceStatuses,
    mlServiceAvailable,
  } = useDashboardData();

  const isDashboard = activePage === "Dashboard";
  const isAnalyst = user?.role === "DATA_ANALYST";

  const visibleNavigation = navigation.filter(({ label }) => {
    if (user?.role === "ADMIN") {
      return true;
    }

    if (user?.role === "HOSPITAL_ADMINISTRATOR") {
      return label !== "Settings";
    }

    if (user?.role === "DATA_ANALYST") {
      return [
        "Dashboard",
        "Hospital",
        "Departments",
        "Resources",
        "Daily Resource Entry",
        "Data Import",
        "Forecasting",
        "Risk Intelligence",
        "Decision Support",
      ].includes(label);
    }

    return false;
  });

  const displayName = user?.fullName || user?.username || "User";
  const displayRole = user ? getRoleLabel(user.role) : "User";
  const initials = getInitials(displayName);

  const metrics = [
    {
      title: "Active Resources",
      value: loading ? "..." : String(totalResources),
      icon: Boxes,
      description: "Registered active hospital resources",
    },
    {
      title: "Departments",
      value: loading ? "..." : String(totalDepartments),
      icon: Building2,
      description: "Hospital departments connected",
    },
    {
      title: "Availability Records",
      value: loading ? "..." : String(totalResourceStatuses),
      icon: Gauge,
      description: "Resource status records retrieved",
    },
    {
      title: "ML Service",
      value: loading ? "..." : mlServiceAvailable ? "Online" : "Offline",
      icon: Activity,
      description: "Machine learning API connection",
    },
  ];

  const handleLogout = () => {
    const confirmed = window.confirm(
      "Are you sure you want to log out of ResourceSync?",
    );

    if (confirmed) {
      logout();
    }
  };

  const runRiskAssessment = async () => {
    setRiskLoading(true);
    setRiskError(null);

    try {
      const result = await assessShortageRisk();

      if (!isRecord(result)) {
        throw new Error("Unexpected risk assessment response.");
      }

      setRiskAssessment(result as RiskAssessment);

      // Reload genuine hospital alerts after assessment completes.
      setAlertsRefreshKey((current) => current + 1);
    } catch (err) {
      setRiskError(
        err instanceof Error
          ? err.message
          : "Unable to complete shortage risk assessment.",
      );

      setRiskAssessment(null);
    } finally {
      setRiskLoading(false);
    }
  };

  return (
    <div className="app-shell">
      {sidebarOpen && (
        <button
          className="sidebar-backdrop"
          aria-label="Close navigation"
          onClick={() => setSidebarOpen(false)}
        />
      )}

      <aside className={`sidebar ${sidebarOpen ? "sidebar-open" : ""}`}>
        <div className="brand">
          <div className="brand-icon">
            <Activity size={23} />
          </div>

          <div>
            <h1>ResourceSync</h1>
            <span>Hospital Intelligence</span>
          </div>

          <button
            className="mobile-close"
            aria-label="Close navigation"
            onClick={() => setSidebarOpen(false)}
          >
            <X size={20} />
          </button>
        </div>

        <div className="sidebar-section-label">WORKSPACE</div>

        <nav className="navigation">
          {visibleNavigation.map(({ label, icon: Icon }) => (
            <button
              key={label}
              className={`nav-item ${
                activePage === label ? "active" : ""
              }`}
              onClick={() => {
                setActivePage(label);
                setSidebarOpen(false);
              }}
            >
              <Icon size={18} strokeWidth={1.8} />
              <span>{label}</span>

              {label === "Risk Intelligence" && (
                <span className="nav-indicator" />
              )}
            </button>
          ))}
        </nav>

        <div className="sidebar-bottom">
          <div className="system-status">
            <span className="status-dot" />

            <div>
              <strong>System workspace</strong>
              <small>Development environment</small>
            </div>
          </div>

          <div className="sidebar-version">
            ResourceSync · v1.0
          </div>
        </div>
      </aside>

      <main className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <button
              className="mobile-menu"
              aria-label="Open navigation"
              onClick={() => setSidebarOpen(true)}
            >
              <Menu size={22} />
            </button>

            <div className="breadcrumb">
              Workspace <span>/</span> <strong>{activePage}</strong>
            </div>
          </div>

          <div className="topbar-actions">
            <div className="search-box">
              <Search size={17} />

              <input
                type="search"
                placeholder="Search workspace..."
                aria-label="Search workspace"
              />

              <kbd>⌘ K</kbd>
            </div>

            <button
              className="icon-button"
              aria-label="Notifications"
            >
              <span className="notification-dot" />
              <Activity size={19} />
            </button>

            <div className="profile">
              <div className="profile-avatar">{initials}</div>

              <div className="profile-info">
                <strong>{displayName}</strong>
                <span>{displayRole}</span>
              </div>
            </div>

            <button
              className="icon-button"
              type="button"
              onClick={handleLogout}
              title="Log out"
              aria-label="Log out"
            >
              <LogOut size={19} />
            </button>
          </div>
        </header>

        <div className="page-content">
          <div className="page-heading">
            <div>
              <div className="eyebrow">
                <span className="eyebrow-dot" />
                HOSPITAL OPERATIONS
              </div>

              <h2>{activePage}</h2>

              <p>
                {isDashboard
                  ? "Monitor hospital resources and operational intelligence in one place."
                  : activePage === "Forecasting"
                    ? "Explore predicted resource availability and demand."
                    : activePage === "Data Import"
                      ? "Upload, validate and import hospital resource data."
                      : activePage === "Daily Resource Entry"
                        ? "Record and review daily hospital resource availability."
                        : `Manage and review ${activePage.toLowerCase()} information.`}
              </p>
            </div>

            <div className="heading-date">
              <CalendarDays size={17} />

              <span>
                {lastUpdated
                  ? `Updated ${lastUpdated.toLocaleTimeString()}`
                  : "Live workspace"}
              </span>
            </div>
          </div>

          {isDashboard ? (
            <>
              <div className="section-heading">
                <div>
                  <h3>Resource overview</h3>
                  <p>
                    Live information retrieved from the ResourceSync backend.
                  </p>
                </div>

                <button
                  className="back-dashboard"
                  onClick={() => void refreshDashboard()}
                  disabled={loading}
                >
                  <RefreshCw size={15} />
                  {loading ? "Refreshing..." : "Refresh data"}
                </button>
              </div>

              {error && (
                <div className="panel" role="alert">
                  <AlertTriangle size={18} />
                  <span>{error}</span>
                </div>
              )}

              <div className="metric-grid">
                {metrics.map(
                  ({ title, value, icon: Icon, description }) => (
                    <section className="metric-card" key={title}>
                      <div className="metric-top">
                        <div className="metric-icon">
                          <Icon size={19} />
                        </div>

                        <ArrowUpRight
                          size={17}
                          className="metric-arrow"
                        />
                      </div>

                      <div className="metric-value">{value}</div>
                      <h4>{title}</h4>
                      <p>{description}</p>
                    </section>
                  ),
                )}
              </div>

              {/* Genuine hospital shortage alerts */}
              <CriticalResourceAlerts
                key={alertsRefreshKey}
                userRole={user?.role ?? ""}
              />

              <div className="dashboard-grid">
                <section className="panel forecast-panel">
                  <div className="panel-heading">
                    <div>
                      <h3>Resource forecasting</h3>
                      <p>Predicted availability and demand</p>
                    </div>

                    <span className="panel-tag">ML intelligence</span>
                  </div>

                  <div className="empty-chart">
                    <div className="empty-chart-icon">
                      <Activity size={25} />
                    </div>

                    <strong>Forecast dashboard available</strong>

                    <span>
                      Open Forecasting from the sidebar to view resource-level
                      predictions and comparison charts.
                    </span>

                    <button
                      className="back-dashboard"
                      onClick={() => setActivePage("Forecasting")}
                    >
                      View forecasts
                    </button>
                  </div>
                </section>

                <section className="panel risk-panel">
                  <div className="panel-heading">
                    <div>
                      <h3>Risk intelligence</h3>
                      <p>Resource shortage assessment</p>
                    </div>

                    <AlertTriangle
                      size={19}
                      className="panel-muted-icon"
                    />
                  </div>

                  {!riskAssessment ? (
                    <div className="risk-empty">
                      <div className="risk-shield">
                        <ShieldCheck size={27} />
                      </div>

                      <strong>Ready for risk assessment</strong>

                      <span>
                        Run an assessment to retrieve resource risk
                        classifications.
                      </span>

                      {!isAnalyst && (
                        <button
                          className="back-dashboard"
                          onClick={() => void runRiskAssessment()}
                          disabled={riskLoading}
                        >
                          <Activity size={15} />
                          {riskLoading ? "Assessing..." : "Run assessment"}
                        </button>
                      )}

                      {isAnalyst && (
                        <span>
                          You have read-only access to risk assessment results.
                        </span>
                      )}

                      {riskError && (
                        <span role="alert">{riskError}</span>
                      )}
                    </div>
                  ) : (
                    <div className="risk-empty">
                      <div className="risk-shield">
                        <CheckCircle2 size={27} />
                      </div>

                      <strong>Assessment completed</strong>

                      <span>
                        Assessed:{" "}
                        {riskAssessment.totalResourcesAssessed ?? "—"}
                      </span>

                      <span>
                        Normal: {riskAssessment.normalRiskResources ?? "—"}
                        {" · "}
                        Medium: {riskAssessment.mediumRiskResources ?? "—"}
                      </span>

                      <span>
                        High: {riskAssessment.highRiskResources ?? "—"}
                        {" · "}
                        Critical:{" "}
                        {riskAssessment.criticalRiskResources ?? "—"}
                      </span>

                      <span>
                        Insufficient data:{" "}
                        {riskAssessment.insufficientDataResources ?? "—"}
                      </span>

                      {!isAnalyst && (
                        <button
                          className="back-dashboard"
                          onClick={() => void runRiskAssessment()}
                          disabled={riskLoading}
                        >
                          <RefreshCw size={15} />
                          {riskLoading ? "Assessing..." : "Run again"}
                        </button>
                      )}
                    </div>
                  )}
                </section>
              </div>

              <section className="panel activity-panel">
                <div className="panel-heading">
                  <div>
                    <h3>System activity</h3>
                    <p>Current backend connection information</p>
                  </div>

                  <Database
                    size={19}
                    className="panel-muted-icon"
                  />
                </div>

                <div className="activity-empty">
                  <ClipboardList size={22} />

                  <span>
                    {data.resources.length > 0
                      ? `${data.resources.length} active resource records retrieved successfully.`
                      : "No resource records are currently available."}
                  </span>
                </div>
              </section>
            </>
          ) : activePage === "Daily Resource Entry" ? (
            <DailyResourceEntryPage />
          ) : activePage === "Forecasting" ? (
            <ForecastingPage />
          ) : activePage === "Risk Intelligence" ? (
            <RiskIntelligencePage />
          ) : activePage === "Data Import" ? (
            <DataImportPage />
          ) : (
            <section className="panel module-placeholder">
              <div className="module-placeholder-icon">
                <Boxes size={27} />
              </div>

              <h3>{activePage}</h3>

              <p>
                This module will be implemented and connected to the
                ResourceSync backend in the next development stages.
              </p>

              <button
                className="back-dashboard"
                onClick={() => setActivePage("Dashboard")}
              >
                Return to dashboard
              </button>
            </section>
          )}

          <footer className="app-footer">
            <span>
              ResourceSync · Intelligent Hospital Resource Allocation
            </span>

            <span>Development build</span>
          </footer>
        </div>
      </main>
    </div>
  );
}

export default App;
