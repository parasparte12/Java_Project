/**
 * @typedef {Object} User
 * @property {string} id
 * @property {number} githubId
 * @property {string} githubUsername
 * @property {string} displayName
 * @property {string | null} avatarUrl
 */

/** @typedef {"PENDING" | "INDEXING" | "READY" | "FAILED"} IndexStatus */

/**
 * Repository overview: facts collected by code, summary and diagram written by the local model.
 * @typedef {Object} RepoOverview
 * @property {string} repositoryId
 * @property {"NONE" | "RUNNING" | "READY"} status
 * @property {{
 *   totalFiles: number,
 *   languages: {language: string, files: number}[],
 *   modules: {path: string, kind: string}[],
 *   buildFiles: {path: string, kind: string}[],
 *   topLevel: {name: string, files: number}[],
 *   topLevelFiles: string[],
 *   entryPoints: string[],
 *   readmePath: string | null,
 * } | null} facts
 * @property {string | null} summary
 * @property {string | null} mermaid validated flowchart text, null when the model's diagram was rejected
 * @property {string | null} diagramProblem
 * @property {string | null} commitSha
 * @property {string | null} indexedCommitSha
 * @property {boolean} outOfDate
 * @property {string | null} generatedAt
 * @property {string | null} lastError
 */

/**
 * Whether the index still matches the default branch on GitHub.
 * @typedef {Object} Freshness
 * @property {string} repositoryId
 * @property {"UP_TO_DATE" | "BEHIND" | "UNTRACKED" | "NOT_INDEXED" | "INDEXING" | "UNKNOWN"} status
 * @property {string | null} indexedCommitSha
 * @property {string | null} headCommitSha
 * @property {number | null} changedFiles added + changed + removed files, when known
 * @property {string} checkedAt
 * @property {string | null} message
 */

/**
 * @typedef {Object} Repository
 * @property {string} id
 * @property {number} githubRepoId
 * @property {string} owner
 * @property {string} name
 * @property {string} fullName
 * @property {boolean} isPrivate
 * @property {string} defaultBranch
 * @property {string | null} language
 * @property {string | null} htmlUrl
 * @property {string | null} description
 * @property {IndexStatus} indexStatus
 * @property {string | null} indexedAt
 * @property {number} chunkCount
 * @property {number} filesTotal
 * @property {number} filesProcessed
 * @property {string | null} errorMessage
 * @property {number} filesSkipped files the last successful run could not index
 * @property {string[]} skippedFiles "path: reason" lines (at most 50)
 */

/**
 * @typedef {Object} IndexStatusResponse
 * @property {string} repositoryId
 * @property {IndexStatus} indexStatus
 * @property {number} filesTotal
 * @property {number} filesProcessed
 * @property {number} chunkCount
 * @property {string | null} indexedAt
 * @property {string | null} errorMessage
 */

/**
 * @typedef {Object} ChatSession
 * @property {string} id
 * @property {string} repositoryId
 * @property {string} title
 * @property {string} createdAt
 */

/**
 * @typedef {Object} Citation
 * @property {string} filePath
 * @property {number | null} startLine
 * @property {number | null} endLine
 * @property {string | null} language
 */

/**
 * @typedef {Object} ChatMessage
 * @property {string} id
 * @property {"USER" | "ASSISTANT"} role
 * @property {string} content
 * @property {Citation[]} citations
 * @property {string} createdAt
 * @property {boolean} stopped true when the answer was cut short with Stop
 */

/**
 * @typedef {Object} EvalQuestion
 * @property {string} id
 * @property {string} question
 * @property {string[]} expectedPaths
 * @property {string[]} keywords
 * @property {string} createdAt
 */

/**
 * @typedef {Object} EvalQuestionResult
 * @property {string} question
 * @property {string[]} expectedPaths
 * @property {boolean} hit
 * @property {number | null} firstHitRank
 * @property {number} chunksReturned
 * @property {number | null} keywordRecall
 * @property {string[]} topPaths
 * @property {(number | null)[] | undefined} topSimilarities
 */

/**
 * @typedef {Object} EvalRun
 * @property {string} id
 * @property {string} label
 * @property {"hybrid" | "vector" | null} retrievalMode
 * @property {number} k
 * @property {number} questionCount
 * @property {number} hitAtK
 * @property {number} mrr
 * @property {number} avgChunks
 * @property {number | null} keywordRecall
 * @property {EvalQuestionResult[]} results
 * @property {string} createdAt
 */

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

export function getApiBaseUrl() {
  return import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";
}

export function getGithubLoginUrl() {
  return `${getApiBaseUrl()}/oauth2/authorization/github`;
}

async function parseError(res) {
  try {
    const data = await res.json();
    return data.message ?? data.error ?? res.statusText;
  } catch {
    return res.statusText || "Request failed";
  }
}

/**
 * Calls the Spring Boot backend. Sends the session cookie with every request.
 * @param {string} path
 * @param {RequestInit} [init]
 */
export async function apiFetch(path, init) {
  const res = await fetch(`${getApiBaseUrl()}${path}`, {
    ...init,
    credentials: "include",
    headers: {
      "Content-Type": "application/json",
      ...(init?.headers ?? {}),
    },
  });

  if (!res.ok) {
    throw new ApiError(res.status, await parseError(res));
  }

  if (res.status === 204) {
    return undefined;
  }

  return res.json();
}

export const api = {
  /** @returns {Promise<User>} */
  me: () => apiFetch("/api/auth/me"),
  /** @returns {Promise<void>} */
  logout: () => apiFetch("/api/auth/logout", { method: "POST" }),

  /** @returns {Promise<Repository[]>} */
  listRepos: (refresh = true) => apiFetch(`/api/repos?refresh=${refresh}`),
  /** @returns {Promise<Repository>} */
  getRepo: (id) => apiFetch(`/api/repos/${id}`),
  /** @returns {Promise<Repository>} */
  startIndex: (id) => apiFetch(`/api/repos/${id}/index`, { method: "POST" }),
  /** Incremental update: only new, changed and removed files. */
  startSync: (id) => apiFetch(`/api/repos/${id}/sync`, { method: "POST" }),
  /** @returns {Promise<Freshness>} */
  getFreshness: (id) => apiFetch(`/api/repos/${id}/freshness`),
  /** @returns {Promise<RepoOverview>} */
  getOverview: (id) => apiFetch(`/api/repos/${id}/overview`),
  /** Starts generating the overview in the background. @returns {Promise<RepoOverview>} */
  generateOverview: (id) => apiFetch(`/api/repos/${id}/overview`, { method: "POST" }),
  /** @returns {Promise<IndexStatusResponse>} */
  indexStatus: (id) => apiFetch(`/api/repos/${id}/status`),

  /** @returns {Promise<ChatSession>} */
  createSession: (repositoryId, title) =>
    apiFetch("/api/chat/sessions", {
      method: "POST",
      body: JSON.stringify({ repositoryId, title }),
    }),
  /** @returns {Promise<ChatSession[]>} */
  listSessions: (repositoryId) =>
    apiFetch(`/api/chat/sessions?repositoryId=${encodeURIComponent(repositoryId)}`),
  /** @returns {Promise<ChatMessage[]>} */
  getMessages: (sessionId) => apiFetch(`/api/chat/sessions/${sessionId}`),
  /**
   * Stops the answer being generated and saves the text so far.
   * @returns {Promise<ChatMessage | undefined>} the saved partial answer, undefined when there was none
   */
  stopReply: (sessionId) =>
    apiFetch(`/api/chat/sessions/${sessionId}/stop`, { method: "POST" }),

  /** @returns {Promise<EvalQuestion[]>} */
  listEvalQuestions: (repoId) => apiFetch(`/api/repos/${repoId}/eval/questions`),
  /**
   * @param {{ question: string, expectedPaths: string[], keywords: string[] }} body
   * @returns {Promise<EvalQuestion>}
   */
  addEvalQuestion: (repoId, body) =>
    apiFetch(`/api/repos/${repoId}/eval/questions`, {
      method: "POST",
      body: JSON.stringify(body),
    }),
  /** @returns {Promise<void>} */
  deleteEvalQuestion: (repoId, questionId) =>
    apiFetch(`/api/repos/${repoId}/eval/questions/${questionId}`, { method: "DELETE" }),
  /** @returns {Promise<{ added: number, skipped: number }>} */
  seedEvalQuestions: (repoId) =>
    apiFetch(`/api/repos/${repoId}/eval/questions/seed`, { method: "POST" }),
  /** @returns {Promise<EvalRun[]>} */
  listEvalRuns: (repoId) => apiFetch(`/api/repos/${repoId}/eval/runs`),
  /** @returns {Promise<EvalRun>} */
  /** @param {boolean} hybrid true: hybrid search, false: vector search only */
  runEvaluation: (repoId, label, hybrid) =>
    apiFetch(`/api/repos/${repoId}/eval/runs`, {
      method: "POST",
      body: JSON.stringify({ label, hybrid }),
    }),
};