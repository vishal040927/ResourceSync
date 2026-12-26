export type VerificationStatus = "PENDING" | "APPROVED" | "REJECTED";

export interface ResourceDailySnapshot {
  id: number;
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  unitOfMeasurement: string;
  snapshotDate: string;

  totalQuantity: number | null;
  availableQuantity: number | null;
  inUseQuantity: number | null;
  unavailableQuantity: number | null;

  availabilityStatus: string;
  dataReliability: string;
  dataSource: string;
  remarks: string | null;
  datasetMode: string;

  verificationStatus: VerificationStatus;
  verifiedBy: string | null;
  verifiedAt: string | null;
  verificationRemarks: string | null;

  recordedAt: string;
  provenanceStatus?: string | null;
  quarantined?: boolean | null;
  provenanceNotes?: string | null;
}

export interface SnapshotVerificationRequest {
  verifiedBy: string;
  verificationRemarks: string;
}