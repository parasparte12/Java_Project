import { useEffect, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { LogOut, PanelLeft, Settings } from "lucide-react";

import { useCurrentUser, useLogout } from "../hooks/useAuth";
import { dashboardNavGroups, isDashboardNavActive } from "../lib/dashboardNav";
import { cn } from "../lib/utils";
import DevPilotIcon from "./DevPilotIcon";
import ModeToggle from "./ModeToggle";
import "./AppShell.css";

function UserAvatar({ user }) {
  const initial = (user?.displayName || user?.githubUsername || "U")
    .charAt(0)
    .toUpperCase();

  if (user?.avatarUrl) {
    return <img className="shell-avatar" src={user.avatarUrl} alt="" />;
  }

  return <span className="shell-avatar shell-avatar-fallback">{initial}</span>;
}

export function AppShell({
  children,
  title,
  description,
  actions,
  hideHeader = false,
}) {
  const { pathname } = useLocation();
  const { data: user } = useCurrentUser();
  const logout = useLogout();

  const [collapsed, setCollapsed] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef(null);

  // close the user menu when clicking anywhere outside it
  useEffect(() => {
    if (!menuOpen) return;

    function onPointerDown(event) {
      if (menuRef.current && !menuRef.current.contains(event.target)) {
        setMenuOpen(false);
      }
    }

    document.addEventListener("pointerdown", onPointerDown);
    return () => document.removeEventListener("pointerdown", onPointerDown);
  }, [menuOpen]);

  const displayName = user?.displayName || user?.githubUsername || "User";

  return (
    <div className="app-shell">
      <aside className={cn("shell-sidebar", collapsed && "is-collapsed")}>
        <Link to="/dashboard" className="shell-brand">
          <DevPilotIcon className="shell-brand-icon" />
          <span>
            <span className="shell-brand-name">DevPilot</span>
            <span className="shell-brand-tagline">Chat with your code</span>
          </span>
        </Link>

        <nav className="shell-nav">
          {dashboardNavGroups.map((group) => (
            <div key={group.label} className="shell-group">
              <p className="shell-group-label">{group.label}</p>
              <ul className="shell-nav-list">
                {group.items.map((item) => {
                  const Icon = item.icon;
                  const active = isDashboardNavActive(
                    pathname,
                    item.href,
                    item.exact,
                  );

                  return (
                    <li key={item.href}>
                      <Link
                        to={item.href}
                        className={cn("shell-nav-item", active && "is-active")}
                        aria-current={active ? "page" : undefined}
                      >
                        <Icon size={18} />
                        <span>{item.title}</span>
                      </Link>
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </nav>

        <div className="shell-user" ref={menuRef}>
          {menuOpen && (
            <div className="shell-menu" role="menu">
              <div className="shell-menu-label">
                <p className="shell-menu-name">{displayName}</p>
                <p className="shell-menu-sub">Connected via GitHub</p>
              </div>
              <Link
                to="/dashboard/settings"
                className="shell-menu-item"
                role="menuitem"
                onClick={() => setMenuOpen(false)}
              >
                <Settings size={16} />
                Settings
              </Link>
              <button
                type="button"
                className="shell-menu-item"
                role="menuitem"
                disabled={logout.isPending}
                onClick={() => logout.mutate()}
              >
                <LogOut size={16} />
                Log out
              </button>
            </div>
          )}

          <button
            type="button"
            className="shell-user-button"
            aria-expanded={menuOpen}
            onClick={() => setMenuOpen((open) => !open)}
          >
            <UserAvatar user={user} />
            <span className="shell-user-text">
              <span className="shell-user-name">{displayName}</span>
              {user?.githubUsername && (
                <span className="shell-user-handle">@{user.githubUsername}</span>
              )}
            </span>
          </button>
        </div>
      </aside>

      <div className="shell-inset">
        {!hideHeader && (
          <header className="shell-header">
            <button
              type="button"
              className="shell-trigger"
              aria-label="Toggle sidebar"
              onClick={() => setCollapsed((value) => !value)}
            >
              <PanelLeft size={18} />
            </button>
            <div className="shell-header-row">
              <div className="shell-header-text">
                {title && <h1 className="shell-title">{title}</h1>}
                {description && (
                  <p className="shell-description">{description}</p>
                )}
              </div>
              <div className="shell-header-actions">
                {actions}
                <ModeToggle />
              </div>
            </div>
          </header>
        )}

        <div className="shell-content">{children}</div>
      </div>
    </div>
  );
}

export function GhostButtonLink({ to, children, className }) {
  return (
    <Link to={to} className={cn("ghost-button", className)}>
      {children}
    </Link>
  );
}