import { apiGet, apiPatch, apiPost, apiPut } from "./client";
import type {
  AssetClass,
  CsvTemplateSpec,
  MedicineObservationPayload,
  MlModelRegistryEntry,
  ObservationAuditEvent,
  OxygenAssetType,
  OxygenObservationPayload,
  RejectionReasonCode,
  ResearchMapping,
  ResourceProfileEnvelope,
  ResourceReadinessSummary,
  UnifiedQueueItem,
} from "../types/phase7";

export function getCsvTemplates(): Promise<CsvTemplateSpec[]> {
  return apiGet<CsvTemplateSpec[]>("/api/import-batches/templates");
}

export function getResourceProfile(
  resourceId: number,
): Promise<ResourceProfileEnvelope> {
  return apiGet<ResourceProfileEnvelope>(`/api/resources/${resourceId}/profile`);
}

export function saveBedProfile(
  resourceId: number,
  payload: {
    bedSubtype: string;
    careLevel: string | null;
    oxygenPipedCapable: boolean | null;
    ventilatorEquippedCount: number | null;
  },
): Promise<unknown> {
  return apiPut(`/api/resources/${resourceId}/profile/bed`, payload);
}

export function saveOxygenProfile(
  resourceId: number,
  payload: {
    oxygenAssetType: OxygenAssetType;
    cylinderSizeCode: string | null;
    gasVolumePerCylinderM3: number | null;
    canonicalUnit: string;
    flowUnit: string | null;
    supplierName: string | null;
    nominalLeadTimeDays: number | null;
    safetyReserveQuantity: number | null;
  },
): Promise<unknown> {
  return apiPut(`/api/resources/${resourceId}/profile/oxygen`, payload);
}

export function saveMedicineProfile(
  resourceId: number,
  payload: {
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
  },
): Promise<unknown> {
  return apiPut(`/api/resources/${resourceId}/profile/medicine`, payload);
}

export function attestResourceCapacity(
  resourceId: number,
  payload: {
    verifiedCapacity: number | null;
    ratedFlowCapacity: number | null;
    remarks: string;
  },
): Promise<unknown> {
  return apiPatch(
    `/api/resources/${resourceId}/profile/capacity-attestation`,
    payload,
  );
}

export function getAllResourceReadiness(): Promise<ResourceReadinessSummary[]> {
  return apiGet<ResourceReadinessSummary[]>("/api/resources/readiness");
}

export function submitOxygenObservation(
  payload: OxygenObservationPayload,
): Promise<{ id: number; verificationStatus: string }> {
  return apiPost("/api/oxygen-observations", payload);
}

export function submitMedicineObservation(
  payload: MedicineObservationPayload,
): Promise<{ id: number; verificationStatus: string }> {
  return apiPost("/api/medicine-observations", payload);
}

export function getUnifiedVerificationQueue(
  status: "PENDING" | "APPROVED" | "REJECTED",
): Promise<UnifiedQueueItem[]> {
  return apiGet<UnifiedQueueItem[]>(
    `/api/observation-verification/queue?status=${encodeURIComponent(status)}`,
  );
}

export function approveUnifiedObservation(
  assetClass: AssetClass,
  id: number,
  verificationRemarks: string,
): Promise<unknown> {
  return apiPost(
    `/api/observation-verification/${assetClass}/${id}/approve`,
    { verificationRemarks },
  );
}

export function rejectUnifiedObservation(
  assetClass: AssetClass,
  id: number,
  rejectionReasonCode: RejectionReasonCode,
  verificationRemarks: string,
): Promise<unknown> {
  return apiPost(
    `/api/observation-verification/${assetClass}/${id}/reject`,
    { rejectionReasonCode, verificationRemarks },
  );
}

export function getRecentAuditEvents(): Promise<ObservationAuditEvent[]> {
  return apiGet<ObservationAuditEvent[]>("/api/observation-audit/recent");
}

export function getEntityAuditEvents(
  entityType: string,
  entityId: number,
): Promise<ObservationAuditEvent[]> {
  return apiGet<ObservationAuditEvent[]>(
    `/api/observation-audit/${encodeURIComponent(entityType)}/${entityId}`,
  );
}

export function getResearchMappings(): Promise<ResearchMapping[]> {
  return apiGet<ResearchMapping[]>("/api/research-mappings");
}

export function getModelRegistry(): Promise<MlModelRegistryEntry[]> {
  return apiGet<MlModelRegistryEntry[]>("/api/research-mappings/model-registry");
}

export function proposeResearchMapping(payload: {
  resourceId: number;
  researchCategoryCode: string;
  equivalenceRationale: string;
  expiresAt: string;
}): Promise<ResearchMapping> {
  return apiPost<ResearchMapping>("/api/research-mappings", payload);
}

export function attestResearchMapping(
  mappingId: number,
  remarks: string,
): Promise<ResearchMapping> {
  return apiPost<ResearchMapping>(
    `/api/research-mappings/${mappingId}/attest`,
    { remarks },
  );
}

export function approveResearchMapping(
  mappingId: number,
  remarks: string,
): Promise<ResearchMapping> {
  return apiPost<ResearchMapping>(
    `/api/research-mappings/${mappingId}/approve`,
    { remarks },
  );
}

export function rejectResearchMapping(
  mappingId: number,
  remarks: string,
): Promise<ResearchMapping> {
  return apiPost<ResearchMapping>(
    `/api/research-mappings/${mappingId}/reject`,
    { remarks },
  );
}

export function revokeResearchMapping(
  mappingId: number,
  remarks: string,
): Promise<ResearchMapping> {
  return apiPost<ResearchMapping>(
    `/api/research-mappings/${mappingId}/revoke`,
    { remarks },
  );
}
