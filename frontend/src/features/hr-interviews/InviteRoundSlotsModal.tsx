import { useMemo, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, CalendarPlus, RefreshCw } from "lucide-react";
import { toast } from "sonner";
import {
  interviewsApi,
  type CompanyInterviewInvitationItem,
} from "@/api/endpoints/interviews.api";
import type { JobListItem } from "@/api/endpoints/hrJobs.api";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { SlotDraftListEditor } from "./SlotDraftListEditor";
import { ResponseDeadlineSelector } from "./ResponseDeadlineSelector";
import {
  type ResponseDeadlineMode,
  type SlotDraft,
  createDefaultSlotDraft,
  resolveResponseDeadlineIso,
  toLocalDateTimeInput,
  validateAndBuildSlotInputs,
} from "./interviewCalendarUtils";
import { shouldToastInCatch } from "@/utils/jobSafety";

export type InviteSlotsActionMode = "ADD_SLOTS" | "RESCHEDULE";

interface InviteRoundSlotsModalProps {
  invitation: CompanyInterviewInvitationItem | null;
  mode: InviteSlotsActionMode;
  job?: JobListItem;
  onClose: () => void;
}

export function InviteRoundSlotsModal({
  invitation,
  mode,
  job,
  onClose,
}: InviteRoundSlotsModalProps) {
  const modalKey = invitation ? `${invitation.roundId}-${mode}` : "closed";

  return (
    <InviteRoundSlotsModalBody
      key={modalKey}
      invitation={invitation}
      mode={mode}
      job={job}
      onClose={onClose}
    />
  );
}

function InviteRoundSlotsModalBody({
  invitation,
  mode,
  job,
  onClose,
}: InviteRoundSlotsModalProps) {
  const queryClient = useQueryClient();
  const minDateTime = useMemo(() => toLocalDateTimeInput(), []);
  const [slotDrafts, setSlotDrafts] = useState<SlotDraft[]>(() => [
    createDefaultSlotDraft(24, 60),
  ]);
  const [deadlineMode, setDeadlineMode] = useState<ResponseDeadlineMode>("NONE");
  const [customDeadline, setCustomDeadline] = useState("");

  const mutation = useMutation({
    mutationFn: async () => {
      if (!invitation) return;
      const validation = validateAndBuildSlotInputs(slotDrafts);
      if (validation.error || !validation.slots) {
        throw new Error(validation.error || "Khung giờ đề xuất không hợp lệ");
      }
      const deadlineCheck = resolveResponseDeadlineIso(deadlineMode, customDeadline);
      if (deadlineCheck.error) {
        throw new Error(deadlineCheck.error);
      }

      if (mode === "RESCHEDULE") {
        await interviewsApi.reschedule(
          invitation.roundId,
          validation.slots,
          deadlineCheck.responseDeadline
        );
      } else {
        await interviewsApi.proposeSlots(
          invitation.roundId,
          validation.slots,
          deadlineCheck.responseDeadline
        );
      }
      return invitation.recruitmentId;
    },
    onSuccess: (recruitmentId) => {
      toast.success(
        mode === "RESCHEDULE"
          ? "Đã đổi lịch và gửi các khung giờ mới tới ứng viên!"
          : "Đã bổ sung thêm khung giờ đề xuất tới ứng viên!"
      );
      queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
      queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      if (recruitmentId) {
        queryClient.invalidateQueries({ queryKey: ["recruitment", recruitmentId] });
      }
      onClose();
    },
    onError: (err: any) => {
      if (shouldToastInCatch(err)) {
        toast.error(
        err?.response?.data?.message ||
          err?.message ||
          "Không thể cập nhật khung giờ phỏng vấn"
      );
      }
    },
  });

  if (!invitation) return null;

  const isReschedule = mode === "RESCHEDULE";
  const jobTitle =
    job?.title || `Đơn ứng tuyển #${invitation.recruitmentId.substring(0, 8)}`;

  return (
    <Modal
      isOpen={Boolean(invitation)}
      onClose={onClose}
      title={
        isReschedule
          ? "Đổi lịch & gửi khung giờ mới"
          : "Bổ sung khung giờ phỏng vấn"
      }
      description={`Vòng ${invitation.roundNo}: ${invitation.roundName} — ${jobTitle}`}
      size="lg"
      footer={
        <>
          <Button variant="outline" size="sm" onClick={onClose}>
            Hủy
          </Button>
          <Button
            variant="primary"
            size="sm"
            type="submit"
            form="invite-round-slots-form"
            isLoading={mutation.isPending}
            leftIcon={
              isReschedule ? (
                <RefreshCw className="h-3.5 w-3.5" />
              ) : (
                <CalendarPlus className="h-3.5 w-3.5" />
              )
            }
          >
            {isReschedule ? "Xác nhận đổi lịch" : "Gửi thêm khung giờ"}
          </Button>
        </>
      }
    >
      <form
        id="invite-round-slots-form"
        onSubmit={(e) => {
          e.preventDefault();
          mutation.mutate();
        }}
        className="space-y-4 text-xs"
      >
        <div className="rounded-xl border border-border bg-slate-50 p-3 space-y-1">
          <div className="font-semibold text-foreground">{jobTitle}</div>
          <div className="text-muted">
            Ứng viên: {invitation.candidateEmail || `#${invitation.candidateId.substring(0, 8)}`}
            {invitation.interviewerEmail
              ? ` • Người phỏng vấn: ${invitation.interviewerEmail}`
              : ""}
          </div>
        </div>

        {isReschedule && (
          <div className="flex items-start gap-2 rounded-xl border border-amber-500/35 bg-amber-500/10 p-3 text-amber-800 dark:text-amber-300">
            <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5 text-amber-600 dark:text-amber-400" />
            <p className="leading-relaxed">
              Thao tác đổi lịch sẽ hủy các khung giờ mở trước đó (và lịch Rikkei Meet hiện tại nếu ứng viên đã chốt) để gửi bộ khung giờ mới bên dưới.
            </p>
          </div>
        )}

        <div>
          <label className="block font-semibold text-foreground mb-1.5">
            Đề xuất khung giờ (1–5 khung, tối thiểu 30 phút)
            <span className="text-danger"> *</span>
          </label>
          <SlotDraftListEditor
            slotDrafts={slotDrafts}
            minDateTime={minDateTime}
            onChange={setSlotDrafts}
          />
        </div>

        <ResponseDeadlineSelector
          mode={deadlineMode}
          customValue={customDeadline}
          minDateTime={minDateTime}
          onModeChange={setDeadlineMode}
          onCustomValueChange={setCustomDeadline}
        />
      </form>
    </Modal>
  );
}
