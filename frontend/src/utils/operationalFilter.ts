import type { Resource } from "../types/resource";

/**
 * Excludes quarantined or unverified-provenance resources (such as ICU-BED-001)
 * from active operational selections, outlook cards, and routine entry forms,
 * without altering or deleting their underlying database/audit records.
 */
export function isOperationallyEligibleResource(resource: {
  active?: boolean | null;
  quarantined?: boolean | null;
  provenanceStatus?: string | null;
}): boolean {
  if (resource.active === false) return false;
  if (resource.quarantined === true) return false;
  const prov = resource.provenanceStatus?.trim().toUpperCase();
  if (prov === "UNKNOWN_PROVENANCE" || prov === "CONFIRMED_SYNTHETIC") {
    return false;
  }
  return true;
}

export function filterEligibleOperationalResources<
  T extends {
    active?: boolean | null;
    quarantined?: boolean | null;
    provenanceStatus?: string | null;
  },
>(items: T[]): T[] {
  return items.filter(isOperationallyEligibleResource);
}

export function formatProvenanceLabel(
  provenanceStatus: string | null | undefined,
  quarantined?: boolean | null,
): string {
  const prov = provenanceStatus?.trim().toUpperCase();
  if (prov === "CONFIRMED_GENUINE" && !quarantined) {
    return "Verified source";
  }
  if (prov === "CONFIRMED_SYNTHETIC") {
    return "Illustrative record — excluded from operational calculations";
  }
  if (quarantined || prov === "UNKNOWN_PROVENANCE") {
    return "Unverified source — excluded from operational calculations";
  }
  return "Source verification pending";
}

export function formatFreshnessLabel(status: string | null | undefined): string {
  switch (status?.trim().toUpperCase()) {
    case "FRESH":
      return "Up to date";
    case "RECENT":
      return "Recent";
    case "DISCONTINUOUS":
      return "Gaps in recent days";
    case "STALE":
    case "STALE_DATA":
      return "Needs update";
    case "QUARANTINED":
      return "Excluded from operational calculations";
    case "NO_DATA":
    default:
      return "No recent data";
  }
}

export function formatResourceCodeAndName(r: Resource): string {
  return `${r.resourceName} (${r.resourceCode})`;
}
