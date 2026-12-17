export interface HospitalResource {
  id: number;
  resourceName: string;
  resourceCode: string;
  description: string | null;
  unitOfMeasurement: string | null;
  departmentId: number;
  departmentName: string;
  categoryId: number;
  categoryName: string;
  active: boolean;
}

export interface DailyResourceEntryRequest {
  resourceId: number;
  snapshotDate: string;
  totalQuantity: number;
  availableQuantity: number;
  inUseQuantity: number;
  unavailableQuantity: number;
  availabilityStatus: string;
  dataReliability: "ESTIMATED" | "UNKNOWN";
  dataSource: string;
  remarks: string;
}

export interface DailyResourceEntryResponse {
  id: number;
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  snapshotDate: string;
  totalQuantity: number;
  availableQuantity: number;
  inUseQuantity: number;
  unavailableQuantity: number;
  availabilityStatus: string;
  dataReliability: string;
  dataSource: string;
  remarks: string | null;
  datasetMode: string;
  verificationStatus: string;
  recordedAt: string;
}