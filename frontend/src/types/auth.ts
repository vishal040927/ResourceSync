export type UserRole =
  | "ADMIN"
  | "HOSPITAL_ADMINISTRATOR"
  | "DATA_ANALYST";

export interface AuthUser {
  userId: number;
  username: string;
  fullName: string;
  role: UserRole;
}

export interface LoginResponse extends AuthUser {
  token: string;
  tokenType: string;
  expiresIn: number;
}

export interface AuthSession {
  token: string;
  user: AuthUser;
  expiresAt: number;
}