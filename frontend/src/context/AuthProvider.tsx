import {
  useCallback,
  useMemo,
  useState,
  type ReactNode,
} from "react";

import { apiPost } from "../api/client";
import {
  SESSION_KEY,
  type AuthSession,
  type LoginResponse,
  type UserRole,
} from "../types/auth";

import { AuthContext, type AuthContextValue } from "./AuthContext";

const VALID_ROLES: UserRole[] = ["ADMIN", "MANAGER", "ANALYST"];

function readStoredSession(): AuthSession | null {
  try {
    const stored = sessionStorage.getItem(SESSION_KEY);
    if (!stored) return null;

    const session = JSON.parse(stored) as AuthSession;

    if (
      !session.token ||
      !session.user ||
      !session.user.username ||
      !VALID_ROLES.includes(session.user.role) ||
      !session.expiresAt ||
      Date.now() >= session.expiresAt
    ) {
      sessionStorage.removeItem(SESSION_KEY);
      return null;
    }

    return session;
  } catch {
    sessionStorage.removeItem(SESSION_KEY);
    return null;
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<AuthSession | null>(
    readStoredSession,
  );

  const login = useCallback(
    async (username: string, password: string): Promise<void> => {
      const result = await apiPost<LoginResponse>("/api/auth/login", {
        username,
        password,
      });

      if (
        !result.token ||
        result.tokenType?.toLowerCase() !== "bearer" ||
        !result.username ||
        !result.role ||
        !VALID_ROLES.includes(result.role) ||
        !Number.isFinite(result.expiresIn) ||
        result.expiresIn <= 0
      ) {
        throw new Error("The server returned an invalid login response.");
      }

      const newSession: AuthSession = {
        token: result.token,
        user: {
          userId: result.userId,
          username: result.username,
          fullName: result.fullName || result.username,
          role: result.role,
        },
        expiresAt: Date.now() + result.expiresIn * 1000,
      };

      sessionStorage.setItem(SESSION_KEY, JSON.stringify(newSession));
      setSession(newSession);
    },
    [],
  );

  const logout = useCallback(() => {
    sessionStorage.removeItem(SESSION_KEY);
    setSession(null);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      user: session?.user ?? null,
      token: session?.token ?? null,
      isAuthenticated: Boolean(session),
      login,
      logout,
    }),
    [session, login, logout],
  );

  return (
    <AuthContext.Provider value={value}>
      {children}
    </AuthContext.Provider>
  );
}
