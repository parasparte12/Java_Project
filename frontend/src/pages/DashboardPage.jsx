import { Outlet } from "react-router-dom";

import { AppShell } from "../components/AppShell";
import { RequireAuth } from "../provider/RequireAuth";
import "../components/dashboard/dashboard.css";

export default function DashboardPage() {
  return (
    <RequireAuth>
      <AppShell hideHeader>
        <Outlet />
      </AppShell>
    </RequireAuth>
  );
}