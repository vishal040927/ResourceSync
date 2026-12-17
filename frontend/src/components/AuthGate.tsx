import type { ReactNode } from "react";
import { useAuth } from "../context/AuthContext";
import LoginPage from "./LoginPage";

export default function AuthGate({
  children,
}: {
  children: ReactNode;
}) {
  const { isAuthenticated } = useAuth();

  if (!isAuthenticated) {
    return <LoginPage />;
  }

  return <>{children}</>;
}