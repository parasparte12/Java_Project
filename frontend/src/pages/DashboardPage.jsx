import { Navigate } from "react-router-dom";

import Spinner from "../components/Spinner";
import { useCurrentUser, useLogout } from "../hooks/useAuth";

export default function DashboardPage() {
  const { data: user, isLoading } = useCurrentUser();
  const logout = useLogout();

  if (isLoading) {
    return (
      <div style={{ display: "grid", minHeight: "100svh", placeItems: "center" }}>
        <Spinner />
      </div>
    );
  }

  if (!user) {
    return <Navigate to="/login?next=/dashboard" replace />;
  }

  return (
    <div style={{ padding: "2rem" }}>
      <h1>Dashboard (placeholder)</h1>
      <p>
        Signed in as {user.displayName} (@{user.githubUsername})
      </p>
      <button
        type="button"
        onClick={() => logout.mutate()}
        disabled={logout.isPending}
      >
        Log out
      </button>
    </div>
  );
}