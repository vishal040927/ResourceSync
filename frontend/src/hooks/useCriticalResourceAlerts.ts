
import {
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";

import { getShortageAlerts } from "../api/shortageAlertsApi";

import type {
  ResourceShortageAlert,
} from "../types/shortageAlerts";

const REFRESH_INTERVAL = 30_000;

interface UseCriticalResourceAlertsResult {
  alerts: ResourceShortageAlert[];
  loading: boolean;
  refreshing: boolean;
  error: string | null;
  newCriticalAlerts: ResourceShortageAlert[];
  activeAlerts: ResourceShortageAlert[];
  criticalAlerts: ResourceShortageAlert[];
  resolvedAlerts: ResourceShortageAlert[];
  refreshAlerts: () => Promise<void>;
  dismissNotifications: () => void;
}

export function useCriticalResourceAlerts():
  UseCriticalResourceAlertsResult {
  const [alerts, setAlerts] = useState<ResourceShortageAlert[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [newCriticalAlerts, setNewCriticalAlerts] = useState<
    ResourceShortageAlert[]
  >([]);

  const initializedRef = useRef(false);
  const knownCriticalIdsRef = useRef<Set<number>>(new Set());

  const loadAlerts = useCallback(async (manual = false) => {
    if (manual) {
      setRefreshing(true);
    }

    setError(null);

    try {
      const result = await getShortageAlerts();

      const operationalAlerts = result.filter(
        (alert) =>
          alert.datasetMode === "GENUINE_HOSPITAL",
      );

      const currentCriticalAlerts = operationalAlerts.filter(
        (alert) =>
          alert.severity?.toUpperCase() === "CRITICAL" &&
          alert.alertStatus !== "RESOLVED",
      );

      const currentIds = new Set(
        currentCriticalAlerts.map((alert) => alert.id),
      );

      if (!initializedRef.current) {
        // Initial load establishes the baseline.
        // Existing alerts are not treated as newly generated alerts.
        knownCriticalIdsRef.current = currentIds;
        initializedRef.current = true;
      } else {
        const newlyDetected = currentCriticalAlerts.filter(
          (alert) => !knownCriticalIdsRef.current.has(alert.id),
        );

        if (newlyDetected.length > 0) {
          setNewCriticalAlerts((previous) => {
            const existingIds = new Set(
              previous.map((alert) => alert.id),
            );

            const additions = newlyDetected.filter(
              (alert) => !existingIds.has(alert.id),
            );

            return [...additions, ...previous].slice(0, 5);
          });
        }

        knownCriticalIdsRef.current = currentIds;
      }

      setAlerts(operationalAlerts);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Unable to retrieve hospital shortage alerts.",
      );
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  const refreshAlerts = useCallback(async () => {
    await loadAlerts(true);
  }, [loadAlerts]);

  const dismissNotifications = useCallback(() => {
    setNewCriticalAlerts([]);
  }, []);

  useEffect(() => {
    void loadAlerts();

    const intervalId = window.setInterval(() => {
      void loadAlerts();
    }, REFRESH_INTERVAL);

    return () => {
      window.clearInterval(intervalId);
    };
  }, [loadAlerts]);

  const activeAlerts = alerts.filter(
    (alert) => alert.alertStatus !== "RESOLVED",
  );

  const criticalAlerts = activeAlerts.filter(
    (alert) => alert.severity?.toUpperCase() === "CRITICAL",
  );

  const resolvedAlerts = alerts.filter(
    (alert) => alert.alertStatus === "RESOLVED",
  );

  return {
    alerts,
    loading,
    refreshing,
    error,
    newCriticalAlerts,
    activeAlerts,
    criticalAlerts,
    resolvedAlerts,
    refreshAlerts,
    dismissNotifications,
  };
}
