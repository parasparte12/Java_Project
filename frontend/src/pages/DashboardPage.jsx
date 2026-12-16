import { AppShell } from "../components/AppShell";
import { RequireAuth } from "../provider/RequireAuth";

export default function DashboardPage() {
  return (
    <RequireAuth>
      <AppShell hideHeader>
        {/* RepoDashboard comes later in the tutorial. Placeholder for now. */}
        <div style={{ display: "grid", flex: 1, placeItems: "center" }}>
          <h2>Welcome to DevPilot</h2>
        </div>
      </AppShell>
    </RequireAuth>
  );
}