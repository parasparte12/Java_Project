import { useState } from "react";
import { AlertCircle, ChevronDown } from "lucide-react";

import { cn } from "../../lib/utils";

const SUMMARY_LIMIT = 100;

function getErrorSummary(message) {
  const line =
    message
      .split("\n")
      .find((part) => part.trim())
      ?.trim() ?? message;
  if (line.length <= SUMMARY_LIMIT) return line;
  return `${line.slice(0, SUMMARY_LIMIT - 1)}…`;
}

export default function IndexErrorAlert({ message, title = "Indexing failed" }) {
  const [open, setOpen] = useState(false);
  const summary = getErrorSummary(message);
  const isExpandable = message.trim().length > summary.length;

  return (
    <div className="dash-alert" role="alert">
      <AlertCircle size={16} />
      <div className="dash-alert-body">
        <p className="dash-alert-title">{title}</p>
        <p className="dash-alert-text">{summary}</p>
        {isExpandable && open && <pre className="dash-alert-detail">{message}</pre>}
        {isExpandable && (
          <button
            type="button"
            className="dash-alert-toggle"
            aria-expanded={open}
            onClick={() => setOpen((value) => !value)}
          >
            {open ? "Hide details" : "Show details"}
            <ChevronDown size={14} className={cn(open && "is-open")} />
          </button>
        )}
      </div>
    </div>
  );
}