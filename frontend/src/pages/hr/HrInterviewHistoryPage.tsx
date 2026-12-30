import { useMemo, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowRight,
  Calendar,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Download,
  Edit3,
  FileText,
  Film,
  History,
  Lock,
  Mail,
  Play,
  RefreshCw,
  RotateCcw,
  Search,
  UserCheck,
  Video,
} from "lucide-react";
import { toast } from "sonner";
import { hrJobsApi, type JobListItem } from "@/api/endpoints/hrJobs.api";
import {
  interviewsApi,
  type CompanyInterviewItem,
  type InterviewRecordingStatus,
} from "@/api/endpoints/interviews.api";
import type { InterviewRoundResult } from "@/api/endpoints/recruitment.api";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import { InterviewRecordingPlayerModal } from "@/features/hr-interviews/InterviewRecordingPlayerModal";
import { RoundEvaluationModal } from "@/features/hr-interviews/RoundEvaluationModal";
import { getRoundScoreMeta, formatScoreLockLabel } from "@/features/hr-interviews/roundScoreUtils";
import { retryInterviewRecordingMerge } from "@/features/hr-interviews/recordingRetryUtils";
import {
  formatRecordingDuration,
  formatRecordingSize,
  formatTime,
} from "@/features/hr-interviews/interviewCalendarUtils";
import { shouldToastInCatch } from "@/utils/jobSafety";

type HistoryResultFilter = InterviewRoundResult | "ALL";

const RESULT_TABS: { value: HistoryResultFilter; label: string }[] = [
  { value: "ALL", label: "Tất cả" },
  { value: "PASS", label: "Đạt (PASS)" },
  { value: "FAIL", label: "Không đạt (FAIL)" },
  { value: "PENDING", label: "Chờ đánh giá" },
];

const RESULT_META: Record<
  InterviewRoundResult,
  { label: string; variant: "verified" | "danger" | "warning" }
> = {
  PASS: { label: "Đạt (PASS)", variant: "verified" },
  FAIL: { label: "Không đạt (FAIL)", variant: "danger" },
  PENDING: { label: "Chờ đánh giá", variant: "warning" },
};

const RECORDING_META: Record<
  InterviewRecordingStatus,
  { label: string; className: string }
> = {
  READY: {
    label: "Có video ghi hình",
    className: "bg-emerald-50 text-emerald-700 border-emerald-200",
  },
  PROCESSING: {
    label: "Đang xử lý ghép video",
    className: "bg-amber-50 text-amber-700 border-amber-200",
  },
  RECORDING: {
    label: "Đang ghi hình",
    className: "bg-blue-50 text-blue-700 border-blue-200",
  },
  FAILED: {
    label: "Ghép video lỗi",
    className: "bg-rose-50 text-rose-700 border-rose-200",
  },
  NONE: {
    label: "Chưa có video",
    className: "bg-slate-100 text-slate-600 border-slate-200",
  },
};

export function HrInterviewHistoryPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const [resultFilter, setResultFilter] = useState<HistoryResultFilter>("ALL");
  const [onlyWithVideo, setOnlyWithVideo] = useState(false);
  const [searchTerm, setSearchTerm] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "email_asc">("newest");
  const [playerItem, setPlayerItem] = useState<CompanyInterviewItem | null>(null);
  const [evaluatingItem, setEvaluatingItem] = useState<CompanyInterviewItem | null>(null);
  const [downloadingId, setDownloadingId] = useState<string | null>(null);
  const [retryingMergeId, setRetryingMergeId] = useState<string | null>(null);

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
      void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
      void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        "Không thể ghép lại video phỏng vấn (có thể chưa có đoạn ghi hình hợp lệ trên máy chủ)";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
    onSettled: () => setRetryingMergeId(null),
  });

  const {
    data: historyRes,
    isLoading,
    isError,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: ["companyInterviewHistory"],
    queryFn: () => interviewsApi.listCompanyInterviewHistory(),
    refetchInterval: (query) =>
      (query.state.data?.data ?? []).some((item) => item.recordingStatus === "PROCESSING")
        ? 3000
        : false,
    refetchIntervalInBackground: false,
  });

  const { data: myJobsRes } = useQuery({
    queryKey: ["hrCompanyJobsLookup"],
    queryFn: () => hrJobsApi.getMyJobs({ page: 0, size: 200 }),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  const items = useMemo(() => historyRes?.data ?? [], [historyRes?.data]);

  const jobsById = useMemo(() => {
    const map = new Map<string, JobListItem>();
    for (const job of myJobsRes?.data?.items ?? []) {
      map.set(job.id, job);
    }
    return map;
  }, [myJobsRes?.data?.items]);

  const stats = useMemo(() => {
    const counts = {
      ALL: items.length,
      PASS: 0,
      FAIL: 0,
      PENDING: 0,
      WITH_VIDEO: 0,
    };
    for (const item of items) {
      const res: InterviewRoundResult = item.roundResult ?? "PENDING";
      counts[res] = (counts[res] ?? 0) + 1;
      if (item.recordingStatus === "READY") {
        counts.WITH_VIDEO += 1;
      }
    }
    return counts;
  }, [items]);

  const filteredItems = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    const list = items.filter((item) => {
      const roundRes: InterviewRoundResult = item.roundResult ?? "PENDING";
      if (resultFilter !== "ALL" && roundRes !== resultFilter) {
        return false;
      }
      if (onlyWithVideo && item.recordingStatus !== "READY") {
        return false;
      }
      if (!q) return true;
      const jobTitle = jobsById.get(item.jobId)?.title ?? "";
      return (
        (item.candidateEmail ?? "").toLowerCase().includes(q) ||
        (item.interviewerEmail ?? "").toLowerCase().includes(q) ||
        item.roundName.toLowerCase().includes(q) ||
        jobTitle.toLowerCase().includes(q) ||
        (item.roundNote ?? "").toLowerCase().includes(q)
      );
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.startAt || 0).getTime() - new Date(b.startAt || 0).getTime();
      }
      if (sortBy === "email_asc") {
        return (a.candidateEmail || "").localeCompare(b.candidateEmail || "", "vi");
      }
      return new Date(b.startAt || 0).getTime() - new Date(a.startAt || 0).getTime();
    });
    return list;
  }, [items, resultFilter, onlyWithVideo, searchTerm, jobsById, sortBy]);

  const openApplicationDetail = (recruitmentId: string) => {
    navigate(`/hr/applications/${recruitmentId}`, {
      state: { from: location.pathname + location.search },
    });
  };

  const handleDownloadRecording = async (item: CompanyInterviewItem) => {
    setDownloadingId(item.scheduleId);
    try {
      const { blob, filename } = await interviewsApi.fetchRecordingBlob(
        item.scheduleId,
        true
      );
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
      toast.success("Đang tải video buổi phỏng vấn về máy");
    } catch (err) {
      if (shouldToastInCatch(err)) {
        toast.error(
        err instanceof Error ? err.message : "Không thể tải video buổi phỏng vấn"
      );
      }
    } finally {
      setDownloadingId(null);
    }
  };

  const activePlayerItem = useMemo(() => {
    if (!playerItem) return null;
    return items.find((i) => i.scheduleId === playerItem.scheduleId) ?? playerItem;
  }, [items, playerItem]);

  return (
    <div className="space-y-6 pb-12">
      {/* Page Header */}
      <div className="border-b border-border pb-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <History className="h-6 w-6 text-primary" />
            <h1 className="text-2xl font-bold text-foreground">
              Lịch sử phỏng vấn
            </h1>
          </div>
          <p className="mt-1 text-sm text-muted">
            Tra cứu chi tiết các buổi phỏng vấn đã thực hiện, kết quả đánh giá và xem lại video ghi hình Rikkei Meet.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Link
            to="/hr/interviews"
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-border bg-surface hover:bg-slate-50 text-xs font-semibold text-foreground transition-colors whitespace-nowrap"
          >
            <Calendar className="h-3.5 w-3.5 text-primary" />
            <span>Lịch phỏng vấn tuần</span>
          </Link>
        </div>
      </div>

      {/* Main Light-Theme Container (đồng bộ toàn hệ thống) */}
      <section
        aria-label="Danh sách lịch sử phỏng vấn"
        className="rounded-2xl bg-surface border border-border p-4 sm:p-5 space-y-4 text-foreground shadow-xs"
      >
        {/* Summary Stats */}
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
          <div className="rounded-xl bg-slate-50/80 border border-border px-4 py-3">
            <div className="text-xs font-medium text-muted">Tổng buổi phỏng vấn</div>
            <div className="mt-1 text-2xl font-bold text-foreground">{stats.ALL}</div>
          </div>
          <div className="rounded-xl bg-emerald-50/70 border border-emerald-200 px-4 py-3">
            <div className="text-xs font-medium text-emerald-700 flex items-center gap-1.5">
              <Film className="h-3.5 w-3.5 text-emerald-600" />
              Đã có video ghi hình
            </div>
            <div className="mt-1 text-2xl font-bold text-emerald-700">
              {stats.WITH_VIDEO}
            </div>
          </div>
          <div className="rounded-xl bg-slate-50/80 border border-border px-4 py-3">
            <div className="text-xs font-medium text-muted flex items-center gap-1.5">
              <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" />
              Đạt (PASS)
            </div>
            <div className="mt-1 text-2xl font-bold text-foreground">{stats.PASS}</div>
          </div>
          <div className="rounded-xl bg-slate-50/80 border border-border px-4 py-3">
            <div className="text-xs font-medium text-muted flex items-center gap-1.5">
              <Clock className="h-3.5 w-3.5 text-amber-600" />
              Chờ đánh giá
            </div>
            <div className="mt-1 text-2xl font-bold text-foreground">
              {stats.PENDING}
            </div>
          </div>
        </div>

        {/* Search & Actions Toolbar */}
        <div className="rounded-xl bg-slate-50/80 border border-border px-3.5 py-3 flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3">
          <div className="relative flex-1 max-w-md">
            <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Tìm theo email ứng viên, vị trí, vòng, nhận xét..."
              className="w-full h-9 pl-9 pr-3 rounded-lg bg-surface border border-border text-sm text-foreground placeholder:text-muted focus:outline-none focus:border-primary focus:ring-2 focus:ring-primary/15"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <select
              aria-label="Sắp xếp lịch sử phỏng vấn"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="h-9 rounded-lg border border-border bg-surface px-2.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="email_asc">Email ứng viên A → Z</option>
            </select>
            <button
              type="button"
              onClick={() => setOnlyWithVideo((prev) => !prev)}
              className={`inline-flex items-center gap-1.5 h-9 px-3 rounded-lg border text-xs font-semibold transition-colors cursor-pointer ${
                onlyWithVideo
                  ? "bg-emerald-50 border-emerald-300 text-emerald-700"
                  : "bg-surface border-border text-foreground hover:bg-slate-100"
              }`}
            >
              <Video className="h-3.5 w-3.5" />
              <span>Chỉ hiện buổi có video</span>
            </button>

            <Button
              size="sm"
              variant="outline"
              leftIcon={
                <RefreshCw
                  className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`}
                />
              }
              onClick={() => refetch()}
            >
              Làm mới
            </Button>
          </div>
        </div>

        {/* Result Filter Tabs */}
        <div className="flex flex-wrap items-center gap-2">
          {RESULT_TABS.map((tab) => {
            const active = resultFilter === tab.value;
            const count = stats[tab.value];
            return (
              <button
                key={tab.value}
                type="button"
                onClick={() => setResultFilter(tab.value)}
                className={`inline-flex items-center gap-2 px-3 py-1.5 rounded-full text-xs font-semibold border transition-colors cursor-pointer ${
                  active
                    ? "bg-primary text-white border-primary"
                    : "bg-surface text-foreground border-border hover:bg-slate-50"
                }`}
              >
                <span>{tab.label}</span>
                <span
                  className={`px-1.5 py-0.5 rounded-full text-[10px] ${
                    active ? "bg-white/20 text-white" : "bg-slate-100 text-muted"
                  }`}
                >
                  {count}
                </span>
              </button>
            );
          })}
        </div>

        {/* List Content */}
        {isLoading ? (
          <div className="space-y-3">
            {Array.from({ length: 4 }).map((_, idx) => (
              <Skeleton key={idx} className="h-28 w-full rounded-xl" />
            ))}
          </div>
        ) : isError ? (
          <div className="rounded-xl border border-rose-200 bg-rose-50 p-6 text-center space-y-3">
            <p className="text-sm font-medium text-rose-700">
              Không thể tải lịch sử phỏng vấn. Vui lòng thử lại.
            </p>
            <Button size="sm" variant="outline" onClick={() => refetch()}>
              Thử lại
            </Button>
          </div>
        ) : filteredItems.length === 0 ? (
          <div className="rounded-xl border border-dashed border-border bg-slate-50/50 p-10 text-center space-y-2">
            <Film className="h-10 w-10 mx-auto text-muted" />
            <p className="text-sm font-semibold text-foreground">
              Chưa có buổi phỏng vấn nào phù hợp bộ lọc
            </p>
            <p className="text-xs text-muted">
              Các buổi phỏng vấn đã hoàn thành hoặc có bản ghi hình sẽ xuất hiện tại đây.
            </p>
          </div>
        ) : (
          <div className="space-y-3">
            {filteredItems.map((item) => {
              const jobTitle =
                jobsById.get(item.jobId)?.title ||
                `Vị trí #${item.jobId.substring(0, 8)}`;
              const roundResult: InterviewRoundResult =
                item.roundResult ?? "PENDING";
              const resultMeta = RESULT_META[roundResult] ?? RESULT_META.PENDING;
              const scoreMeta = getRoundScoreMeta({
                result: item.roundResult,
                score: item.roundScore,
                scoreEditCount: item.roundScoreEditCount,
                maxScoreEdits: item.maxRoundScoreEdits,
                scoreLocked: item.roundScoreLocked,
                recruitmentStatus: item.recruitmentStatus,
              });
              const recStatus: InterviewRecordingStatus =
                item.recordingStatus ?? "NONE";
              const recMeta = RECORDING_META[recStatus] ?? RECORDING_META.NONE;
              const startDate = new Date(item.startAt);
              const dateLabel = startDate.toLocaleDateString("vi-VN", {
                weekday: "short",
                day: "2-digit",
                month: "2-digit",
                year: "numeric",
              });

              return (
                <article
                  key={item.scheduleId}
                  className="rounded-xl bg-surface border border-border p-4 flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4 hover:border-primary/40 hover:bg-slate-50/40 transition-colors"
                >
                  <div className="min-w-0 space-y-2">
                    {/* Top row: Candidate + Badges */}
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="inline-flex items-center gap-1.5 text-sm font-bold text-foreground">
                        <Mail className="h-4 w-4 text-primary shrink-0" />
                        {item.candidateEmail ||
                          `Ứng viên #${item.candidateId.substring(0, 8)}`}
                      </span>
                      <Badge variant="default" size="sm">
                        Vòng {item.roundNo} • {item.roundName}
                      </Badge>
                      <Badge variant={resultMeta.variant} size="sm">
                        {resultMeta.label}
                        {item.roundScore !== null &&
                        item.roundScore !== undefined
                          ? ` • ${item.roundScore}/100`
                          : ""}
                      </Badge>
                      <span
                        className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-md text-[11px] font-medium border ${recMeta.className}`}
                      >
                        <Film className="h-3 w-3" />
                        {recMeta.label}
                        {recStatus === "READY" && (
                          <>
                            {" "}
                            •{" "}
                            {formatRecordingDuration(
                              item.recordingDurationSeconds
                            )}
                            {" • "}
                            {formatRecordingSize(item.recordingSizeBytes)}
                          </>
                        )}
                      </span>
                    </div>

                    {/* Middle row: Job + Date + Interviewer */}
                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted">
                      <span className="font-medium text-foreground">
                        {jobTitle}
                      </span>
                      <span className="inline-flex items-center gap-1 text-muted">
                        <Calendar className="h-3.5 w-3.5" />
                        {dateLabel} ({formatTime(item.startAt)} -{" "}
                        {formatTime(item.endAt)})
                      </span>
                      {item.interviewerEmail && (
                        <span className="inline-flex items-center gap-1 text-muted">
                          <UserCheck className="h-3.5 w-3.5" />
                          {item.interviewerEmail}
                        </span>
                      )}
                    </div>

                    {/* Note if any */}
                    {item.roundNote && (
                      <div className="flex items-start gap-1.5 text-xs text-foreground bg-slate-50 border border-border rounded-lg px-3 py-2">
                        <FileText className="h-3.5 w-3.5 text-muted shrink-0 mt-0.5" />
                        <span className="line-clamp-2">{item.roundNote}</span>
                      </div>
                    )}
                  </div>

                  {/* Right Actions */}
                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    {(item.jobStatus ?? jobsById.get(item.jobId)?.status) === "CLOSED" ? (
                      <Badge variant="outline" size="sm">
                        <Lock className="h-3 w-3 mr-1" />
                        Tin đã đóng
                      </Badge>
                    ) : !scoreMeta.isScored ? (
                      <Button
                        size="sm"
                        variant={recStatus === "READY" ? "secondary" : "primary"}
                        leftIcon={<ClipboardCheck className="h-3.5 w-3.5" />}
                        onClick={() => setEvaluatingItem(item)}
                      >
                        Chấm điểm
                      </Button>
                    ) : scoreMeta.isLocked ? (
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
                    ) : (
                      <Button
                        size="sm"
                        variant="outline"
                        leftIcon={<Edit3 className="h-3.5 w-3.5" />}
                        onClick={() => setEvaluatingItem(item)}
                      >
                        Sửa điểm ({scoreMeta.editCount}/{scoreMeta.maxEdits})
                      </Button>
                    )}

                    {recStatus === "FAILED" && (item.jobStatus ?? jobsById.get(item.jobId)?.status) !== "CLOSED" && (
                      <Button
                        size="sm"
                        variant="outline"
                        leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
                        isLoading={retryingMergeId === item.scheduleId && retryMergeMutation.isPending}
                        onClick={() => {
                          setRetryingMergeId(item.scheduleId);
                          retryMergeMutation.mutate(item.scheduleId);
                        }}
                      >
                        Thử ghép lại
                      </Button>
                    )}

                    {recStatus === "READY" ? (
                      <>
                        <Button
                          size="sm"
                          variant="primary"
                          leftIcon={<Play className="h-3.5 w-3.5" />}
                          onClick={() => setPlayerItem(item)}
                        >
                          Xem lại video
                        </Button>
                        <Button
                          size="sm"
                          variant="outline"
                          leftIcon={<Download className="h-3.5 w-3.5" />}
                          isLoading={downloadingId === item.scheduleId}
                          onClick={() => handleDownloadRecording(item)}
                        >
                          Tải video
                        </Button>
                      </>
                    ) : recStatus === "PROCESSING" ? (
                      <Button
                        size="sm"
                        variant="outline"
                        leftIcon={<Film className="h-3.5 w-3.5" />}
                        onClick={() => setPlayerItem(item)}
                      >
                        Đang ghép video...
                      </Button>
                    ) : null}

                    <Button
                      size="sm"
                      variant="outline"
                      rightIcon={<ArrowRight className="h-3.5 w-3.5" />}
                      onClick={() => openApplicationDetail(item.recruitmentId)}
                    >
                      Chi tiết đơn
                    </Button>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </section>

      <InterviewRecordingPlayerModal
        isOpen={Boolean(activePlayerItem)}
        item={activePlayerItem}
        jobTitle={
          activePlayerItem ? jobsById.get(activePlayerItem.jobId)?.title : undefined
        }
        onClose={() => setPlayerItem(null)}
      />

      {evaluatingItem && (
        <RoundEvaluationModal
          isOpen={Boolean(evaluatingItem)}
          onClose={() => setEvaluatingItem(null)}
          recruitmentId={evaluatingItem.recruitmentId}
          roundId={evaluatingItem.roundId}
          roundNo={evaluatingItem.roundNo}
          roundName={evaluatingItem.roundName}
          candidateEmail={evaluatingItem.candidateEmail}
        />
      )}
    </div>
  );
}
