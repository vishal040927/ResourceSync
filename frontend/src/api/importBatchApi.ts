
import apiClient from "./client";
import API_ENDPOINTS from "./endpoints";

export type DatasetMode =
  | "SYNTHETIC_EXPERIMENT"
  | "GENUINE_HOSPITAL";

export interface ImportBatch {
  id: number;
  originalFileName: string;
  fileSizeBytes: number | null;
  contentType: string | null;
  status: string;
  totalRows: number | null;
  validRows: number | null;
  invalidRows: number | null;
  duplicateRows: number | null;
  validationSummary: string | null;
  uploadedAt: string;
  completedAt: string | null;
}

export interface ImportBatchSummary {
  totalBatches: number;
  uploaded: number;
  validating: number;
  validated: number;
  imported: number;
  rejected: number;
  failed: number;
}

export interface CsvUploadResponse {
  importBatchId: number;
  originalFileName: string;
  fileSizeBytes: number;
  status: string;
  sha256Checksum: string;
  uploadedAt: string;
}

export interface CsvRowValidationError {
  rowNumber: number;
  resourceCode: string;
  errorMessage: string;
}

export interface CsvValidationResponse {
  importBatchId: number;
  fileName: string;
  status: string;
  totalRows: number;
  validRows: number;
  invalidRows: number;
  duplicateRows: number;
  validationSummary: string;
  errors: CsvRowValidationError[];
}

export interface CsvImportResponse {
  importBatchId: number;
  fileName: string;
  status: string;
  totalRows: number;
  importedRows: number;
  failedRows: number;
  message: string;
  errors: string[];
}

export async function getImportBatches(): Promise<ImportBatch[]> {
  const response = await apiClient.get<ImportBatch[]>(
    API_ENDPOINTS.importBatches
  );

  return response.data;
}

export async function getImportBatchSummary(): Promise<ImportBatchSummary> {
  const response = await apiClient.get<ImportBatchSummary>(
    API_ENDPOINTS.importBatchSummary
  );

  return response.data;
}

export async function uploadImportBatch(
  file: File,
  datasetMode: DatasetMode,
  snapshotDate: string
): Promise<CsvUploadResponse> {
  if (!snapshotDate) {
    throw new Error("Select an observation date before uploading.");
  }

  const formData = new FormData();

  formData.append("file", file);
  formData.append("datasetMode", datasetMode);
  formData.append("snapshotDate", snapshotDate);

  const response = await apiClient.post<CsvUploadResponse>(
    API_ENDPOINTS.uploadImportBatch,
    formData,
    {
      headers: {
        "Content-Type": "multipart/form-data",
      },
    }
  );

  return response.data;
}

export async function validateImportBatch(
  batchId: number
): Promise<CsvValidationResponse> {
  const response = await apiClient.post<CsvValidationResponse>(
    `${API_ENDPOINTS.importBatches}/${batchId}/validate`
  );

  return response.data;
}

export async function importValidatedBatch(
  batchId: number
): Promise<CsvImportResponse> {
  const response = await apiClient.post<CsvImportResponse>(
    `${API_ENDPOINTS.importBatches}/${batchId}/import`
  );

  return response.data;
}
