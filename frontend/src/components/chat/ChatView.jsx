import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Loader2 } from "lucide-react";
import { useQueryClient } from "@tanstack/react-query";

import ChatComposer from "./ChatComposer";
import ChatMessages from "./ChatMessages";
import ChatSidebar from "./ChatSidebar";
import IndexingState from "./IndexingState";
import IndexUpdate from "../dashboard/IndexUpdate";
import {
  chatKeys,
  useChatMessages,
  useChatSessions,
  useCreateChatSession,
  useRepoIndexStatus,
  useStreamChat,
} from "../../hooks/useChat";
import { useRepository } from "../../hooks/useRepos";
import "./chat.css";

export default function ChatView({ repoId }) {
  const queryClient = useQueryClient();
  const repoQuery = useRepository(repoId);
  const repo = repoQuery.data;

  // poll /status while the repo is still being prepared
  const repoStatus = repo?.indexStatus;
  const needsPolling = repoStatus === "PENDING" || repoStatus === "INDEXING";
  const statusQuery = useRepoIndexStatus(repoId, needsPolling);

  const indexStatus = statusQuery.data?.indexStatus ?? repoStatus;
  // a re-index keeps the previous index searchable, so chat stays open while it runs
  const indexedAt = statusQuery.data?.indexedAt ?? repo?.indexedAt;
  const reindexing = indexStatus === "INDEXING" && Boolean(indexedAt);
  const ready = indexStatus === "READY" || reindexing;

  // once /status says READY, refresh the repo so the rest of the app agrees
  useEffect(() => {
    if (statusQuery.data?.indexStatus === "READY" && repoStatus !== "READY") {
      queryClient.invalidateQueries();
    }
  }, [statusQuery.data?.indexStatus, repoStatus, queryClient]);

  const sessionsQuery = useChatSessions(repoId, ready);
  const createSession = useCreateChatSession(repoId);
  const [selectedSessionId, setSelectedSessionId] = useState(null);
  const autoCreateRef = useRef(false);

  const sessionId = selectedSessionId ?? sessionsQuery.data?.[0]?.id ?? null;

  const messagesQuery = useChatMessages(sessionId);
  const { send, stop, streaming, streamText } = useStreamChat(sessionId);

  // first visit: create one chat automatically. The ref stops a second call from this component;
  // isMutating also covers a remount (for example React StrictMode or the auth check) while the first
  // call is still running. The server reuses an empty chat as a last safety net.
  useEffect(() => {
    if (!ready || sessionsQuery.isLoading) return;
    if (
      !sessionsQuery.isSuccess ||
      (sessionsQuery.data?.length ?? 0) > 0 ||
      autoCreateRef.current ||
      queryClient.isMutating({ mutationKey: chatKeys.createSession(repoId) }) > 0
    ) {
      return;
    }

    autoCreateRef.current = true;
    createSession.mutate(undefined, {
      onSuccess: (session) => setSelectedSessionId(session.id),
      onError: () => {
        autoCreateRef.current = false;
      },
    });
  }, [ready, sessionsQuery.isLoading, sessionsQuery.isSuccess, sessionsQuery.data, createSession, queryClient, repoId]);

  if (repoQuery.isLoading) {
    return (
      <div className="chat-center">
        <Loader2 size={24} className="spin" />
      </div>
    );
  }

  if (repoQuery.isError || !repo) {
    return (
      <div className="chat-center">
        <p>{repoQuery.error?.message ?? "Repository not found"}</p>
        <Link to="/dashboard" className="chat-btn">
          Back to dashboard
        </Link>
      </div>
    );
  }

  const liveRepo = { ...repo, indexStatus: indexStatus ?? repo.indexStatus };

  return (
    <div className="chat-layout">
      <ChatSidebar
        repo={liveRepo}
        ready={ready}
        sessionId={sessionId}
        onSelectSession={setSelectedSessionId}
      />

      <section className="chat-main">
        {!ready ? (
          <IndexingState repo={repo} status={statusQuery.data} />
        ) : (
          <>
            {reindexing && (
              <p className="chat-notice" role="status">
                Index update in progress. Answers use the previous index until it finishes.
              </p>
            )}
            {indexStatus === "READY" && <IndexUpdate repo={liveRepo} variant="chat" />}
            <ChatMessages
              repo={repo}
              messages={messagesQuery.data ?? []}
              streamText={streamText}
              streaming={streaming}
              isLoading={messagesQuery.isLoading}
            />
            <ChatComposer
              disabled={!sessionId}
              streaming={streaming}
              onSend={send}
              onStop={stop}
            />
          </>
        )}
      </section>
    </div>
  );
}