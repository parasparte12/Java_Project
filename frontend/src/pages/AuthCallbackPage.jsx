import { useEffect } from "react";
import { useNavigate } from "react-router-dom";

import Spinner from "../components/Spinner";
import { useCurrentUser } from "../hooks/useAuth";
import "./AuthCallbackPage.css";

export default function AuthCallbackPage() {
  const navigate = useNavigate();
  const { data: user, isLoading, isError, isFetched } = useCurrentUser();

  useEffect(() => {
    if (!isFetched || isLoading) return;

    if (user) {
      navigate("/dashboard", { replace: true });
      return;
    }

    navigate("/login?error=session", { replace: true });
  }, [user, isLoading, isFetched, isError, navigate]);

  return (
    <div className="callback-page">
      <Spinner />
      <p className="callback-text">Finishing GitHub sign-in...</p>
    </div>
  );
}