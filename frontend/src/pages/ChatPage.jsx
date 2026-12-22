import { useParams } from "react-router-dom";

import { AppShell } from "../components/AppShell";
import ChatView from "../components/chat/ChatView";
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
          <ChatView repoId={repoId} />
        </div>
      </AppShell>
    </RequireAuth>
  );
}