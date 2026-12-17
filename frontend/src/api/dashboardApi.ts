import {
  getActiveResources,
  getDepartments,
  getResourceStatus,
} from "./hospitalApi";

import {
  getMlHealth,
} from "./mlIntegrationApi";

import type { DashboardApiResult } from "../types/dashboard";

export async function getDashboardData(): Promise<DashboardApiResult> {
  const results = await Promise.allSettled([
    getActiveResources(),
    getDepartments(),
    getResourceStatus(),
    getMlHealth(),
  ]);

  return {
    resources:
      results[0].status === "fulfilled" ? results[0].value : null,

    departments:
      results[1].status === "fulfilled" ? results[1].value : null,

    resourceStatuses:
      results[2].status === "fulfilled" ? results[2].value : null,

    mlHealth:
      results[3].status === "fulfilled" ? results[3].value : null,
  };
}