
export interface ForecastPrediction {
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  lastObservedDate: string;
  forecastDate: string;
  predictedAvailableQuantity: number;
  predictedInUseQuantity: number;
  assumedTotalQuantity: number;
  modelType: string;
  predictionStatus: string;
  warning?: string;
  generatedAt?: string;
}

export interface ForecastBatchResponse {
  totalResourcesFound?: number;
  predictionRequestsSent?: number;
  successfulPredictions?: number;
  skippedResources?: unknown[];
  predictions: ForecastPrediction[];
}

export interface ForecastSummary {
  total: number;
  available: number;
  inUse: number;
  capacity: number;
}
