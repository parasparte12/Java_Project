import { useRef, useState } from "react";
import { ArrowUp, Square } from "lucide-react";

import "./chat.css";

export default function ChatComposer({ disabled, streaming, onSend, onStop }) {
  const [value, setValue] = useState("");
  const textareaRef = useRef(null);

  function resize() {
    const el = textareaRef.current;
    if (!el) return;
    el.style.height = "auto";
    el.style.height = `${Math.min(el.scrollHeight, 160)}px`;
  }

  function submit() {
    const text = value.trim();
    if (!text || disabled || streaming) return;
    onSend(text);
    setValue("");
    requestAnimationFrame(resize);
  }

  function handleKeyDown(e) {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      submit();
    }
  }

  return (
    <div className="chat-composer">
      <div className="chat-composer__box">
        <textarea
          ref={textareaRef}
          rows={1}
          value={value}
          disabled={disabled}
          placeholder="Ask about architecture, files, flows…"
          onChange={(e) => {
            setValue(e.target.value);
            resize();
          }}
          onKeyDown={handleKeyDown}
        />
        {streaming ? (
          <button type="button" className="chat-btn" onClick={onStop} aria-label="Stop">
            <Square size={14} />
          </button>
        ) : (
          <button
            type="button"
            className="chat-btn chat-btn--primary"
            style={{ flex: "none" }}
            onClick={submit}
            disabled={disabled || !value.trim()}
            aria-label="Send"
          >
            <ArrowUp size={16} />
          </button>
        )}
      </div>
      <p className="chat-composer__hint">Press Enter to send · Shift+Enter for a new line</p>
    </div>
  );
}