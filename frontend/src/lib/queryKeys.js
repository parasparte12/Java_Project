export const queryKeys = {
  auth: {
    all: ["auth"],
    me: () => [...queryKeys.auth.all, "me"],
  },
  repos: {
    all: ["repos"],
    list: () => [...queryKeys.repos.all, "list"],
    detail: (id) => [...queryKeys.repos.all, "detail", id],
    status: (id) => [...queryKeys.repos.all, "status", id],
    freshness: (id) => [...queryKeys.repos.all, "freshness", id],
    overview: (id) => [...queryKeys.repos.all, "overview", id],
  },
  chat: {
    all: ["chat"],
    sessions: (repositoryId) => [
      ...queryKeys.chat.all,
      "sessions",
      repositoryId,
    ],
    messages: (sessionId) => [...queryKeys.chat.all, "messages", sessionId],
  },
  evaluation: {
    all: ["evaluation"],
    questions: (repoId) => [...queryKeys.evaluation.all, "questions", repoId],
    runs: (repoId) => [...queryKeys.evaluation.all, "runs", repoId],
  },
};