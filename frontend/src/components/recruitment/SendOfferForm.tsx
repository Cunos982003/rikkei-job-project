import React, { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Send } from "lucide-react";
import { toast } from "sonner";
import { offersApi, type SendOfferPayload } from "@/api/endpoints/offers.api";
import { boardKeys } from "@/api/queryKeys";
import { Button } from "@/components/common/Button";
import { Input } from "@/components/common/Input";
import { toLocalDateTimeInput } from "@/features/hr-interviews/interviewCalendarUtils";
import { localizeErrorMessage } from "@/utils/viErrorMessages";
import { shouldToastInCatch } from "@/utils/jobSafety";

interface SendOfferFormProps {
  applicationId: string;
  jobId?: string;
  disabled?: boolean;
  onCancel?: () => void;
  onSuccess?: () => void;
}

export function SendOfferForm({
  applicationId,
  jobId,
  disabled = false,
  onCancel,
  onSuccess,
}: SendOfferFormProps) {
  const queryClient = useQueryClient();
  const [minDateTime] = useState(() => toLocalDateTimeInput());
  const [offerPosition, setOfferPosition] = useState("");
  const [offerSalary, setOfferSalary] = useState("");
  const [offerStartDate, setOfferStartDate] = useState("");
  const [offerWorkLocation, setOfferWorkLocation] = useState("");
  const [offerDeadline, setOfferDeadline] = useState("");
  const [offerNote, setOfferNote] = useState("");

  const sendOfferMutation = useMutation({
    mutationFn: (payload: SendOfferPayload) => offersApi.sendOffer(applicationId, payload),
    onSuccess: () => {
      toast.success("Gửi thư mời nhận việc (Offer) tới ứng viên thành công!");
      setOfferPosition("");
      setOfferSalary("");
      setOfferStartDate("");
      setOfferWorkLocation("");
      setOfferDeadline("");
      setOfferNote("");
      void queryClient.invalidateQueries({ queryKey: ["recruitment", applicationId] });
      void queryClient.invalidateQueries({ queryKey: ["recruitment", "rounds", applicationId] });
      void queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
      if (jobId) {
        void queryClient.invalidateQueries({ queryKey: boardKeys.detail(jobId) });
      }
      onSuccess?.();
    },
    onError: (err: unknown) => {
      if (!shouldToastInCatch(err)) return;
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      const rawMessage = e?.response?.data?.message || e?.message;
      toast.error(
        rawMessage
          ? localizeErrorMessage(rawMessage)
          : "Không thể gửi Offer (kiểm tra vòng phỏng vấn cuối phải PASS)"
      );
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (disabled) return;
    const salaryNum = Number(offerSalary);
    if (
      !offerPosition.trim() ||
      !offerWorkLocation.trim() ||
      !offerStartDate ||
      !offerDeadline ||
      Number.isNaN(salaryNum) ||
      salaryNum <= 0
    ) {
      toast.error("Vui lòng nhập đầy đủ vị trí, mức lương (> 0), ngày bắt đầu, địa điểm và hạn trả lời.");
      return;
    }
    const deadlineDate = new Date(offerDeadline);
    if (Number.isNaN(deadlineDate.getTime()) || deadlineDate.getTime() <= Date.now()) {
      toast.error("Hạn trả lời offer phải hợp lệ và ở trong tương lai.");
      return;
    }
    sendOfferMutation.mutate({
      position: offerPosition.trim(),
      salary: salaryNum,
      startDate: offerStartDate,
      workLocation: offerWorkLocation.trim(),
      responseDeadline: deadlineDate.toISOString(),
      note: offerNote.trim() || undefined,
    });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div className="grid sm:grid-cols-2 gap-4">
        <Input
          label="Vị trí tuyển dụng"
          placeholder="Ví dụ: Java Backend Developer (Junior)"
          value={offerPosition}
          onChange={(e) => setOfferPosition(e.target.value)}
          disabled={disabled || sendOfferMutation.isPending}
          required
        />
        <Input
          label="Mức lương đề nghị (VND)"
          type="number"
          min={1}
          placeholder="18000000"
          value={offerSalary}
          onChange={(e) => setOfferSalary(e.target.value)}
          disabled={disabled || sendOfferMutation.isPending}
          required
        />
        <Input
          label="Ngày bắt đầu làm việc"
          type="date"
          value={offerStartDate}
          onChange={(e) => setOfferStartDate(e.target.value)}
          disabled={disabled || sendOfferMutation.isPending}
          required
        />
        <Input
          label="Hạn ứng viên trả lời"
          type="datetime-local"
          min={minDateTime}
          value={offerDeadline}
          onChange={(e) => setOfferDeadline(e.target.value)}
          disabled={disabled || sendOfferMutation.isPending}
          required
        />
      </div>

      <Input
        label="Địa điểm làm việc"
        placeholder="Ví dụ: Tầng 21, Tòa nhà Handico, Nam Từ Liêm, Hà Nội"
        value={offerWorkLocation}
        onChange={(e) => setOfferWorkLocation(e.target.value)}
        disabled={disabled || sendOfferMutation.isPending}
        required
      />

      <div className="space-y-1.5">
        <label htmlFor="send-offer-note" className="block text-sm font-medium text-foreground">
          Ghi chú / Phúc lợi kèm theo
        </label>
        <textarea
          id="send-offer-note"
          rows={3}
          value={offerNote}
          onChange={(e) => setOfferNote(e.target.value)}
          disabled={disabled || sendOfferMutation.isPending}
          placeholder="Mô tả ngắn về gói đãi ngộ, thời gian thử việc hoặc lời nhắn chào mừng..."
          className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground placeholder:text-muted outline-none focus:border-primary focus:ring-2 focus:ring-primary/20 disabled:opacity-50 disabled:cursor-not-allowed"
        />
      </div>

      <div className="flex justify-end gap-2">
        {onCancel && (
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={onCancel}
            disabled={sendOfferMutation.isPending}
          >
            Hủy
          </Button>
        )}
        <Button
          type="submit"
          variant="primary"
          size="sm"
          leftIcon={<Send className="h-4 w-4" />}
          isLoading={sendOfferMutation.isPending}
          disabled={disabled}
        >
          Gửi thư mời nhận việc (Offer)
        </Button>
      </div>
    </form>
  );
}
