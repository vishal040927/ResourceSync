
import apiClient from "./client";

import type {
  ResourceDailySnapshot,
  SnapshotVerificationRequest,
  VerificationTab,
} from "../types/dataVerification";

const BASE_URL = "/api/snapshot-verification";

function extractList(
  response: unknown,
): ResourceDailySnapshot[] {
  if (!Array.isArray(response)) {
    throw new Error("Unexpected verification response from server.");
  }

  return response as ResourceDailySnapshot[];
}

export async function getVerificationObservations(
  status: VerificationTab,
): Promise<ResourceDailySnapshot[]> {
  const endpoint = status.toLowerCase();

  const response = await apiClient.get(
    `${BASE_URL}/${endpoint}`,
  );

  return extractList(response.data);
}

export async function approveObservation(
  snapshotId: number,
  request: SnapshotVerificationRequest,
): Promise<ResourceDailySnapshot> {
  const response = await apiClient.post(
    `${BASE_URL}/${snapshotId}/approve`,
    request,
  );

  return response.data as ResourceDailySnapshot;
}

export async function rejectObservation(
  snapshotId: number,
  request: SnapshotVerificationRequest,
): Promise<ResourceDailySnapshot> {
  const response = await apiClient.post(
    `${BASE_URL}/${snapshotId}/reject`,
    request,
  );

  return response.data as ResourceDailySnapshot;
}
