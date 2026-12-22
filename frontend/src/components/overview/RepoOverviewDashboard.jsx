import { Link, useParams } from "react-router-dom";
import { ArrowLeft, Loader2, RefreshCw, Sparkles } from "lucide-react";

import { useGenerateOverview, useRepoOverview } from "../../hooks/useOverview";
import { useRepository } from "../../hooks/useRepos";
import IndexErrorAlert from "../dashboard/IndexErrorAlert";
import PageHeader from "../dashboard/PageHeader";
import Spinner from "../Spinner";
import MermaidDiagram from "./MermaidDiagram";
import "../dashboard/dashboard.css";
import "../evaluation/evaluation.css";
import "./overview.css";

/**
 * Repository overview: facts collected by code (languages, modules, build files, structure, entry points)
 * and a short summary plus diagram written by the local model. Loaded lazily, together with mermaid.
 */
export default function RepoOverviewDashboard() {
  const { repoId } = useParams();
  const repoQuery = useRepository(repoId);
  const overviewQuery = useRepoOverview(repoId);
  const generate = useGenerateOverview(repoId);

  const repo = repoQuery.data;
  const overview = overviewQuery.data;
  const indexed = repo?.indexStatus === "READY" || (repo?.indexStatus === "INDEXING" && repo?.indexedAt);
  const running = overview?.status === "RUNNING";
  const hasOverview = Boolean(overview?.facts);

  return (
    <>
      <PageHeader
        title="Overview"
        description={repo ? `Tech stack, modules and structure of ${repo.fullName}.` : "Repository overview."}
      />

      <div className="dash-content">
        <Link to="/dashboard" className="eval-back">
          <ArrowLeft size={14} />
          Repositories
        </Link>

        {repoQuery.isLoading || overviewQuery.isLoading ? (
          <Loader2 size={20} className="dash-spin" />
        ) : repoQuery.isError || overviewQuery.isError ? (
          <p className="eval-muted">
            {(repoQuery.error ?? overviewQuery.error)?.message ?? "Repository not found"}
          </p>
        ) : (
          <div className="eval-stack">
            <section className="eval-card">
              <div className="eval-card-head">
                <div>
                  <h2>Summary</h2>
                  <p>{statusLine(overview)}</p>
                </div>
                <button
                  type="button"
                  className="dash-btn dash-btn-sm dash-btn-primary"
                  disabled={!indexed || running || generate.isPending}
                  onClick={() => generate.mutate()}
                  title="Collect the facts and let the local model write a summary and a diagram"
                >
                  {running || generate.isPending ? (
                    <Spinner />
                  ) : hasOverview ? (
                    <RefreshCw size={14} />
                  ) : (
                    <Sparkles size={14} />
                  )}
                  {running ? "Generating…" : hasOverview ? "Regenerate overview" : "Generate overview"}
                </button>
              </div>

              {!indexed && <p className="eval-muted">Index this repository first.</p>}
              {overview?.outOfDate && !running && (
                <p className="overview-stale" role="status">
                  Overview is out of date: the index has moved to a newer commit. Regenerate to update it.
                </p>
              )}
              {overview?.lastError && (
                <IndexErrorAlert
                  title={hasOverview ? "Last generation failed" : "Generation failed"}
                  message={overview.lastError}
                />
              )}
              {running && (
                <p className="eval-muted">
                  The local model is writing the summary. This can take a minute or two on a CPU.
                </p>
              )}

              {hasOverview ? (
                <p className="overview-summary">
                  {overview.summary || "The model wrote no summary. The facts below are still accurate."}
                </p>
              ) : (
                !running && <p className="eval-muted">No overview yet.</p>
              )}
            </section>

            {hasOverview && (
              <>
                <section className="eval-card">
                  <div className="eval-card-head">
                    <div>
                      <h2>How the pieces connect</h2>
                      <p>Drawn by the local model from the facts below; it can be incomplete.</p>
                    </div>
                  </div>
                  {overview.mermaid ? (
                    <MermaidDiagram code={overview.mermaid} fallback={<ModuleList overview={overview} />} />
                  ) : (
                    <ModuleList overview={overview} />
                  )}
                </section>

                <FactsCard facts={overview.facts} />
              </>
            )}
          </div>
        )}
      </div>
    </>
  );
}

function statusLine(overview) {
  if (!overview || overview.status === "NONE") {
    return "Facts are collected from the file list; the local model only writes the summary and diagram.";
  }
  if (overview.status === "RUNNING") return "Generating…";
  const when = overview.generatedAt ? new Date(overview.generatedAt).toLocaleString() : "";
  const commit = overview.commitSha ? ` from commit ${overview.commitSha.slice(0, 7)}` : "";
  return `Generated ${when}${commit}.`;
}

/** Shown when there is no valid diagram: the modules found by code, which are always accurate. */
function ModuleList({ overview }) {
  const modules = overview.facts?.modules ?? [];
  return (
    <div className="overview-fallback">
      {overview.diagramProblem && (
        <p className="eval-muted">No diagram: {overview.diagramProblem}. These are the modules found in the code.</p>
      )}
      {modules.length === 0 ? (
        <p className="eval-muted">No modules with their own build file were found.</p>
      ) : (
        <ul className="overview-list">
          {modules.map((module) => (
            <li key={module.path}>
              <code>{module.path === "." ? "(repository root)" : module.path}</code> {module.kind}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function FactsCard({ facts }) {
  const maxFiles = Math.max(1, ...facts.languages.map((language) => language.files));
  return (
    <section className="eval-card">
      <div className="eval-card-head">
        <div>
          <h2>Facts</h2>
          <p>Collected by code from {facts.totalFiles} files (dependency and build folders are left out).</p>
        </div>
      </div>

      <div className="overview-facts">
        <div>
          <h3>Languages</h3>
          {facts.languages.length === 0 ? (
            <p className="eval-muted">None recognised.</p>
          ) : (
            <ul className="overview-bars">
              {facts.languages.map((language) => (
                <li key={language.language}>
                  <span>{language.language}</span>
                  <span className="overview-bar" aria-hidden="true">
                    <span style={{ width: `${(language.files / maxFiles) * 100}%` }} />
                  </span>
                  <span className="overview-count">{language.files}</span>
                </li>
              ))}
            </ul>
          )}
        </div>

        <FactList title="Build and config files" items={facts.buildFiles.map((f) => [f.path, f.kind])} />
        <FactList
          title="Top-level folders"
          items={facts.topLevel.map((folder) => [`${folder.name}/`, `${folder.files} files`])}
        />
        <FactList title="Entry points" items={facts.entryPoints.map((path) => [path, null])} />
      </div>
    </section>
  );
}

function FactList({ title, items }) {
  return (
    <div>
      <h3>{title}</h3>
      {items.length === 0 ? (
        <p className="eval-muted">None found.</p>
      ) : (
        <ul className="overview-list">
          {items.map(([path, note]) => (
            <li key={path}>
              <code>{path}</code>
              {note && <span className="overview-muted"> {note}</span>}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
