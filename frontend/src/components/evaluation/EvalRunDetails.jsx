import { CheckCircle2, XCircle } from "lucide-react";

import { formatPercent } from "./format";
import "./evaluation.css";

/** Per-question results of one run, so misses can be investigated. */
export default function EvalRunDetails({ run }) {
  return (
    <section className="eval-card">
      <div className="eval-card-head">
        <div>
          <h2>Details: {run.label}</h2>
          <p>{new Date(run.createdAt).toLocaleString()}</p>
        </div>
      </div>

      <div className="eval-table-wrap">
        <table className="eval-table">
          <thead>
            <tr>
              <th>Question</th>
              <th>Result</th>
              <th>Expected</th>
              <th>Top retrieved files</th>
              <th>Keywords</th>
            </tr>
          </thead>
          <tbody>
            {run.results.map((result, index) => (
              <tr key={`${index}-${result.question}`}>
                <td>{result.question}</td>
                <td>
                  {result.hit ? (
                    <span className="eval-hit">
                      <CheckCircle2 size={14} /> Hit at #{result.firstHitRank}
                    </span>
                  ) : (
                    <span className="eval-miss">
                      <XCircle size={14} /> Miss
                    </span>
                  )}
                </td>
                <td className="eval-paths">{result.expectedPaths.join("\n")}</td>
                <td className="eval-paths">{result.topPaths.join("\n") || "-"}</td>
                <td>{formatPercent(result.keywordRecall)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
