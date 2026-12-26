import { SESSION_KEY, type AuthSession } from "../types/auth";

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL?.trim() || "http://localhost:8080";

export class ApiError extends Error {
  status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}

function getStoredToken(): string | null {
  try {
    const stored = sessionStorage.getItem(SESSION_KEY);
    if (!stored) return null;

    const session = JSON.parse(stored) as AuthSession;

    if (
      !session.token ||
      !session.expiresAt ||
      Date.now() >= session.expiresAt
    ) {
      sessionStorage.removeItem(SESSION_KEY);
      return null;
    }

    return session.token;
  } catch {
    sessionStorage.removeItem(SESSION_KEY);
    return null;
  }
}

async function apiRequest<T>(
  path: string,
  method: "GET" | "POST" | "PUT" | "PATCH",
  body?: unknown,
): Promise<T> {
  const headers: Record<string, string> = {
    Accept: "application/json",
  };

  const isFormData = body instanceof FormData;

  if (
    (method === "POST" || method === "PUT" || method === "PATCH") &&
    body !== undefined &&
    !isFormData
  ) {
    headers["Content-Type"] = "application/json";
  }

  const token = getStoredToken();

  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }

  let response: Response;

  const requestInit: RequestInit = {
    method,
    headers,
  };

  if ((method === "POST" || method === "PUT" || method === "PATCH") && body !== undefined) {
    requestInit.body = isFormData ? body : JSON.stringify(body);
  }

  try {
    response = await fetch(`${API_BASE_URL}${path}`, requestInit);
  } catch {
    throw new ApiError(
      "Cannot connect to the ResourceSync server. Check that the backend is running.",
      0,
    );
  }

  const data: unknown = await response.json().catch(() => null);

  if (!response.ok) {
    let message = "The request could not be completed.";

    if (
      typeof data === "object" &&
      data !== null &&
      "message" in data &&
      typeof data.message === "string"
    ) {
      message = data.message;
    } else if (
      typeof data === "object" &&
      data !== null &&
      "detail" in data &&
      typeof data.detail === "string"
    ) {
      message = data.detail;
    }

    throw new ApiError(message, response.status);
  }

  return data as T;
}

export function apiGet<T>(path: string): Promise<T> {
  return apiRequest<T>(path, "GET");
}

export function apiPost<T>(
  path: string,
  body?: unknown,
): Promise<T> {
  return apiRequest<T>(path, "POST", body);
}

export function apiPut<T>(
  path: string,
  body?: unknown,
): Promise<T> {
  return apiRequest<T>(path, "PUT", body);
}

export function apiPatch<T>(
  path: string,
  body?: unknown,
): Promise<T> {
  return apiRequest<T>(path, "PATCH", body);
}

export function apiPostForm<T>(
  path: string,
  formData: FormData,
): Promise<T> {
  return apiRequest<T>(path, "POST", formData);
}