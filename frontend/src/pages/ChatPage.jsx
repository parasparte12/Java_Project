import { MessageSquareCode } from "lucide-react";
import { Link, useParams } from "react-router-dom";

import { AppShell } from "../components/AppShell";
import PageHeader from "../components/dashboard/PageHeader";
import { useRepository } from "../hooks/useRepos";
import { RequireAuth } from "../provider/RequireAuth";
import "../components/dashboard/dashboard.css";

export default function ChatPage() {
  const { repoId } = useParams();
  const { data: repo } = useRepository(repoId);

  return (
    <RequireAuth>
      <AppShell hideHeader>
        <PageHeader
          title={repo?.fullName ?? "Chat"}
          description="Chat with your repository"
        />
        <div className="dash-content">
          <div className="dash-empty">
            <div className="dash-empty-icon">
              <MessageSquareCode size={20} />
            </div>
            <p className="dash-empty-title">Chat is coming in the next step</p>
            <p className="dash-empty-text">
              Once indexing is built, you'll ask questions about this repository here.
            </p>
            <Link to="/dashboard" className="dash-btn">
              Back to repositories
            </Link>
          </div>
        </div>
      </AppShell>
    </RequireAuth>
  );
}