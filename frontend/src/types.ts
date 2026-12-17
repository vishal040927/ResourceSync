
export interface DashboardMetric {
  id: string;
  title: string;
  value: string;
  description: string;
  icon: string;
}

export type NavigationItem =
  | "Dashboard"
  | "Hospital"
  | "Departments"
  | "Resources"
  | "Daily Resource Entry"
  | "Data Import"
  | "Forecasting"
  | "Risk Intelligence"
  | "Decision Support"
  | "Settings";
