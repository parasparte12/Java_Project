import { useCallback, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import { api } from "../lib/api";
import { streamChatMessage } from "../lib/streamChat";

export const chatKeys = {
  sessions: (repositoryId) => ["chat", "sessions", repositoryId],
  createSession: (repositoryId) => ["chat", "create-session", repositoryId],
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
    // the key lets ChatView see a creation that is still running, even after it remounted
    mutationKey: chatKeys.createSession(repositoryId),
    mutationFn: (title) => api.createSession(repositoryId, title),
    onSuccess: (session) => {
      // show the chat in the list right away (the server may return an existing empty chat)
      queryClient.setQueryData(chatKeys.sessions(repositoryId), (prev) => [
        session,
        ...(prev ?? []).filter((s) => s.id !== session.id),
      ]);
      queryClient.invalidateQueries({ queryKey: chatKeys.sessions(repositoryId) });
      queryClient.setQueryData(chatKeys.messages(session.id), (prev) => prev ?? []);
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

/** Adds a message to the list unless it is already there (Stop and the stream can both deliver it). */
function withMessage(prev, message) {
  const list = prev ?? [];
  return list.some((m) => m.id === message.id) ? list : [...list, message];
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
            queryClient.setQueryData(key, (prev) => withMessage(prev, message));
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

  /**
   * Asks the server to stop: it cancels the model and saves the text so far as a "stopped" answer.
   * The request is aborted afterwards in any case, so Stop always works even if the server call fails.
   */
  const stop = useCallback(async () => {
    const controller = abortRef.current;
    if (!controller || !sessionId) return;
    try {
      const saved = await api.stopReply(sessionId);
      if (saved) {
        queryClient.setQueryData(chatKeys.messages(sessionId), (prev) => withMessage(prev, saved));
      }
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Could not save the partial answer");
    } finally {
      controller.abort();
      setStreamText("");
      setStreaming(false);
    }
  }, [sessionId, queryClient]);

  return { send, stop, streaming, streamText };
}