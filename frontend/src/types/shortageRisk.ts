
export type RiskLevel =
  | "NORMAL"
  | "MEDIUM"
  | "HIGH"
  | "CRITICAL"
  | "INSUFFICIENT_DATA";

export interface ResourceRiskAssessment {
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  forecastDate: string;
  predictedAvailableQuantity: number;
  predictedInUseQuantity: number;
  assumedTotalCapacity: number;
  availabilityPercentage: number;
  riskScore: number;
  riskLevel: RiskLevel;
  riskReason: string;
  recommendedAttention: string;
}

export interface ShortageRiskResponse {
  totalResourcesAssessed: number;
  normalRiskResources: number;
  mediumRiskResources: number;
  highRiskResources: number;
  criticalRiskResources: number;
  insufficientDataResources: number;
  assessments: ResourceRiskAssessment[];
  thresholdDescription: string[];
  assessmentMethod: string;
  assessedAt: string;
}
