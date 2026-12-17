import axios from "axios";

const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "http://localhost:8080",
  timeout: 30000,
  headers: {
    "Content-Type": "application/json",
    Accept: "application/json",
  },
});

apiClient.interceptors.request.use((config) => {
  try {
    const stored = sessionStorage.getItem("resourcesync_auth_session");

    if (stored) {
      const session = JSON.parse(stored);

      if (session.token && Date.now() < session.expiresAt) {
        config.headers.Authorization = `Bearer ${session.token}`;
      }
    }
  } catch {
    sessionStorage.removeItem("resourcesync_auth_session");
  }

  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response) {
      console.error(
        `API Error ${error.response.status}:`,
        error.response.data,
      );
    } else if (error.request) {
      console.error("Backend server is not responding.");
    } else {
      console.error("API request error:", error.message);
    }

    return Promise.reject(error);
  },
);

export default apiClient;