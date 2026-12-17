
export type VerificationStatus = "PENDING" | "APPROVED" | "REJECTED";

export type UserRole =
  | "ADMIN"
  | "HOSPITAL_ADMINISTRATOR"
  | "DATA_ANALYST";

export interface ResourceDailySnapshot {
  id: number;
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  unitOfMeasurement: string | null;
  snapshotDate: string;

  totalQuantity: number;
  availableQuantity: number;
  inUseQuantity: number;
  unavailableQuantity: number;

  availabilityStatus: string;
  dataReliability: string;
  dataSource: string | null;
  remarks: string | null;
  datasetMode: string;

  verificationStatus: VerificationStatus | null;
  verifiedBy: string | null;
  verifiedAt: string | null;
  verificationRemarks: string | null;
  recordedAt: string | null;
}

export interface SnapshotVerificationRequest {
  verifiedBy: string;
  verificationRemarks: string;
}

export interface VerificationCounts {
  pending: number;
  approved: number;
  rejected: number;
}

export type VerificationTab =
  | "PENDING"
  | "APPROVED"
  | "REJECTED";
