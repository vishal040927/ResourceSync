
import apiClient from "./client";
import API_ENDPOINTS from "./endpoints";

import type {
  AlertActionRequest,
  AlertStatus,
  ResourceShortageAlert,
} from "../types/shortageAlerts";

export type {
  AlertActionRequest,
  AlertSeverity,
  AlertStatus,
  ResourceShortageAlert,
} from "../types/shortageAlerts";

const BASE_URL = API_ENDPOINTS.shortageAlerts;

export async function getShortageAlerts(): Promise<
  ResourceShortageAlert[]
> {
  const response = await apiClient.get<ResourceShortageAlert[]>(
    BASE_URL,
  );

  return response.data;
}

export async function getShortageAlertsByStatus(
  status: AlertStatus,
): Promise<ResourceShortageAlert[]> {
  const response = await apiClient.get<ResourceShortageAlert[]>(
    `${BASE_URL}/status/${status}`,
  );

  return response.data;
}

export async function getShortageAlertById(
  alertId: number,
): Promise<ResourceShortageAlert> {
  const response = await apiClient.get<ResourceShortageAlert>(
    `${BASE_URL}/${alertId}`,
  );

  return response.data;
}

export async function markShortageAlertAsViewed(
  alertId: number,
): Promise<ResourceShortageAlert> {
  const response = await apiClient.post<ResourceShortageAlert>(
    `${BASE_URL}/${alertId}/view`,
  );

  return response.data;
}

export async function recordShortageAlertAction(
  alertId: number,
  request: AlertActionRequest,
): Promise<ResourceShortageAlert> {
  const response = await apiClient.post<ResourceShortageAlert>(
    `${BASE_URL}/${alertId}/action`,
    request,
  );

  return response.data;
}

export async function resolveShortageAlert(
  alertId: number,
  request: AlertActionRequest,
): Promise<ResourceShortageAlert> {
  const response = await apiClient.post<ResourceShortageAlert>(
    `${BASE_URL}/${alertId}/resolve`,
    request,
  );

  return response.data;
}
