import { ApiError, getApiBaseUrl } from "./api";

/**
 * POSTs a question and reads the SSE reply (token / user_message / assistant_message / done).
 * @param {string} sessionId
 * @param {string} content
 * @param {{
 *   onUserMessage?: (m: import("./api").ChatMessage) => void,
 *   onToken?: (t: string) => void,
 *   onAssistantMessage?: (m: import("./api").ChatMessage) => void,
 *   onDone?: () => void,
 *   onError?: (e: Error) => void,
 *   signal?: AbortSignal,
 * }} [handlers]
 */
export async function streamChatMessage(sessionId, content, handlers = {}) {
  const res = await fetch(`${getApiBaseUrl()}/api/chat/sessions/${sessionId}/messages`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
    body: JSON.stringify({ content }),
    signal: handlers.signal,
  });

  if (!res.ok) {
    let message = res.statusText;
    try {
      const data = await res.json();
      message = data.message ?? data.error ?? message;
    } catch {
      // ignore
    }
    throw new ApiError(res.status, message);
  }

  if (!res.body) {
    throw new Error("No response body for SSE stream");
  }

  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;

    buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, "\n");
    const parts = buffer.split("\n\n");
    buffer = parts.pop() ?? "";

    for (const part of parts) {
      if (!part.trim()) continue;

      let event = "message";
      const dataLines = [];
      for (const line of part.split("\n")) {
        if (line.startsWith("event:")) {
          event = line.slice(6).trim();
        } else if (line.startsWith("data:")) {
          dataLines.push(line.slice(5).trimStart());
        }
      }

      const data = dataLines.join("\n");
      if (!data) continue;

      try {
        if (event === "token") {
          handlers.onToken?.(JSON.parse(data));
        } else if (event === "user_message") {
          handlers.onUserMessage?.(JSON.parse(data));
        } else if (event === "assistant_message") {
          handlers.onAssistantMessage?.(JSON.parse(data));
        } else if (event === "done") {
          handlers.onDone?.();
        }
      } catch (err) {
        handlers.onError?.(err instanceof Error ? err : new Error("Failed to parse SSE event"));
      }
    }
  }

  handlers.onDone?.();
}