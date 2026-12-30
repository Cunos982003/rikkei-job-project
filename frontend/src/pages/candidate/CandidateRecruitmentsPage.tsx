import React, { useMemo, useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  FileText,
  Clock,
  CheckCircle2,
  XCircle,
  AlertCircle,
  ChevronDown,
  ChevronUp,
  RefreshCw,
  Briefcase,
  Building2,
  Calendar,
  History,
  Search,
  ArrowRight,
  Lock,
} from "lucide-react";
import { toast } from "sonner";
import {
  recruitmentApi,
  type CandidateRecruitmentSummary,
  type CandidateRecruitmentDetails,
  type RecruitmentStatus,
} from "../../api/endpoints/recruitment.api";
import { candidateKeys } from "../../api/queryKeys";
import { Card, CardContent } from "../../components/common/Card";
import { Badge } from "../../components/common/Badge";
import { Button } from "../../components/common/Button";
import { Modal } from "../../components/common/Modal";
import { shouldToastInCatch } from "@/utils/jobSafety";

// ─────────────────────────── Status config ──────────────────────────────────

const STATUS_STEPS: RecruitmentStatus[] = [
  "SUBMITTED",
  "SCREENING",
  "INTERVIEW",
  "OFFER",
  "HIRED",
];

type StatusMeta = {
  label: string;
  color: string;
  bg: string;
  badgeVariant: "default" | "verified" | "warning" | "danger" | "outline" | "primary" | "self";
  icon: React.ComponentType<{ className?: string }>;
};

const STATUS_META: Record<RecruitmentStatus, StatusMeta> = {
  SUBMITTED: {
    label: "Đã gửi",
    color: "text-blue-700",
    bg: "bg-blue-50 border-blue-200",
    badgeVariant: "default",
    icon: FileText,
  },
  SCREENING: {
    label: "Sàng lọc",
    color: "text-amber-700",
    bg: "bg-amber-50 border-amber-200",
    badgeVariant: "warning",
    icon: Clock,
  },
  INTERVIEW: {
    label: "Phỏng vấn",
    color: "text-purple-700",
    bg: "bg-purple-50 border-purple-200",
    badgeVariant: "primary",
    icon: Calendar,
  },
  OFFER: {
    label: "Nhận offer",
    color: "text-teal-700",
    bg: "bg-teal-50 border-teal-200",
    badgeVariant: "verified",
    icon: CheckCircle2,
  },
  HIRED: {
    label: "Nhận việc",
    color: "text-emerald-700",
    bg: "bg-emerald-50 border-emerald-200",
    badgeVariant: "verified",
    icon: CheckCircle2,
  },
  REJECTED: {
    label: "Không đạt",
    color: "text-red-700",
    bg: "bg-red-50 border-red-200",
    badgeVariant: "danger",
    icon: XCircle,
  },
  WITHDRAWN: {
    label: "Đã rút",
    color: "text-slate-600",
    bg: "bg-slate-50 border-slate-200",
    badgeVariant: "outline",
    icon: AlertCircle,
  },
};

// ─────────────────────────── Progress Bar ───────────────────────────────────

function ProgressBar({ status }: { status: RecruitmentStatus }) {
  if (status === "REJECTED" || status === "WITHDRAWN") {
    const meta = STATUS_META[status];
    const Icon = meta.icon;
    return (
      <div className={`flex items-center gap-2 text-xs font-medium px-3 py-2 rounded-lg border ${meta.bg} ${meta.color}`}>
        <Icon className="h-4 w-4 shrink-0" />
        <span>{meta.label} — Hồ sơ đã kết thúc.</span>
      </div>
    );
  }

  const currentIdx = STATUS_STEPS.indexOf(status);

  return (
    <div className="flex items-center gap-0.5 w-full">
      {STATUS_STEPS.map((step, idx) => {
        const meta = STATUS_META[step];
        const isActive = idx === currentIdx;
        const isDone = idx < currentIdx;
        const Icon = meta.icon;

        return (
          <React.Fragment key={step}>
            <div className="flex flex-col items-center gap-1 flex-1 min-w-0">
              <div
                className={`flex items-center justify-center h-7 w-7 rounded-full border-2 transition-all ${
                  isDone
                    ? "bg-primary border-primary text-white"
                    : isActive
                    ? "bg-white border-primary text-primary shadow-sm"
                    : "bg-slate-100 border-slate-200 text-slate-400"
                }`}
              >
                {isDone ? (
                  <CheckCircle2 className="h-4 w-4" />
                ) : (
                  <Icon className="h-3.5 w-3.5" />
                )}
              </div>
              <span
                className={`text-[10px] font-medium text-center leading-tight ${
                  isActive ? "text-primary" : isDone ? "text-slate-600" : "text-slate-400"
                }`}
              >
                {meta.label}
              </span>
            </div>
            {idx < STATUS_STEPS.length - 1 && (
              <div
                className={`h-0.5 flex-1 mt-[-14px] transition-all ${
                  idx < currentIdx ? "bg-primary" : "bg-slate-200"
                }`}
              />
            )}
          </React.Fragment>
        );
      })}
    </div>
  );
}

// ─────────────────────────── History Timeline ────────────────────────────────

function HistoryTimeline({ history }: { history: CandidateRecruitmentDetails["history"] }) {
  if (!history || history.length === 0) {
    return <p className="text-xs text-muted italic">Chưa có lịch sử thay đổi.</p>;
  }
  return (
    <div className="space-y-2">
      {[...history].reverse().map((h) => {
        const toMeta = STATUS_META[h.toStatus];
        const Icon = toMeta.icon;
        return (
          <div key={h.id} className="flex items-start gap-2.5">
            <div className={`mt-0.5 flex items-center justify-center h-6 w-6 rounded-full border shrink-0 ${toMeta.bg} ${toMeta.color}`}>
              <Icon className="h-3 w-3" />
            </div>
            <div className="flex-1 min-w-0">
              <div className="flex items-center gap-1.5 flex-wrap">
                <span className={`text-xs font-semibold ${toMeta.color}`}>{toMeta.label}</span>
                {h.fromStatus && (
                  <span className="text-xs text-muted">
                    từ <span className="font-medium">{STATUS_META[h.fromStatus]?.label ?? h.fromStatus}</span>
                  </span>
                )}
                <span className="text-[10px] text-muted ml-auto">
                  {new Date(h.createdAt).toLocaleString("vi-VN")}
                </span>
              </div>
              {h.note && <p className="text-xs text-muted mt-0.5 italic">{h.note}</p>}
            </div>
          </div>
        );
      })}
    </div>
  );
}

// ─────────────────────────── Detail Modal ───────────────────────────────────

function DetailModal({
  applicationId,
  onClose,
  onWithdraw,
}: {
  applicationId: string;
  onClose: () => void;
  onWithdraw: (id: string) => void;
}) {
  const { data: res, isLoading } = useQuery({
    queryKey: candidateKeys.recruitments.detail(applicationId),
    queryFn: () => recruitmentApi.getMyRecruitmentDetail(applicationId),
    enabled: !!applicationId,
  });

  const rawData = res?.data as any;
  const detail = rawData?.recruitment
    ? {
        ...rawData.recruitment,
        history: rawData.history || [],
      }
    : rawData;

  const isJobClosed = detail?.jobStatus === "CLOSED";
  const canWithdraw =
    detail &&
    detail.status &&
    !isJobClosed &&
    !["OFFER", "HIRED", "REJECTED", "WITHDRAWN"].includes(detail.status);

  return (
    <Modal
      isOpen={!!applicationId}
      onClose={onClose}
      title="Chi tiết đơn ứng tuyển"
      description={detail?.createdAt ? `Nộp ngày ${new Date(detail.createdAt).toLocaleDateString("vi-VN")}` : ""}
      size="lg"
      footer={
        <div className="flex items-center justify-between w-full gap-2">
          <div>
            {canWithdraw && (
              <Button
                variant="outline"
                size="sm"
                className="text-red-600 border-red-200 hover:bg-red-50"
                onClick={() => onWithdraw(applicationId)}
                leftIcon={<XCircle className="h-4 w-4" />}
              >
                Rút đơn
              </Button>
            )}
          </div>
          <Button variant="outline" size="sm" onClick={onClose}>
            Đóng
          </Button>
        </div>
      }
    >
      {isLoading ? (
        <div className="space-y-3 animate-pulse">
          <div className="h-14 bg-slate-100 rounded-lg" />
          <div className="h-20 bg-slate-100 rounded-lg" />
          <div className="h-32 bg-slate-100 rounded-lg" />
        </div>
      ) : detail && detail.id ? (
        <div className="space-y-5">
          {isJobClosed && (
            <div className="flex items-center gap-2 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-xs text-amber-800 dark:text-amber-200">
              <Lock className="h-3.5 w-3.5 shrink-0" />
              <span>Tin tuyển dụng đã đóng — hồ sơ đang ở chế độ chỉ xem, không thể rút đơn hoặc thay đổi dữ liệu.</span>
            </div>
          )}
          {/* Progress */}
          <div>
            <p className="text-xs font-semibold uppercase tracking-wider text-muted mb-3">
              Tiến trình hồ sơ
            </p>
            <ProgressBar status={detail.status || "SUBMITTED"} />
          </div>

          {/* Info grid */}
          <div className="grid grid-cols-2 gap-3 text-xs">
            <div className="p-3 rounded-lg bg-slate-50 border border-slate-200">
              <span className="text-muted block mb-0.5">Mã đơn</span>
              <span className="font-mono font-semibold text-slate-700">{detail.id ? `${String(detail.id).slice(0, 8)}…` : "—"}</span>
            </div>
            <div className="p-3 rounded-lg bg-slate-50 border border-slate-200">
              <span className="text-muted block mb-0.5">Cập nhật lần cuối</span>
              <span className="font-semibold">{detail.updatedAt ? new Date(detail.updatedAt).toLocaleString("vi-VN") : "—"}</span>
            </div>
          </div>

          {/* Cover letter */}
          {detail.coverLetter && (
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-muted mb-1.5">
                Thư giới thiệu
              </p>
              <div className="text-xs text-slate-700 leading-relaxed whitespace-pre-line p-3 rounded-lg bg-slate-50 border border-slate-200">
                {detail.coverLetter}
              </div>
            </div>
          )}

          {/* CV snapshot */}
          <div>
            <p className="text-xs font-semibold uppercase tracking-wider text-muted mb-1.5">
              CV đã nộp
            </p>
            {detail.cvSnapshotUrl ? (
              <button
                type="button"
                onClick={() =>
                  void recruitmentApi
                    .openCvSnapshot(detail.id)
                    .catch((_catchErr) => { if (shouldToastInCatch(_catchErr)) toast.error("Không thể mở bản CV đã nộp"); })
                }
                className="inline-flex items-center gap-1.5 text-xs font-medium text-primary hover:underline cursor-pointer"
              >
                <FileText className="h-3.5 w-3.5" />
                Xem bản CV đã nộp
              </button>
            ) : (
              <span className="text-xs text-muted italic">Chưa có bản snapshot CV đính kèm</span>
            )}
          </div>

          {/* History */}
          <div>
            <div className="flex items-center gap-1.5 mb-2">
              <History className="h-4 w-4 text-muted" />
              <p className="text-xs font-semibold uppercase tracking-wider text-muted">
                Lịch sử trạng thái
              </p>
            </div>
            <HistoryTimeline history={detail.history} />
          </div>
        </div>
      ) : (
        <p className="text-sm text-muted text-center py-4">Không tải được chi tiết đơn.</p>
      )}
    </Modal>
  );
}

// ─────────────────────────── Withdraw Modal ─────────────────────────────────

function WithdrawModal({
  applicationId,
  onClose,
  onConfirm,
  isPending,
}: {
  applicationId: string | null;
  onClose: () => void;
  onConfirm: (id: string, reason: string) => void;
  isPending: boolean;
}) {
  const [reason, setReason] = useState("");
  const [touched, setTouched] = useState(false);

  const trimmedReason = reason.trim();
  const showRequiredError = touched && trimmedReason.length === 0;

  return (
    <Modal
      isOpen={!!applicationId}
      onClose={onClose}
      title="Rút đơn ứng tuyển"
      description="Hành động này không thể hoàn tác. Bạn vẫn có thể nộp lại sau."
      size="sm"
      footer={
        <div className="flex items-center justify-end gap-2 w-full">
          <Button variant="outline" size="sm" onClick={onClose} disabled={isPending}>
            Hủy
          </Button>
          <Button
            variant="primary"
            size="sm"
            className="bg-red-600 hover:bg-red-700"
            disabled={!trimmedReason || isPending}
            onClick={() => {
              setTouched(true);
              if (applicationId && trimmedReason) {
                onConfirm(applicationId, trimmedReason);
              }
            }}
            isLoading={isPending}
          >
            Xác nhận rút
          </Button>
        </div>
      }
    >
      <div className="space-y-2">
        <label className="block text-xs font-medium text-foreground">
          Lý do rút đơn <span className="text-red-500">*</span>
        </label>
        <textarea
          className="w-full border border-border rounded-lg px-3 py-2 text-sm text-foreground bg-surface resize-none focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
          rows={3}
          maxLength={1000}
          placeholder="Nhập lý do rút đơn..."
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
            if (!touched) setTouched(true);
          }}
        />
        {showRequiredError && (
          <p className="text-xs text-red-500">Vui lòng nhập lý do rút đơn.</p>
        )}
      </div>
    </Modal>
  );
}

// ─────────────────────────── Application Card ───────────────────────────────

function ApplicationCard({
  app,
  onViewDetail,
  onWithdraw,
}: {
  app: CandidateRecruitmentSummary;
  onViewDetail: (id: string) => void;
  onWithdraw: (id: string) => void;
}) {
  const meta = STATUS_META[app.status];
  const Icon = meta.icon;
  const isJobClosed = app.jobStatus === "CLOSED";
  const canWithdraw = !isJobClosed && !["OFFER", "HIRED", "REJECTED", "WITHDRAWN"].includes(app.status);

  return (
    <Card hoverable className="border-border">
      <CardContent className="p-5">
        <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
          {/* Left info */}
          <div className="space-y-2 flex-1 min-w-0">
            <div className="flex items-center gap-2 flex-wrap">
              <Badge variant={meta.badgeVariant} size="sm">
                <Icon className="h-3 w-3 mr-1" />
                {meta.label}
              </Badge>
              {isJobClosed && (
                <Badge variant="outline" size="sm" className="bg-amber-500/10 border-amber-500/30 text-amber-700 dark:text-amber-300">
                  <Lock className="h-3 w-3 mr-1" />
                  Tin đã đóng • Chỉ xem
                </Badge>
              )}
              <span className="text-[10px] text-muted font-mono">
                #{app.id ? app.id.slice(0, 8) : "—"}
              </span>
            </div>

            {/* Job & Company */}
            <div>
              <h3 className="text-sm font-semibold text-foreground flex items-center gap-1.5">
                <Briefcase className="h-4 w-4 text-primary shrink-0" />
                {app.jobTitle ?? <span className="text-muted italic">Mã JD: {app.jobId ? `${app.jobId.slice(0, 8)}…` : "—"}</span>}
              </h3>
              {app.companyName && (
                <p className="text-xs text-muted flex items-center gap-1 mt-0.5">
                  <Building2 className="h-3 w-3" />
                  {app.companyName}
                </p>
              )}
            </div>

            {/* Progress */}
            <div className="pt-1">
              <ProgressBar status={app.status} />
            </div>

            {/* Date */}
            <p className="text-[11px] text-muted flex items-center gap-1">
              <Clock className="h-3 w-3" />
              Nộp ngày {new Date(app.createdAt).toLocaleDateString("vi-VN")}
              {app.updatedAt !== app.createdAt && (
                <span className="ml-1">
                  · Cập nhật {new Date(app.updatedAt).toLocaleDateString("vi-VN")}
                </span>
              )}
            </p>
          </div>

          {/* Actions */}
          <div className="flex sm:flex-col items-center sm:items-end gap-2 shrink-0">
            <Button
              variant="outline"
              size="sm"
              onClick={() => onViewDetail(app.id)}
              rightIcon={<ArrowRight className="h-3.5 w-3.5" />}
              className="text-xs"
            >
              Chi tiết
            </Button>
            {canWithdraw && (
              <Button
                variant="outline"
                size="sm"
                className="text-red-600 border-red-200 hover:bg-red-50 text-xs"
                onClick={() => onWithdraw(app.id)}
              >
                Rút đơn
              </Button>
            )}
          </div>
        </div>
      </CardContent>
    </Card>
  );
}

// ─────────────────────────── Main Page ──────────────────────────────────────

const STATUS_FILTERS: Array<{ value: RecruitmentStatus | "ALL"; label: string }> = [
  { value: "ALL", label: "Tất cả" },
  { value: "SUBMITTED", label: "Đã gửi" },
  { value: "SCREENING", label: "Sàng lọc" },
  { value: "INTERVIEW", label: "Phỏng vấn" },
  { value: "OFFER", label: "Nhận offer" },
  { value: "HIRED", label: "Nhận việc" },
  { value: "REJECTED", label: "Không đạt" },
  { value: "WITHDRAWN", label: "Đã rút" },
];

export function CandidateRecruitmentsPage() {
  const queryClient = useQueryClient();
  const [filterStatus, setFilterStatus] = useState<RecruitmentStatus | "ALL">("ALL");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "updated_desc">("newest");
  const [detailId, setDetailId] = useState<string | null>(null);
  const [withdrawId, setWithdrawId] = useState<string | null>(null);
  const [showFilters, setShowFilters] = useState(true);

  const { data: res, isLoading, isError, refetch } = useQuery({
    queryKey: candidateKeys.recruitments.list("ALL"),
    queryFn: () => recruitmentApi.getMyRecruitments(),
    staleTime: 60_000,
  });

  const withdrawMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      recruitmentApi.withdrawRecruitment(id, { reason }),
    onSuccess: () => {
      toast.success("Đã rút đơn ứng tuyển thành công.");
      setWithdrawId(null);
      setDetailId(null);
      queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.jobs.all() });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        "Không thể rút đơn ứng tuyển lúc này.";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
  });

  const applications: CandidateRecruitmentSummary[] = useMemo(
    () => (Array.isArray(res?.data) ? res.data : []),
    [res]
  );

  // Group by status for counts across all applications
  const statusCounts = applications.reduce<Record<string, number>>((acc, a) => {
    acc[a.status] = (acc[a.status] ?? 0) + 1;
    return acc;
  }, {});

  const filteredApplications = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = applications.filter((a) => {
      if (filterStatus !== "ALL" && a.status !== filterStatus) return false;
      if (!q) return true;
      return (
        (a.jobTitle || "").toLowerCase().includes(q) ||
        (a.companyName || "").toLowerCase().includes(q) ||
        a.id.toLowerCase().includes(q)
      );
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "updated_desc") {
        return new Date(b.updatedAt || b.createdAt || 0).getTime() - new Date(a.updatedAt || a.createdAt || 0).getTime();
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [applications, filterStatus, searchQuery, sortBy]);

  return (
    <div className="space-y-4 pb-4">
      {/* Header */}
      <div className="pb-3 border-b border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div className="flex items-center gap-2">
          <span className="p-2 rounded-lg bg-primary-light text-primary">
            <FileText className="h-5 w-5" />
          </span>
          <div>
            <h1 className="text-xl font-bold text-foreground">Đơn ứng tuyển của tôi</h1>
            <p className="text-xs text-muted mt-0.5">
              Theo dõi trạng thái và lịch sử tất cả đơn đã nộp
            </p>
          </div>
        </div>
        <Button
          variant="outline"
          size="sm"
          onClick={() => refetch()}
          leftIcon={<RefreshCw className="h-4 w-4" />}
        >
          Làm mới
        </Button>
      </div>

      {/* Filter + Search & Sort */}
      <div className="space-y-3">
        <div className="flex flex-col sm:flex-row gap-2.5">
          <div className="relative flex-1">
            <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm theo tiêu đề công việc, tên doanh nghiệp, mã đơn..."
              className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Sắp xếp đơn ứng tuyển"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary sm:w-48"
          >
            <option value="newest">Nộp mới nhất</option>
            <option value="updated_desc">Cập nhật gần nhất</option>
            <option value="oldest">Nộp cũ nhất</option>
          </select>
        </div>

        <button
          className="flex items-center gap-1.5 text-xs font-medium text-muted hover:text-foreground transition-colors"
          onClick={() => setShowFilters((p) => !p)}
        >
          Lọc theo trạng thái
          {showFilters ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
        </button>
        {showFilters && (
          <div className="flex flex-wrap gap-2">
            {STATUS_FILTERS.map((f) => {
              const count = f.value === "ALL" ? applications.length : (statusCounts[f.value] ?? 0);
              return (
                <button
                  key={f.value}
                  onClick={() => setFilterStatus(f.value)}
                  className={`px-3 py-1.5 rounded-full text-xs font-medium border transition-all ${
                    filterStatus === f.value
                      ? "bg-primary text-white border-primary"
                      : "bg-surface text-foreground border-border hover:border-primary/50"
                  }`}
                >
                  {f.label}
                  {count > 0 && <span className="ml-1 opacity-70">({count})</span>}
                </button>
              );
            })}
          </div>
        )}
      </div>

      {/* Content */}
      {isLoading ? (
        <div className="space-y-4 animate-pulse">
          <div className="h-32 bg-slate-100 rounded-xl" />
          <div className="h-32 bg-slate-100 rounded-xl" />
          <div className="h-32 bg-slate-100 rounded-xl" />
        </div>
      ) : isError ? (
        <div className="text-center py-16 text-muted">
          <AlertCircle className="h-10 w-10 mx-auto mb-3 opacity-40" />
          <p className="text-sm">Không thể tải danh sách đơn ứng tuyển. Vui lòng thử lại.</p>
          <Button variant="outline" size="sm" className="mt-3" onClick={() => refetch()}>
            Thử lại
          </Button>
        </div>
      ) : filteredApplications.length === 0 ? (
        <div className="text-center py-16 text-muted">
          <FileText className="h-12 w-12 mx-auto mb-3 opacity-30" />
          <p className="font-medium text-sm text-foreground">Chưa có đơn ứng tuyển nào</p>
          <p className="text-xs mt-1">
            {filterStatus !== "ALL"
              ? "Không có đơn nào ở trạng thái này."
              : "Hãy tìm kiếm việc làm phù hợp và nộp đơn ngay!"}
          </p>
          {filterStatus !== "ALL" && (
            <Button
              variant="outline"
              size="sm"
              className="mt-3"
              onClick={() => setFilterStatus("ALL")}
            >
              Xem tất cả
            </Button>
          )}
        </div>
      ) : (
        <div className="space-y-3">
          <p className="text-xs text-muted">
            Hiển thị <span className="font-semibold text-foreground">{filteredApplications.length}</span> đơn
          </p>
          {filteredApplications.map((app) => (
            <ApplicationCard
              key={app.id}
              app={app}
              onViewDetail={setDetailId}
              onWithdraw={setWithdrawId}
            />
          ))}
        </div>
      )}

      {/* Detail Modal */}
      {detailId && (
        <DetailModal
          applicationId={detailId}
          onClose={() => setDetailId(null)}
          onWithdraw={(id) => {
            setDetailId(null);
            setWithdrawId(id);
          }}
        />
      )}

      {/* Withdraw Modal */}
      <WithdrawModal
        key={withdrawId ?? "closed"}
        applicationId={withdrawId}
        onClose={() => setWithdrawId(null)}
        onConfirm={(id, reason) => withdrawMutation.mutate({ id, reason })}
        isPending={withdrawMutation.isPending}
      />
    </div>
  );
}

export default CandidateRecruitmentsPage;
