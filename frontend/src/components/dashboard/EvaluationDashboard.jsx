import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { ArrowLeft, Loader2 } from "lucide-react";

import { useEvalQuestions, useEvalRuns } from "../../hooks/useEvaluation";
import { useRepository } from "../../hooks/useRepos";
import EvalQuestionsCard from "../evaluation/EvalQuestionsCard";
import EvalRunDetails from "../evaluation/EvalRunDetails";
import EvalRunsCard from "../evaluation/EvalRunsCard";
import PageHeader from "./PageHeader";
import "../evaluation/evaluation.css";
import "./dashboard.css";

/** Measure retrieval quality for one repository: questions, runs and per-question details. */
export default function EvaluationDashboard() {
  const { repoId } = useParams();
  const repoQuery = useRepository(repoId);
  const questionsQuery = useEvalQuestions(repoId);
  const runsQuery = useEvalRuns(repoId);
  const [selectedRunId, setSelectedRunId] = useState(null);

  const repo = repoQuery.data;
  const questions = questionsQuery.data ?? [];
  const runs = runsQuery.data ?? [];
  const selectedRun = runs.find((run) => run.id === selectedRunId) ?? runs[0];
  const indexed =
    repo?.indexStatus === "READY" || (repo?.indexStatus === "INDEXING" && repo?.indexedAt);

  return (
    <>
      <PageHeader
        title="Evaluation"
        description={
          repo
            ? `Measure how well retrieval finds the right files in ${repo.fullName}.`
            : "Measure retrieval quality."
        }
      />

      <div className="dash-content">
        <Link to="/dashboard" className="eval-back">
          <ArrowLeft size={14} />
          Repositories
        </Link>

        {repoQuery.isLoading || questionsQuery.isLoading || runsQuery.isLoading ? (
          <Loader2 size={20} className="dash-spin" />
        ) : repoQuery.isError ? (
          <p className="eval-muted">{repoQuery.error?.message ?? "Repository not found"}</p>
        ) : (
          <div className="eval-stack">
            {!indexed && (
              <p className="eval-muted">
                Index this repository first. You can add questions now, but runs need an index.
              </p>
            )}
            <EvalQuestionsCard repoId={repoId} questions={questions} canSeed={Boolean(indexed)} />
            <EvalRunsCard
              repoId={repoId}
              runs={runs}
              selectedRunId={selectedRun?.id}
              onSelect={setSelectedRunId}
              canRun={Boolean(indexed) && questions.length > 0}
            />
            {selectedRun && <EvalRunDetails run={selectedRun} />}
          </div>
        )}
      </div>
    </>
  );
}
