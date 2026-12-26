import { apiGet, apiPatch, apiPost } from "./client";
import type {
  CrisisWindowResult,
  DemonstrationAlertCondition,
  DemonstrationIntelligenceResponse,
  DependencyEvaluationResult,
  DependencyResponse,
  RecommendationResponse,
  RecoveryScenarioType,
  RedistributionResponse,
  ResourceDqIntelligence,
  SavedSimulationResponse,
  SimulationResult,
  UtilizationDashboardResponse,
} from "../types/phase8";

export function getDemonstrationIntelligence(): Promise<DemonstrationIntelligenceResponse> {
  return apiGet<DemonstrationIntelligenceResponse>("/api/intelligence/demonstration");
}

export function getUtilizationDashboard(): Promise<UtilizationDashboardResponse> {
  return apiGet<UtilizationDashboardResponse>("/api/intelligence/utilization");
}

export function getAllDependencies(): Promise<DependencyResponse[]> {
  return apiGet<DependencyResponse[]>("/api/intelligence/dependencies");
}

export function createDependency(payload: {
  sourceResourceId: number;
  requiredResourceId: number;
  dependencyType: string;
  requiredPerSourceUnit: number | null;
  ratioUnitDescription: string | null;
  ratioBasisNote: string | null;
}): Promise<DependencyResponse> {
  return apiPost<DependencyResponse>("/api/intelligence/dependencies", payload);
}

export function verifyDependencyRatio(
  id: number,
  payload: {
    requiredPerSourceUnit: number;
    ratioUnitDescription: string | null;
    ratioBasisNote: string;
  },
): Promise<DependencyResponse> {
  return apiPost<DependencyResponse>(
    `/api/intelligence/dependencies/${id}/verify`,
    payload,
  );
}

export function setDependencyActive(
  id: number,
  active: boolean,
): Promise<DependencyResponse> {
  return apiPatch<DependencyResponse>(
    `/api/intelligence/dependencies/${id}/active`,
    { active },
  );
}

export function getAllBottlenecks(): Promise<DependencyEvaluationResult[]> {
  return apiGet<DependencyEvaluationResult[]>("/api/intelligence/bottlenecks");
}

export function getRecentSimulations(): Promise<SavedSimulationResponse[]> {
  return apiGet<SavedSimulationResponse[]>(
    "/api/intelligence/recovery-simulations",
  );
}

export function runRecoverySimulation(payload: {
  resourceId: number;
  scenarioType: RecoveryScenarioType;
  scenarioLabel: string;
  horizonDays: number;
  openingQuantity?: number | null;
  dailyConsumption?: number | null;
  dailyReplenishment?: number | null;
  replenishmentDelayDays?: number | null;
  safetyTargetQuantity?: number | null;
  totalCapacity?: number | null;
  unavailableBeds?: number | null;
  dailyAdmissions?: number | null;
  dailyDischarges?: number | null;
  replenishmentMultiplier?: number | null;
  consumptionMultiplier?: number | null;
  hypotheticalOverride?: boolean;
}): Promise<SimulationResult> {
  return apiPost<SimulationResult>(
    "/api/intelligence/recovery-simulations",
    payload,
  );
}

export function getCrisisWindows(): Promise<CrisisWindowResult[]> {
  return apiGet<CrisisWindowResult[]>("/api/intelligence/crisis-windows");
}

export function getRedistributions(
  status?: string,
): Promise<RedistributionResponse[]> {
  const qs = status ? `?status=${encodeURIComponent(status)}` : "";
  return apiGet<RedistributionResponse[]>(
    `/api/intelligence/redistributions${qs}`,
  );
}

export function proposeRedistribution(payload: {
  sourceResourceId: number;
  destinationResourceId: number;
  proposedQuantity: number;
  staffingConstraintStatus: string;
  equipmentConstraintStatus: string;
  rationale: string;
}): Promise<RedistributionResponse> {
  return apiPost<RedistributionResponse>(
    "/api/intelligence/redistributions/propose",
    payload,
  );
}

export function decideRedistribution(
  id: number,
  action: "approve" | "reject",
  remarks: string,
): Promise<RedistributionResponse> {
  return apiPost<RedistributionResponse>(
    `/api/intelligence/redistributions/${id}/${action}`,
    { remarks },
  );
}

export function getAllocationRecommendations(
  status?: string,
): Promise<RecommendationResponse[]> {
  const qs = status ? `?status=${encodeURIComponent(status)}` : "";
  return apiGet<RecommendationResponse[]>(
    `/api/intelligence/recommendations${qs}`,
  );
}

export function generateAllocationRecommendations(): Promise<
  RecommendationResponse[]
> {
  return apiPost<RecommendationResponse[]>(
    "/api/intelligence/recommendations/generate",
  );
}

export function decideAllocationRecommendation(
  id: number,
  action: "approve" | "reject" | "dismiss",
  remarks: string,
): Promise<RecommendationResponse> {
  return apiPost<RecommendationResponse>(
    `/api/intelligence/recommendations/${id}/${action}`,
    { remarks },
  );
}

export function getAllAssetDqIntelligence(): Promise<ResourceDqIntelligence[]> {
  return apiGet<ResourceDqIntelligence[]>("/api/asset-dq");
}

export function reviewDemonstrationEvaluation(
  resourceId: number,
  payload: { actionType: "REVIEW" | "ACTION" | "RESOLVE"; remarks?: string },
): Promise<DemonstrationAlertCondition> {
  return apiPost<DemonstrationAlertCondition>(
    `/api/intelligence/demonstration/evaluations/${resourceId}/review`,
    payload,
  );
}
