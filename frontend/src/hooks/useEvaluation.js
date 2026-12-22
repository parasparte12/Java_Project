import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";

import { api } from "../lib/api";
import { queryKeys } from "../lib/queryKeys";

export function useEvalQuestions(repoId) {
  return useQuery({
    queryKey: queryKeys.evaluation.questions(repoId),
    queryFn: () => api.listEvalQuestions(repoId),
    enabled: Boolean(repoId),
  });
}

export function useEvalRuns(repoId) {
  return useQuery({
    queryKey: queryKeys.evaluation.runs(repoId),
    queryFn: () => api.listEvalRuns(repoId),
    enabled: Boolean(repoId),
  });
}

/** Shared settings for mutations that change the question list. */
function useQuestionMutation(repoId, mutationFn, onSuccessMessage) {
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn,
    onSuccess: (result) => {
      queryClient.invalidateQueries({ queryKey: queryKeys.evaluation.questions(repoId) });
      const message = onSuccessMessage?.(result);
      if (message) toast.success(message);
    },
    onError: (error) => toast.error(error?.message || "Request failed"),
  });
}

export function useAddEvalQuestion(repoId) {
  return useQuestionMutation(repoId, (body) => api.addEvalQuestion(repoId, body));
}

export function useDeleteEvalQuestion(repoId) {
  return useQuestionMutation(repoId, (questionId) => api.deleteEvalQuestion(repoId, questionId));
}

export function useSeedEvalQuestions(repoId) {
  return useQuestionMutation(
    repoId,
    () => api.seedEvalQuestions(repoId),
    ({ added, skipped }) =>
      `Added ${added} default question${added === 1 ? "" : "s"}` +
      (skipped ? ` (${skipped} skipped: duplicate or no matching file)` : ""),
  );
}

export function useRunEvaluation(repoId) {
  const queryClient = useQueryClient();

  return useMutation({
    /** @param {{ label: string, hybrid: boolean }} options */
    mutationFn: ({ label, hybrid }) => api.runEvaluation(repoId, label, hybrid),
    onSuccess: (run) => {
      queryClient.invalidateQueries({ queryKey: queryKeys.evaluation.runs(repoId) });
      toast.success(`Run "${run.label}" (${run.retrievalMode ?? "default"}) finished`, {
        description: `hit@${run.k}: ${Math.round(run.hitAtK * 100)}%, MRR: ${run.mrr.toFixed(3)}`,
      });
    },
    onError: (error) => toast.error(error?.message || "Evaluation failed"),
  });
}
