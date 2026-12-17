
const API_ENDPOINTS = {
  hospitals: "/api/hospitals",
  departments: "/api/departments",
  resources: "/api/resources",
  activeResources: "/api/resources/active",
  resourceStatus: "/api/resource-status",
  resourceSnapshots: "/api/resource-snapshots",

  // CSV data import
  importBatches: "/api/import-batches",
  uploadImportBatch: "/api/import-batches/upload",
  importBatchSummary: "/api/import-batches/summary",
  searchImportBatches: "/api/import-batches/search",

  // ML integration
  mlHealth: "/api/ml-integration/health",
  mlInformation: "/api/ml-integration/information",
  shortageRiskAssessment: "/api/shortage-risk/assess-all",

  // Genuine hospital shortage alerts
  shortageAlerts: "/api/shortage-alerts",
};

export default API_ENDPOINTS;
