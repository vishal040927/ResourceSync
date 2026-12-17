export interface DashboardData {
  resources: unknown[];
  departments: unknown[];
  resourceStatuses: unknown[];
  mlHealth: unknown | null;
}

export interface DashboardLoadState {
  data: DashboardData;
  loading: boolean;
  error: string | null;
  lastUpdated: Date | null;
}

export interface DashboardApiResult {
  resources: unknown;
  departments: unknown;
  resourceStatuses: unknown;
  mlHealth: unknown;
}