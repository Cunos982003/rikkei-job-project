import {
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import type { BoardCard, RecruitmentStatus } from "../../api/endpoints/board.api";
import { boardApi } from "../../api/endpoints/board.api";
import { boardKeys } from "../../api/queryKeys";
import { toast } from "sonner";
import { BOARD_COLUMN_LABELS } from "../../api/endpoints/board.api";

interface UseKanbanDragDropOptions {
  jobId: string;
  isReadOnly?: boolean;
}

/**
 * Custom hook for handling Kanban drag-and-drop with optimistic updates
 * Uses @dnd-kit/core for drag-and-drop functionality
 * Server is the source of truth for transition validity.
 * FE does optimistic update, then rolls back on error with server's error message.
 */
export function useKanbanDragDrop({ jobId, isReadOnly = false }: UseKanbanDragDropOptions) {
  const queryClient = useQueryClient();

  // Valid status transitions per backend RecruitmentTransitionPolicy (server is source of truth):
  // SUBMITTED → SCREENING, REJECTED
  // SCREENING → INTERVIEW, REJECTED
  // INTERVIEW → REJECTED (INTERVIEW → OFFER via UT-07 send-offer API)
  // OFFER → HIRED, REJECTED
  // HIRED, REJECTED, WITHDRAWN are terminal states (no outgoing transitions)

  const transitionMutation = useMutation({
    mutationFn: ({ applicationId, toStatus, reason }: { applicationId: string; toStatus: RecruitmentStatus; reason?: string }) =>
      boardApi.transitionStatus(applicationId, { toStatus, reason }),
    onMutate: async ({ applicationId, toStatus }: { applicationId: string; toStatus: RecruitmentStatus }) => {
      // Cancel any outgoing refetches to avoid overwriting optimistic update
      await queryClient.cancelQueries({ queryKey: boardKeys.detail(jobId) });

      // Snapshot the previous value
      const previousBoard = queryClient.getQueryData(boardKeys.detail(jobId));

      // Optimistically update the board
      queryClient.setQueryData(boardKeys.detail(jobId), (old: any) => {
        if (!old?.data) return old;

        const newColumns = old.data.columns.map((column: any) => {
          const itemIndex = column.items.findIndex((item: BoardCard) => item.applicationId === applicationId);
          if (itemIndex === -1) return column;

          // Remove item from current column
          const updatedItems = column.items.filter((_: any, i: number) => i !== itemIndex);

          return {
            ...column,
            count: updatedItems.length,
            items: updatedItems,
          };
        });

        // Add item to target column
        const targetColumnIndex = newColumns.findIndex((c: any) => c.status === toStatus);
        if (targetColumnIndex !== -1) {
          const movedItem = old.data.columns
            .flatMap((c: any) => c.items)
            .find((item: BoardCard) => item.applicationId === applicationId);

          if (movedItem) {
            newColumns[targetColumnIndex] = {
              ...newColumns[targetColumnIndex],
              count: newColumns[targetColumnIndex].count + 1,
              items: [...newColumns[targetColumnIndex].items, { ...movedItem, status: toStatus }],
            };
          }
        }

        return { ...old, data: { ...old.data, columns: newColumns } };
      });

      return { previousBoard };
    },
    onError: (_error: unknown, variables: { applicationId: string; toStatus: RecruitmentStatus }, context: { previousBoard: any } | undefined) => {
      // Rollback to previous state on error
      if (context?.previousBoard) {
        queryClient.setQueryData(boardKeys.detail(jobId), context.previousBoard);
      }
      // Use server's error message if available, fallback to generic
      const errorMessage = _error && typeof _error === 'object' && 'response' in _error
        && _error.response && typeof _error.response === 'object' && 'data' in _error.response
        && _error.response.data && typeof _error.response.data === 'object' && 'message' in _error.response.data
          ? String(_error.response.data.message)
          : `Không thể chuyển sang "${BOARD_COLUMN_LABELS[variables.toStatus] || variables.toStatus}"`;
      toast.error(errorMessage);
    },
    onSettled: () => {
      // Always refetch to ensure consistency with server
      queryClient.invalidateQueries({ queryKey: boardKeys.detail(jobId) });
    },
  });

  const handleDragEnd = (
    applicationId: string,
    sourceStatus: RecruitmentStatus,
    destinationStatus: RecruitmentStatus
  ) => {
    if (isReadOnly) return;
    if (sourceStatus === destinationStatus) return;

    // Optional: Quick FE check for UX (server is final authority)
    // Skip known invalid transitions to avoid unnecessary API call
    const isTerminalSource = sourceStatus === "HIRED" || sourceStatus === "WITHDRAWN";
    if (isTerminalSource && destinationStatus !== "REJECTED") {
      toast.error(`Không thể chuyển từ "${BOARD_COLUMN_LABELS[sourceStatus]}" - trạng thái kết thúc`);
      return;
    }

    // Trigger the optimistic mutation - server validates transition
    transitionMutation.mutate({
      applicationId,
      toStatus: destinationStatus,
      // reason: could add dialog for REJECTED to capture reason
    });
  };

  return {
    transitionMutation,
    handleDragEnd,
    isTransitioning: transitionMutation.isPending,
    transitionError: transitionMutation.error,
  };
}