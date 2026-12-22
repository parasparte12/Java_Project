import { useState } from "react";
import { Plus, Sparkles, Trash2 } from "lucide-react";

import {
  useAddEvalQuestion,
  useDeleteEvalQuestion,
  useSeedEvalQuestions,
} from "../../hooks/useEvaluation";
import Spinner from "../Spinner";
import "./evaluation.css";

/** Splits text on new lines and commas, and drops empty values. */
function toList(text) {
  return text
    .split(/[\n,]/)
    .map((value) => value.trim())
    .filter(Boolean);
}

function QuestionForm({ repoId }) {
  const addQuestion = useAddEvalQuestion(repoId);
  const [question, setQuestion] = useState("");
  const [paths, setPaths] = useState("");
  const [keywords, setKeywords] = useState("");

  function handleSubmit(event) {
    event.preventDefault();
    addQuestion.mutate(
      { question, expectedPaths: toList(paths), keywords: toList(keywords) },
      {
        onSuccess: () => {
          setQuestion("");
          setPaths("");
          setKeywords("");
        },
      },
    );
  }

  const canSubmit = question.trim() && toList(paths).length > 0 && !addQuestion.isPending;

  return (
    <form className="eval-form" onSubmit={handleSubmit}>
      <label>
        Question
        <input
          className="eval-input"
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="How does GitHub login work?"
          maxLength={1000}
        />
      </label>
      <label>
        Expected file paths (one per line)
        <textarea
          className="eval-input"
          rows={3}
          value={paths}
          onChange={(e) => setPaths(e.target.value)}
          placeholder={"src/auth/LoginService.java\nconfig/SecurityConfig.java"}
        />
      </label>
      <label>
        Keywords (optional, comma separated)
        <input
          className="eval-input"
          value={keywords}
          onChange={(e) => setKeywords(e.target.value)}
          placeholder="oauth2, login"
        />
      </label>
      <div>
        <button type="submit" className="dash-btn dash-btn-sm dash-btn-primary" disabled={!canSubmit}>
          {addQuestion.isPending ? <Spinner /> : <Plus size={14} />}
          Add question
        </button>
      </div>
    </form>
  );
}

export default function EvalQuestionsCard({ repoId, questions, canSeed }) {
  const seed = useSeedEvalQuestions(repoId);
  const deleteQuestion = useDeleteEvalQuestion(repoId);

  return (
    <section className="eval-card">
      <div className="eval-card-head">
        <div>
          <h2>Test questions ({questions.length})</h2>
          <p>Each question lists the files a good answer should be based on.</p>
        </div>
        <button
          type="button"
          className="dash-btn dash-btn-sm"
          disabled={!canSeed || seed.isPending}
          onClick={() => seed.mutate()}
          title="Add 8 common questions with files picked from this repository"
        >
          {seed.isPending ? <Spinner /> : <Sparkles size={14} />}
          Add default questions
        </button>
      </div>

      {questions.length === 0 ? (
        <p className="eval-muted">No questions yet. Add your own or start with the defaults.</p>
      ) : (
        <ul className="eval-question-list">
          {questions.map((q) => (
            <li key={q.id}>
              <div className="eval-question-text">
                <p>{q.question}</p>
                <div className="eval-chips">
                  {q.expectedPaths.map((path) => (
                    <span key={path} className="meta-chip" title={path}>
                      {path}
                    </span>
                  ))}
                  {q.keywords.map((word) => (
                    <span key={`kw-${word}`} className="meta-chip eval-keyword">
                      {word}
                    </span>
                  ))}
                </div>
              </div>
              <button
                type="button"
                className="dash-btn dash-btn-sm"
                aria-label={`Delete question: ${q.question}`}
                disabled={deleteQuestion.isPending}
                onClick={() => deleteQuestion.mutate(q.id)}
              >
                <Trash2 size={14} />
              </button>
            </li>
          ))}
        </ul>
      )}

      <QuestionForm repoId={repoId} />
    </section>
  );
}
