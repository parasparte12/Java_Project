import { useEffect } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";

import BrandMark from "../components/BrandMark";
import GitHubIcon from "../components/GitHubIcon";
import ModeToggle from "../components/ModeToggle";
import { getGithubLoginUrl } from "../lib/api";
import "./LoginPage.css";

function AlertCircleIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="16"
      height="16"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <circle cx="12" cy="12" r="10" />
      <line x1="12" y1="8" x2="12" y2="12" />
      <line x1="12" y1="16" x2="12.01" y2="16" />
    </svg>
  );
}

function LoginLoading() {
  return (
    <div className="login-loading">
      <div className="login-spinner" role="status" aria-label="Loading" />
    </div>
  );
}

export default function LoginPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();

  const error = params.get("error");
  const rawNext = params.get("next");
  // only allow in-app paths, so "?next=https://evil.com" can't redirect away
  const next =
    rawNext && rawNext.startsWith("/") && !rawNext.startsWith("//")
      ? rawNext
      : "/dashboard";

  // Temporary stub, as in the tutorial. Replaced by a real useCurrentUser() later.
  const user = null;
  const isLoading = false;

  useEffect(() => {
    if (user) {
      navigate(next, { replace: true });
    }
  }, [user, next, navigate]);

  if (isLoading || user) {
    return <LoginLoading />;
  }

  return (
    <div className="login-page">
      <div className="login-glow" />

      <header className="login-header">
        <Link to="/">
          <BrandMark />
        </Link>
        <ModeToggle />
      </header>

      <main className="login-main">
        <div className="login-card">
          <div className="login-card-header">
            <div className="login-icon">
              <GitHubIcon size={24} />
            </div>
            <h1 className="login-title">Sign in</h1>
            <p className="login-description">
              Connect GitHub to chat with your repositories.
            </p>
          </div>

          <div className="login-card-content">
            {error && (
              <div className="login-alert" role="alert">
                <AlertCircleIcon />
                <div>
                  <p className="login-alert-title">Sign-in failed</p>
                  <p className="login-alert-description">Please try again.</p>
                </div>
              </div>
            )}

            <a href={getGithubLoginUrl()} className="login-button">
              <GitHubIcon size={20} />
              Continue with GitHub
            </a>
          </div>
        </div>
      </main>
    </div>
  );
}