import { useCallback, useEffect, useRef, useState } from "react";
import { useAuth } from "./context/useAuth";
import { getShortageAlerts } from "./api/resourceApi";
import type { ShortageAlert } from "./types/resource";
import LoginPage from "./components/LoginPage";
import ResourceDashboard from "./components/ResourceDashboard";
import ResourceProfilesPanel from "./components/ResourceProfilesPanel";
import UnifiedResourceEntryPanel, {
  type EntryMethod,
} from "./components/UnifiedResourceEntryPanel";
import GovernanceAuditPanel from "./components/GovernanceAuditPanel";
import ShortageAlertsPanel from "./components/ShortageAlertsPanel";
import OperationalHistory from "./components/OperationalHistory";
import SafetyThresholdPanel from "./components/SafetyThresholdPanel";
import DeterministicIntelligencePanel from "./components/DeterministicIntelligencePanel";
import AccessManagementPanel from "./components/AccessManagementPanel";

import "./App.css";
import "./components/ResourceDashboard.css";
import "./components/SnapshotVerification.css";
import "./components/ManualObservationForm.css";
import "./components/CsvImportWorkflow.css";
import "./components/ShortageAlertsPanel.css";
import "./components/OperationalHistory.css";
import "./components/SafetyThresholdPanel.css";

const roleDescriptions = {
  ADMIN: "Administrator",
  MANAGER: "Hospital Manager",
  ANALYST: "Data Analyst",
} as const;

type PageId =
  | "overview"
  | "intelligence"
  | "profiles"
  | "alerts"
  | "thresholds"
  | "history"
  | "entry"
  | "governance"
  | "access";

const NAV_ITEMS: { id: PageId; label: string; href: string }[] = [
  { id: "overview", label: "Overview", href: "#overview-section" },
  { id: "intelligence", label: "Intelligence", href: "#intelligence-section" },
  { id: "profiles", label: "Profiles", href: "#profiles-section" },
  { id: "alerts", label: "Alerts", href: "#shortage-alerts-section" },
  { id: "thresholds", label: "Thresholds", href: "#thresholds-section" },
  { id: "history", label: "History", href: "#history-section" },
  { id: "entry", label: "Entry", href: "#entry-section" },
  { id: "governance", label: "Governance & Audit", href: "#governance-audit-section" },
  { id: "access", label: "Access", href: "#access-section" },
];

const ENTRY_LEGACY_HASHES = new Set([
  "#entry-section",
  "#manual-observation-section",
  "#multi-asset-entry-section",
  "#csv-import-section",
  "#verification-section",
  "#unified-verification-section",
]);

function pageFromHash(hash: string): PageId {
  if (ENTRY_LEGACY_HASHES.has(hash)) return "entry";
  const match = NAV_ITEMS.find((item) => item.href === hash);
  return match ? match.id : "overview";
}

function Workspace() {
  const { user, logout } = useAuth();
  const [activePage, setActivePage] = useState<PageId>(() =>
    typeof window !== "undefined" ? pageFromHash(window.location.hash) : "overview",
  );
  const [dashboardRefreshSignal, setDashboardRefreshSignal] = useState(0);
  const [historyRefreshSignal, setHistoryRefreshSignal] = useState(0);
  const [alertsRefreshSignal, setAlertsRefreshSignal] = useState(0);
  const [phase7RefreshSignal, setPhase7RefreshSignal] = useState(0);

  const [notifOpen, setNotifOpen] = useState(false);
  const [alerts, setAlerts] = useState<ShortageAlert[]>([]);
  const [notifError, setNotifError] = useState("");
  const notifRef = useRef<HTMLDivElement | null>(null);

  const loadNotifications = useCallback(async () => {
    try {
      setNotifError("");
      setAlerts(await getShortageAlerts());
    } catch {
      setNotifError("Unable to load notifications.");
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => loadNotifications());
  }, [loadNotifications, alertsRefreshSignal, dashboardRefreshSignal]);

  useEffect(() => {
    function onHashChange() {
      setActivePage(pageFromHash(window.location.hash));
    }
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  }, []);

  useEffect(() => {
    function onDocClick(e: MouseEvent) {
      if (notifRef.current && !notifRef.current.contains(e.target as Node)) {
        setNotifOpen(false);
      }
    }
    if (notifOpen) {
      document.addEventListener("mousedown", onDocClick);
    }
    return () => document.removeEventListener("mousedown", onDocClick);
  }, [notifOpen]);

  if (!user) return null;

  const unreadCount = alerts.filter(
    (a) => a.alertStatus === "NEW" && !a.viewedAt,
  ).length;

  function navigateTo(page: PageId) {
    setActivePage(page);
    const nav = NAV_ITEMS.find((i) => i.id === page);
    if (nav && typeof window !== "undefined") {
      window.history.replaceState(null, "", nav.href);
      window.scrollTo({ top: 0, behavior: "smooth" });
    }
  }

  const entryMethod: EntryMethod =
    typeof window !== "undefined" &&
    window.location.hash === "#csv-import-section"
      ? "CSV"
      : "MANUAL";

  return (
    <main className="workspace">
      <header className="topbar">
        <div className="workspace-brand">
          <div className="brand-mark small">R</div>
          <div>
            <strong>ResourceSync</strong>
            <span>Hospital Intelligence Platform</span>
          </div>
        </div>

        <div className="account-area">
          <div className="notif-wrapper" ref={notifRef}>
            <button
              type="button"
              className="notif-bell"
              aria-label="Notifications"
              aria-expanded={notifOpen}
              onClick={() => {
                setNotifOpen((o) => !o);
                void loadNotifications();
              }}
            >
              <svg
                width="18"
                height="18"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" />
                <path d="M13.73 21a2 2 0 0 1-3.46 0" />
              </svg>
              {unreadCount > 0 && (
                <span className="notif-badge">{unreadCount}</span>
              )}
            </button>

            {notifOpen && (
              <div className="notif-dropdown" role="dialog" aria-label="Notifications">
                <div className="notif-dropdown-header">
                  <strong>Alerts &amp; notifications</strong>
                  <span>{alerts.length} total</span>
                </div>
                {notifError ? (
                  <p className="notif-empty">{notifError}</p>
                ) : alerts.length === 0 ? (
                  <p className="notif-empty">No alerts recorded.</p>
                ) : (
                  <ul className="notif-list">
                    {alerts.slice(0, 8).map((a) => (
                      <li key={a.id}>
                        <button
                          type="button"
                          className="notif-item"
                          onClick={() => {
                            setNotifOpen(false);
                            navigateTo("alerts");
                          }}
                        >
                          <div className="notif-item-top">
                            <strong>
                              {a.resourceName || a.resourceCode} · {a.severity}
                            </strong>
                            <span className="notif-status">{a.alertStatus}</span>
                          </div>
                          <small>
                            {a.quarantined
                              ? "Unverified source — historical alert"
                              : a.predictedShortageDate || "Operational alert"}
                          </small>
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
                <div className="notif-dropdown-footer">
                  <button
                    type="button"
                    className="notif-view-all"
                    onClick={() => {
                      setNotifOpen(false);
                      navigateTo("alerts");
                    }}
                  >
                    Open Alerts page →
                  </button>
                </div>
              </div>
            )}
          </div>

          <div className="account-details">
            <strong>{user.fullName}</strong>
            <span>{roleDescriptions[user.role]}</span>
          </div>

          <div className="account-avatar">
            {(user.fullName || user.username).charAt(0).toUpperCase()}
          </div>

          <button className="logout-button" onClick={logout}>
            Sign out
          </button>
        </div>
      </header>

      <section className="workspace-content">
        <nav className="workspace-nav" aria-label="Workspace sections">
          {NAV_ITEMS.map((item) => (
            <a
              key={item.id}
              href={item.href}
              className={activePage === item.id ? "active" : undefined}
              aria-current={activePage === item.id ? "page" : undefined}
              onClick={(e) => {
                e.preventDefault();
                navigateTo(item.id);
              }}
            >
              {item.label}
            </a>
          ))}
        </nav>

        {activePage === "overview" && (
          <ResourceDashboard
            refreshSignal={dashboardRefreshSignal}
            alertsRefreshSignal={alertsRefreshSignal}
            onAlertsUpdated={() => setDashboardRefreshSignal((c) => c + 1)}
            onThresholdsUpdated={() => {
              setDashboardRefreshSignal((c) => c + 1);
              setAlertsRefreshSignal((c) => c + 1);
              setPhase7RefreshSignal((c) => c + 1);
            }}
            onNavigate={(p) => navigateTo(p as PageId)}
          />
        )}

        {activePage === "intelligence" && (
          <DeterministicIntelligencePanel refreshSignal={phase7RefreshSignal} />
        )}

        {activePage === "profiles" && (
          <ResourceProfilesPanel
            onUpdated={() => {
              setDashboardRefreshSignal((c) => c + 1);
              setPhase7RefreshSignal((c) => c + 1);
            }}
          />
        )}

        {activePage === "alerts" && (
          <ShortageAlertsPanel
            refreshSignal={alertsRefreshSignal}
            onUpdated={() => setDashboardRefreshSignal((c) => c + 1)}
          />
        )}

        {activePage === "thresholds" && (
          <SafetyThresholdPanel
            onUpdated={() => {
              setDashboardRefreshSignal((c) => c + 1);
              setAlertsRefreshSignal((c) => c + 1);
              setPhase7RefreshSignal((c) => c + 1);
            }}
          />
        )}

        {activePage === "history" && (
          <OperationalHistory refreshSignal={historyRefreshSignal} />
        )}

        {activePage === "entry" && (
          <UnifiedResourceEntryPanel
            initialMethod={entryMethod}
            onSubmitted={() => {
              setHistoryRefreshSignal((c) => c + 1);
              setPhase7RefreshSignal((c) => c + 1);
              setDashboardRefreshSignal((c) => c + 1);
              setAlertsRefreshSignal((c) => c + 1);
            }}
          />
        )}

        {activePage === "governance" && (
          <GovernanceAuditPanel refreshSignal={phase7RefreshSignal} />
        )}

        {activePage === "access" && <AccessManagementPanel />}

        <footer className="workspace-footer">
          ResourceSync · Hospital Resource Allocation &amp; Decision Support
        </footer>
      </section>
    </main>
  );
}

function App() {
  const { isAuthenticated } = useAuth();
  return isAuthenticated ? <Workspace /> : <LoginPage />;
}

export default App;
