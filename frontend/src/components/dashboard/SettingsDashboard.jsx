import { LogOut, Moon, Sun } from "lucide-react";
import { useTheme } from "next-themes";

import { useCurrentUser, useLogout } from "../../hooks/useAuth";
import GitHubIcon from "../GitHubIcon";
import UserAvatar from "../UserAvatar";
import PageHeader from "./PageHeader";
import "./dashboard.css";

export default function SettingsDashboard() {
  const { data: user } = useCurrentUser();
  const logout = useLogout();
  const { resolvedTheme, setTheme } = useTheme();
  const isDark = resolvedTheme === "dark";

  return (
    <>
      <PageHeader
        title="Settings"
        description="Manage your account and preferences."
      />

      <div className="dash-content">
        <div className="settings-stack">
          <section className="settings-card">
            <div>
              <h2>Account</h2>
              <p>The GitHub identity DevPilot uses.</p>
            </div>
            <div className="settings-user">
              <UserAvatar user={user} className="settings-avatar" />
              <div className="settings-user-text">
                <p className="settings-name">{user?.displayName}</p>
                <p>@{user?.githubUsername}</p>
              </div>
              <span className="meta-chip">
                <GitHubIcon size={12} />
                Connected via GitHub
              </span>
            </div>
          </section>

          <section className="settings-card">
            <div>
              <h2>Appearance</h2>
              <p>Choose how DevPilot looks.</p>
            </div>
            <div className="settings-row">
              <label htmlFor="dark-mode" className="settings-label">
                {isDark ? <Moon size={16} /> : <Sun size={16} />}
                Dark mode
              </label>
              <button
                id="dark-mode"
                type="button"
                role="switch"
                aria-checked={isDark}
                className="switch"
                onClick={() => setTheme(isDark ? "light" : "dark")}
              />
            </div>
          </section>

          <section className="settings-card">
            <div>
              <h2>Session</h2>
              <p>Sign out of DevPilot on this device.</p>
            </div>
            <div>
              <button
                type="button"
                className="dash-btn"
                disabled={logout.isPending}
                onClick={() => logout.mutate()}
              >
                <LogOut size={16} />
                Sign out
              </button>
            </div>
          </section>
        </div>
      </div>
    </>
  );
}