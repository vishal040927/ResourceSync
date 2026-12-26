import { apiGet, apiPost } from "./client";
import type {
  ResourceDailySnapshot,
  SnapshotVerificationRequest,
} from "../types/snapshot";

export function getPendingSnapshots(): Promise<ResourceDailySnapshot[]> {
  return apiGet<ResourceDailySnapshot[]>(
    "/api/snapshot-verification/pending",
  );
}

export function getApprovedSnapshots(): Promise<ResourceDailySnapshot[]> {
  return apiGet<ResourceDailySnapshot[]>(
    "/api/snapshot-verification/approved",
  );
}

export function getRejectedSnapshots(): Promise<ResourceDailySnapshot[]> {
  return apiGet<ResourceDailySnapshot[]>(
    "/api/snapshot-verification/rejected",
  );
}

export function approveSnapshot(
  snapshotId: number,
  request: SnapshotVerificationRequest,
): Promise<ResourceDailySnapshot> {
  return apiPost<ResourceDailySnapshot>(
    `/api/snapshot-verification/${snapshotId}/approve`,
    request,
  );
}

const OPERATIONAL_DATASET_MODE = "GENUINE_HOSPITAL";

export type HistoryDatasetMode = "GENUINE_HOSPITAL" | "SYNTHETIC_EXPERIMENT";

export function getAllSnapshots(
  datasetMode: HistoryDatasetMode = OPERATIONAL_DATASET_MODE,
): Promise<ResourceDailySnapshot[]> {
  return apiGet<ResourceDailySnapshot[]>(
    `/api/resource-snapshots?datasetMode=${datasetMode}`,
  );
}

export function getSnapshotsByResource(
  resourceId: number,
): Promise<ResourceDailySnapshot[]> {
  return apiGet<ResourceDailySnapshot[]>(
    `/api/resource-snapshots/resource/${resourceId}?datasetMode=${OPERATIONAL_DATASET_MODE}`,
  );
}

export function getSnapshotsByDate(
  snapshotDate: string,
): Promise<ResourceDailySnapshot[]> {
  return apiGet<ResourceDailySnapshot[]>(
    `/api/resource-snapshots/date/${encodeURIComponent(snapshotDate)}?datasetMode=${OPERATIONAL_DATASET_MODE}`,
  );
}

export function getSnapshotsByDateRange(
  startDate: string,
  endDate: string,
): Promise<ResourceDailySnapshot[]> {
  const params = new URLSearchParams({
    startDate,
    endDate,
    datasetMode: OPERATIONAL_DATASET_MODE,
  });

  return apiGet<ResourceDailySnapshot[]>(
    `/api/resource-snapshots/range?${params.toString()}`,
  );
}

export function getSnapshotsByResourceAndDateRange(
  resourceId: number,
  startDate: string,
  endDate: string,
): Promise<ResourceDailySnapshot[]> {
  const params = new URLSearchParams({
    startDate,
    endDate,
    datasetMode: OPERATIONAL_DATASET_MODE,
  });

  return apiGet<ResourceDailySnapshot[]>(
    `/api/resource-snapshots/resource/${resourceId}/range?${params.toString()}`,
  );
}

export type HistoryCategory = "Beds" | "Oxygen" | "Medicines";

export interface UnifiedHistoryRecord {
  uid: string;
  id: number;
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  category: HistoryCategory;
  observationDate: string;
  unitOfMeasurement: string;
  quantitySummary: string;
  verificationStatus: string;
  operationallyEligible: boolean;
  dataReliability: string;
  dataSource: string;
  recordedAt: string | null;
  verifiedBy: string | null;
  verifiedAt: string | null;
  remarks: string | null;
  verificationRemarks: string | null;
}

interface OxygenHistoryItem {
  id: number;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  observationDate: string;
  unitOfMeasurement: string;
  openingStock: number | null;
  consumptionQuantity: number | null;
  closingStock: number | null;
  avgFlowRate: number | null;
  flowUnit: string | null;
  dataReliability: string;
  dataSource: string;
  remarks: string | null;
  verificationStatus: string;
  verifiedBy: string | null;
  verifiedAt: string | null;
  verificationRemarks: string | null;
  recordedAt: string | null;
}

interface MedicineHistoryItem {
  id: number;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  observationDate: string;
  unitOfMeasurement: string;
  openingStock: number | null;
  quantityIssuedDispensed: number | null;
  closingStock: number | null;
  stockoutFlag: boolean | null;
  dataReliability: string;
  dataSource: string;
  remarks: string | null;
  verificationStatus: string;
  verifiedBy: string | null;
  verifiedAt: string | null;
  verificationRemarks: string | null;
  recordedAt: string | null;
}

function fmtNum(v: number | null): string {
  if (v === null || !Number.isFinite(v)) return "—";
  return v.toLocaleString("en-IN", { maximumFractionDigits: 2 });
}

export async function getUnifiedObservationHistory(): Promise<UnifiedHistoryRecord[]> {
  const [bedsGen, bedsSyn, oxyGen, oxySyn, medGen, medSyn] = await Promise.all([
    getAllSnapshots("GENUINE_HOSPITAL"),
    getAllSnapshots("SYNTHETIC_EXPERIMENT"),
    apiGet<OxygenHistoryItem[]>("/api/oxygen-observations?datasetMode=GENUINE_HOSPITAL"),
    apiGet<OxygenHistoryItem[]>("/api/oxygen-observations?datasetMode=SYNTHETIC_EXPERIMENT"),
    apiGet<MedicineHistoryItem[]>("/api/medicine-observations?datasetMode=GENUINE_HOSPITAL"),
    apiGet<MedicineHistoryItem[]>("/api/medicine-observations?datasetMode=SYNTHETIC_EXPERIMENT"),
  ]);

  const records: UnifiedHistoryRecord[] = [];

  for (const b of [...bedsGen, ...bedsSyn]) {
    const eligible =
      b.datasetMode === "GENUINE_HOSPITAL" &&
      !b.quarantined &&
      b.provenanceStatus === "CONFIRMED_GENUINE" &&
      b.verificationStatus === "APPROVED";
    records.push({
      uid: `BED-${b.id}`,
      id: b.id,
      resourceId: b.resourceId,
      resourceName: b.resourceName,
      resourceCode: b.resourceCode,
      category: "Beds",
      observationDate: b.snapshotDate,
      unitOfMeasurement: b.unitOfMeasurement,
      quantitySummary: `Total ${fmtNum(b.totalQuantity)} · Avail ${fmtNum(b.availableQuantity)} · Occ ${fmtNum(b.inUseQuantity)} · Unavail ${fmtNum(b.unavailableQuantity)} ${b.unitOfMeasurement}`,
      verificationStatus: b.verificationStatus,
      operationallyEligible: eligible,
      dataReliability: b.dataReliability,
      dataSource: b.dataSource,
      recordedAt: b.recordedAt,
      verifiedBy: b.verifiedBy,
      verifiedAt: b.verifiedAt,
      remarks: b.remarks,
      verificationRemarks: b.verificationRemarks,
    });
  }

  for (const o of [...oxyGen, ...oxySyn]) {
    const isFlow = o.avgFlowRate !== null;
    const summary = isFlow
      ? `Avg flow ${fmtNum(o.avgFlowRate)} ${o.flowUnit || o.unitOfMeasurement}`
      : `Open ${fmtNum(o.openingStock)} · Cons ${fmtNum(o.consumptionQuantity)} · Close ${fmtNum(o.closingStock)} ${o.unitOfMeasurement}`;
    records.push({
      uid: `OXY-${o.id}`,
      id: o.id,
      resourceId: o.resourceId,
      resourceName: o.resourceName,
      resourceCode: o.resourceCode,
      category: "Oxygen",
      observationDate: o.observationDate,
      unitOfMeasurement: o.unitOfMeasurement,
      quantitySummary: summary,
      verificationStatus: o.verificationStatus,
      operationallyEligible: false,
      dataReliability: o.dataReliability,
      dataSource: o.dataSource,
      recordedAt: o.recordedAt,
      verifiedBy: o.verifiedBy,
      verifiedAt: o.verifiedAt,
      remarks: o.remarks,
      verificationRemarks: o.verificationRemarks,
    });
  }

  for (const m of [...medGen, ...medSyn]) {
    const summary = `Open ${fmtNum(m.openingStock)} · Issued ${fmtNum(m.quantityIssuedDispensed)} · Close ${fmtNum(m.closingStock)} ${m.unitOfMeasurement}${m.stockoutFlag ? " (Stockout)" : ""}`;
    records.push({
      uid: `MED-${m.id}`,
      id: m.id,
      resourceId: m.resourceId,
      resourceName: m.resourceName,
      resourceCode: m.resourceCode,
      category: "Medicines",
      observationDate: m.observationDate,
      unitOfMeasurement: m.unitOfMeasurement,
      quantitySummary: summary,
      verificationStatus: m.verificationStatus,
      operationallyEligible: false,
      dataReliability: m.dataReliability,
      dataSource: m.dataSource,
      recordedAt: m.recordedAt,
      verifiedBy: m.verifiedBy,
      verifiedAt: m.verifiedAt,
      remarks: m.remarks,
      verificationRemarks: m.verificationRemarks,
    });
  }

  return records.sort(
    (a, b) =>
      b.observationDate.localeCompare(a.observationDate) || b.id - a.id,
  );
}

export function rejectSnapshot(
  snapshotId: number,
  request: SnapshotVerificationRequest,
): Promise<ResourceDailySnapshot> {
  return apiPost<ResourceDailySnapshot>(
    `/api/snapshot-verification/${snapshotId}/reject`,
    request,
  );
}