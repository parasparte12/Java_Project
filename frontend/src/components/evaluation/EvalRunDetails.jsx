import { CheckCircle2, XCircle } from "lucide-react";

import { formatDecimal, formatPercent } from "./format";
import "./evaluation.css";

/** Per-question results of one run, so misses can be investigated. */
export default function EvalRunDetails({ run }) {
  return (
    <section className="eval-card">
      <div className="eval-card-head">
        <div>
          <h2>Details: {run.label}</h2>
          <p>
            {new Date(run.createdAt).toLocaleString()}
            {run.retrievalMode && ` - mode: ${run.retrievalMode}`}
          </p>
        </div>
      </div>

      <div className="eval-table-wrap">
        <table className="eval-table">
          <thead>
            <tr>
              <th>Question</th>
              <th>Result</th>
              <th>Expected</th>
              <th title="Number in brackets: vector similarity of the best chunk of that file (missing when the file came only from keyword search)">
                Top retrieved files (similarity)
              </th>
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
                <td className="eval-paths">{topFilesText(result) || "-"}</td>
                <td>{formatPercent(result.keywordRecall)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

/** One line per file: "path (0.712)". Older runs have no similarities. */
function topFilesText(result) {
  return result.topPaths
    .map((path, i) => {
      const similarity = result.topSimilarities?.[i];
      return similarity == null ? path : `${path} (${formatDecimal(similarity, 3)})`;
    })
    .join("\n");
}
