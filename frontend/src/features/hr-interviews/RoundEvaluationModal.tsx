import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, ClipboardCheck, Loader2 } from "lucide-react";
import { toast } from "sonner";
import {
  recruitmentApi,
  type InterviewRoundResult,
  type InterviewRoundSummary,
} from "@/api/endpoints/recruitment.api";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";

interface RoundEvaluationModalProps {
  isOpen: boolean;
  onClose: () => void;
  recruitmentId: string;
  roundId: string;
  roundNo: number;
  roundName: string;
  candidateEmail?: string | null;
}

export function RoundEvaluationModal({
  isOpen,
  onClose,
  recruitmentId,
  roundId,
  roundNo,
  roundName,
  candidateEmail,
}: RoundEvaluationModalProps) {
  const { data: detailRes, isLoading } = useQuery({
    queryKey: ["recruitment", recruitmentId],
    queryFn: () => recruitmentApi.getReviewDetails(recruitmentId),
    enabled: isOpen && Boolean(recruitmentId),
  });

  const round = detailRes?.data?.rounds?.find((r) => r.id === roundId);

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={`Chấm điểm Vòng ${roundNo}: ${roundName}`}
      size="md"
    >
      <div className="space-y-4">
        <div className="rounded-xl border border-border bg-slate-50 px-3.5 py-2.5 text-xs text-slate-700">
          <span className="font-medium">Ứng viên:</span>{" "}
          {detailRes?.data?.candidateEmail || candidateEmail || "Ứng viên"}
          {round && round.result !== "PENDING" && (
            <span className="ml-2 inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2 py-0.5 text-[11px] font-semibold text-emerald-800">
              <CheckCircle2 className="h-3 w-3" /> Đã chấm điểm
            </span>
          )}
        </div>

        {isLoading ? (
          <div className="flex items-center justify-center py-8 text-xs text-muted">
            <Loader2 className="mr-2 h-4 w-4 animate-spin" />
            Đang tải thông tin vòng phỏng vấn...
          </div>
        ) : (
          <RoundEvaluationForm
            key={`${roundId}-${round?.result ?? "init"}-${round?.score ?? ""}`}
            recruitmentId={recruitmentId}
            roundId={roundId}
            initialRound={round}
            onClose={onClose}
          />
        )}
      </div>
    </Modal>
  );
}

function RoundEvaluationForm({
  recruitmentId,
  roundId,
  initialRound,
  onClose,
}: {
  recruitmentId: string;
  roundId: string;
  initialRound?: InterviewRoundSummary;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const [result, setResult] = useState<InterviewRoundResult>(() =>
    initialRound && initialRound.result !== "PENDING" ? initialRound.result : "PASS"
  );
  const [score, setScore] = useState(() =>
    initialRound?.score !== null && initialRound?.score !== undefined
      ? String(initialRound.score)
      : ""
  );
  const [note, setNote] = useState(() => initialRound?.note ?? "");

  const mutation = useMutation({
    mutationFn: () => {
      const parsedScore = score.trim() === "" ? null : Number(score);
      if (parsedScore !== null && (Number.isNaN(parsedScore) || parsedScore < 0 || parsedScore > 100)) {
        throw new Error("Điểm phải nằm trong khoảng 0 đến 100");
      }
      return recruitmentApi.updateRound(recruitmentId, roundId, {
        result,
        score: parsedScore,
        note: note.trim() || undefined,
      });
    },
    onSuccess: () => {
      toast.success("Đã lưu kết quả chấm điểm phỏng vấn");
      void queryClient.invalidateQueries({ queryKey: ["recruitment", recruitmentId] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
      void queryClient.invalidateQueries({ queryKey: ["company-interviews"] });
      void queryClient.invalidateQueries({ queryKey: ["company-interview-invitations"] });
      onClose();
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err as { message?: string })?.message ||
        "Không thể lưu kết quả chấm điểm";
      toast.error(msg);
    },
  });

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        mutation.mutate();
      }}
      className="space-y-3.5"
    >
      <div>
        <label className="mb-1 block text-xs font-semibold text-foreground">
          Kết quả vòng phỏng vấn
        </label>
        <select
          value={result}
          onChange={(e) => setResult(e.target.value as InterviewRoundResult)}
          className="w-full rounded-xl border border-border bg-white px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none"
        >
          <option value="PASS">Đạt (PASS)</option>
          <option value="FAIL">Không đạt (FAIL)</option>
          <option value="PENDING">Chờ đánh giá (PENDING)</option>
        </select>
      </div>

      <div>
        <label className="mb-1 block text-xs font-semibold text-foreground">
          Điểm phỏng vấn (0 - 100)
        </label>
        <input
          type="number"
          min={0}
          max={100}
          value={score}
          onChange={(e) => setScore(e.target.value)}
          placeholder="Ví dụ: 85"
          className="w-full rounded-xl border border-border bg-white px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none"
        />
      </div>

      <div>
        <label className="mb-1 block text-xs font-semibold text-foreground">
          Nhận xét / Ghi chú
        </label>
        <textarea
          rows={3}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Nhận xét năng lực chuyên môn, thái độ..."
          className="w-full rounded-xl border border-border bg-white px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none"
        />
      </div>

      <div className="flex justify-end gap-2 pt-2">
        <Button type="button" variant="outline" onClick={onClose}>
          Hủy
        </Button>
        <Button
          type="submit"
          isLoading={mutation.isPending}
          leftIcon={<ClipboardCheck className="h-4 w-4" />}
        >
          Lưu chấm điểm
        </Button>
      </div>
    </form>
  );
}
