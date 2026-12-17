import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import { api } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";

const INDEXING_POLL_MS = 2000;

function hasIndexingRepos(repos) {
  return repos?.some((repo) => repo.indexStatus === "INDEXING") ?? false;
}

function updateRepoInListCache(queryClient, repo) {
  queryClient.setQueryData(queryKeys.repos.list(), (current) => {
    if (!current) return current;
    return current.map((item) => (item.id === repo.id ? repo : item));
  });
}

export function useRepos() {
  return useQuery({
    queryKey: queryKeys.repos.list(),
    queryFn: async () => {
      const repos = await api.listRepos(false);
      if (repos.length === 0) {
        return api.listRepos(true);
      }
      return repos;
    },
    staleTime: 30_000,
    refetchInterval: (query) =>
      hasIndexingRepos(query.state.data) ? INDEXING_POLL_MS : false,
  });
}

export function useRepository(repoId) {
  return useQuery({
    queryKey: queryKeys.repos.detail(repoId),
    queryFn: () => api.getRepo(repoId),
    enabled: Boolean(repoId),
    refetchInterval: (query) =>
      query.state.data?.indexStatus === "INDEXING" ? INDEXING_POLL_MS : false,
  });
}

export function useIndexStatus(repoId, enabled = false) {
  return useQuery({
    queryKey: queryKeys.repos.status(repoId),
    queryFn: () => api.indexStatus(repoId),
    enabled: Boolean(repoId) && enabled,
    refetchInterval: (query) =>
      query.state.data?.indexStatus === "INDEXING" ? 1500 : false,
  });
}

export function useStartIndexing() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (repoId) => api.startIndex(repoId),
    onSuccess: (repo) => {
      queryClient.setQueryData(queryKeys.repos.detail(repo.id), repo);
      updateRepoInListCache(queryClient, repo);
      void queryClient.invalidateQueries({
        queryKey: queryKeys.repos.status(repo.id),
      });
      toast.info("Indexing started", {
        description: `Indexing ${repo.fullName}…`,
      });
    },
    onError: (error) => {
      toast.error("Could not start indexing", {
        description: error.message,
      });
    },
  });
}

export function useRefreshRepos() {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: () => {
      const promise = api.listRepos(true);
      toast.promise(promise, {
        loading: "Syncing repositories: fetching the latest repos from GitHub…",
        success: (repos) => `Sync successful: ${repos.length} repositories loaded`,
        error: (error) =>
          `Sync failed: ${error instanceof Error ? error.message : "Could not sync repositories"}`,
      });
      return promise;
    },
    onSuccess: (repos) => {
      queryClient.setQueryData(queryKeys.repos.list(), repos);
    },
  });
}

export function getRepoProgress(repo) {
  if (!repo.filesTotal) return 0;
  return Math.min(
    100,
    Math.round((repo.filesProcessed / repo.filesTotal) * 100),
  );
}