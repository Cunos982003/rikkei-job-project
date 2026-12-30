import {
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import type { BoardCard, RecruitmentStatus } from "../../api/endpoints/board.api";
import { boardApi } from "../../api/endpoints/board.api";
import { boardKeys } from "../../api/queryKeys";
import { toast } from "sonner";
import { BOARD_COLUMN_LABELS } from "../../api/endpoints/board.api";
import { localizeErrorMessage } from "../../utils/viErrorMessages";
import { shouldToastInCatch } from "../../utils/jobSafety";

interface UseKanbanDragDropOptions {
  jobId: string;
  isReadOnly?: boolean;
  onRequestSendOffer?: (card: BoardCard) => void;
}

const ALLOWED_DRAG_TRANSITIONS: Record<RecruitmentStatus, ReadonlySet<RecruitmentStatus>> = {
  SUBMITTED: new Set(["SCREENING", "REJECTED"]),
  SCREENING: new Set(["INTERVIEW", "REJECTED"]),
  INTERVIEW: new Set(["REJECTED"]),
  OFFER: new Set(["HIRED", "REJECTED"]),
  HIRED: new Set(),
  REJECTED: new Set(),
  WITHDRAWN: new Set(),
};

/**
 * Custom hook for handling Kanban drag-and-drop with optimistic updates
 * Uses @dnd-kit/core for drag-and-drop functionality
 * Server is the source of truth for transition validity.
 * FE validates known workflow edges before optimistic update and rolls back on error.
 */
export function useKanbanDragDrop({ jobId, isReadOnly = false, onRequestSendOffer }: UseKanbanDragDropOptions) {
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
      if (!shouldToastInCatch(_error)) {
        return;
      }
      // Use server's error message if available (translated to Vietnamese), fallback to generic
      const rawMessage = _error && typeof _error === 'object' && 'response' in _error
        && _error.response && typeof _error.response === 'object' && 'data' in _error.response
        && _error.response.data && typeof _error.response.data === 'object' && 'message' in _error.response.data
          ? String(_error.response.data.message)
          : undefined;
      const errorMessage = rawMessage
        ? localizeErrorMessage(rawMessage)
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
    destinationStatus: RecruitmentStatus,
    card?: BoardCard
  ) => {
    if (isReadOnly) return;
    if (sourceStatus === destinationStatus) return;

    // INTERVIEW -> OFFER phải đi qua luồng gửi thư mời nhận việc (Offer) sau khi các vòng phỏng vấn đạt
    if (sourceStatus === "INTERVIEW" && destinationStatus === "OFFER") {
      if (card && onRequestSendOffer) {
        onRequestSendOffer(card);
        return;
      }
      toast.info(
        'Để chuyển từ "Phỏng vấn" sang "Đề nghị (Offer)", vui lòng mở chi tiết ứng viên và dùng chức năng Gửi thư mời nhận việc.'
      );
      return;
    }

    const allowedTargets = ALLOWED_DRAG_TRANSITIONS[sourceStatus];
    if (allowedTargets && !allowedTargets.has(destinationStatus)) {
      const sourceLabel = BOARD_COLUMN_LABELS[sourceStatus] || sourceStatus;
      const destLabel = BOARD_COLUMN_LABELS[destinationStatus] || destinationStatus;
      if (sourceStatus === "HIRED" || sourceStatus === "REJECTED" || sourceStatus === "WITHDRAWN") {
        toast.error(`Không thể chuyển từ "${sourceLabel}" — đây là trạng thái kết thúc`);
      } else {
        toast.error(`Không thể chuyển trực tiếp từ "${sourceLabel}" sang "${destLabel}" theo quy trình hiện tại`);
      }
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