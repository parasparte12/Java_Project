import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import { api } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";

const RUNNING_POLL_MS = 3000;

/** The stored overview; polls while a generation job is running. */
export function useRepoOverview(repoId) {
  return useQuery({
    queryKey: queryKeys.repos.overview(repoId),
    queryFn: () => api.getOverview(repoId),
    enabled: Boolean(repoId),
    refetchInterval: (query) => (query.state.data?.status === "RUNNING" ? RUNNING_POLL_MS : false),
  });
}

/** Starts the background job that generates the overview. */
export function useGenerateOverview(repoId) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: () => api.generateOverview(repoId),
    onSuccess: (overview) => {
      queryClient.setQueryData(queryKeys.repos.overview(repoId), overview);
      toast.info("Generating overview", {
        description: "The local model writes the summary. This can take a minute or two.",
      });
    },
    onError: (error) => {
      toast.error("Could not generate the overview", { description: error.message });
    },
  });
}
