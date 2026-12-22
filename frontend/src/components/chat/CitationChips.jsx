import { ExternalLink } from "lucide-react";

import "./chat.css";

function buildUrl(repo, citation) {
  if (!repo?.htmlUrl) return null;
  const base = `${repo.htmlUrl}/blob/${repo.defaultBranch}/${citation.filePath}`;
  if (citation.startLine && citation.endLine) {
    return `${base}#L${citation.startLine}-L${citation.endLine}`;
  }
  return base;
}

export default function CitationChips({ repo, citations }) {
  if (!citations?.length) return null;

  // one chip per file
  const unique = [...new Map(citations.map((c) => [c.filePath, c])).values()];

  return (
    <div className="chat-chips">
      {unique.map((citation) => {
        const label = citation.filePath.split("/").slice(-2).join("/");
        const url = buildUrl(repo, citation);
        return url ? (
          <a
            key={citation.filePath}
            className="chat-chip"
            href={url}
            target="_blank"
            rel="noreferrer"
            title={citation.filePath}
          >
            {label}
            <ExternalLink size={12} />
          </a>
        ) : (
          <span key={citation.filePath} className="chat-chip" title={citation.filePath}>
            {label}
          </span>
        );
      })}
    </div>
  );
}