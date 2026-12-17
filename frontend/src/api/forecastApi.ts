
import apiClient from "./client";
import type { ForecastPrediction } from "../types/forecast";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isForecastPrediction(value: unknown): value is ForecastPrediction {
  if (!isRecord(value)) {
    return false;
  }

  return (
    value.resourceId !== undefined &&
    value.predictedAvailableQuantity !== undefined &&
    value.predictedInUseQuantity !== undefined &&
    value.assumedTotalQuantity !== undefined
  );
}

function extractPredictions(value: unknown): ForecastPrediction[] {
  if (Array.isArray(value)) {
    return value.filter(isForecastPrediction);
  }

  if (!isRecord(value)) {
    return [];
  }

  const possibleKeys = [
    "predictions",
    "results",
    "forecasts",
    "data",
  ];

  for (const key of possibleKeys) {
    const nested = value[key];

    if (Array.isArray(nested)) {
      return nested.filter(isForecastPrediction);
    }

    if (isRecord(nested)) {
      const result = extractPredictions(nested);

      if (result.length > 0) {
        return result;
      }
    }
  }

  return [];
}

export async function getBatchForecasts(): Promise<ForecastPrediction[]> {
  const response = await apiClient.post(
    "/api/ml-integration/forecast/predict/batch",
    null,
    {
      params: {
        minimumQualityScore: 65,
        datasetMode: "SYNTHETIC_EXPERIMENT",
      },
      timeout: 300000,
    },
  );

  const predictions = extractPredictions(response.data);

  if (predictions.length === 0) {
    throw new Error(
      "The forecasting API responded, but no forecast records were found. Check the response structure.",
    );
  }

  return predictions;
}
