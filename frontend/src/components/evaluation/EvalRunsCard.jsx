import { useState } from "react";
import { Play } from "lucide-react";

import { useRunEvaluation } from "../../hooks/useEvaluation";
import { cn } from "../../lib/utils";
import Spinner from "../Spinner";
import { formatDecimal, formatPercent } from "./format";
import "./evaluation.css";

export default function EvalRunsCard({ repoId, runs, selectedRunId, onSelect, canRun }) {
  const runEvaluation = useRunEvaluation(repoId);
  const [label, setLabel] = useState(runs.length === 0 ? "baseline" : "");
  const [hybrid, setHybrid] = useState(true);

  function handleRun(event) {
    event.preventDefault();
    runEvaluation.mutate(
      { label: label.trim() || (hybrid ? "hybrid" : "vector-only"), hybrid },
      { onSuccess: (run) => onSelect(run.id) },
    );
  }

  return (
    <section className="eval-card">
      <div className="eval-card-head">
        <div>
          <h2>Runs</h2>
          <p>
            A run sends every question through retrieval only (no chat model) and scores the
            result. Click a row to see the details.
          </p>
        </div>
      </div>

      <form className="eval-run-form" onSubmit={handleRun}>
        <fieldset className="eval-mode">
          <legend>Retrieval mode</legend>
          <label>
            <input
              type="radio"
              name="retrieval-mode"
              checked={hybrid}
              onChange={() => setHybrid(true)}
            />
            Hybrid search (vector + keyword + re-rank)
          </label>
          <label>
            <input
              type="radio"
              name="retrieval-mode"
              checked={!hybrid}
              onChange={() => setHybrid(false)}
            />
            Vector only (baseline, top 8)
          </label>
        </fieldset>
        <input
          className="eval-input"
          value={label}
          onChange={(e) => setLabel(e.target.value)}
          placeholder="Label, for example baseline or hybrid"
          maxLength={100}
          aria-label="Run label"
        />
        <button
          type="submit"
          className="dash-btn dash-btn-sm dash-btn-primary"
          disabled={!canRun || runEvaluation.isPending}
        >
          {runEvaluation.isPending ? <Spinner /> : <Play size={14} />}
          {runEvaluation.isPending ? "Running…" : "Run evaluation"}
        </button>
      </form>

      {runs.length === 0 ? (
        <p className="eval-muted">No runs yet.</p>
      ) : (
        <div className="eval-table-wrap">
          <table className="eval-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Label</th>
                <th>Mode</th>
                <th>Questions</th>
                <th title="Share of questions where an expected file is in the top k chunks">
                  Hit@k
                </th>
                <th title="Mean reciprocal rank: 1.000 means the first chunk is always right">
                  MRR
                </th>
                <th>Avg chunks</th>
                <th>Keyword recall</th>
              </tr>
            </thead>
            <tbody>
              {runs.map((run) => (
                <tr
                  key={run.id}
                  className={cn("eval-row", run.id === selectedRunId && "is-selected")}
                  onClick={() => onSelect(run.id)}
                >
                  <td>{new Date(run.createdAt).toLocaleString()}</td>
                  <td>{run.label}</td>
                  <td>{modeLabel(run.retrievalMode)}</td>
                  <td>{run.questionCount}</td>
                  <td>
                    {formatPercent(run.hitAtK)} <span className="eval-muted">@{run.k}</span>
                  </td>
                  <td>{formatDecimal(run.mrr, 3)}</td>
                  <td>{formatDecimal(run.avgChunks, 1)}</td>
                  <td>{formatPercent(run.keywordRecall)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

/** Older runs were saved before the mode was stored, so they show a dash. */
function modeLabel(mode) {
  if (mode === "hybrid") return "Hybrid";
  if (mode === "vector") return "Vector only";
  return "-";
}
