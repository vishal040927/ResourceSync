import { useCallback, useEffect, useState } from "react";

import { getDashboardData } from "../api/dashboardApi";
import { extractArray } from "../utils/dashboardData";

import type {
  DashboardData,
  DashboardLoadState,
} from "../types/dashboard";

const initialData: DashboardData = {
  resources: [],
  departments: [],
  resourceStatuses: [],
  mlHealth: null,
};

export function useDashboardData() {
  const [state, setState] = useState<DashboardLoadState>({
    data: initialData,
    loading: true,
    error: null,
    lastUpdated: null,
  });

  const refreshDashboard = useCallback(async () => {
    setState((previous) => ({
      ...previous,
      loading: true,
      error: null,
    }));

    try {
      const response = await getDashboardData();

      const newData: DashboardData = {
        resources: extractArray(response.resources),
        departments: extractArray(response.departments),
        resourceStatuses: extractArray(response.resourceStatuses),
        mlHealth: response.mlHealth,
      };

      const failedServices = [
        response.resources === null ? "Resources" : null,
        response.departments === null ? "Departments" : null,
        response.resourceStatuses === null ? "Resource availability" : null,
        response.mlHealth === null ? "ML service" : null,
      ].filter(Boolean);

      setState({
        data: newData,
        loading: false,
        error:
          failedServices.length > 0
            ? `Unable to load: ${failedServices.join(", ")}`
            : null,
        lastUpdated: new Date(),
      });
    } catch (error) {
      setState((previous) => ({
        ...previous,
        loading: false,
        error:
          error instanceof Error
            ? error.message
            : "Unable to load dashboard data.",
      }));
    }
  }, []);

  useEffect(() => {
    void refreshDashboard();
  }, [refreshDashboard]);

  return {
    ...state,
    refreshDashboard,
    totalResources: state.data.resources.length,
    totalDepartments: state.data.departments.length,
    totalResourceStatuses: state.data.resourceStatuses.length,
    mlServiceAvailable: state.data.mlHealth !== null,
  };
}