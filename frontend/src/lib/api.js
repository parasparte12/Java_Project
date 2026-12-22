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
};