import { useMemo, useState } from "react";
import { FolderGit2 } from "lucide-react";

import { useRefreshRepos, useRepos } from "../../hooks/useRepos";
import DashboardHeader from "./DashboardHeader";
import RepoCard from "./RepoCard";
import "./dashboard.css";

function EmptyState({ title, description, children }) {
  return (
    <div className="dash-empty">
      <div className="dash-empty-icon">
        <FolderGit2 size={20} />
      </div>
      <p className="dash-empty-title">{title}</p>
      <p className="dash-empty-text">{description}</p>
      {children}
    </div>
  );
}

export default function RepoDashboard() {
  const reposQuery = useRepos();
  const refresh = useRefreshRepos();

  const [search, setSearch] = useState("");
  const [visibility, setVisibility] = useState("all");
  const [status, setStatus] = useState("ALL");

  const repos = reposQuery.data;

  const filtered = useMemo(() => {
    const term = search.trim().toLowerCase();

    return (repos ?? []).filter((repo) => {
      if (visibility === "public" && repo.isPrivate) return false;
      if (visibility === "private" && !repo.isPrivate) return false;
      if (status !== "ALL" && repo.indexStatus !== status) return false;
      if (!term) return true;

      return [repo.fullName, repo.description, repo.language].some((value) =>
        value?.toLowerCase().includes(term),
      );
    });
  }, [repos, search, visibility, status]);

  const readyCount =
    repos?.filter((repo) => repo.indexStatus === "READY").length ?? 0;

  return (
    <>
      <DashboardHeader
        search={search}
        onSearchChange={setSearch}
        visibility={visibility}
        onVisibilityChange={setVisibility}
        status={status}
        onStatusChange={setStatus}
        totalCount={repos?.length}
        readyCount={readyCount}
        onSync={() => refresh.mutate()}
        isSyncing={refresh.isPending || reposQuery.isFetching}
      />

      <div className="dash-content">
        {reposQuery.isLoading && (
          <div className="dash-grid">
            {Array.from({ length: 6 }).map((_, index) => (
              <div key={index} className="dash-skeleton" />
            ))}
          </div>
        )}

        {reposQuery.isError && (
          <EmptyState
            title="Couldn't load repositories"
            description={reposQuery.error?.message ?? "Something went wrong."}
          >
            <button
              type="button"
              className="dash-btn"
              onClick={() => void reposQuery.refetch()}
            >
              Try again
            </button>
          </EmptyState>
        )}

        {reposQuery.isSuccess && filtered.length === 0 && (
          <EmptyState
            title="No repositories match"
            description="Try clearing filters or syncing again."
          />
        )}

        {reposQuery.isSuccess && filtered.length > 0 && (
          <div className="dash-grid">
            {filtered.map((repo) => (
              <RepoCard key={repo.id} repo={repo} />
            ))}
          </div>
        )}
      </div>
    </>
  );
}