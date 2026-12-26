import { apiPost } from "./client";
import type { ResourceDailySnapshot } from "../types/snapshot";

export interface ManualObservationRequest {
  resourceId: number;
  snapshotDate: string;
  totalQuantity: number;
  availableQuantity: number;
  inUseQuantity: number;
  unavailableQuantity: number;
  availabilityStatus: string;
  dataReliability: string;
  dataSource: string;
  remarks: string;
}

export function submitManualObservation(
  request: ManualObservationRequest,
): Promise<ResourceDailySnapshot> {
  return apiPost<ResourceDailySnapshot>(
    "/api/resource-snapshots/manual",
    request,
  );
}
