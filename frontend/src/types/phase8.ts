import type { AssetClass } from "./phase7";

export type AnalyticsDataStatus =
  | "VALID_DATA"
  | "INSUFFICIENT_DATA"
  | "STALE_DATA"
  | "QUARANTINED"
  | "NOT_APPROVED";

export type RecoveryScenarioType =
  | "NORMAL_REPLENISHMENT"
  | "INCREASED_REPLENISHMENT"
  | "INCREASED_CONSUMPTION"
  | "DELAYED_REPLENISHMENT"
  | "ZERO_REPLENISHMENT"
  | "CUSTOM";

export type RecoveryStatus =
  | "ALREADY_ABOVE_TARGET"
  | "RECOVERED"
  | "UNACHIEVABLE"
  | "NOT_RECOVERED_WITHIN_HORIZON"
  | "INSUFFICIENT_DATA"
  | "QUARANTINED";

export interface TrendPoint {
  date: string;
  primaryValue: number | null;
  secondaryValue: number | null;
  unit: string;
}

export interface ResourceUtilizationResult {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  departmentCode: string;
  departmentName: string;
  categoryCode: string;
  assetClass: AssetClass;
  assetSubtypeOrType: string | null;
  unitOfMeasurement: string;
  dataStatus: AnalyticsDataStatus;
  statusExplanation: string;
  eligibleObservationCount: number;
  latestObservationDate: string | null;
  daysSinceLatest: number | null;
  denominatorCapacity: number | null;
  capacityBasis: string;
  occupancyPercent: number | null;
  availabilityPercent: number | null;
  unavailablePercent: number | null;
  utilizationBandScore: number | null;
  utilizationBand: string;
  avgDailyConsumptionOrIssue: number | null;
  avgDailyFlowRate: number | null;
  peakFlowRate: number | null;
  avgUptimeHours: number | null;
  latestClosingStock: number | null;
  totalUnmetDemand: number | null;
  totalWriteOffOrExpired: number | null;
  stockoutDays: number | null;
  recent7DayAverage: number | null;
  prior7DayAverage: number | null;
  historicalDeltaPercent: number | null;
  meanQualityScore: number | null;
  calculationBasis: string;
  recentTrend: TrendPoint[];
}

export interface DepartmentBedUtilizationSummary {
  departmentCode: string;
  departmentName: string;
  eligibleBedResources: number;
  totalActiveBedResources: number;
  dataStatus: AnalyticsDataStatus;
  totalObservedBeds: number | null;
  totalOccupiedBeds: number | null;
  totalAvailableBeds: number | null;
  occupancyPercent: number | null;
  note: string;
}

export interface UtilizationDashboardResponse {
  evaluatedOn: string;
  underutilizationBandPercent: number;
  overutilizationBandPercent: number;
  bandDisclaimer: string;
  resources: ResourceUtilizationResult[];
  departmentBedSummaries: DepartmentBedUtilizationSummary[];
}

export interface DependencyResponse {
  id: number;
  sourceResourceId: number;
  sourceResourceCode: string;
  sourceResourceName: string;
  sourceUnit: string;
  requiredResourceId: number;
  requiredResourceCode: string;
  requiredResourceName: string;
  requiredUnit: string;
  dependencyType: string;
  requiredPerSourceUnit: number | null;
  ratioUnitDescription: string | null;
  ratioBasisNote: string | null;
  clinicallyVerifiedBy: string | null;
  clinicallyVerifiedAt: string | null;
  active: boolean;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

export interface DependencyEvaluationResult {
  dependencyId: number;
  sourceResourceId: number;
  sourceResourceCode: string;
  sourceResourceName: string;
  sourceDepartmentCode: string;
  sourceUnit: string;
  requiredResourceId: number;
  requiredResourceCode: string;
  requiredResourceName: string;
  requiredDepartmentCode: string;
  requiredUnit: string;
  dependencyType: string;
  active: boolean;
  requiredPerSourceUnit: number | null;
  ratioClinicallyVerified: boolean;
  clinicallyVerifiedBy: string | null;
  dataStatus: AnalyticsDataStatus;
  bottleneckSeverity: string;
  limitingResourceCode: string | null;
  sourceReferenceQuantity: number | null;
  requiredAvailableQuantity: number | null;
  supportableSourceUnits: number | null;
  explanation: string;
  evidence: string;
  assumptions: string;
}

export interface SimulationPoint {
  day: number;
  value: number;
  shortfall: number;
  target: number;
  inflow: number;
  outflow: number;
}

export interface SimulationResult {
  simulationId: number | null;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  assetClass: AssetClass;
  scenarioType: RecoveryScenarioType;
  scenarioLabel: string;
  unitOfMeasurement: string;
  horizonDays: number;
  recoveryStatus: RecoveryStatus;
  recoveryDay: number | null;
  thresholdBreachDay: number | null;
  projectedClosingQuantity: number | null;
  safetyTargetQuantity: number | null;
  dataStatus: AnalyticsDataStatus;
  dataBasis: string;
  explanation: string;
  series: SimulationPoint[];
}

export interface SavedSimulationResponse {
  id: number;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  assetClass: string;
  scenarioType: string;
  scenarioLabel: string;
  unitOfMeasurement: string;
  horizonDays: number;
  recoveryStatus: string;
  recoveryDay: number | null;
  thresholdBreachDay: number | null;
  projectedClosingQuantity: number | null;
  safetyTargetQuantity: number | null;
  dataStatus: string;
  dataBasis: string;
  explanation: string;
  assumptionsJson: string | null;
  seriesJson: string | null;
  createdBy: string;
  createdAt: string;
}

export interface CrisisWindowResult {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  departmentCode: string;
  assetClass: AssetClass;
  unitOfMeasurement: string;
  dataStatus: AnalyticsDataStatus;
  projectionMethod: string;
  isMlForecast: boolean;
  asOfDate: string | null;
  currentAvailableQuantity: number | null;
  safetyTargetQuantity: number | null;
  averageDailyBurnRate: number | null;
  nominalLeadTimeDays: number | null;
  criticalityTier: string | null;
  projectedThresholdCrossingDate: string | null;
  daysRemaining: number | null;
  interventionDeadlineDate: string | null;
  priorityScore: number;
  riskLevel: string;
  suggestedAction: string;
  explanation: string;
  assumptions: string;
}

export interface RedistributionResponse {
  id: number;
  sourceResourceId: number;
  sourceResourceCode: string;
  sourceResourceName: string;
  sourceDepartmentCode: string;
  destinationResourceId: number;
  destinationResourceCode: string;
  destinationResourceName: string;
  destinationDepartmentCode: string;
  unitOfMeasurement: string;
  proposedQuantity: number;
  sourceAvailableBefore: number;
  sourceSafetyReserve: number;
  sourceAvailableAfter: number;
  destinationAvailableBefore: number;
  destinationAvailableAfter: number;
  destinationShortageGap: number;
  compatibilityVerified: boolean;
  staffingConstraintStatus: string;
  equipmentConstraintStatus: string;
  evidenceJson: string;
  assumptionsText: string;
  explanation: string;
  approvalStatus: "PENDING_APPROVAL" | "APPROVED" | "REJECTED";
  createdBy: string;
  createdAt: string;
  reviewedBy: string | null;
  reviewedRole: string | null;
  reviewedAt: string | null;
  reviewRemarks: string | null;
}

export interface RecommendationResponse {
  id: number;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  departmentCode: string;
  recommendationType: string;
  priority: "CRITICAL" | "HIGH" | "MEDIUM" | "LOW";
  priorityScore: number;
  reason: string;
  evidenceJson: string;
  assumptionsText: string;
  suggestedAction: string;
  dataBasis: string;
  approvalStatus: "PENDING_APPROVAL" | "APPROVED" | "REJECTED" | "DISMISSED";
  createdBy: string;
  createdAt: string;
  reviewedBy: string | null;
  reviewedRole: string | null;
  reviewedAt: string | null;
  reviewRemarks: string | null;
}

export interface ResourceDqIntelligence {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  departmentCode: string;
  assetClass: AssetClass;
  canonicalUnit: string;
  provenanceStatus: string;
  quarantined: boolean;
  freshnessStatus: string;
  daysSinceLatestObservation: number | null;
  totalObservations: number;
  approvedObservations: number;
  pendingObservations: number;
  rejectedObservations: number;
  duplicateKeysDetected: number;
  unitMismatchCount: number;
  arithmeticIssueCount: number;
  invalidQuantityCount: number;
  missingFieldRecordCount: number;
  meanQualityScore: number | null;
  seriesCompleteness: {
    earliestDate: string | null;
    latestDate: string | null;
    expectedCalendarDays: number;
    observedDays: number;
    missingDays: number;
    completenessPercent: number | null;
    maxGapDays: number;
  };
  outlierReport: {
    method: string;
    sampleSize: number;
    q1: number | null;
    q3: number | null;
    iqr: number | null;
    lowerFence: number | null;
    upperFence: number | null;
    outlierValues: number[];
    status: string;
  };
  qualityWarnings: string[];
}

export interface DemonstrationTrendPoint {
  date: string;
  primaryValue: number | null;
  secondaryValue: number | null;
  unit: string;
}

export interface DemonstrationResourceInsight {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  departmentCode: string;
  departmentName: string;
  assetClass: AssetClass;
  subtypeOrType: string;
  unitOfMeasurement: string;
  observationCount: number;
  earliestDate: string;
  latestDate: string;
  calendarSpanDays: number;
  completenessPercent: number;
  meanQualityScore: number | null;
  latestTotalOrOpening: number | null;
  latestAvailableOrClosing: number | null;
  latestOccupiedOrConsumed: number | null;
  latestUnavailable: number | null;
  occupancyPercent: number | null;
  availabilityPercent: number | null;
  recent7DayAvg: number | null;
  prior7DayAvg: number | null;
  deltaPercent: number | null;
  safetyTargetQuantity: number | null;
  estimatedDaysOfCover: number | null;
  stockoutOrThresholdDays: number | null;
  totalUnmetDemand: number | null;
  riskLevel: string;
  deterministicNote: string;
  recentTrend: DemonstrationTrendPoint[];
}

export interface DemonstrationThresholdRule {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  categoryLabel: string;
  unitOfMeasurement: string;
  operatorLabel: string;
  thresholdValueLabel: string;
  configured: boolean;
  enabled: boolean;
  updatedAt: string | null;
}

export interface DemonstrationReviewEvent {
  id: number;
  action: string;
  previousStatus: string | null;
  newStatus: string;
  actorUsername: string;
  actorRole: string;
  remarks: string | null;
  occurredAt: string;
}

export interface DemonstrationAlertCondition {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  categoryLabel: string;
  unitOfMeasurement: string;
  severity: string;
  conditionLabel: string;
  observedValueLabel: string;
  thresholdLabel: string;
  breachDays: number;
  latestObservationDate: string;
  explanation: string;
  suggestedAction: string;
  nonOperationalNotice: string;
  reviewStatus: "NEW" | "REVIEWED" | "ACTION_RECORDED" | "RESOLVED";
  reviewedBy: string | null;
  reviewedAt: string | null;
  actionTakenBy: string | null;
  actionTakenAt: string | null;
  actionRemarks: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  reviewHistory: DemonstrationReviewEvent[];
}

export interface DemonstrationIntelligenceResponse {
  available: boolean;
  disclosure: string;
  calculationMethod: string;
  isMlForecast: boolean;
  mlStatusNote: string;
  bottleneckNote: string;
  redistributionNote: string;
  recommendationsNote: string;
  totalResources: number;
  totalObservations: number;
  resources: DemonstrationResourceInsight[];
  thresholdRules: DemonstrationThresholdRule[];
  demonstrationAlerts: DemonstrationAlertCondition[];
}
