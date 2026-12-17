
export type AlertStatus =
  | "NEW"
  | "VIEWED"
  | "IN_PROGRESS"
  | "RESOLVED";

export type AlertSeverity =
  | "CRITICAL"
  | "HIGH"
  | "MEDIUM"
  | "LOW";

export interface ResourceShortageAlert {
  id: number;
  resourceId: number | null;
  resourceName: string | null;
  resourceCode: string | null;
  departmentName: string | null;
  departmentCode: string | null;
  alertKey: string;
  datasetMode: string;
  alertType: string;
  severity: AlertSeverity | string;
  message: string;
  predictedShortageDate: string | null;
  predictedAvailableQuantity: number | null;
  availabilityPercentage: number | null;
  safetyThresholdPercentage: number | null;
  alertStatus: AlertStatus;
  viewedBy: string | null;
  viewedAt: string | null;
  actionTakenBy: string | null;
  actionTakenAt: string | null;
  actionRemarks: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface AlertActionRequest {
  remarks: string;
}
