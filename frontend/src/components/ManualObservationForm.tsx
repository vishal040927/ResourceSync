import { useEffect, useMemo, useState } from "react";

import { getActiveResources } from "../api/resourceApi";
import { submitManualObservation } from "../api/manualObservationApi";
import type { Resource } from "../types/resource";
import { ApiError } from "../api/client";

function getLocalDate(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");

  return `${year}-${month}-${day}`;
}

function ManualObservationForm({
  onSubmitted,
}: {
  onSubmitted: () => void;
}) {
  const [resources, setResources] = useState<Resource[]>([]);
  const [loadingResources, setLoadingResources] = useState(true);
  const [resourceError, setResourceError] = useState("");

  const [resourceId, setResourceId] = useState("");
  const [snapshotDate, setSnapshotDate] = useState(getLocalDate());

  const [totalQuantity, setTotalQuantity] = useState("");
  const [availableQuantity, setAvailableQuantity] = useState("");
  const [inUseQuantity, setInUseQuantity] = useState("");
  const [unavailableQuantity, setUnavailableQuantity] = useState("");

  const [dataReliability, setDataReliability] = useState("CONFIRMED");
  const [remarks, setRemarks] = useState("");

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  useEffect(() => {
    let active = true;

    async function loadResources() {
      setLoadingResources(true);
      setResourceError("");

      try {
        const result = await getActiveResources();

        if (!active) return;

        setResources(result);
        if (result.length > 0) {
          setResourceId(String(result[0].id));
        }
      } catch (loadError) {
        if (!active) return;

        setResourceError(
          loadError instanceof Error
            ? loadError.message
            : "Unable to load active resources.",
        );
      } finally {
        if (active) setLoadingResources(false);
      }
    }

    void loadResources();

    return () => {
      active = false;
    };
  }, []);

  const selectedResource = resources.find(
    (resource) => String(resource.id) === resourceId,
  );

  const parsedQuantities = useMemo(() => {
    const values = [
      totalQuantity,
      availableQuantity,
      inUseQuantity,
      unavailableQuantity,
    ];

    if (values.some((value) => value.trim() === "")) {
      return null;
    }

    const numbers = values.map(Number);

    if (numbers.some((value) => !Number.isFinite(value) || value < 0)) {
      return null;
    }

    return {
      total: numbers[0],
      available: numbers[1],
      inUse: numbers[2],
      unavailable: numbers[3],
    };
  }, [
    totalQuantity,
    availableQuantity,
    inUseQuantity,
    unavailableQuantity,
  ]);

  const quantityTotalMatches =
    parsedQuantities !== null &&
    Math.abs(
      parsedQuantities.available +
        parsedQuantities.inUse +
        parsedQuantities.unavailable -
        parsedQuantities.total,
    ) <= 0.000001;

  const quantitySum =
    parsedQuantities === null
      ? null
      : parsedQuantities.available +
        parsedQuantities.inUse +
        parsedQuantities.unavailable;

  function resetForm() {
    setSnapshotDate(getLocalDate());
    setTotalQuantity("");
    setAvailableQuantity("");
    setInUseQuantity("");
    setUnavailableQuantity("");
    setDataReliability("CONFIRMED");
    setRemarks("");
  }

  async function handleSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setSuccess("");

    if (!resourceId || !selectedResource) {
      setError("Select an active resource.");
      return;
    }

    if (!snapshotDate || snapshotDate > getLocalDate()) {
      setError("Select a valid observation date. Future dates are not allowed.");
      return;
    }

    if (!parsedQuantities) {
      setError("Enter all four quantities as valid non-negative numbers.");
      return;
    }

    if (!quantityTotalMatches) {
      setError(
        "Total quantity must equal Available + In Use + Unavailable.",
      );
      return;
    }

    if (remarks.length > 500) {
      setError("Remarks cannot exceed 500 characters.");
      return;
    }

    setSubmitting(true);

    try {
      const result = await submitManualObservation({
        resourceId: Number(resourceId),
        snapshotDate,
        totalQuantity: parsedQuantities.total,
        availableQuantity: parsedQuantities.available,
        inUseQuantity: parsedQuantities.inUse,
        unavailableQuantity: parsedQuantities.unavailable,
        availabilityStatus: "PENDING_CALCULATION",
        dataReliability,
        dataSource: "HOSPITAL_MANUAL_ENTRY",
        remarks: remarks.trim(),
      });

      setSuccess(
        `Observation #${result.id} submitted successfully and is awaiting verification.`,
      );

      resetForm();
      onSubmitted();
    } catch (submitError) {
      let message =
        submitError instanceof Error
          ? submitError.message
          : "The observation could not be submitted.";

      if (
        submitError instanceof ApiError &&
        submitError.status === 409
      ) {
        message =
          "An observation may already exist for this resource and date. Check the verification records.";
      }

      setError(message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="workspace-section manual-observation-section">
      <div className="section-heading">
        <div>
          <h2>Record resource observation</h2>
          <p>
            Submit genuine hospital resource quantities for review and
            verification.
          </p>
        </div>
      </div>

      <div className="manual-observation-policy">
        <strong>Submission and approval policy</strong>
        <p>
          Submitted observations enter the pending verification queue.
          They do not directly change current resource status. An authorized
          manager or administrator must approve them.
        </p>
      </div>

      {resourceError && (
        <div className="manual-observation-error" role="alert">
          {resourceError}
        </div>
      )}

      {error && (
        <div className="manual-observation-error" role="alert">
          {error}
        </div>
      )}

      {success && (
        <div className="manual-observation-success" role="status">
          {success}
        </div>
      )}

      <form className="manual-observation-form" onSubmit={handleSubmit}>
        <div className="manual-observation-grid">
          <div className="manual-field manual-field-wide">
            <label htmlFor="observation-resource">Resource</label>
            <select
              id="observation-resource"
              value={resourceId}
              onChange={(event) => setResourceId(event.target.value)}
              disabled={loadingResources || resources.length === 0}
              required
            >
              {loadingResources ? (
                <option value="">Loading active resources...</option>
              ) : resources.length === 0 ? (
                <option value="">No active resources available</option>
              ) : (
                resources.map((resource) => (
                  <option key={resource.id} value={resource.id}>
                    {resource.resourceName} ({resource.resourceCode}) —{" "}
                    {resource.categoryName}
                  </option>
                ))
              )}
            </select>

            {selectedResource && (
              <span className="manual-field-hint">
                Department: {selectedResource.departmentName} · Unit:{" "}
                {selectedResource.unitOfMeasurement}
              </span>
            )}
          </div>

          <div className="manual-field">
            <label htmlFor="observation-date">Observation date</label>
            <input
              id="observation-date"
              type="date"
              value={snapshotDate}
              max={getLocalDate()}
              onChange={(event) => setSnapshotDate(event.target.value)}
              required
            />
          </div>

          <div className="manual-field">
            <label htmlFor="observation-reliability">Data reliability</label>
            <select
              id="observation-reliability"
              value={dataReliability}
              onChange={(event) => setDataReliability(event.target.value)}
              required
            >
              <option value="CONFIRMED">Confirmed</option>
              <option value="ESTIMATED">Estimated</option>
              <option value="UNKNOWN">Unknown</option>
            </select>
          </div>
        </div>

        <div className="manual-quantity-heading">
          <div>
            <h3>Resource quantities</h3>
            <p>
              Enter quantities in the selected resource's unit of measurement.
            </p>
          </div>
          {selectedResource && (
            <span>{selectedResource.unitOfMeasurement}</span>
          )}
        </div>

        <div className="manual-observation-grid manual-quantity-grid">
          <div className="manual-field">
            <label htmlFor="quantity-total">Total quantity</label>
            <input
              id="quantity-total"
              type="number"
              min="0"
              step="any"
              value={totalQuantity}
              onChange={(event) => setTotalQuantity(event.target.value)}
              required
            />
          </div>

          <div className="manual-field">
            <label htmlFor="quantity-available">Available quantity</label>
            <input
              id="quantity-available"
              type="number"
              min="0"
              step="any"
              value={availableQuantity}
              onChange={(event) => setAvailableQuantity(event.target.value)}
              required
            />
          </div>

          <div className="manual-field">
            <label htmlFor="quantity-in-use">In-use quantity</label>
            <input
              id="quantity-in-use"
              type="number"
              min="0"
              step="any"
              value={inUseQuantity}
              onChange={(event) => setInUseQuantity(event.target.value)}
              required
            />
          </div>

          <div className="manual-field">
            <label htmlFor="quantity-unavailable">Unavailable quantity</label>
            <input
              id="quantity-unavailable"
              type="number"
              min="0"
              step="any"
              value={unavailableQuantity}
              onChange={(event) =>
                setUnavailableQuantity(event.target.value)
              }
              required
            />
          </div>
        </div>

        <div
          className={
            quantityTotalMatches
              ? "manual-quantity-check valid"
              : "manual-quantity-check"
          }
          aria-live="polite"
        >
          {quantitySum === null
            ? "Enter all quantities to validate the total."
            : quantityTotalMatches
              ? "Quantity check passed: available + in use + unavailable equals total."
              : `Quantity check: components total ${quantitySum.toLocaleString()}, but total entered is ${parsedQuantities?.total.toLocaleString()}.`}
        </div>

        <div className="manual-field manual-remarks-field">
          <label htmlFor="observation-remarks">Remarks (optional)</label>
          <textarea
            id="observation-remarks"
            value={remarks}
            onChange={(event) => setRemarks(event.target.value)}
            maxLength={500}
            rows={4}
            placeholder="Add the source or context of this observation..."
          />
          <span className="manual-field-hint">
            {remarks.length}/500 characters
          </span>
        </div>

        <div className="manual-observation-footer">
          <div className="manual-source-note">
            Data source: <strong>HOSPITAL_MANUAL_ENTRY</strong>
          </div>

          <button
            type="submit"
            className="manual-submit-button"
            disabled={
              submitting ||
              loadingResources ||
              resources.length === 0 ||
              !quantityTotalMatches
            }
          >
            {submitting ? "Submitting..." : "Submit for verification"}
          </button>
        </div>
      </form>
    </section>
  );
}

export default ManualObservationForm;
