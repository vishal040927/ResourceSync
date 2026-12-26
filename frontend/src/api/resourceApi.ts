import { apiGet, apiPatch, apiPost, apiPut } from "./client";

import type {
  AlertActionRequest,
  Resource,
  ResourceCurrentStatus,
  ResourceCategory,
  SafetyThresholdUpdateRequest,
  ShortageAlert,
  ShortageAlertStatus,
} from "../types/resource";

export function getActiveResources(): Promise<Resource[]> {
  return apiGet<Resource[]>("/api/resources/active");
}

export function getCurrentResourceStatuses(): Promise<ResourceCurrentStatus[]> {
  return apiGet<ResourceCurrentStatus[]>("/api/resource-status");
}

export function getActiveResourceCategories(): Promise<ResourceCategory[]> {
  return apiGet<ResourceCategory[]>("/api/resource-categories/active");
}

export function updateResourceSafetyThreshold(
  resourceId: number,
  safetyThresholdPercentage: number,
): Promise<Resource> {
  const payload: SafetyThresholdUpdateRequest = {
    safetyThresholdPercentage,
  };

  return apiPatch<Resource>(
    `/api/resources/${resourceId}/safety-threshold`,
    payload,
  );
}

export function getShortageAlerts(): Promise<ShortageAlert[]> {
  return apiGet<ShortageAlert[]>("/api/shortage-alerts");
}

export function getShortageAlertsByStatus(
  status: ShortageAlertStatus,
): Promise<ShortageAlert[]> {
  return apiGet<ShortageAlert[]>(
    `/api/shortage-alerts/status/${encodeURIComponent(status)}`,
  );
}

export function markShortageAlertViewed(
  alertId: number,
): Promise<ShortageAlert> {
  return apiPost<ShortageAlert>(`/api/shortage-alerts/${alertId}/view`);
}

export function recordShortageAlertAction(
  alertId: number,
  request: AlertActionRequest,
): Promise<ShortageAlert> {
  return apiPost<ShortageAlert>(
    `/api/shortage-alerts/${alertId}/action`,
    request,
  );
}

export function resolveShortageAlert(
  alertId: number,
  request: AlertActionRequest,
): Promise<ShortageAlert> {
  return apiPost<ShortageAlert>(
    `/api/shortage-alerts/${alertId}/resolve`,
    request,
  );
}

export interface OperationalEvaluationResult {
  eligibleResourcesEvaluated: number;
  alertsCreated: number;
  skippedDuplicates: number;
  skippedNoThresholdOrData: number;
  createdAlertIds: number[];
  message: string;
}

export function evaluateOperationalThresholds(): Promise<OperationalEvaluationResult> {
  return apiPost<OperationalEvaluationResult>(
    "/api/shortage-alerts/evaluate-operational",
  );
}

export interface CategorySafetyThreshold {
  id: number;
  assetClass: "BED" | "OXYGEN" | "MEDICINE";
  categoryLabel: string;
  configurationScope: string;
  ruleType: string;
  ruleDescription: string;
  comparisonOperator: string;
  thresholdValue: number | null;
  measurementUnit: string;
  numericEditable: boolean;
  enabled: boolean;
  updatedBy: string | null;
  updatedAt: string | null;
}

export function getCategorySafetyThresholds(
  scope = "SYNTHETIC_EXPERIMENT",
): Promise<CategorySafetyThreshold[]> {
  return apiGet<CategorySafetyThreshold[]>(
    `/api/category-thresholds?scope=${encodeURIComponent(scope)}`,
  );
}

export function updateCategorySafetyThreshold(
  assetClass: "BED" | "OXYGEN" | "MEDICINE",
  payload: { thresholdValue?: number | null; enabled?: boolean },
  scope = "SYNTHETIC_EXPERIMENT",
): Promise<CategorySafetyThreshold> {
  return apiPut<CategorySafetyThreshold>(
    `/api/category-thresholds/${assetClass}?scope=${encodeURIComponent(scope)}`,
    payload,
  );
}
