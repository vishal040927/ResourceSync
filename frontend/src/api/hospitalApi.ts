import apiClient from "./client";
import API_ENDPOINTS from "./endpoints";

export const getHospitals = async () => {
  const response = await apiClient.get(API_ENDPOINTS.hospitals);
  return response.data;
};

export const getDepartments = async () => {
  const response = await apiClient.get(API_ENDPOINTS.departments);
  return response.data;
};

export const getResources = async () => {
  const response = await apiClient.get(API_ENDPOINTS.resources);
  return response.data;
};

export const getActiveResources = async () => {
  const response = await apiClient.get(API_ENDPOINTS.activeResources);
  return response.data;
};

export const getResourceStatus = async () => {
  const response = await apiClient.get(API_ENDPOINTS.resourceStatus);
  return response.data;
};

export const getResourceSnapshots = async () => {
  const response = await apiClient.get(API_ENDPOINTS.resourceSnapshots);
  return response.data;
};