import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../api/client";
import {
  createUserAccount,
  getAllUsers,
  type UserAccount,
} from "../api/userManagementApi";
import { useAuth } from "../context/useAuth";
import type { UserRole } from "../types/auth";

export default function AccessManagementPanel() {
  const { user } = useAuth();
  const isAdmin = user?.role === "ADMIN";

  const [users, setUsers] = useState<UserAccount[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  const [username, setUsername] = useState("");
  const [fullName, setFullName] = useState("");
  const [password, setPassword] = useState("");
  const [role, setRole] = useState<UserRole>("ANALYST");
  const [creating, setCreating] = useState(false);

  const loadUsers = useCallback(async () => {
    if (!isAdmin) return;
    setLoading(true);
    setError("");
    try {
      setUsers(await getAllUsers());
    } catch (err) {
      setError(
        err instanceof ApiError ? err.message : "Unable to load users.",
      );
    } finally {
      setLoading(false);
    }
  }, [isAdmin]);

  useEffect(() => {
    void Promise.resolve().then(() => loadUsers());
  }, [loadUsers]);

  if (!user) return null;

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    if (!isAdmin) return;
    setError("");
    setSuccess("");
    setCreating(true);
    try {
      const created = await createUserAccount({
        username: username.trim(),
        fullName: fullName.trim(),
        password,
        role,
      });
      setSuccess(`User ${created.username} (${created.role}) created.`);
      setUsername("");
      setFullName("");
      setPassword("");
      setRole("ANALYST");
      await loadUsers();
    } catch (err) {
      setError(
        err instanceof ApiError ? err.message : "Failed to create user.",
      );
    } finally {
      setCreating(false);
    }
  }

  return (
    <section
      id="access-section"
      className="workspace-section"
      aria-labelledby="access-heading"
    >
      <div className="section-heading">
        <div>
          <h2 id="access-heading">Access management</h2>
          <p>
            {isAdmin
              ? "Hospital user accounts and role assignments."
              : "User account management is restricted to administrators."}
          </p>
        </div>
        {isAdmin && (
          <button
            type="button"
            className="rs-btn rs-btn-secondary"
            onClick={() => void loadUsers()}
            disabled={loading}
          >
            {loading ? "Refreshing..." : "Refresh users"}
          </button>
        )}
      </div>

      {error && (
        <div className="rs-alert rs-alert-error" role="alert">
          {error}
        </div>
      )}
      {success && (
        <div className="rs-alert rs-alert-success" role="status">
          {success}
        </div>
      )}

      {!isAdmin && (
        <div className="rs-card">
          <div className="rs-empty">
            Signed in as <strong>{user.fullName}</strong> ({user.role}). Only
            administrators can view or create hospital user accounts.
          </div>
        </div>
      )}

      {isAdmin && (
        <>
          <div className="rs-card" style={{ marginTop: "20px" }}>
            <h3>Hospital user accounts</h3>
            {loading ? (
              <div className="rs-empty">Loading user accounts...</div>
            ) : users.length === 0 ? (
              <div className="rs-empty">No user accounts found.</div>
            ) : (
              <div className="dashboard-table-wrapper">
                <table className="dashboard-table">
                  <thead>
                    <tr>
                      <th>Username</th>
                      <th>Full name</th>
                      <th>Role</th>
                      <th>Status</th>
                      <th>Created</th>
                    </tr>
                  </thead>
                  <tbody>
                    {users.map((u) => (
                      <tr key={u.id}>
                        <td>
                          <strong>{u.username}</strong>
                        </td>
                        <td>{u.fullName}</td>
                        <td>{u.role}</td>
                        <td>{u.enabled ? "Active" : "Disabled"}</td>
                        <td>
                          {new Date(u.createdAt).toLocaleDateString("en-IN")}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          <form
            className="rs-card"
            style={{ marginTop: "20px" }}
            onSubmit={(e) => void handleCreate(e)}
          >
            <h3>Create user account</h3>
            <div className="rs-form-grid" style={{ marginTop: "12px" }}>
              <label className="rs-field">
                <span>Username</span>
                <input
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  minLength={3}
                  maxLength={80}
                  required
                />
              </label>
              <label className="rs-field">
                <span>Full name</span>
                <input
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  maxLength={120}
                  required
                />
              </label>
              <label className="rs-field">
                <span>Password</span>
                <input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  minLength={6}
                  maxLength={100}
                  required
                />
              </label>
              <label className="rs-field">
                <span>Role</span>
                <select
                  value={role}
                  onChange={(e) => setRole(e.target.value as UserRole)}
                >
                  <option value="ANALYST">ANALYST</option>
                  <option value="MANAGER">MANAGER</option>
                  <option value="ADMIN">ADMIN</option>
                </select>
              </label>
            </div>
            <div className="rs-actions">
              <button
                type="submit"
                className="rs-btn rs-btn-primary"
                disabled={creating}
              >
                {creating ? "Creating..." : "Create user"}
              </button>
            </div>
          </form>
        </>
      )}
    </section>
  );
}
