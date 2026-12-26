export type ImportStatus =
  | "UPLOADED"
  | "VALIDATING"
  | "VALIDATED"
  | "IMPORTED"
  | "REJECTED"
  | "FAILED";

export const OPERATIONAL_DATASET_MODE = "GENUINE_HOSPITAL" as const;

// Matches backend FileStorageProperties.maxFileSizeBytes (10 MB).
export const CSV_MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024;

export const EXPECTED_CSV_HEADERS =
  "snapshotDate,departmentCode,resourceCode,unitOfMeasurement,totalQuantity,availableQuantity,inUseQuantity,unavailableQuantity,availabilityStatus,dataReliability,dataSource,remarks";

export interface CsvUploadResponse {
  importBatchId: number;
  originalFileName: string;
  fileSizeBytes: number;
  status: ImportStatus;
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
  status: ImportStatus;
  totalRows: number;
  validRows: number;
  invalidRows: number;
  duplicateRows: number;
  validationSummary: string;
  errors: CsvRowValidationError[];
  warnings: string[];
}

export interface CsvImportResponse {
  importBatchId: number;
  fileName: string;
  status: ImportStatus;
  totalRows: number;
  importedRows: number;
  failedRows: number;
  message: string;
  errors: string[];
}

export interface ImportBatchResponse {
  id: number;
  originalFileName: string;
  fileSizeBytes: number;
  contentType: string | null;
  status: ImportStatus;
  totalRows: number | null;
  validRows: number | null;
  invalidRows: number | null;
  duplicateRows: number | null;
  validationSummary: string | null;
  uploadedAt: string;
  completedAt: string | null;
  templateType?: string;
  datasetMode?: string;
  uploadedBy?: string | null;
}

export interface ImportBatchSummaryResponse {
  totalBatches: number;
  uploaded: number;
  validating: number;
  validated: number;
  imported: number;
  rejected: number;
  failed: number;
}

export interface ImportBatchSearchParams {
  fileName?: string;
  status?: ImportStatus;
}
