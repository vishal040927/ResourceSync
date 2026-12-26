import { useState, type FormEvent } from "react";
import { ApiError } from "../api/client";
import { useAuth } from "../context/useAuth";

export default function LoginPage() {
  const { login } = useAuth();

  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSubmitting(true);

    try {
      await login(username.trim(), password);
    } catch (err: unknown) {
      if (err instanceof ApiError) {
        if (err.status === 401) {
          setError("Incorrect username or password.");
        } else if (err.status === 403) {
          setError("This account is not permitted to sign in.");
        } else if (err.status === 0) {
          setError(err.message);
        } else {
          setError(err.message || "Unable to sign in. Please try again.");
        }
      } else if (err instanceof Error) {
        setError(err.message);
      } else {
        setError("Unable to sign in. Please try again.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="login-page">
      <section className="login-brand-panel">
        <div className="brand-lockup">
          <div className="brand-mark">R</div>
          <div>
            <div className="brand-name">ResourceSync</div>
            <div className="brand-subtitle">Hospital Intelligence Platform</div>
          </div>
        </div>

        <div className="brand-message">
          <div className="eyebrow">HOSPITAL RESOURCE INTELLIGENCE</div>
          <h1>Make resource decisions with clarity.</h1>
          <p>
            Monitor resource availability, understand operational risks
            and use research-backed forecasting to support better decisions.
          </p>

          <div className="brand-benefits">
            <div><span>01</span> Resource monitoring and analysis</div>
            <div><span>02</span> Forecasting and shortage intelligence</div>
            <div><span>03</span> Secure role-based access</div>
          </div>
        </div>

        <div className="brand-footer">
          ResourceSync <span>·</span> Research and decision support
        </div>
      </section>

      <section className="login-form-panel">
        <div className="login-form-container">
          <div className="mobile-brand">
            <div className="brand-mark">R</div>
            <strong>ResourceSync</strong>
          </div>

          <div className="eyebrow form-eyebrow">WELCOME BACK</div>
          <h2>Sign in to your account</h2>
          <p className="form-description">
            Enter your account credentials to access your workspace.
          </p>

          <form onSubmit={handleSubmit}>
            <label htmlFor="username">Username</label>
            <input
              id="username"
              type="text"
              placeholder="Enter your username"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              autoComplete="username"
              required
              maxLength={80}
              disabled={submitting}
            />

            <label htmlFor="password">Password</label>
            <div className="password-field">
              <input
                id="password"
                type={showPassword ? "text" : "password"}
                placeholder="Enter your password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                autoComplete="current-password"
                required
                maxLength={100}
                disabled={submitting}
              />
              <button
                type="button"
                className="password-toggle"
                onClick={() => setShowPassword((value) => !value)}
                aria-label={showPassword ? "Hide password" : "Show password"}
                disabled={submitting}
              >
                {showPassword ? "Hide" : "Show"}
              </button>
            </div>

            {error && (
              <div className="login-error" role="alert">
                {error}
              </div>
            )}

            <button
              type="submit"
              className="login-submit"
              disabled={submitting || !username.trim() || !password}
            >
              {submitting ? "Signing in..." : "Sign in"}
              {!submitting && <span aria-hidden="true">→</span>}
            </button>
          </form>

          <div className="security-note">
            <span aria-hidden="true">▣</span>
            Your session is protected by authenticated access.
          </div>

          <div className="login-copyright">
            © {new Date().getFullYear()} ResourceSync · Development build
          </div>
        </div>
      </section>
    </main>
  );
}
