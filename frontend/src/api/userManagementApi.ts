import { apiGet, apiPost } from "./client";
import type { UserRole } from "../types/auth";

export interface UserAccount {
  id: number;
  username: string;
  fullName: string;
  role: UserRole;
  enabled: boolean;
  createdAt: string;
}

export interface CreateUserPayload {
  username: string;
  fullName: string;
  password: string;
  role: UserRole;
}

export function getAllUsers(): Promise<UserAccount[]> {
  return apiGet<UserAccount[]>("/api/admin/users");
}

export function createUserAccount(
  payload: CreateUserPayload,
): Promise<UserAccount> {
  return apiPost<UserAccount>("/api/admin/users", payload);
}
