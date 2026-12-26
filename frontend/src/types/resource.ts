export interface Resource {
  id: number;
  resourceName: string;
  resourceCode: string;
  description: string | null;
  unitOfMeasurement: string;
  departmentId: number;
  departmentName: string;
  categoryId: number;
  categoryName: string;
  safetyThresholdPercentage: number | null;
  active: boolean;
  createdAt: string | null;
  updatedAt: string | null;
  assetClass?: "BED" | "OXYGEN" | "MEDICINE";
  provenanceStatus?: string | null;
  quarantined?: boolean | null;
  provenanceNotes?: string | null;
}

export interface ResourceCurrentStatus {
  id: number;
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  unitOfMeasurement: string;
  totalQuantity: number | null;
  availableQuantity: number | null;
  inUseQuantity: number | null;
  unavailableQuantity: number | null;
  availabilityStatus: string | null;
  dataReliability: string | null;
  dataSource: string | null;
  remarks: string | null;
  lastUpdatedAt: string | null;
  createdAt: string | null;
  sourceSnapshotId?: number | null;
  asOfDate?: string | null;
  verifiedBy?: string | null;
  provenanceStatus?: string | null;
  quarantined?: boolean | null;
  provenanceNotes?: string | null;
}

export interface ResourceCategory {
  id: number;
  categoryName: string;
  categoryCode: string;
  description: string | null;
  active: boolean;
  createdAt: string | null;
  updatedAt: string | null;
  provenanceStatus?: string | null;
  quarantined?: boolean | null;
  provenanceNotes?: string | null;
}

export interface ShortageAlert {
  id: number;
  resourceId: number;
  resourceName: string;
  resourceCode: string;
  departmentName: string;
  departmentCode: string;
  alertKey: string;
  datasetMode: string;
  alertType: string;
  severity: string;
  message: string;
  predictedShortageDate: string | null;
  predictedAvailableQuantity: number | null;
  availabilityPercentage: number | null;
  safetyThresholdPercentage: number | null;
  alertStatus: string;
  viewedBy: string | null;
  viewedAt: string | null;
  actionTakenBy: string | null;
  actionTakenAt: string | null;
  actionRemarks: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  createdAt: string | null;
  updatedAt: string | null;
  provenanceStatus?: string | null;
  quarantined?: boolean | null;
  provenanceNotes?: string | null;
}

export type ShortageAlertStatus =
  | "NEW"
  | "VIEWED"
  | "IN_PROGRESS"
  | "RESOLVED";

export interface AlertActionRequest {
  remarks: string;
}

export interface SafetyThresholdUpdateRequest {
  safetyThresholdPercentage: number;
}

export interface NhsResearchCategoryDescriptor {
  code:
    | "GENERAL_ACUTE"
    | "ADULT_CRITICAL_CARE"
    | "NEONATAL_ICU"
    | "PAEDIATRIC_ICU";
  label: string;
  description: string;
}

// Separate classification system used by offline NHS research models.
// These are intentionally NOT mapped to hospital operational categories
// (ICU_BED, GENERAL_BED, OXYGEN, MEDICINE).
export const NHS_RESEARCH_BED_CATEGORIES: readonly NhsResearchCategoryDescriptor[] =
  [
    {
      code: "GENERAL_ACUTE",
      label: "General Acute Beds",
      description:
        "NHS England UEC SitRep research category; separate from operational GENERAL_BED.",
    },
    {
      code: "ADULT_CRITICAL_CARE",
      label: "Adult Critical Care Beds",
      description:
        "NHS England UEC SitRep research category; separate from operational ICU_BED.",
    },
    {
      code: "NEONATAL_ICU",
      label: "Neonatal ICU Beds",
      description:
        "NHS England UEC SitRep research category; no verified hospital mapping exists.",
    },
    {
      code: "PAEDIATRIC_ICU",
      label: "Paediatric ICU Beds",
      description:
        "NHS England UEC SitRep research category; no verified hospital mapping exists.",
    },
  ] as const;
