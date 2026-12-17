import {
  createContext,
  useCallback,
  useContext,
  useMemo,
  useState,
  type ReactNode,
} from "react";

import apiClient from "../api/client";
import type {
  AuthSession,
  AuthUser,
  LoginResponse,
} from "../types/auth";

const SESSION_KEY = "resourcesync_auth_session";

interface AuthContextValue {
  user: AuthUser | null;
  token: string | null;
  isAuthenticated: boolean;
  loading: boolean;
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

function readStoredSession(): AuthSession | null {
  try {
    const stored = sessionStorage.getItem(SESSION_KEY);

    if (!stored) return null;

    const session = JSON.parse(stored) as AuthSession;

    if (
      !session.token ||
      !session.user ||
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
    () => readStoredSession(),
  );

  const login = useCallback(
    async (username: string, password: string) => {
      const response = await apiClient.post<LoginResponse>(
        "/api/auth/login",
        { username, password },
      );

      const result = response.data;

      if (!result.token || !result.role || !result.username) {
        throw new Error("Invalid authentication response from server.");
      }

      const newSession: AuthSession = {
        token: result.token,
        user: {
          userId: result.userId,
          username: result.username,
          fullName: result.fullName,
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
      loading: false,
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

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);

  if (!context) {
    throw new Error("useAuth must be used inside AuthProvider.");
  }

  return context;
}