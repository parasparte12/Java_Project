import { ExternalLink } from "lucide-react";

import "./chat.css";

function hasLines(citation) {
  return Boolean(citation.startLine && citation.endLine);
}

function citationKey(citation) {
  return hasLines(citation)
    ? `${citation.filePath}:${citation.startLine}-${citation.endLine}`
    : citation.filePath;
}

function buildLabel(citation) {
  const shortPath = citation.filePath.split("/").slice(-2).join("/");
  return hasLines(citation)
    ? `${shortPath}:${citation.startLine}-${citation.endLine}`
    : shortPath;
}

function buildUrl(repo, citation) {
  if (!repo?.htmlUrl) return null;
  const base = `${repo.htmlUrl}/blob/${repo.defaultBranch}/${citation.filePath}`;
  return hasLines(citation)
    ? `${base}#L${citation.startLine}-L${citation.endLine}`
    : base;
}

/** One chip per file + line range; old citations without lines collapse to one chip per file. */
function uniqueSorted(citations) {
  const unique = [...new Map(citations.map((c) => [citationKey(c), c])).values()];
  return unique.sort(
    (a, b) =>
      a.filePath.localeCompare(b.filePath) || (a.startLine ?? 0) - (b.startLine ?? 0),
  );
}

export default function CitationChips({ repo, citations }) {
  if (!citations?.length) return null;

  return (
    <div className="chat-chips">
      {uniqueSorted(citations).map((citation) => {
        const key = citationKey(citation);
        const label = buildLabel(citation);
        const url = buildUrl(repo, citation);
        return url ? (
          <a
            key={key}
            className="chat-chip"
            href={url}
            target="_blank"
            rel="noreferrer"
            title={key}
          >
            {label}
            <ExternalLink size={12} />
          </a>
        ) : (
          <span key={key} className="chat-chip" title={key}>
            {label}
          </span>
        );
      })}
    </div>
  );
}
