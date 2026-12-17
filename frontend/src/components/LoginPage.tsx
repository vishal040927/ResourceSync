import { useState, type FormEvent } from "react";
import { Activity, Eye, EyeOff, LockKeyhole, UserRound } from "lucide-react";
import { useAuth } from "../context/AuthContext";
import "./LoginPage.css";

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
      if (
        typeof err === "object" &&
        err !== null &&
        "response" in err
      ) {
        const response = (
          err as { response?: { status?: number } }
        ).response;

        if (response?.status === 401) {
          setError("Incorrect username or password.");
        } else if (response?.status === 403) {
          setError("Your account does not have permission to sign in.");
        } else {
          setError("Unable to sign in. Please try again.");
        }
      } else {
        setError("Unable to connect to the ResourceSync server.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="login-page">
      <section className="login-brand-panel">
        <div className="login-brand">
          <div className="login-brand-icon">
            <Activity size={26} />
          </div>

          <div>
            <h1>ResourceSync</h1>
            <span>Hospital Intelligence Platform</span>
          </div>
        </div>

        <div className="login-brand-content">
          <span className="login-eyebrow">SMART HOSPITAL OPERATIONS</span>

          <h2>
            Better resource
            <br />
            decisions start here.
          </h2>

          <p>
            Monitor hospital resources, understand availability,
            anticipate shortages and support operational decisions
            through intelligent forecasting.
          </p>

          <div className="login-feature">
            <div><Activity size={18} /></div>
            <span>Resource forecasting and intelligence</span>
          </div>

          <div className="login-feature">
            <div><LockKeyhole size={18} /></div>
            <span>Secure role-based access</span>
          </div>
        </div>

        <div className="login-brand-footer">
          ResourceSync · Intelligent Hospital Resource Allocation
        </div>
      </section>

      <section className="login-form-panel">
        <div className="login-form-container">
          <div className="login-mobile-brand">
            <div className="login-brand-icon">
              <Activity size={24} />
            </div>
            <strong>ResourceSync</strong>
          </div>

          <span className="login-form-eyebrow">WELCOME BACK</span>

          <h2>Sign in to your account</h2>

          <p className="login-form-description">
            Enter your credentials to access your hospital workspace.
          </p>

          <form onSubmit={handleSubmit}>
            <label htmlFor="username">Username</label>

            <div className="login-input-wrapper">
              <UserRound size={18} />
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
            </div>

            <label htmlFor="password">Password</label>

            <div className="login-input-wrapper">
              <LockKeyhole size={18} />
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
              >
                {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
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
            </button>
          </form>

          <div className="login-security-note">
            <LockKeyhole size={15} />
            <span>Your session is protected by secure authentication.</span>
          </div>

          <div className="login-copyright">
            © {new Date().getFullYear()} ResourceSync · Development build
          </div>
        </div>
      </section>
    </main>
  );
}