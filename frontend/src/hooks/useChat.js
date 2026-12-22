import { useCallback, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import { api } from "../lib/api";
import { streamChatMessage } from "../lib/streamChat";

export const chatKeys = {
  sessions: (repositoryId) => ["chat", "sessions", repositoryId],
  messages: (sessionId) => ["chat", "messages", sessionId ?? ""],
  status: (repositoryId) => ["chat", "index-status", repositoryId],
};

export function useChatSessions(repositoryId, enabled = true) {
  return useQuery({
    queryKey: chatKeys.sessions(repositoryId),
    queryFn: () => api.listSessions(repositoryId),
    enabled: Boolean(repositoryId) && enabled,
  });
}

export function useChatMessages(sessionId) {
  return useQuery({
    queryKey: chatKeys.messages(sessionId),
    queryFn: () => api.getMessages(sessionId),
    enabled: Boolean(sessionId),
  });
}

export function useCreateChatSession(repositoryId) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (title) => api.createSession(repositoryId, title),
    onSuccess: (session) => {
      queryClient.invalidateQueries({ queryKey: chatKeys.sessions(repositoryId) });
      queryClient.setQueryData(chatKeys.messages(session.id), []);
    },
    onError: (error) => {
      toast.error(error?.message || "Could not create chat");
    },
  });
}

/** Polls /status every 2s while the repository is still being indexed. */
export function useRepoIndexStatus(repositoryId, enabled) {
  return useQuery({
    queryKey: chatKeys.status(repositoryId),
    queryFn: () => api.indexStatus(repositoryId),
    enabled: Boolean(repositoryId) && enabled,
    refetchInterval: (query) => {
      const status = query.state.data?.indexStatus;
      return status === "READY" || status === "FAILED" ? false : 2000;
    },
  });
}

/** Sends a question and streams the answer into the cached message list. */
export function useStreamChat(sessionId) {
  const queryClient = useQueryClient();
  const [streaming, setStreaming] = useState(false);
  const [streamText, setStreamText] = useState("");
  const abortRef = useRef(null);

  const send = useCallback(
    async (content) => {
      const text = content.trim();
      if (!sessionId || streaming || !text) return;

      const controller = new AbortController();
      abortRef.current = controller;
      const key = chatKeys.messages(sessionId);
      const optimisticId = `temp-${Date.now()}`;

      // show the user's message immediately
      queryClient.setQueryData(key, (prev) => [
        ...(prev ?? []),
        {
          id: optimisticId,
          role: "USER",
          content: text,
          citations: [],
          createdAt: new Date().toISOString(),
        },
      ]);

      setStreaming(true);
      setStreamText("");

      try {
        await streamChatMessage(sessionId, text, {
          signal: controller.signal,
          onUserMessage: (message) => {
            queryClient.setQueryData(key, (prev) => [
              ...(prev ?? []).filter((m) => m.id !== optimisticId),
              message,
            ]);
          },
          onToken: (token) => setStreamText((prev) => prev + token),
          onAssistantMessage: (message) => {
            queryClient.setQueryData(key, (prev) => [...(prev ?? []), message]);
            setStreamText("");
          },
          onError: (err) => toast.error(err.message),
        });
      } catch (err) {
        if (err?.name !== "AbortError") {
          toast.error(err instanceof Error ? err.message : "Message failed");
          queryClient.setQueryData(key, (prev) =>
            (prev ?? []).filter((m) => m.id !== optimisticId),
          );
        }
        setStreamText("");
      } finally {
        setStreaming(false);
        abortRef.current = null;
        // re-sync with what the server actually saved
        queryClient.invalidateQueries({ queryKey: key });
      }
    },
    [sessionId, streaming, queryClient],
  );

  const stop = useCallback(() => {
    abortRef.current?.abort();
    setStreaming(false);
  }, []);

  return { send, stop, streaming, streamText };
}