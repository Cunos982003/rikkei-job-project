import { useCallback, useEffect, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import {
  AlertCircle,
  Calendar,
  Clock,
  Download,
  FileText,
  Film,
  Loader2,
  Mail,
  RefreshCw,
  UserCheck,
} from "lucide-react";
import { toast } from "sonner";
import {
  interviewsApi,
  type CompanyInterviewItem,
  type InterviewRecordingVersion,
} from "@/api/endpoints/interviews.api";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import {
  formatRecordingDuration,
  formatRecordingSize,
  formatTime,
} from "./interviewCalendarUtils";
import { saveBlobWithFilePicker } from "../interview-room/fileDownload";
import { shouldToastInCatch } from "@/utils/jobSafety";

const RESULT_BADGE: Record<
  string,
  { label: string; variant: "verified" | "danger" | "warning" }
> = {
  PASS: { label: "Đạt (PASS)", variant: "verified" },
  FAIL: { label: "Không đạt (FAIL)", variant: "danger" },
  PENDING: { label: "Chờ đánh giá", variant: "warning" },
};

interface StreamSessionState {
  scheduleId: string;
  streamToken: string;
  versions: InterviewRecordingVersion[];
}

interface InterviewRecordingPlayerModalProps {
  isOpen: boolean;
  item: CompanyInterviewItem | null;
  jobTitle?: string;
  onClose: () => void;
}

export function InterviewRecordingPlayerModal({
  isOpen,
  item,
  jobTitle,
  onClose,
}: InterviewRecordingPlayerModalProps) {
  const queryClient = useQueryClient();
  const [streamState, setStreamState] = useState<StreamSessionState | null>(null);
  const [selectedVersionId, setSelectedVersionId] = useState<string | null>(null);
  const [errorState, setErrorState] = useState<{
    scheduleId: string;
    message: string;
  } | null>(null);
  const [retryToken, setRetryToken] = useState(0);
  const [downloading, setDownloading] = useState(false);
  const [polledState, setPolledState] = useState<{
    scheduleId: string;
    status: CompanyInterviewItem["recordingStatus"];
    durationSeconds?: number | null;
    sizeBytes?: number | null;
  } | null>(null);

  const effectiveRecordingStatus =
    polledState && item && polledState.scheduleId === item.scheduleId
      ? polledState.status
      : item?.recordingStatus;
  const effectiveDurationSeconds =
    polledState && item && polledState.scheduleId === item.scheduleId && polledState.durationSeconds !== undefined
      ? polledState.durationSeconds
      : item?.recordingDurationSeconds;
  const effectiveSizeBytes =
    polledState && item && polledState.scheduleId === item.scheduleId && polledState.sizeBytes !== undefined
      ? polledState.sizeBytes
      : item?.recordingSizeBytes;

  useEffect(() => {
    if (!isOpen || !item) return;
    if (effectiveRecordingStatus !== "PROCESSING" && effectiveRecordingStatus !== "RECORDING") {
      return;
    }
    let cancelled = false;
    const scheduleId = item.scheduleId;
    const poll = async () => {
      try {
        const res = await interviewsApi.getRecordingStatus(scheduleId);
        if (cancelled) return;
        const next = res.data;
        if (next.recordingStatus !== effectiveRecordingStatus) {
          setPolledState({
            scheduleId,
            status: next.recordingStatus,
            durationSeconds: next.recordingDurationSeconds,
            sizeBytes: next.recordingSizeBytes,
          });
          if (next.recordingStatus === "READY" || next.recordingStatus === "FAILED") {
            void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
            void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
          }
        }
      } catch {
        // Ignore transient network errors while waiting for merge completion
      }
    };
    const timer = window.setInterval(() => {
      void poll();
    }, 2500);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [effectiveRecordingStatus, isOpen, item, queryClient]);

  const activeScheduleId =
    isOpen && item && effectiveRecordingStatus === "READY" ? item.scheduleId : null;

  useEffect(() => {
    if (!activeScheduleId) return;
    let cancelled = false;

    Promise.all([
      interviewsApi.getRecordingStreamToken(activeScheduleId),
      interviewsApi.listRecordings(activeScheduleId).catch(() => ({ data: [] as InterviewRecordingVersion[] })),
    ])
      .then(([tokenRes, versionsRes]) => {
        if (cancelled) return;
        const versions = versionsRes.data ?? [];
        setStreamState({
          scheduleId: activeScheduleId,
          streamToken: tokenRes.data.streamToken,
          versions,
        });
        setSelectedVersionId(versions[0]?.id ?? null);
        setErrorState(null);
      })
      .catch((err) => {
        if (cancelled) return;
        setErrorState({
          scheduleId: activeScheduleId,
          message:
            err instanceof Error
              ? err.message
              : "Không thể tạo luồng phát video buổi phỏng vấn",
        });
      });

    return () => {
      cancelled = true;
    };
  }, [activeScheduleId, retryToken]);

  const handleRetry = useCallback(() => {
    setErrorState(null);
    setRetryToken((prev) => prev + 1);
  }, []);

  const currentSession =
    streamState && activeScheduleId && streamState.scheduleId === activeScheduleId
      ? streamState
      : null;
  const currentError =
    errorState && activeScheduleId && errorState.scheduleId === activeScheduleId
      ? errorState.message
      : null;
  const isLoading = Boolean(activeScheduleId && !currentSession && !currentError);

  const activeVersion =
    currentSession?.versions.find((v) => v.id === selectedVersionId) ??
    currentSession?.versions[0] ??
    null;

  const streamUrl =
    currentSession && activeScheduleId
      ? interviewsApi.buildRecordingStreamUrl(
          activeScheduleId,
          currentSession.streamToken,
          { recordingId: activeVersion?.id }
        )
      : null;

  const handleDownload = async () => {
    if (!item) return;
    setDownloading(true);
    try {
      const { blob, filename } = await interviewsApi.fetchRecordingBlob(
        item.scheduleId,
        true,
        activeVersion?.id
      );
      const saved = await saveBlobWithFilePicker(blob, filename);
      if (saved) {
        toast.success("Đã tải video buổi phỏng vấn về máy");
      }
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(
        err instanceof Error ? err.message : "Không thể tải video về máy"
      );
      }
    } finally {
      setDownloading(false);
    }
  };

  if (!item) return null;

  const resultMeta =
    RESULT_BADGE[item.roundResult || "PENDING"] ?? RESULT_BADGE.PENDING;
  const startDate = new Date(item.startAt);
  const dateLabel = startDate.toLocaleDateString("vi-VN", {
    weekday: "long",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={
        <span className="flex items-center gap-2">
          <Film className="h-5 w-5 text-primary" />
          <span>
            Xem lại phỏng vấn — Vòng {item.roundNo}: {item.roundName}
          </span>
        </span>
      }
      description={
        jobTitle || `Đơn ứng tuyển #${item.recruitmentId.substring(0, 8)}`
      }
      size="xl"
      footer={
        <>
          <Button variant="outline" size="sm" onClick={onClose}>
            Đóng
          </Button>
          {effectiveRecordingStatus === "READY" && (
            <Button
              variant="primary"
              size="sm"
              leftIcon={<Download className="h-3.5 w-3.5" />}
              isLoading={downloading}
              onClick={handleDownload}
            >
              Tải video về máy
            </Button>
          )}
        </>
      }
    >
      <div className="space-y-4">
        {/* Version Selector when multiple recordings exist */}
        {currentSession && currentSession.versions.length > 1 && (
          <div className="flex flex-wrap items-center gap-2 rounded-xl border border-border bg-surface px-3.5 py-2.5 text-xs">
            <span className="font-semibold text-muted">Các bản ghi hình:</span>
            {currentSession.versions.map((ver) => {
              const isSelected = (activeVersion?.id ?? currentSession.versions[0]?.id) === ver.id;
              return (
                <button
                  key={ver.id}
                  type="button"
                  onClick={() => setSelectedVersionId(ver.id)}
                  className={`inline-flex items-center gap-1.5 rounded-lg px-2.5 py-1 text-xs font-semibold border transition-colors cursor-pointer ${
                    isSelected
                      ? "bg-primary text-white border-primary"
                      : "bg-background text-foreground border-border hover:border-primary/40"
                  }`}
                >
                  <span>Lần {ver.versionNo}</span>
                  <span className="opacity-80">
                    ({formatRecordingDuration(ver.durationSeconds)} •{" "}
                    {formatRecordingSize(ver.sizeBytes)})
                  </span>
                </button>
              );
            })}
          </div>
        )}

        {/* Video Player Area */}
        <div className="min-h-[260px] max-h-[65vh] w-full rounded-xl bg-slate-950 border border-slate-800 overflow-hidden flex items-center justify-center">
          {effectiveRecordingStatus !== "READY" ? (
            <div className="px-6 text-center space-y-2 text-slate-300">
              {effectiveRecordingStatus === "PROCESSING" ? (
                <Loader2 className="h-10 w-10 mx-auto animate-spin text-primary" />
              ) : (
                <Film className="h-10 w-10 mx-auto text-slate-500" />
              )}
              <p className="text-sm font-medium text-white">
                {effectiveRecordingStatus === "PROCESSING"
                  ? "Video buổi phỏng vấn đang được hệ thống xử lý và ghép nối..."
                  : effectiveRecordingStatus === "RECORDING"
                  ? "Buổi phỏng vấn đang được ghi hình."
                  : effectiveRecordingStatus === "FAILED"
                  ? "Quá trình ghép video gặp sự cố."
                  : "Buổi phỏng vấn này chưa có video ghi hình."}
              </p>
              {effectiveRecordingStatus === "PROCESSING" && (
                <p className="text-xs text-slate-400">
                  Hệ thống sẽ tự động phát video ngay khi quá trình ghép hoàn tất.
                </p>
              )}
            </div>
          ) : isLoading ? (
            <div className="flex flex-col items-center gap-2 text-slate-300">
              <Loader2 className="h-8 w-8 animate-spin text-primary" />
              <p className="text-xs">Đang khởi tạo luồng phát video...</p>
            </div>
          ) : currentError ? (
            <div className="px-6 text-center space-y-3 text-slate-300">
              <AlertCircle className="h-9 w-9 mx-auto text-red-400" />
              <p className="text-sm text-red-200">{currentError}</p>
              <Button
                size="sm"
                variant="outline"
                leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
                onClick={handleRetry}
              >
                Thử tải lại
              </Button>
            </div>
          ) : streamUrl ? (
            <video
              key={streamUrl}
              controls
              playsInline
              preload="metadata"
              className="w-full h-full object-contain bg-black"
              src={streamUrl}
            />
          ) : null}
        </div>

        {/* Metadata Grid */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3 rounded-xl border border-border bg-surface p-3.5 text-xs">
          <div className="space-y-1.5">
            <div className="flex items-center gap-2 text-foreground">
              <Mail className="h-3.5 w-3.5 text-primary shrink-0" />
              <span className="text-muted">Ứng viên:</span>
              <span className="font-semibold truncate">
                {item.candidateEmail ||
                  `Ứng viên #${item.candidateId.substring(0, 8)}`}
              </span>
            </div>
            <div className="flex items-center gap-2 text-foreground">
              <UserCheck className="h-3.5 w-3.5 text-primary shrink-0" />
              <span className="text-muted">Người phỏng vấn:</span>
              <span className="font-medium truncate">
                {item.interviewerEmail || "Chưa cập nhật"}
              </span>
            </div>
            <div className="flex items-center gap-2 text-foreground">
              <Calendar className="h-3.5 w-3.5 text-primary shrink-0" />
              <span className="text-muted">Thời gian:</span>
              <span className="font-medium">
                {dateLabel} ({formatTime(item.startAt)} -{" "}
                {formatTime(item.endAt)})
              </span>
            </div>
          </div>

          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-muted">Kết quả vòng:</span>
              <Badge variant={resultMeta.variant} size="sm">
                {resultMeta.label}
              </Badge>
              {item.roundScore !== null && item.roundScore !== undefined && (
                <Badge variant="outline" size="sm">
                  Điểm: {item.roundScore}/100
                </Badge>
              )}
            </div>
            <div className="flex items-center gap-2 text-foreground">
              <Clock className="h-3.5 w-3.5 text-primary shrink-0" />
              <span className="text-muted">Thời lượng video:</span>
              <span className="font-medium">
                {formatRecordingDuration(
                  activeVersion?.durationSeconds ?? effectiveDurationSeconds
                )}
              </span>
              <span className="text-muted">• Dung lượng:</span>
              <span className="font-medium">
                {formatRecordingSize(
                  activeVersion?.sizeBytes ?? effectiveSizeBytes
                )}
              </span>
            </div>
            {item.roundNote && (
              <div className="flex items-start gap-2 text-foreground">
                <FileText className="h-3.5 w-3.5 text-primary shrink-0 mt-0.5" />
                <span className="text-muted shrink-0">Nhận xét:</span>
                <span className="text-foreground">{item.roundNote}</span>
              </div>
            )}
          </div>
        </div>
      </div>
    </Modal>
  );
}
