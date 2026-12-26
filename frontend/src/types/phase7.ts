export type AssetClass = "BED" | "OXYGEN" | "MEDICINE";

export type CsvTemplateType =
  | "BED_SNAPSHOT_V1"
  | "BED_SNAPSHOT_V2"
  | "OXYGEN_DAILY_V1"
  | "MEDICINE_DAILY_V1"
  | "MEDICINE_BATCH_V1";

export type OxygenAssetType =
  | "CYLINDER_POOL"
  | "LMO_TANK"
  | "PSA_PLANT"
  | "CONCENTRATOR_BANK"
  | "PIPELINE_SUPPLY";

export type RejectionReasonCode =
  | "UNIT_MISMATCH"
  | "RECONCILIATION_ERROR"
  | "SOURCE_UNVERIFIED"
  | "POSSIBLE_DUPLICATE"
  | "IMPLAUSIBLE_VALUE"
  | "WRONG_ASSET_IDENTITY"
  | "DATA_QUALITY_INSUFFICIENT"
  | "OTHER";

export type ReadinessState =
  | "NO_PROFILE"
  | "COLLECTING_INITIAL_DATA"
  | "MIN_HISTORY_MET_PENDING_AUDIT"
  | "DATA_READY_MODEL_UNVERIFIED"
  | "EVALUATED_AWAITING_APPROVAL"
  | "APPROVED_FOR_READ_ONLY_FORECAST"
  | "SUSPENDED_STALE_OR_DRIFT";

export interface CsvTemplateSpec {
  templateType: CsvTemplateType;
  assetClass: AssetClass;
  displayName: string;
  description: string;
  headers: string[];
  requiredHeaders: string[];
  permittedUnits: string[];
  backwardCompatibleDefault: boolean;
}

export interface BedProfile {
  resourceId: number;
  bedSubtype: string;
  careLevel: string | null;
  oxygenPipedCapable: boolean | null;
  ventilatorEquippedCount: number | null;
  verifiedPhysicalCapacity: number | null;
  capacityVerifiedBy: string | null;
  capacityVerifiedAt: string | null;
  capacityVerificationRemarks: string | null;
  canonicalUnit: string;
  createdAt: string;
  updatedAt: string;
}

export interface OxygenProfile {
  resourceId: number;
  oxygenAssetType: OxygenAssetType;
  cylinderSizeCode: string | null;
  gasVolumePerCylinderM3: number | null;
  storageCapacity: number | null;
  ratedFlowCapacity: number | null;
  capacityVerifiedBy: string | null;
  capacityVerifiedAt: string | null;
  capacityVerificationRemarks: string | null;
  canonicalUnit: string;
  flowUnit: string | null;
  supplierName: string | null;
  nominalLeadTimeDays: number | null;
  safetyReserveQuantity: number | null;
  createdAt: string;
  updatedAt: string;
}

export interface MedicineProfile {
  resourceId: number;
  medicineCode: string;
  externalStandardCode: string | null;
  externalCodeSystem: string | null;
  genericName: string;
  brandName: string | null;
  strength: string;
  formulation: string;
  routeOfAdministration: string | null;
  canonicalUnit: string;
  packSize: number | null;
  storageRequirement: string | null;
  nominalLeadTimeDays: number | null;
  criticalityTier: string | null;
  maxStorageCapacity: number | null;
  capacityVerifiedBy: string | null;
  capacityVerifiedAt: string | null;
  capacityVerificationRemarks: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ResourceProfileEnvelope {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  assetClass: AssetClass;
  canonicalUnit: string;
  unitLocked: boolean;
  profile: BedProfile | OxygenProfile | MedicineProfile | null;
}

export interface ResourceReadinessSummary {
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  departmentCode: string;
  categoryCode: string;
  assetClass: AssetClass;
  canonicalUnit: string;
  readinessState: ReadinessState;
  profileExists: boolean;
  subtypeVerified: boolean;
  capacityVerified: boolean;
  approvedObservationCount: number;
  minimumHistoryDays: number;
  targetHistoryDays: number;
  calendarSpanDays: number;
  missingDaysInWindow: number;
  earliestApprovedDate: string | null;
  latestApprovedDate: string | null;
  daysSinceLatestObservation: number | null;
  freshnessStatus: string;
  meanQualityScore: number | null;
  researchMappingStatus: string;
  mappedResearchCategory: string | null;
  compatibleApprovedModelAvailable: boolean;
  forecastingEnabled: boolean;
  provenanceStatus?: string;
  quarantined?: boolean;
  blockingReasons: string[];
}

export interface OxygenObservationPayload {
  resourceId: number;
  observationDate: string;
  unitOfMeasurement: string;
  openingStock: number | null;
  replenishmentReceived: number | null;
  consumptionQuantity: number | null;
  demandQuantity: number | null;
  unmetDemandQuantity: number | null;
  lossQuantity: number | null;
  auditAdjustmentSigned: number | null;
  closingStock: number | null;
  emptyCylindersOnHand: number | null;
  flowUnit: string | null;
  avgFlowRate: number | null;
  peakFlowRate: number | null;
  uptimeHours: number | null;
  supplierOrderPlacedQty: number | null;
  expectedDeliveryDate: string | null;
  actualLeadTimeDays: number | null;
  dataReliability: string;
  dataSource: string;
  remarks: string | null;
}

export interface MedicineObservationPayload {
  resourceId: number;
  observationDate: string;
  unitOfMeasurement: string;
  openingStock: number;
  replenishmentReceived: number;
  quantityIssuedDispensed: number;
  consumptionQuantity: number | null;
  demandQuantity: number | null;
  unmetDemandQuantity: number | null;
  returnToStockQuantity: number | null;
  expiredQuantity: number;
  writeOffDamagedQuantity: number;
  auditAdjustmentSigned: number | null;
  adjustmentRemarks: string | null;
  closingStock: number;
  stockoutFlag: boolean;
  supplierOrderPlacedQty: number | null;
  expectedDeliveryDate: string | null;
  actualLeadTimeDays: number | null;
  primaryBatchReference: string | null;
  dataReliability: string;
  dataSource: string;
  remarks: string | null;
  batchMovements: [];
}

export interface UnifiedQueueItem {
  assetClass: AssetClass;
  id: number;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  unitOfMeasurement: string;
  observationDate: string;
  dataSource: string;
  dataReliability: string;
  importBatchId: number | null;
  verificationStatus: "PENDING" | "APPROVED" | "REJECTED";
  verifiedBy: string | null;
  verifiedAt: string | null;
  rejectionReasonCode: string | null;
  verificationRemarks: string | null;
  recordedAt: string;
  dqScore: number | null;
  dqLevel: string | null;
  dqVersion: string | null;
  summaryLine: string;
  provenanceStatus?: string | null;
  quarantined?: boolean | null;
  provenanceNotes?: string | null;
}

export interface ObservationAuditEvent {
  id: number;
  entityType: string;
  entityId: number;
  action: string;
  previousStatus: string | null;
  newStatus: string | null;
  actorUsername: string;
  actorRole: string;
  reasonCode: string | null;
  remarks: string | null;
  detailsJson: string | null;
  occurredAt: string;
}

export interface ResearchMapping {
  id: number;
  resourceId: number;
  resourceCode: string;
  resourceName: string;
  researchCategoryCode: string;
  approvalStatus: "PENDING_APPROVAL" | "APPROVED" | "REJECTED" | "EXPIRED" | "REVOKED";
  equivalenceRationale: string;
  clinicalAttestedBy: string | null;
  clinicalAttestedRole: string | null;
  clinicalAttestedAt: string | null;
  clinicalAttestationNotes: string | null;
  adminApprovedBy: string | null;
  adminApprovedAt: string | null;
  adminRemarks: string | null;
  expiresAt: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface MlModelRegistryEntry {
  modelId: string;
  modelVersion: string;
  assetClass: AssetClass;
  researchCategoryCode: string | null;
  targetMetric: string;
  artifactFileName: string;
  artifactSha256: string;
  featureContractVersion: string;
  trainingDatasetProvenance: string;
  evaluationReportPath: string;
  unseenHospitalCompatible: boolean;
  approvedForOperationalUse: boolean;
  frozen: boolean;
  registeredAt: string;
}

export const REJECTION_REASON_CODES: readonly RejectionReasonCode[] = [
  "UNIT_MISMATCH",
  "RECONCILIATION_ERROR",
  "SOURCE_UNVERIFIED",
  "POSSIBLE_DUPLICATE",
  "IMPLAUSIBLE_VALUE",
  "WRONG_ASSET_IDENTITY",
  "DATA_QUALITY_INSUFFICIENT",
  "OTHER",
];
