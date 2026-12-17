import {
  AlertCircle,
  CheckCircle2,
  FolderGit2,
  LoaderCircle,
} from "lucide-react";
import { Link } from "react-router-dom";

import { useRepos } from "../../hooks/useRepos";
import PageHeader from "./PageHeader";
import RepoCard from "./RepoCard";
import "./dashboard.css";

function StatCard({ label, value, icon: Icon }) {
  return (
    <div className="stat-card">
      <div className="stat-icon">
        <Icon size={20} />
      </div>
      <div>
        <p className="stat-value">{value}</p>
        <p className="stat-label">{label}</p>
      </div>
    </div>
  );
}

export default function OverviewDashboard() {
  const { data: repos, isLoading } = useRepos();

  const count = (status) =>
    repos?.filter((repo) => repo.indexStatus === status).length ?? 0;

  const readyRepos = (repos ?? [])
    .filter((repo) => repo.indexStatus === "READY")
    .slice(0, 6);

  return (
    <>
      <PageHeader title="Overview" description="A quick look at your workspace." />

      <div className="dash-content">
        <div className="stat-grid">
          <StatCard label="Repositories" value={repos?.length ?? 0} icon={FolderGit2} />
          <StatCard label="Ready to chat" value={count("READY")} icon={CheckCircle2} />
          <StatCard label="Indexing" value={count("INDEXING")} icon={LoaderCircle} />
          <StatCard label="Failed" value={count("FAILED")} icon={AlertCircle} />
        </div>

        <h2 className="dash-section-title">Ready to chat</h2>

        {isLoading && <div className="dash-skeleton" />}

        {!isLoading && readyRepos.length === 0 && (
          <div className="dash-empty">
            <div className="dash-empty-icon">
              <FolderGit2 size={20} />
            </div>
            <p className="dash-empty-title">No indexed repositories yet</p>
            <p className="dash-empty-text">
              Index a repository to start chatting with its code.
            </p>
            <Link to="/dashboard" className="dash-btn dash-btn-primary">
              Go to repositories
            </Link>
          </div>
        )}

        {readyRepos.length > 0 && (
          <div className="dash-grid">
            {readyRepos.map((repo) => (
              <RepoCard key={repo.id} repo={repo} />
            ))}
          </div>
        )}
      </div>
    </>
  );
}