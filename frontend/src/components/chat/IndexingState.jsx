import { AlertCircle, Loader2, RotateCcw } from "lucide-react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import { api } from "../../lib/api";
import "./chat.css";

function getProgress(filesProcessed, filesTotal) {
  if (!filesTotal || filesTotal <= 0) return 0;
  return Math.min(100, Math.round((filesProcessed / filesTotal) * 100));
}

/**
 * Shown inside the chat page while a repo is PENDING/INDEXING (or FAILED).
 * props:
 *   repo   - repository object from the API
 *   status - optional live IndexStatusResponse (polled), overrides repo values
 */
export default function IndexingState({ repo, status }) {
  const queryClient = useQueryClient();

  // "Retry indexing" -> POST /api/repos/{id}/index, then refetch everything
  const indexMutation = useMutation({
    mutationFn: (id) => api.startIndex(id),
    onSuccess: () => queryClient.invalidateQueries(),
    onError: (err) => toast.error(err?.message || "Could not start indexing"),
  });

  // Live status wins, fall back to the repo values
  const filesProcessed = status?.filesProcessed ?? repo.filesProcessed ?? 0;
  const filesTotal = status?.filesTotal ?? repo.filesTotal ?? 0;
  const chunkCount = status?.chunkCount ?? repo.chunkCount ?? 0;
  const indexStatus = status?.indexStatus ?? repo.indexStatus;
  const errorMessage = status?.errorMessage ?? repo.errorMessage;

  const progress = getProgress(filesProcessed, filesTotal);

  if (indexStatus === "FAILED") {
    return (
      <div className="indexing-state">
        <div className="indexing-state__icon indexing-state__icon--error">
          <AlertCircle size={24} />
        </div>
        <h2 className="indexing-state__title">Indexing failed</h2>
        <p className="indexing-state__desc">
          {errorMessage || "Something went wrong while indexing this repository."}
        </p>
        <button
          type="button"
          className="indexing-state__btn"
          onClick={() => indexMutation.mutate(repo.id)}
          disabled={indexMutation.isPending}
        >
          <RotateCcw size={16} />
          Retry indexing
        </button>
      </div>
    );
  }

  return (
    <div className="indexing-state">
      <div className="indexing-state__icon">
        <Loader2 size={24} className="spin" />
      </div>
      <h2 className="indexing-state__title">Indexing {repo.fullName}</h2>
      <p className="indexing-state__desc">
        {filesTotal > 0
          ? `${filesProcessed} of ${filesTotal} files · ${chunkCount} chunks embedded`
          : "Fetching repository files and preparing embeddings…"}
      </p>
      <div className="indexing-state__progress">
        <div className="indexing-state__bar">
          {/* never show an empty bar: use 12% until we know the total */}
          <div
            className="indexing-state__bar-fill"
            style={{ width: `${Math.max(progress, filesTotal ? progress : 12)}%` }}
          />
        </div>
        <p className="indexing-state__hint">
          You can leave this page open — chat unlocks when indexing finishes.
        </p>
      </div>
    </div>
  );
}