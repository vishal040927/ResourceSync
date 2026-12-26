export type UserRole = "ADMIN" | "MANAGER" | "ANALYST";

export interface AuthUser {
  userId: number;
  username: string;
  fullName: string;
  role: UserRole;
}

export interface LoginResponse {
  token: string;
  tokenType: string;
  userId: number;
  username: string;
  fullName: string;
  role: UserRole;
  expiresIn: number;
}

export interface AuthSession {
  token: string;
  user: AuthUser;
  expiresAt: number;
}

export const SESSION_KEY = "resourcesync_auth_session";
