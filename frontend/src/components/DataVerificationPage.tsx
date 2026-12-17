
import { useCallback, useEffect, useMemo, useState } from "react";

import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Database,
  RefreshCw,
  Search,
  ShieldCheck,
  XCircle,
} from "lucide-react";

import { useAuth } from "../context/AuthContext";

import {
  approveObservation,
  getVerificationObservations,
  rejectObservation,
} from "../api/dataVerificationApi";

import type {
  ResourceDailySnapshot,
  SnapshotVerificationRequest,
  VerificationTab,
} from "../types/dataVerification";

import "./DataVerificationPage.css";

function errorText(error: unknown): string {
  if (
    typeof error === "object" &&
    error !== null &&
    "response" in error
  ) {
    const data = (
      error as {
        response?: {
          data?: {
            message?: string;
            error?: string;
            detail?: string;
          } | string;
        };
      }
    ).response?.data;

    if (typeof data === "string") return data;

    if (data?.message) return data.message;
    if (data?.error) return data.error;
    if (data?.detail) return data.detail;
  }

  return error instanceof Error
    ? error.message
    : "Unable to complete the request.";
}

function formatDate(value: string | null): string {
  if (!value) return "—";

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) return value;

  return date.toLocaleDateString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
}

function formatDateTime(value: string | null): string {
  if (!value) return "—";

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) return value;

  return date.toLocaleString("en-IN", {
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function statusClass(status: string | null): string {
  switch (status?.toUpperCase()) {
    case "APPROVED":
      return "dv-approved";
    case "REJECTED":
      return "dv-rejected";
    default:
      return "dv-pending";
  }
}

export default function DataVerificationPage() {
  const { user } = useAuth();

  const canVerify =
    user?.role === "ADMIN" ||
    user?.role === "HOSPITAL_ADMINISTRATOR";

  const verifierName =
    user?.fullName || user?.username || "";

  const [activeTab, setActiveTab] =
    useState<VerificationTab>("PENDING");

  const [observations, setObservations] =
    useState<ResourceDailySnapshot[]>([]);

  const [counts, setCounts] = useState({
    pending: 0,
    approved: 0,
    rejected: 0,
  });

  const [query, setQuery] = useState("");

  const [loading, setLoading] = useState(false);
  const [processingId, setProcessingId] =
    useState<number | null>(null);

  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const loadObservations = useCallback(async () => {
    setLoading(true);
    setError("");

    try {
      const [pending, approved, rejected] =
        await Promise.all([
          getVerificationObservations("PENDING"),
          getVerificationObservations("APPROVED"),
          getVerificationObservations("REJECTED"),
        ]);

      setCounts({
        pending: pending.length,
        approved: approved.length,
        rejected: rejected.length,
      });

      const selected = {
        PENDING: pending,
        APPROVED: approved,
        REJECTED: rejected,
      };

      setObservations(selected[activeTab]);
    } catch (e) {
      setError(errorText(e));
      setObservations([]);
    } finally {
      setLoading(false);
    }
  }, [activeTab]);

  useEffect(() => {
    void loadObservations();
  }, [loadObservations]);

  const filteredObservations = useMemo(() => {
    const search = query.trim().toLowerCase();

    if (!search) return observations;

    return observations.filter((item) =>
      [
        item.resourceName,
        item.resourceCode,
        item.availabilityStatus,
        item.dataSource,
        item.remarks,
        item.verifiedBy,
      ]
        .filter(Boolean)
        .some((value) =>
          String(value).toLowerCase().includes(search)
        )
    );
  }, [observations, query]);

  function changeTab(tab: VerificationTab) {
    setActiveTab(tab);
    setQuery("");
    setNotice("");
    setError("");
  }

  // Approval is now a direct action without a remarks prompt.
  async function handleApprove(
    observation: ResourceDailySnapshot
  ) {
    if (!canVerify) return;

    if (!verifierName.trim()) {
      setError("Unable to identify the logged-in verifier.");
      return;
    }

    const request: SnapshotVerificationRequest = {
      verifiedBy: verifierName,
      verificationRemarks: "",
    };

    setProcessingId(observation.id);
    setError("");
    setNotice("");

    try {
      await approveObservation(observation.id, request);

      setNotice(
        `Observation #${observation.id} approved successfully.`
      );

      await loadObservations();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setProcessingId(null);
    }
  }

  // Rejection still requires a reason for the audit trail.
  async function handleReject(
    observation: ResourceDailySnapshot
  ) {
    if (!canVerify) return;

    if (!verifierName.trim()) {
      setError("Unable to identify the logged-in verifier.");
      return;
    }

    const remarks = window.prompt(
      `Reject observation #${observation.id}.\n\nEnter the reason for rejection:`
    );

    if (remarks === null) return;

    if (!remarks.trim()) {
      setError("A rejection reason is required.");
      return;
    }

    const request: SnapshotVerificationRequest = {
      verifiedBy: verifierName,
      verificationRemarks: remarks.trim(),
    };

    setProcessingId(observation.id);
    setError("");
    setNotice("");

    try {
      await rejectObservation(observation.id, request);

      setNotice(
        `Observation #${observation.id} rejected successfully.`
      );

      await loadObservations();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setProcessingId(null);
    }
  }

  const tabs: {
    id: VerificationTab;
    label: string;
    count: number;
  }[] = [
    {
      id: "PENDING",
      label: "Pending review",
      count: counts.pending,
    },
    {
      id: "APPROVED",
      label: "Approved",
      count: counts.approved,
    },
    {
      id: "REJECTED",
      label: "Rejected",
      count: counts.rejected,
    },
  ];

  return (
    <div className="dv-page">
      <div className="dv-intro">
        <div className="dv-intro-icon">
          <ShieldCheck size={24} />
        </div>

        <div>
          <h3>Hospital data verification</h3>
          <p>
            Review daily hospital observations before they become
            eligible for genuine hospital model training.
          </p>
        </div>
      </div>

      <div className="dv-stats">
        <div className="dv-stat">
          <span className="dv-stat-icon pending">
            <Clock size={19} />
          </span>

          <div>
            <strong>{counts.pending}</strong>
            <small>Pending verification</small>
          </div>
        </div>

        <div className="dv-stat">
          <span className="dv-stat-icon approved">
            <CheckCircle2 size={19} />
          </span>

          <div>
            <strong>{counts.approved}</strong>
            <small>Approved observations</small>
          </div>
        </div>

        <div className="dv-stat">
          <span className="dv-stat-icon rejected">
            <XCircle size={19} />
          </span>

          <div>
            <strong>{counts.rejected}</strong>
            <small>Rejected observations</small>
          </div>
        </div>
      </div>

      {error && (
        <div className="dv-message error" role="alert">
          <AlertCircle size={18} />
          <span>{error}</span>
          <button onClick={() => setError("")}>×</button>
        </div>
      )}

      {notice && (
        <div className="dv-message success" role="status">
          <CheckCircle2 size={18} />
          <span>{notice}</span>
          <button onClick={() => setNotice("")}>×</button>
        </div>
      )}

      <section className="dv-panel">
        <div className="dv-panel-heading">
          <div>
            <small>VERIFICATION WORKSPACE</small>
            <h3>Observation review</h3>
            <p>
              Review recorded quantities, source details and
              verification history.
            </p>
          </div>

          <button
            className="dv-refresh"
            onClick={() => void loadObservations()}
            disabled={loading}
          >
            <RefreshCw
              size={16}
              className={loading ? "dv-spin" : ""}
            />
            Refresh
          </button>
        </div>

        <div className="dv-tabs">
          {tabs.map((tab) => (
            <button
              key={tab.id}
              className={
                activeTab === tab.id ? "active" : ""
              }
              onClick={() => changeTab(tab.id)}
            >
              {tab.label}
              <span>{tab.count}</span>
            </button>
          ))}
        </div>

        <div className="dv-toolbar">
          <label className="dv-search">
            <Search size={17} />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search resource name or code..."
            />
          </label>

          <span className="dv-result-count">
            {filteredObservations.length} observations
          </span>
        </div>

        {!canVerify && (
          <div className="dv-readonly">
            <ShieldCheck size={17} />
            You have read-only access. Verification actions are
            available to authorized administrators.
          </div>
        )}

        {loading ? (
          <div className="dv-empty">
            <RefreshCw size={22} className="dv-spin" />
            <p>Loading hospital observations...</p>
          </div>
        ) : filteredObservations.length === 0 ? (
          <div className="dv-empty">
            <Database size={27} />

            <h4>
              {activeTab === "PENDING"
                ? "No observations awaiting verification"
                : `No ${activeTab.toLowerCase()} observations`}
            </h4>

            <p>
              {query
                ? "Try a different search term."
                : "There are currently no records in this section."}
            </p>
          </div>
        ) : (
          <div className="dv-list">
            {filteredObservations.map((item) => (
              <article className="dv-observation" key={item.id}>
                <div className="dv-observation-top">
                  <div>
                    <div className="dv-resource-name">
                      <h4>{item.resourceName}</h4>

                      <span className="dv-code">
                        {item.resourceCode}
                      </span>
                    </div>

                    <p className="dv-resource-meta">
                      Resource ID #{item.resourceId}
                      {" · "}
                      Observation #{item.id}
                      {" · "}
                      {formatDate(item.snapshotDate)}
                    </p>
                  </div>

                  <span
                    className={`dv-status ${statusClass(
                      item.verificationStatus
                    )}`}
                  >
                    {item.verificationStatus || "PENDING"}
                  </span>
                </div>

                <div className="dv-quantity-grid">
                  <div>
                    <small>Total quantity</small>
                    <strong>
                      {item.totalQuantity}
                      <em>{item.unitOfMeasurement || ""}</em>
                    </strong>
                  </div>

                  <div>
                    <small>Available</small>
                    <strong className="available">
                      {item.availableQuantity}
                      <em>{item.unitOfMeasurement || ""}</em>
                    </strong>
                  </div>

                  <div>
                    <small>In use</small>
                    <strong>
                      {item.inUseQuantity}
                      <em>{item.unitOfMeasurement || ""}</em>
                    </strong>
                  </div>

                  <div>
                    <small>Unavailable</small>
                    <strong className="unavailable">
                      {item.unavailableQuantity}
                      <em>{item.unitOfMeasurement || ""}</em>
                    </strong>
                  </div>
                </div>

                <div className="dv-details">
                  <div>
                    <small>Availability status</small>
                    <b>{item.availabilityStatus || "—"}</b>
                  </div>

                  <div>
                    <small>Data reliability</small>
                    <b>{item.dataReliability || "—"}</b>
                  </div>

                  <div>
                    <small>Data source</small>
                    <b>{item.dataSource || "—"}</b>
                  </div>

                  <div>
                    <small>Recorded at</small>
                    <b>{formatDateTime(item.recordedAt)}</b>
                  </div>
                </div>

                {item.remarks && (
                  <div className="dv-remarks">
                    <small>Observation remarks</small>
                    <p>{item.remarks}</p>
                  </div>
                )}

                {item.verificationStatus !== "PENDING" && (
                  <div className="dv-audit">
                    <div>
                      <small>Verified by</small>
                      <b>{item.verifiedBy || "—"}</b>
                    </div>

                    <div>
                      <small>Verification time</small>
                      <b>{formatDateTime(item.verifiedAt)}</b>
                    </div>

                    {item.verificationRemarks && (
                      <div className="full">
                        <small>Verification remarks</small>
                        <p>{item.verificationRemarks}</p>
                      </div>
                    )}
                  </div>
                )}

                {activeTab === "PENDING" && canVerify && (
                  <div className="dv-actions">
                    <button
                      className="dv-approve"
                      disabled={processingId !== null}
                      onClick={() => void handleApprove(item)}
                    >
                      <CheckCircle2 size={16} />
                      {processingId === item.id
                        ? "Processing..."
                        : "Approve observation"}
                    </button>

                    <button
                      className="dv-reject"
                      disabled={processingId !== null}
                      onClick={() => void handleReject(item)}
                    >
                      <XCircle size={16} />
                      Reject observation
                    </button>
                  </div>
                )}
              </article>
            ))}
          </div>
        )}

        <div className="dv-footer">
          Showing {filteredObservations.length} of{" "}
          {observations.length} observations · No pagination
        </div>
      </section>
    </div>
  );
}
