
import apiClient from "./client";
import type { ShortageRiskResponse } from "../types/shortageRisk";

export async function getShortageRiskAssessment():
  Promise<ShortageRiskResponse> {
  const response = await apiClient.post(
    "/api/shortage-risk/assess-all",
    null,
    { timeout: 300000 },
  );

  return response.data as ShortageRiskResponse;
}
