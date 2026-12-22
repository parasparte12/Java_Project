import { useEffect, useRef } from "react";

import ChatMarkdown from "./ChatMarkdown";
import CitationChips from "./CitationChips";
import "./chat.css";

export default function ChatMessages({ repo, messages, streamText, streaming, isLoading }) {
  const bottomRef = useRef(null);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: "auto", block: "end" });
  }, [messages.length, streamText]);

  const empty = !isLoading && messages.length === 0 && !streaming;

  return (
    <div className="chat-messages">
      {empty && (
        <div className="chat-empty">
          <h3>Ask anything about this codebase</h3>
          <p>Try “Where is authentication handled?” or “Explain the repository indexing flow.”</p>
        </div>
      )}

      {messages.map((message) => (
        <div key={message.id} className={`chat-row chat-row--${message.role}`}>
          <div className={`chat-bubble chat-bubble--${message.role}`}>
            {message.role === "ASSISTANT" ? (
              <ChatMarkdown content={message.content} />
            ) : (
              message.content
            )}
          </div>
          {message.role === "ASSISTANT" && message.stopped && (
            <p className="chat-stopped">Stopped: this answer was cut short.</p>
          )}
          {message.role === "ASSISTANT" && (
            <CitationChips repo={repo} citations={message.citations} />
          )}
        </div>
      ))}

      {streaming && (
        <div className="chat-row chat-row--ASSISTANT">
          <div className="chat-bubble chat-bubble--ASSISTANT">
            {streamText ? (
              <ChatMarkdown content={streamText} />
            ) : (
              <span className="chat-thinking" aria-label="Thinking">
                <span />
                <span />
                <span />
              </span>
            )}
          </div>
        </div>
      )}

      <div ref={bottomRef} />
    </div>
  );
}