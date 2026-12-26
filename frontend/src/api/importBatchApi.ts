import { apiGet, apiPost, apiPostForm } from "./client";
import {
  OPERATIONAL_DATASET_MODE,
  type CsvImportResponse,
  type CsvUploadResponse,
  type CsvValidationResponse,
  type ImportBatchResponse,
  type ImportBatchSearchParams,
  type ImportBatchSummaryResponse,
  type ImportStatus,
} from "../types/importBatch";

export type UploadDatasetMode = "GENUINE_HOSPITAL" | "SYNTHETIC_EXPERIMENT";

export function uploadCsvBatch(
  file: File,
  templateType: string = "BED_SNAPSHOT_V1",
  datasetMode: UploadDatasetMode = OPERATIONAL_DATASET_MODE,
): Promise<CsvUploadResponse> {
  const formData = new FormData();
  formData.append("file", file);
  formData.append("datasetMode", datasetMode);
  formData.append("templateType", templateType);

  return apiPostForm<CsvUploadResponse>(
    "/api/import-batches/upload",
    formData,
  );
}

export function validateCsvBatch(
  batchId: number,
): Promise<CsvValidationResponse> {
  return apiPost<CsvValidationResponse>(
    `/api/import-batches/${batchId}/validate`,
  );
}

export function importCsvBatch(batchId: number): Promise<CsvImportResponse> {
  return apiPost<CsvImportResponse>(
    `/api/import-batches/${batchId}/import`,
  );
}

export function getImportBatches(): Promise<ImportBatchResponse[]> {
  return apiGet<ImportBatchResponse[]>("/api/import-batches");
}

export function getImportBatchById(
  batchId: number,
): Promise<ImportBatchResponse> {
  return apiGet<ImportBatchResponse>(`/api/import-batches/${batchId}`);
}

export function getImportBatchesByStatus(
  status: ImportStatus,
): Promise<ImportBatchResponse[]> {
  return apiGet<ImportBatchResponse[]>(
    `/api/import-batches/status/${encodeURIComponent(status)}`,
  );
}

export function searchImportBatches(
  params: ImportBatchSearchParams,
): Promise<ImportBatchResponse[]> {
  const searchParams = new URLSearchParams();
  const trimmedName = params.fileName?.trim();

  if (trimmedName) {
    searchParams.set("fileName", trimmedName);
  }

  if (params.status) {
    searchParams.set("status", params.status);
  }

  const query = searchParams.toString();
  const path = query
    ? `/api/import-batches/search?${query}`
    : "/api/import-batches/search";

  return apiGet<ImportBatchResponse[]>(path);
}

export function getImportBatchSummary(): Promise<ImportBatchSummaryResponse> {
  return apiGet<ImportBatchSummaryResponse>("/api/import-batches/summary");
}
