import {
  ArrowRight,
  ExternalLink,
  Gauge,
  GitBranch,
  Lock,
  MessageSquare,
  Network,
  RotateCcw,
  Sparkles,
} from "lucide-react";
import { Link, useNavigate } from "react-router-dom";

import { getRepoProgress, useStartIndexing } from "../../hooks/useRepos";
import { cn } from "../../lib/utils";
import Spinner from "../Spinner";
import IndexErrorAlert from "./IndexErrorAlert";
import IndexUpdate from "./IndexUpdate";
import LanguageBadge from "./LanguageBadge";
import IndexStatusBadge from "./RepoStatus";
import "./dashboard.css";

export default function RepoCard({ repo }) {
  const navigate = useNavigate();
  const indexMutation = useStartIndexing();

  const isReady = repo.indexStatus === "READY";
  const isIndexing = repo.indexStatus === "INDEXING";
  const isFailed = repo.indexStatus === "FAILED";
  const progress = getRepoProgress(repo);

  function openChat() {
    navigate(`/chat/${repo.id}`);
  }

  function handlePrimaryAction() {
    if (isReady) {
      openChat();
      return;
    }

    indexMutation.mutate(repo.id, { onSuccess: () => openChat() });
  }

  return (
    <article className={cn("repo-card", isFailed && "is-failed")}>
      <div className="repo-card-head">
        <div className="repo-card-id">
          <LanguageBadge language={repo.language} showLabel={false} iconSize="lg" />
          <div style={{ minWidth: 0 }}>
            <p className="repo-card-owner">{repo.owner}</p>
            <h3 className="repo-card-name">{repo.name}</h3>
          </div>
        </div>
        <IndexStatusBadge status={repo.indexStatus} />
      </div>

      <div className="repo-card-body">
        <p className="repo-card-desc">
          {repo.description || "No description provided."}
        </p>

        <div className="repo-card-meta">
          {repo.isPrivate && (
            <span className="meta-chip">
              <Lock size={12} />
              Private
            </span>
          )}
          <span className="meta-chip">
            <GitBranch size={12} />
            {repo.defaultBranch}
          </span>
          <LanguageBadge
            language={repo.language}
            iconSize="sm"
            className="meta-chip"
          />
          {isReady && <span className="meta-chip">{repo.chunkCount} chunks</span>}
        </div>

        {isIndexing && (
          <div className="repo-progress">
            <div
              className="dash-progress"
              role="progressbar"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={progress}
            >
              <span style={{ width: `${progress}%` }} />
            </div>
            <div className="repo-progress-text">
              <span>
                {repo.filesProcessed} / {repo.filesTotal} files
              </span>
              <span>{progress}%</span>
            </div>
          </div>
        )}

        {isReady && <IndexUpdate repo={repo} />}

        {isReady && repo.filesSkipped > 0 && (
          <details className="repo-skipped">
            <summary>
              {repo.filesSkipped} {repo.filesSkipped === 1 ? "file" : "files"} skipped in the last run
            </summary>
            <ul>
              {repo.skippedFiles.map((line) => (
                <li key={line}>{line}</li>
              ))}
            </ul>
          </details>
        )}

        {isFailed && repo.errorMessage && (
          <IndexErrorAlert message={repo.errorMessage} />
        )}

        {/* READY with an error: the last re-index failed, but the previous index still works */}
        {isReady && repo.errorMessage && (
          <IndexErrorAlert title="Last re-index failed" message={repo.errorMessage} />
        )}
      </div>

      <div className="repo-card-foot">
        <div className="repo-links">
          <a
            className="repo-link"
            href={repo.htmlUrl || `https://github.com/${repo.fullName}`}
            target="_blank"
            rel="noreferrer"
          >
            <ExternalLink size={14} />
            GitHub
          </a>
          {(isReady || (isIndexing && repo.indexedAt)) && (
            <>
              <Link className="repo-link" to={`/dashboard/repos/${repo.id}/overview`}>
                <Network size={14} />
                Overview
              </Link>
              <Link className="repo-link" to={`/dashboard/repos/${repo.id}/evaluation`}>
                <Gauge size={14} />
                Evaluate
              </Link>
            </>
          )}
        </div>

        <div className="repo-actions">
          {isReady && (
            <>
              <button
                type="button"
                className="dash-btn dash-btn-sm"
                disabled={indexMutation.isPending}
                onClick={() => indexMutation.mutate(repo.id)}
                title="Rebuild the whole index from the latest code"
              >
                {indexMutation.isPending ? <Spinner /> : <RotateCcw size={14} />}
                Re-index
              </button>
              <button type="button" className="dash-btn dash-btn-sm" onClick={openChat}>
                <MessageSquare size={14} />
                Chat
              </button>
              <button
                type="button"
                className="dash-btn dash-btn-sm dash-btn-primary"
                onClick={handlePrimaryAction}
              >
                Open
                <ArrowRight size={14} />
              </button>
            </>
          )}

          {/* during a re-index the previous index is still searchable */}
          {isIndexing && repo.indexedAt && (
            <button type="button" className="dash-btn dash-btn-sm" onClick={openChat}>
              <MessageSquare size={14} />
              Chat
            </button>
          )}

          {isIndexing && (
            <button type="button" className="dash-btn dash-btn-sm" disabled>
              <Spinner />
              Indexing…
            </button>
          )}

          {isFailed && (
            <button
              type="button"
              className="dash-btn dash-btn-sm"
              disabled={indexMutation.isPending}
              onClick={handlePrimaryAction}
            >
              {indexMutation.isPending ? <Spinner /> : <RotateCcw size={14} />}
              Retry
            </button>
          )}

          {!isReady && !isIndexing && !isFailed && (
            <button
              type="button"
              className="dash-btn dash-btn-sm dash-btn-primary"
              disabled={indexMutation.isPending}
              onClick={handlePrimaryAction}
            >
              {indexMutation.isPending ? <Spinner /> : <Sparkles size={14} />}
              Index
            </button>
          )}
        </div>
      </div>
    </article>
  );
}