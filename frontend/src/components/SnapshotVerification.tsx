
import { useCallback, useEffect, useState } from "react";

import {
  approveSnapshot,
  getApprovedSnapshots,
  getPendingSnapshots,
  getRejectedSnapshots,
  rejectSnapshot,
} from "../api/snapshotApi";

import { useAuth } from "../context/useAuth";
import type { ResourceDailySnapshot } from "../types/snapshot";
import { getSnapshotProvenanceState } from "../utils/snapshotProvenance";

type QueueTab = "PENDING" | "APPROVED" | "REJECTED";
type VerificationAction = "APPROVE" | "REJECT";

function formatDate(value: string | null): string {
  if (!value) return "Not recorded";

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) return value;

  return date.toLocaleString();
}

function formatQuantity(value: number | null, unit: string): string {
  if (value === null || value === undefined) {
    return "Not recorded";
  }

  return `${value.toLocaleString()} ${unit || ""}`.trim();
}

function SnapshotVerification({
  refreshSignal = 0,
  onVerified,
}: {
  refreshSignal?: number;
  onVerified?: () => void;
}) {
  const { user } = useAuth();

  const [activeTab, setActiveTab] = useState<QueueTab>("PENDING");
  const [snapshots, setSnapshots] = useState<ResourceDailySnapshot[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [actionError, setActionError] = useState("");
  const [successMessage, setSuccessMessage] = useState("");
  const [busyId, setBusyId] = useState<number | null>(null);

  const [selectedSnapshotId, setSelectedSnapshotId] =
    useState<number | null>(null);
  const [selectedAction, setSelectedAction] =
    useState<VerificationAction | null>(null);
  const [verificationRemarks, setVerificationRemarks] = useState("");

  const canVerify =
    user?.role === "ADMIN" || user?.role === "MANAGER";

  const loadSnapshots = useCallback(async () => {
    setLoading(true);
    setLoadError("");

    try {
      let result: ResourceDailySnapshot[];

      switch (activeTab) {
        case "APPROVED":
          result = await getApprovedSnapshots();
          break;
        case "REJECTED":
          result = await getRejectedSnapshots();
          break;
        default:
          result = await getPendingSnapshots();
      }

      setSnapshots(result);
    } catch (error) {
      setSnapshots([]);
      setLoadError(
        error instanceof Error
          ? error.message
          : "Unable to load verification records.",
      );
    } finally {
      setLoading(false);
    }
  }, [activeTab]);

  useEffect(() => {
    void Promise.resolve().then(() => loadSnapshots());
  }, [loadSnapshots, refreshSignal]);

  function openAction(
    snapshotId: number,
    action: VerificationAction,
  ) {
    const target = snapshots.find((s) => s.id === snapshotId);
    if (
      action === "APPROVE" &&
      (!target || getSnapshotProvenanceState(target).approvalBlocked)
    ) {
      return;
    }

    setSelectedSnapshotId(snapshotId);
    setSelectedAction(action);
    setVerificationRemarks("");
    setActionError("");
    setSuccessMessage("");
  }

  function closeAction() {
    setSelectedSnapshotId(null);
    setSelectedAction(null);
    setVerificationRemarks("");
    setActionError("");
  }

  async function submitVerification() {
    if (
      selectedSnapshotId === null ||
      selectedAction === null ||
      !user
    ) {
      return;
    }

    if (selectedAction === "APPROVE") {
      const target = snapshots.find((s) => s.id === selectedSnapshotId);
      if (!target || getSnapshotProvenanceState(target).approvalBlocked) {
        setActionError(
          "This observation cannot be approved until provenance is verified.",
        );
        return;
      }
    }

    const remarks = verificationRemarks.trim();

    if (selectedAction === "REJECT" && !remarks) {
      setActionError("A rejection reason is required.");
      return;
    }

    setBusyId(selectedSnapshotId);
    setActionError("");
    setSuccessMessage("");

    try {
      const request = {
        verifiedBy: user.fullName || user.username,
        verificationRemarks: remarks,
      };

      if (selectedAction === "APPROVE") {
        await approveSnapshot(selectedSnapshotId, request);
        setSuccessMessage("Observation approved successfully.");
      } else {
        await rejectSnapshot(selectedSnapshotId, request);
        setSuccessMessage("Observation rejected successfully.");
      }

      closeAction();
      await loadSnapshots();
      onVerified?.();
    } catch (error) {
      setActionError(
        error instanceof Error
          ? error.message
          : "The verification action could not be completed.",
      );
    } finally {
      setBusyId(null);
    }
  }

  function changeTab(tab: QueueTab) {
    setActiveTab(tab);
    setSelectedSnapshotId(null);
    setSelectedAction(null);
    setVerificationRemarks("");
    setActionError("");
    setSuccessMessage("");
  }

  return (
    <section className="workspace-section verification-section">
      <div className="section-heading verification-heading">
        <div>
          <h2>Data verification</h2>
          <p>
            Review genuine hospital observations before they are accepted
            into operational status.
          </p>
        </div>

        <button
          type="button"
          className="verification-refresh"
          onClick={() => void loadSnapshots()}
          disabled={loading}
        >
          {loading ? "Refreshing..." : "Refresh"}
        </button>
      </div>

      <div className="verification-policy">
        <strong>Approval control</strong>
        <p>
          Only approved observations recorded for today can update the
          current resource status. Historical observations remain in the
          verification record.
        </p>
      </div>

      <div className="verification-tabs" role="tablist">
        {(["PENDING", "APPROVED", "REJECTED"] as QueueTab[]).map((tab) => (
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === tab}
            className={
              activeTab === tab
                ? "verification-tab active"
                : "verification-tab"
            }
            key={tab}
            onClick={() => changeTab(tab)}
          >
            {tab.charAt(0) + tab.slice(1).toLowerCase()}
          </button>
        ))}
      </div>

      {successMessage && (
        <div className="verification-success" role="status">
          {successMessage}
        </div>
      )}

      {loadError && (
        <div className="verification-error" role="alert">
          {loadError}
        </div>
      )}

      {actionError && (
        <div className="verification-error" role="alert">
          {actionError}
        </div>
      )}

      {loading ? (
        <div className="verification-empty">
          Loading verification records...
        </div>
      ) : snapshots.length === 0 ? (
        <div className="verification-empty">
          <strong>No {activeTab.toLowerCase()} observations</strong>
          <p>
            There are currently no records in this verification queue.
          </p>
        </div>
      ) : (
        <div className="verification-list">
          {snapshots.map((snapshot) => (
            <SnapshotVerificationCard
              key={snapshot.id}
              snapshot={snapshot}
              canVerify={canVerify}
              selectedAction={
                selectedSnapshotId === snapshot.id ? selectedAction : null
              }
              verificationRemarks={verificationRemarks}
              busyId={busyId}
              onOpenAction={openAction}
              onCloseAction={closeAction}
              onRemarksChange={setVerificationRemarks}
              onSubmit={() => void submitVerification()}
            />
          ))}
        </div>
      )}
    </section>
  );
}

export function SnapshotVerificationCard({
  snapshot,
  canVerify,
  selectedAction,
  verificationRemarks,
  busyId,
  onOpenAction,
  onCloseAction,
  onRemarksChange,
  onSubmit,
}: {
  snapshot: ResourceDailySnapshot;
  canVerify: boolean;
  selectedAction: VerificationAction | null;
  verificationRemarks: string;
  busyId: number | null;
  onOpenAction: (snapshotId: number, action: VerificationAction) => void;
  onCloseAction: () => void;
  onRemarksChange: (value: string) => void;
  onSubmit: () => void;
}) {
  const actionOpen = selectedAction !== null;
  const provenance = getSnapshotProvenanceState(snapshot);

  return (
    <article
      className={`verification-card${provenance.approvalBlocked ? " verification-card-quarantined" : ""}`}
    >
      <div className="verification-card-header">
        <div>
          <span className="verification-record-id">
            OBSERVATION #{snapshot.id}
          </span>
          <h3>{snapshot.resourceName}</h3>
          <p>
            {snapshot.resourceCode} · {snapshot.unitOfMeasurement}
          </p>
        </div>

        <div className="verification-header-badges">
          {provenance.statusLabel && (
            <span className="verification-quarantine-badge">
              {provenance.statusLabel}
            </span>
          )}
          <span
            className={`verification-status status-${snapshot.verificationStatus.toLowerCase()}`}
          >
            {snapshot.verificationStatus}
          </span>
        </div>
      </div>

      {provenance.warningMessage && (
        <div className="verification-quarantine-warning" role="alert">
          <strong>{provenance.warningTitle}</strong>
          <p>{provenance.warningMessage}</p>
          {snapshot.provenanceNotes && <p>{snapshot.provenanceNotes}</p>}
        </div>
      )}

      <div className="verification-metadata">
        <div>
          <span>Observation date</span>
          <strong>{snapshot.snapshotDate}</strong>
        </div>
        <div>
          <span>Recorded at</span>
          <strong>{formatDate(snapshot.recordedAt)}</strong>
        </div>
        <div>
          <span>Data source</span>
          <strong>{snapshot.dataSource || "Not recorded"}</strong>
        </div>
        <div>
          <span>Reliability</span>
          <strong>{snapshot.dataReliability || "Unknown"}</strong>
        </div>
        <div>
          <span>Availability status</span>
          <strong>{snapshot.availabilityStatus || "Unknown"}</strong>
        </div>
        <div>
          <span>Dataset</span>
          <strong>{snapshot.datasetMode || "Not recorded"}</strong>
        </div>
      </div>

      <div className="verification-quantities">
        <div>
          <span>Total</span>
          <strong>
            {formatQuantity(snapshot.totalQuantity, snapshot.unitOfMeasurement)}
          </strong>
        </div>
        <div>
          <span>Available</span>
          <strong>
            {formatQuantity(
              snapshot.availableQuantity,
              snapshot.unitOfMeasurement,
            )}
          </strong>
        </div>
        <div>
          <span>In use</span>
          <strong>
            {formatQuantity(snapshot.inUseQuantity, snapshot.unitOfMeasurement)}
          </strong>
        </div>
        <div>
          <span>Unavailable</span>
          <strong>
            {formatQuantity(
              snapshot.unavailableQuantity,
              snapshot.unitOfMeasurement,
            )}
          </strong>
        </div>
      </div>

      {snapshot.remarks && (
        <div className="verification-submission-remarks">
          <span>Submission remarks</span>
          <p>{snapshot.remarks}</p>
        </div>
      )}

      {snapshot.verificationStatus !== "PENDING" && (
        <div className="verification-history">
          <p>
            <strong>Verified by:</strong>{" "}
            {snapshot.verifiedBy || "Not recorded"}
          </p>
          <p>
            <strong>Verified at:</strong> {formatDate(snapshot.verifiedAt)}
          </p>
          {snapshot.verificationRemarks && (
            <p>
              <strong>Verification remarks:</strong>{" "}
              {snapshot.verificationRemarks}
            </p>
          )}
        </div>
      )}

      {snapshot.verificationStatus === "PENDING" && canVerify && (
        <div className="verification-actions">
          {!actionOpen ? (
            <>
              <button
                type="button"
                className="verification-approve"
                disabled={provenance.approvalBlocked}
                title={provenance.approveDisabledReason ?? undefined}
                onClick={() => onOpenAction(snapshot.id, "APPROVE")}
              >
                Approve observation
              </button>
              <button
                type="button"
                className="verification-reject"
                onClick={() => onOpenAction(snapshot.id, "REJECT")}
              >
                Reject observation
              </button>
              {provenance.approveDisabledReason && (
                <p className="verification-disabled-note">
                  {provenance.approveDisabledReason}. Rejection remains
                  available for audit review.
                </p>
              )}
            </>
          ) : (
            <div className="verification-action-form">
              <label htmlFor={`remarks-${snapshot.id}`}>
                {selectedAction === "REJECT"
                  ? "Rejection reason (required)"
                  : "Approval remarks (optional)"}
              </label>

              <textarea
                id={`remarks-${snapshot.id}`}
                value={verificationRemarks}
                onChange={(event) => onRemarksChange(event.target.value)}
                maxLength={500}
                rows={3}
                placeholder={
                  selectedAction === "REJECT"
                    ? "Explain why this observation is being rejected..."
                    : "Add any verification notes..."
                }
              />

              <div className="verification-form-footer">
                <span>{verificationRemarks.length}/500 characters</span>

                <div>
                  <button
                    type="button"
                    className="verification-cancel"
                    onClick={onCloseAction}
                    disabled={busyId !== null}
                  >
                    Cancel
                  </button>

                  <button
                    type="button"
                    className={
                      selectedAction === "APPROVE"
                        ? "verification-approve"
                        : "verification-reject"
                    }
                    onClick={onSubmit}
                    disabled={
                      busyId !== null ||
                      (selectedAction === "APPROVE" &&
                        provenance.approvalBlocked)
                    }
                  >
                    {busyId === snapshot.id
                      ? "Submitting..."
                      : selectedAction === "APPROVE"
                        ? "Confirm approval"
                        : "Confirm rejection"}
                  </button>
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {snapshot.verificationStatus === "PENDING" && !canVerify && (
        <p className="verification-readonly">
          Read-only access. Your account cannot approve or reject observations.
        </p>
      )}
    </article>
  );
}

export default SnapshotVerification;
