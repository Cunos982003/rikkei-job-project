import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, ClipboardCheck, Edit3, History, Loader2, Lock } from "lucide-react";
import { toast } from "sonner";
import {
  recruitmentApi,
  type InterviewRoundResult,
  type InterviewRoundSummary,
} from "@/api/endpoints/recruitment.api";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { getRoundScoreMeta } from "./roundScoreUtils";
import { shouldToastInCatch } from "@/utils/jobSafety";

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
  const scoreMeta = getRoundScoreMeta({
    result: round?.result,
    score: round?.score,
    scoreEditCount: round?.scoreEditCount,
    maxScoreEdits: round?.maxScoreEdits,
    scoreLocked: round?.scoreLocked,
    recruitmentStatus: detailRes?.data?.recruitment?.status,
  });

  const modalTitle = scoreMeta.isLocked
    ? `Kết quả Vòng ${roundNo}: ${roundName}`
    : scoreMeta.isScored
    ? `Sửa điểm Vòng ${roundNo}: ${roundName}`
    : `Chấm điểm Vòng ${roundNo}: ${roundName}`;

  return (
    <Modal isOpen={isOpen} onClose={onClose} title={modalTitle} size="md">
      <div className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border bg-slate-50 px-3.5 py-2.5 text-xs text-slate-700">
          <div>
            <span className="font-medium">Ứng viên:</span>{" "}
            {detailRes?.data?.candidateEmail || candidateEmail || "Ứng viên"}
          </div>
          {scoreMeta.isScored && (
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-100 px-2 py-0.5 text-[11px] font-semibold text-emerald-800">
                <CheckCircle2 className="h-3 w-3" /> Đã chấm điểm
              </span>
              <span
                className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-semibold ${
                  scoreMeta.isLocked
                    ? "bg-rose-100 text-rose-800"
                    : "bg-amber-100 text-amber-800"
                }`}
              >
                {scoreMeta.isLocked && <Lock className="h-3 w-3" />}
                Đã sửa {scoreMeta.editCount}/{scoreMeta.maxEdits} lần
              </span>
            </div>
          )}
        </div>

        {scoreMeta.isLocked && (
          <div className="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs text-rose-800">
            {scoreMeta.leftInterviewStage
              ? "Đơn ứng tuyển đã chuyển khỏi bước Phỏng vấn nên điểm số đã được khóa."
              : `Vòng phỏng vấn này đã sử dụng hết ${scoreMeta.maxEdits}/${scoreMeta.maxEdits} lần sửa điểm và đã bị khóa.`}
          </div>
        )}

        {isLoading ? (
          <div className="flex items-center justify-center py-8 text-xs text-muted">
            <Loader2 className="mr-2 h-4 w-4 animate-spin" />
            Đang tải thông tin vòng phỏng vấn...
          </div>
        ) : (
          <RoundEvaluationForm
            key={`${roundId}-${round?.result ?? "init"}-${round?.score ?? ""}-${scoreMeta.editCount}`}
            recruitmentId={recruitmentId}
            roundId={roundId}
            initialRound={round}
            isEditingScored={scoreMeta.isScored}
            isLocked={scoreMeta.isLocked}
            onClose={onClose}
          />
        )}

        {round?.scoreEditHistory && round.scoreEditHistory.length > 0 && (
          <div className="rounded-xl border border-border bg-slate-50/70 p-3 space-y-2">
            <div className="flex items-center gap-1.5 text-xs font-semibold text-foreground">
              <History className="h-3.5 w-3.5 text-primary" />
              Lịch sử sửa điểm ({round.scoreEditHistory.length})
            </div>
            <div className="space-y-2 max-h-40 overflow-y-auto pr-1">
              {round.scoreEditHistory.map((item) => (
                <div
                  key={item.id}
                  className="rounded-lg border border-border-subtle bg-white px-2.5 py-2 text-[11px] space-y-0.5"
                >
                  <div className="flex items-center justify-between gap-2 font-medium text-foreground">
                    <span>
                      {item.previousResult}
                      {item.previousScore !== null ? ` (${item.previousScore}/100)` : ""} →{" "}
                      {item.newResult}
                      {item.newScore !== null ? ` (${item.newScore}/100)` : ""}
                    </span>
                    <span className="text-muted">
                      {new Date(item.createdAt).toLocaleString("vi-VN")}
                    </span>
                  </div>
                  <p className="text-slate-700">Lý do: {item.editReason}</p>
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
}

function RoundEvaluationForm({
  recruitmentId,
  roundId,
  initialRound,
  isEditingScored,
  isLocked,
  onClose,
}: {
  recruitmentId: string;
  roundId: string;
  initialRound?: InterviewRoundSummary;
  isEditingScored: boolean;
  isLocked: boolean;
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
  const [editReason, setEditReason] = useState("");

  const mutation = useMutation({
    mutationFn: () => {
      const parsedScore = score.trim() === "" ? null : Number(score);
      if (parsedScore !== null && (Number.isNaN(parsedScore) || parsedScore < 0 || parsedScore > 100)) {
        throw new Error("Điểm phải nằm trong khoảng 0 đến 100");
      }
      if (isEditingScored && !editReason.trim()) {
        throw new Error("Vui lòng nhập lý do khi sửa điểm");
      }
      return recruitmentApi.updateRound(recruitmentId, roundId, {
        result,
        score: parsedScore,
        note: note.trim() || undefined,
        editReason: isEditingScored ? editReason.trim() : undefined,
      });
    },
    onSuccess: () => {
      toast.success(
        isEditingScored
          ? "Đã cập nhật điểm phỏng vấn kèm lý do chỉnh sửa"
          : "Đã lưu kết quả chấm điểm phỏng vấn"
      );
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
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
  });

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        if (isLocked) return;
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
          disabled={isLocked}
          onChange={(e) => setResult(e.target.value as InterviewRoundResult)}
          className="w-full rounded-xl border border-border bg-white px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none disabled:bg-slate-100 disabled:text-slate-500"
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
          disabled={isLocked}
          value={score}
          onChange={(e) => setScore(e.target.value)}
          placeholder="Ví dụ: 85"
          className="w-full rounded-xl border border-border bg-white px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none disabled:bg-slate-100 disabled:text-slate-500"
        />
      </div>

      <div>
        <label className="mb-1 block text-xs font-semibold text-foreground">
          Nhận xét / Ghi chú
        </label>
        <textarea
          rows={3}
          disabled={isLocked}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Nhận xét năng lực chuyên môn, thái độ..."
          className="w-full rounded-xl border border-border bg-white px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none disabled:bg-slate-100 disabled:text-slate-500"
        />
      </div>

      {isEditingScored && !isLocked && (
        <div>
          <label className="mb-1 block text-xs font-semibold text-foreground">
            Lý do sửa điểm <span className="text-rose-500">*</span>
          </label>
          <textarea
            rows={2}
            required
            value={editReason}
            onChange={(e) => setEditReason(e.target.value)}
            placeholder="Nêu rõ lý do điều chỉnh điểm/kết quả (bắt buộc)..."
            className="w-full rounded-xl border border-amber-300 bg-amber-50/30 px-3 py-2 text-sm text-foreground focus:border-primary focus:outline-none"
          />
        </div>
      )}

      <div className="flex justify-end gap-2 pt-2">
        <Button type="button" variant="outline" onClick={onClose}>
          {isLocked ? "Đóng" : "Hủy"}
        </Button>
        {!isLocked && (
          <Button
            type="submit"
            isLoading={mutation.isPending}
            leftIcon={
              isEditingScored ? (
                <Edit3 className="h-4 w-4" />
              ) : (
                <ClipboardCheck className="h-4 w-4" />
              )
            }
          >
            {isEditingScored ? "Xác nhận sửa điểm" : "Lưu chấm điểm"}
          </Button>
        )}
      </div>
    </form>
  );
}
