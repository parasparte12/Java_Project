import { Link } from "react-router-dom";
import { ArrowLeft, Plus, RotateCcw } from "lucide-react";

import { useChatSessions, useCreateChatSession } from "../../hooks/useChat";
import "./chat.css";

const STATUS_LABEL = {
  READY: "Ready",
  INDEXING: "Indexing",
  PENDING: "Pending",
  FAILED: "Failed",
};

function timeAgo(iso) {
  const seconds = Math.max(0, (Date.now() - new Date(iso).getTime()) / 1000);
  if (seconds < 60) return "less than a minute ago";
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes} minute${minutes > 1 ? "s" : ""} ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} hour${hours > 1 ? "s" : ""} ago`;
  const days = Math.floor(hours / 24);
  return `${days} day${days > 1 ? "s" : ""} ago`;
}

export default function ChatSidebar({ repo, ready, sessionId, onSelectSession }) {
  const sessionsQuery = useChatSessions(repo.id, ready);
  const createSession = useCreateChatSession(repo.id);
  const sessions = sessionsQuery.data ?? [];

  function newChat() {
    createSession.mutate(undefined, {
      onSuccess: (session) => onSelectSession(session.id),
    });
  }

  return (
    <aside className="chat-sidebar">
      <Link to="/dashboard" className="chat-sidebar__back">
        <ArrowLeft size={14} /> Back to repositories
      </Link>

      <div>
        <div className="chat-sidebar__repo">{repo.fullName}</div>
        <div className="chat-sidebar__tags" style={{ marginTop: 6 }}>
          <span className={`chat-badge chat-badge--${repo.indexStatus}`}>
            {STATUS_LABEL[repo.indexStatus] ?? repo.indexStatus}
          </span>
          <span className="chat-badge">{repo.isPrivate ? "Private" : "Public"}</span>
        </div>
      </div>

      <div className="chat-sidebar__actions">
        <button
          type="button"
          className="chat-btn chat-btn--primary"
          onClick={newChat}
          disabled={!ready || createSession.isPending}
        >
          <Plus size={14} /> New chat
        </button>
        <button
          type="button"
          className="chat-btn"
          onClick={() => sessionsQuery.refetch()}
          disabled={!ready}
          aria-label="Refresh sessions"
        >
          <RotateCcw size={14} />
        </button>
      </div>

      <div className="chat-sidebar__label">Sessions</div>

      {!ready ? (
        <p className="chat-sidebar__hint">Sessions unlock after indexing completes.</p>
      ) : (
        <div className="chat-sessions">
          {sessions.map((session) => (
            <button
              key={session.id}
              type="button"
              className={`chat-session ${session.id === sessionId ? "chat-session--active" : ""}`}
              onClick={() => onSelectSession(session.id)}
            >
              <span className="chat-session__title">{session.title}</span>
              <span className="chat-session__time">{timeAgo(session.createdAt)}</span>
            </button>
          ))}
        </div>
      )}
    </aside>
  );
}