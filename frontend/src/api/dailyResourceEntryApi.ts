
import apiClient from "./client";
import API_ENDPOINTS from "./endpoints";

import type {
  HospitalResource,
  DailyResourceEntryRequest,
  DailyResourceEntryResponse,
} from "../types/dailyResourceEntry";

// Load active hospital resources
export const getEntryResources = async (): Promise<HospitalResource[]> => {
  const response = await apiClient.get(API_ENDPOINTS.activeResources);
  return response.data;
};

// Save one genuine hospital observation for the selected date
export const createDailyResourceEntry = async (
  request: DailyResourceEntryRequest
): Promise<DailyResourceEntryResponse> => {
  const response = await apiClient.post(
    "/api/resource-snapshots/manual",
    request
  );

  return response.data;
};

// Load genuine hospital observations for one selected date
export const getResourceEntriesByDate = async (
  selectedDate: string
): Promise<DailyResourceEntryResponse[]> => {
  const response = await apiClient.get(
    API_ENDPOINTS.resourceSnapshots,
    {
      params: {
        datasetMode: "GENUINE_HOSPITAL",
      },
    }
  );

  const entries = response.data as DailyResourceEntryResponse[];

  return entries.filter(
    (entry) =>
      entry.datasetMode === "GENUINE_HOSPITAL" &&
      entry.snapshotDate === selectedDate
  );
};

// Load all genuine hospital observations
export const getAllGenuineResourceEntries = async (): Promise<
  DailyResourceEntryResponse[]
> => {
  const response = await apiClient.get(
    API_ENDPOINTS.resourceSnapshots,
    {
      params: {
        datasetMode: "GENUINE_HOSPITAL",
      },
    }
  );

  return (response.data as DailyResourceEntryResponse[]).filter(
    (entry) => entry.datasetMode === "GENUINE_HOSPITAL"
  );
};
