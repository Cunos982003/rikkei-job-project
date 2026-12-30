import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import {
  ArrowRight,
  Bell,
  Building2,
  Calendar,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Copy,
  Edit3,
  ExternalLink,
  Film,
  Lock,
  Mail,
  RotateCcw,
  UserCheck,
  Users,
  Video,
} from "lucide-react";
import { toast } from "sonner";
import type { CompanyInterviewItem, InterviewScheduleStatus } from "@/api/endpoints/interviews.api";
import type { JobListItem } from "@/api/endpoints/hrJobs.api";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { MeetRoomLink } from "@/features/interview-room/MeetRoomLink";
import { buildShareableMeetUrl } from "@/features/interview-room/meetLinkUtils";
import { InterviewRecordingPlayerModal } from "./InterviewRecordingPlayerModal";
import { RoundEvaluationModal } from "./RoundEvaluationModal";
import { getRoundScoreMeta, formatScoreLockLabel } from "./roundScoreUtils";
import { retryInterviewRecordingMerge } from "./recordingRetryUtils";
import { formatTime } from "./interviewCalendarUtils";
import { shouldToastInCatch } from "@/utils/jobSafety";

const SCHEDULE_STATUS_META: Record<
  InterviewScheduleStatus,
  { label: string; variant: "primary" | "verified" | "danger" }
> = {
  SCHEDULED: { label: "Đã lên lịch", variant: "primary" },
  DONE: { label: "Đã hoàn thành", variant: "verified" },
  CANCELLED: { label: "Đã hủy", variant: "danger" },
};

interface InterviewDetailModalProps {
  item: CompanyInterviewItem | null;
  companyName?: string;
  job?: JobListItem;
  isJobClosed?: boolean;
  allSchedules?: CompanyInterviewItem[];
  jobsById?: Map<string, JobListItem>;
  onClose: () => void;
  onOpenApplication: (recruitmentId: string) => void;
}

export function InterviewDetailModal({
  item,
  companyName,
  job,
  isJobClosed,
  allSchedules = [],
  jobsById,
  onClose,
  onOpenApplication,
}: InterviewDetailModalProps) {
  const queryClient = useQueryClient();
  const [showEvaluationModal, setShowEvaluationModal] = useState(false);
  const [playingRecording, setPlayingRecording] = useState(false);

  const retryMergeMutation = useMutation({
    mutationFn: (scheduleId: string) => retryInterviewRecordingMerge(scheduleId),
    onSuccess: (outcome) => {
      if (outcome.status === "no_segments") {
        toast.warning(
          "Không còn đoạn video gốc trên máy chủ hoặc trình duyệt cho buổi phỏng vấn này nên không thể ghép lại."
        );
        return;
      }
      toast.success("Đã gửi yêu cầu ghép lại video phỏng vấn");
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        "Không thể ghép lại video phỏng vấn";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
  });

  if (!item) return null;

  const closedJob = Boolean(isJobClosed || (item.jobStatus ?? job?.status) === "CLOSED");
  const scoreMeta = getRoundScoreMeta({
    result: item.roundResult,
    score: item.roundScore,
    scoreEditCount: item.roundScoreEditCount,
    maxScoreEdits: item.maxRoundScoreEdits,
    scoreLocked: item.roundScoreLocked,
    recruitmentStatus: item.recruitmentStatus,
  });
  const itemStartMs = new Date(item.startAt).getTime();
  const itemEndMs = new Date(item.endAt).getTime();
  const sameSlotSchedules = allSchedules.filter(
    (other) =>
      other.status !== "CANCELLED" &&
      new Date(other.startAt).getTime() < itemEndMs &&
      new Date(other.endAt).getTime() > itemStartMs
  );

  const statusMeta = SCHEDULE_STATUS_META[item.status] || {
    label: item.status,
    variant: "primary" as const,
  };
  const startDate = new Date(item.startAt);
  const dateLabel = startDate.toLocaleDateString("vi-VN", {
    weekday: "long",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });

  const shareableMeetUrl = buildShareableMeetUrl(item.meetUrl, item.scheduleId);

  const handleCopyMeet = async () => {
    if (!shareableMeetUrl || shareableMeetUrl === "#") return;
    try {
      await navigator.clipboard.writeText(shareableMeetUrl);
      toast.success("Đã sao chép liên kết phòng họp");
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể sao chép liên kết, vui lòng copy thủ công");
      }
    }
  };

  return (
    <Modal
      isOpen={Boolean(item)}
      onClose={onClose}
      title={`Chi tiết buổi phỏng vấn — Vòng ${item.roundNo}`}
      description={job?.title || `Đơn ứng tuyển #${item.recruitmentId.substring(0, 8)}`}
      size="md"
      footer={
        <>
          <Button variant="outline" size="sm" onClick={onClose}>
            Đóng
          </Button>
          <Button
            variant="primary"
            size="sm"
            rightIcon={<ArrowRight className="h-3.5 w-3.5" />}
            onClick={() => onOpenApplication(item.recruitmentId)}
          >
            Xem hồ sơ & Chấm kết quả
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <div className="flex flex-wrap items-center gap-2">
          <Badge variant={statusMeta.variant} size="sm">
            {statusMeta.label}
          </Badge>
          <Badge variant="outline" size="sm">
            Vòng {item.roundNo}: {item.roundName}
          </Badge>
        </div>

        <div className="rounded-xl border border-border bg-slate-50/70 p-3.5 space-y-2.5 text-xs">
          {companyName && (
            <div className="flex items-center gap-2 text-foreground font-semibold">
              <Building2 className="h-4 w-4 text-primary shrink-0" />
              <span>{companyName}</span>
            </div>
          )}

          <div className="flex items-center gap-2 text-foreground">
            <Calendar className="h-4 w-4 text-primary shrink-0" />
            <span className="capitalize font-medium">{dateLabel}</span>
          </div>

          <div className="flex items-center gap-2 text-foreground">
            <Clock className="h-4 w-4 text-primary shrink-0" />
            <span className="font-semibold tabular-nums">
              {formatTime(item.startAt)} - {formatTime(item.endAt)}
            </span>
          </div>

          <div className="flex items-center gap-2 text-foreground">
            <Mail className="h-4 w-4 text-muted shrink-0" />
            <span>
              Ứng viên: <strong>{item.candidateEmail || "Chưa cập nhật"}</strong>
            </span>
          </div>

          <div className="flex items-center gap-2 text-foreground">
            <UserCheck className="h-4 w-4 text-muted shrink-0" />
            <span>
              Người phỏng vấn: <strong>{item.interviewerEmail || "Chưa chỉ định"}</strong>
            </span>
          </div>
        </div>

        {(item.reminded24hAt || item.reminded1hAt) && (
          <div className="flex flex-wrap gap-2">
            {item.reminded24hAt && (
              <span className="inline-flex items-center gap-1 text-[11px] px-2.5 py-1 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200">
                <Bell className="h-3 w-3" /> Đã gửi nhắc lịch trước 24h
              </span>
            )}
            {item.reminded1hAt && (
              <span className="inline-flex items-center gap-1 text-[11px] px-2.5 py-1 rounded-full bg-amber-50 text-amber-700 border border-amber-200">
                <Bell className="h-3 w-3" /> Đã gửi nhắc lịch trước 1h
              </span>
            )}
          </div>
        )}

        {item.meetUrl && (
          <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3.5 space-y-2.5">
            <div className="text-xs font-semibold text-blue-900 flex items-center gap-1.5">
              <Video className="h-4 w-4 text-blue-600" />
              Phòng họp trực tuyến Rikkei Meet
            </div>
            <div className="flex items-center gap-2">
              <code className="flex-1 text-[11px] bg-white px-2.5 py-1.5 rounded-lg border border-blue-200 text-slate-700 truncate">
                {shareableMeetUrl}
              </code>
              <Button
                size="sm"
                variant="outline"
                leftIcon={<Copy className="h-3.5 w-3.5" />}
                onClick={handleCopyMeet}
              >
                Sao chép
              </Button>
            </div>
            {item.status !== "CANCELLED" && (
              <div className="flex flex-wrap items-center justify-end gap-2">
                {scoreMeta.isScored && (
                  <Badge variant="verified" size="sm">
                    <CheckCircle2 className="h-3 w-3 mr-1" />
                    Đã chấm điểm ({item.roundResult}
                    {item.roundScore !== null && item.roundScore !== undefined
                      ? ` • ${item.roundScore}/100`
                      : ""}
                    )
                  </Badge>
                )}
                {!closedJob && !scoreMeta.isScored ? (
                  <Button
                    size="sm"
                    variant="primary"
                    leftIcon={<ClipboardCheck className="h-3.5 w-3.5" />}
                    onClick={() => setShowEvaluationModal(true)}
                  >
                    Chấm điểm
                  </Button>
                ) : !closedJob && scoreMeta.isLocked ? (
                  <Button
                    size="sm"
                    variant="outline"
                    disabled
                    leftIcon={<Lock className="h-3.5 w-3.5" />}
                    title={
                      scoreMeta.leftInterviewStage
                        ? "Đơn ứng tuyển đã chuyển khỏi bước Phỏng vấn nên kết quả được chốt cố định"
                        : "Đã hết lượt sửa điểm"
                    }
                  >
                    {formatScoreLockLabel(scoreMeta)}
                  </Button>
                ) : !closedJob && scoreMeta.isScored ? (
                  <Button
                    size="sm"
                    variant="outline"
                    leftIcon={<Edit3 className="h-3.5 w-3.5" />}
                    onClick={() => setShowEvaluationModal(true)}
                  >
                    Sửa điểm ({scoreMeta.editCount}/{scoreMeta.maxEdits})
                  </Button>
                ) : null}
                {!closedJob && item.recordingStatus === "FAILED" && (
                  <Button
                    size="sm"
                    variant="outline"
                    leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
                    isLoading={retryMergeMutation.isPending}
                    onClick={() => retryMergeMutation.mutate(item.scheduleId)}
                  >
                    Thử ghép lại video
                  </Button>
                )}
                {item.recordingStatus === "READY" && (
                  <Button
                    size="sm"
                    variant="outline"
                    leftIcon={<Film className="h-3.5 w-3.5" />}
                    onClick={() => setPlayingRecording(true)}
                  >
                    Xem lại video
                  </Button>
                )}
                {item.status === "SCHEDULED" && !closedJob && (
                  <MeetRoomLink
                    meetUrl={item.meetUrl}
                    scheduleId={item.scheduleId}
                    className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold transition-colors"
                  >
                    <Video className="h-3.5 w-3.5" />
                    Vào phòng phỏng vấn
                    <ExternalLink className="h-3 w-3" />
                  </MeetRoomLink>
                )}
              </div>
            )}
          </div>
        )}

        {sameSlotSchedules.length > 0 && (
          <div className="rounded-xl border border-border bg-white p-3.5 space-y-2.5">
            <div className="flex items-center justify-between gap-2">
              <div className="text-xs font-semibold text-foreground flex items-center gap-1.5">
                <Users className="h-4 w-4 text-primary" />
                Ứng viên trong khung giờ này ({sameSlotSchedules.length})
              </div>
            </div>
            <div className="divide-y divide-border-subtle rounded-lg border border-border-subtle overflow-hidden">
              {sameSlotSchedules.map((peer) => {
                const peerMeta = SCHEDULE_STATUS_META[peer.status] || {
                  label: peer.status,
                  variant: "primary" as const,
                };
                const peerJobTitle = jobsById?.get(peer.jobId)?.title;
                const isCurrent = peer.scheduleId === item.scheduleId;
                return (
                  <div
                    key={peer.scheduleId}
                    className={`flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-xs ${
                      isCurrent ? "bg-primary-light/25" : "bg-surface"
                    }`}
                  >
                    <div className="min-w-0 space-y-0.5">
                      <div className="flex items-center gap-1.5 font-medium text-foreground">
                        <span className="truncate">
                          {peer.candidateEmail || `Ứng viên #${peer.candidateId.substring(0, 8)}`}
                        </span>
                        <Badge variant={peerMeta.variant} size="sm">
                          {peerMeta.label}
                        </Badge>
                      </div>
                      <div className="text-[11px] text-muted truncate">
                        Vòng {peer.roundNo}: {peer.roundName}
                        {peerJobTitle ? ` • ${peerJobTitle}` : ""} • {formatTime(peer.startAt)} -{" "}
                        {formatTime(peer.endAt)}
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <button
                        type="button"
                        onClick={() => onOpenApplication(peer.recruitmentId)}
                        className="rounded-md border border-border px-2 py-1 text-[11px] font-medium text-foreground hover:bg-slate-100 cursor-pointer"
                      >
                        Hồ sơ
                      </button>
                      {peer.status === "SCHEDULED" && peer.meetUrl && (
                        <MeetRoomLink
                          meetUrl={peer.meetUrl}
                          scheduleId={peer.scheduleId}
                          className="inline-flex items-center gap-1 rounded-md bg-blue-600 px-2 py-1 text-[11px] font-semibold text-white hover:bg-blue-700"
                        >
                          <Video className="h-3 w-3" />
                          Phòng
                        </MeetRoomLink>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </div>

      <RoundEvaluationModal
        isOpen={showEvaluationModal}
        onClose={() => setShowEvaluationModal(false)}
        recruitmentId={item.recruitmentId}
        roundId={item.roundId}
        roundNo={item.roundNo}
        roundName={item.roundName}
        candidateEmail={item.candidateEmail}
      />

      <InterviewRecordingPlayerModal
        isOpen={playingRecording}
        item={item}
        jobTitle={job?.title}
        onClose={() => setPlayingRecording(false)}
      />
    </Modal>
  );
}
