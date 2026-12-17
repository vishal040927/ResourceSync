import apiClient from "./client";
import API_ENDPOINTS from "./endpoints";

export const getMlHealth = async (): Promise<unknown> => {
  const response = await apiClient.get(API_ENDPOINTS.mlHealth);
  return response.data;
};

export const getMlInformation = async (): Promise<unknown> => {
  const response = await apiClient.get(API_ENDPOINTS.mlInformation);
  return response.data;
};

export const assessShortageRisk = async (): Promise<unknown> => {
  const response = await apiClient.post(
    API_ENDPOINTS.shortageRiskAssessment
  );
  return response.data;
};