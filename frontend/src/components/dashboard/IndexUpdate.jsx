import { CloudDownload } from "lucide-react";

import { useRepoFreshness, useStartSync } from "../../hooks/useRepos";
import { cn } from "../../lib/utils";
import Spinner from "../Spinner";
import "./dashboard.css";

function describe(freshness) {
  if (freshness.status === "UNTRACKED") {
    return "Indexed before change tracking. The first update rebuilds the whole index.";
  }
  if (freshness.changedFiles == null) return "New commits on GitHub.";
  if (freshness.changedFiles === 0) return "New commits, but no indexed file changed.";
  const files = freshness.changedFiles === 1 ? "file" : "files";
  return `${freshness.changedFiles} ${files} changed on GitHub.`;
}

/**
 * "Update available" badge plus an "Update index" button, shown only when the index is behind GitHub.
 * The update embeds only new and changed files; the Re-index button stays a full rebuild.
 *
 * @param {{ repo: import("../../lib/api").Repository, variant?: "card" | "chat" }} props
 */
export default function IndexUpdate({ repo, variant = "card" }) {
  const freshnessQuery = useRepoFreshness(repo);
  const syncMutation = useStartSync();
  const freshness = freshnessQuery.data;

  if (!freshness || (freshness.status !== "BEHIND" && freshness.status !== "UNTRACKED")) {
    return null;
  }

  return (
    <div className={cn("index-update", variant === "chat" && "index-update--chat")} role="status">
      <span className="index-update-badge">Update available</span>
      <span className="index-update-text">{describe(freshness)}</span>
      <button
        type="button"
        className="dash-btn dash-btn-sm"
        disabled={syncMutation.isPending}
        onClick={() => syncMutation.mutate(repo.id)}
        title="Index only the new and changed files"
      >
        {syncMutation.isPending ? <Spinner /> : <CloudDownload size={14} />}
        Update index
      </button>
    </div>
  );
}
