import { useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertTriangle,
  Ban,
  Building2,
  CheckCircle2,
  Clock,
  ExternalLink,
  Eye,
  Plus,
  RefreshCw,
  Search,
  ShieldAlert,
  UserCheck,
  UserMinus,
  UserPlus,
} from "lucide-react";
import { toast } from "sonner";
import {
  COMPLAINT_STATUS_META,
  PROPOSED_ACTION_META,
  VIOLATION_META,
  internComplaintsApi,
  type ComplaintStatus,
  type InternComplaintResponse,
  type ViolationType,
} from "../../api/endpoints/internComplaints.api";
import { hrJobsApi } from "../../api/endpoints/hrJobs.api";
import { ComplaintTimelineModal } from "../../components/ioc/ComplaintTimelineModal";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { cn } from "../../utils/cn";
import { shouldToastInCatch } from "@/utils/jobSafety";

type FilterTab =
  | "ALL"
  | "PENDING_STAFF_REVIEW"
  | "IN_PROGRESS"
  | "EXECUTED"
  | "CLOSED";

const FILTER_TABS: { key: FilterTab; label: string }[] = [
  { key: "ALL", label: "Tất cả" },
  { key: "PENDING_STAFF_REVIEW", label: "Chờ Staff duyệt" },
  { key: "IN_PROGRESS", label: "Đang xử lý với Mentor" },
  { key: "EXECUTED", label: "Đã thực thi" },
  { key: "CLOSED", label: "Từ chối / Đã hủy" },
];

const IN_PROGRESS_STATUSES: ComplaintStatus[] = [
  "ASSIGNED_TO_MENTOR",
  "PENDING_STAFF_APPROVAL",
  "REVISION_REQUIRED",
  "EXECUTION_FAILED",
];

const OPEN_STATUSES = new Set<ComplaintStatus>([
  "PENDING_STAFF_REVIEW",
  "ASSIGNED_TO_MENTOR",
  "PENDING_STAFF_APPROVAL",
  "REVISION_REQUIRED",
  "EXECUTION_FAILED",
]);

function extractErrorMessage(err: unknown, fallback: string): string {
  const e = err as { response?: { data?: { message?: string } }; message?: string };
  return e?.response?.data?.message || e?.message || fallback;
}

function formatDateTime(value?: string | null): string {
  if (!value) return "—";
  const d = new Date(value);
  return Number.isNaN(d.getTime())
    ? value
    : d.toLocaleString("vi-VN", {
        hour: "2-digit",
        minute: "2-digit",
        day: "2-digit",
        month: "2-digit",
        year: "numeric",
      });
}

export function HrInternComplaintsPage() {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<FilterTab>("ALL");
  const [keyword, setKeyword] = useState("");
  const [violationFilter, setViolationFilter] = useState<ViolationType | "">("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [selectedComplaint, setSelectedComplaint] = useState<InternComplaintResponse | null>(null);
  const [cancellingComplaint, setCancellingComplaint] = useState<InternComplaintResponse | null>(null);
  const [cancelReason, setCancelReason] = useState("");

  // Create Complaint Modal State
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [selectedJobId, setSelectedJobId] = useState("");
  const [selectedInternId, setSelectedInternId] = useState("");
  const [violationType, setViolationType] = useState<ViolationType>("POLICY_VIOLATION");
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [evidenceNote, setEvidenceNote] = useState("");

  const {
    data: complaints = [],
    isLoading,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: ["hr", "intern-complaints"],
    queryFn: async () => (await internComplaintsApi.listHrComplaints({ size: 100 })).data?.items ?? [],
  });

  const { data: privateApprovedJobs = [], isLoading: loadingJobs } = useQuery({
    queryKey: ["hr", "jobs", "private-approved-for-complaint"],
    queryFn: async () => {
      const res = await hrJobsApi.getMyJobs({ visibility: "PRIVATE", status: "APPROVED", size: 100 });
      return res.data?.items ?? [];
    },
    enabled: isCreateOpen,
  });

  const { data: selectedJobEnrolled, isLoading: loadingInterns } = useQuery({
    queryKey: ["hr", "jobs", "enrolled-interns", selectedJobId],
    queryFn: async () => (await hrJobsApi.getEnrolledInterns(selectedJobId)).data ?? null,
    enabled: isCreateOpen && Boolean(selectedJobId),
  });

  const activeInterns = useMemo(
    () => (selectedJobEnrolled?.interns ?? []).filter((item) => item.status === "ACTIVE"),
    [selectedJobEnrolled]
  );

  const openComplaintKeys = useMemo(() => {
    const keys = new Set<string>();
    for (const c of complaints) {
      if (OPEN_STATUSES.has(c.status)) {
        keys.add(`${c.jobId}:${c.violatingUserId}`);
      }
    }
    return keys;
  }, [complaints]);

  const counts = useMemo(() => {
    let pendingStaff = 0;
    let inProgress = 0;
    let executed = 0;
    let closed = 0;
    for (const c of complaints) {
      if (c.status === "PENDING_STAFF_REVIEW") pendingStaff++;
      else if (IN_PROGRESS_STATUSES.includes(c.status)) inProgress++;
      else if (c.status === "EXECUTED") executed++;
      else closed++;
    }
    return {
      ALL: complaints.length,
      PENDING_STAFF_REVIEW: pendingStaff,
      IN_PROGRESS: inProgress,
      EXECUTED: executed,
      CLOSED: closed,
    };
  }, [complaints]);

  const filteredComplaints = useMemo(() => {
    const q = keyword.trim().toLowerCase();
    const list = complaints.filter((c) => {
      if (activeTab === "PENDING_STAFF_REVIEW" && c.status !== "PENDING_STAFF_REVIEW") return false;
      if (activeTab === "IN_PROGRESS" && !IN_PROGRESS_STATUSES.includes(c.status)) return false;
      if (activeTab === "EXECUTED" && c.status !== "EXECUTED") return false;
      if (activeTab === "CLOSED" && c.status !== "REJECTED_BY_STAFF" && c.status !== "CANCELLED") return false;
      if (violationFilter && (c.effectiveViolationType || c.violationType) !== violationFilter) return false;
      if (!q) return true;
      return [
        c.title,
        c.jobTitle,
        c.iocBatchId,
        c.violatingUserName,
        c.violatingUserEmail,
        c.mentorName,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase()
        .includes(q);
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "title_asc") {
        return (a.title || "").localeCompare(b.title || "", "vi");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [complaints, activeTab, keyword, violationFilter, sortBy]);

  const resetCreateForm = () => {
    setSelectedJobId("");
    setSelectedInternId("");
    setViolationType("POLICY_VIOLATION");
    setTitle("");
    setDescription("");
    setEvidenceNote("");
  };

  const createMutation = useMutation({
    mutationFn: () =>
      internComplaintsApi.createHrComplaint({
        jobId: selectedJobId,
        violatingUserId: selectedInternId,
        violationType,
        title: title.trim(),
        description: description.trim(),
        evidenceNote: evidenceNote.trim() || undefined,
      }),
    onSuccess: () => {
      toast.success("Đã gửi đơn khiếu nại học viên tới Cán bộ vận hành (Staff)");
      setIsCreateOpen(false);
      resetCreateForm();
      queryClient.invalidateQueries({ queryKey: ["hr", "intern-complaints"] });
    },
    onError: (err) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể gửi đơn khiếu nại"));
      }
    },
  });

  const cancelMutation = useMutation({
    mutationFn: () => {
      if (!cancellingComplaint) throw new Error("Thiếu thông tin đơn");
      return internComplaintsApi.cancelComplaint(
        cancellingComplaint.id,
        cancelReason.trim() || "HR chủ động rút đơn khiếu nại"
      );
    },
    onSuccess: () => {
      toast.success("Đã hủy đơn khiếu nại");
      setCancellingComplaint(null);
      setCancelReason("");
      queryClient.invalidateQueries({ queryKey: ["hr", "intern-complaints"] });
    },
    onError: (err) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể hủy đơn khiếu nại"));
      }
    },
  });

  const canSubmitCreate =
    Boolean(selectedJobId) &&
    Boolean(selectedInternId) &&
    title.trim().length >= 3 &&
    description.trim().length >= 5 &&
    !openComplaintKeys.has(`${selectedJobId}:${selectedInternId}`);

  return (
    <div className="w-full space-y-4">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <ShieldAlert className="h-5 w-5 text-rose-600" />
            Khiếu nại học viên thực tập IOC
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Gửi báo cáo vi phạm học viên trên JD Nội bộ → Staff thẩm định & chuyển Mentor quản lý trực tiếp xử lý → Staff phê duyệt thực thi.
          </p>
        </div>
        <div className="flex items-center gap-2.5 shrink-0">
          <Button
            variant="outline"
            onClick={() => refetch()}
            disabled={isFetching}
          >
            <RefreshCw className={cn("h-4 w-4 mr-1.5", isFetching && "animate-spin")} />
            Làm mới
          </Button>
          <Button onClick={() => setIsCreateOpen(true)}>
            <Plus className="h-4 w-4 mr-1.5" />
            Tạo khiếu nại mới
          </Button>
        </div>
      </div>

      {/* KPI Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Tổng đơn đã gửi</p>
              <p className="text-2xl font-bold text-foreground mt-1">{counts.ALL}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-slate-100 text-slate-700 flex items-center justify-center">
              <ShieldAlert className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Chờ Staff duyệt</p>
              <p className="text-2xl font-bold text-amber-700 mt-1">{counts.PENDING_STAFF_REVIEW}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center">
              <Clock className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Mentor & Staff đang xử lý</p>
              <p className="text-2xl font-bold text-blue-700 mt-1">{counts.IN_PROGRESS}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-blue-50 text-blue-600 flex items-center justify-center">
              <UserCheck className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Đã thực thi</p>
              <p className="text-2xl font-bold text-emerald-700 mt-1">{counts.EXECUTED}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center">
              <CheckCircle2 className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Filter Tabs + Search, Violation Filter & Sort */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          {FILTER_TABS.map((tab) => {
            const active = activeTab === tab.key;
            return (
              <button
                key={tab.key}
                type="button"
                onClick={() => setActiveTab(tab.key)}
                className={cn(
                  "px-3.5 py-2 rounded-xl text-sm font-medium transition-colors cursor-pointer flex items-center gap-2 border",
                  active
                    ? "bg-primary text-white border-primary shadow-xs"
                    : "bg-surface text-foreground border-border hover:bg-slate-50"
                )}
              >
                <span>{tab.label}</span>
                <span
                  className={cn(
                    "text-xs px-1.5 py-0.5 rounded-full font-semibold",
                    active ? "bg-white/20 text-white" : "bg-slate-100 text-slate-600"
                  )}
                >
                  {counts[tab.key]}
                </span>
              </button>
            );
          })}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 sm:w-56">
            <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Tìm tiêu đề, học viên, JD..."
              className="w-full rounded-xl border border-border bg-surface text-foreground pl-9 pr-3 py-2 text-xs outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Lọc loại vi phạm"
            value={violationFilter}
            onChange={(e) => setViolationFilter(e.target.value as ViolationType | "")}
            className="rounded-xl border border-border bg-surface text-foreground px-3 py-2 text-xs outline-none focus:border-primary"
          >
            <option value="">Tất cả loại vi phạm</option>
            {(Object.keys(VIOLATION_META) as ViolationType[]).map((vt) => (
              <option key={vt} value={vt}>
                {VIOLATION_META[vt].label}
              </option>
            ))}
          </select>
          <select
            aria-label="Sắp xếp khiếu nại"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-xl border border-border bg-surface text-foreground px-3 py-2 text-xs outline-none focus:border-primary"
          >
            <option value="newest">Mới nhất</option>
            <option value="oldest">Cũ nhất</option>
            <option value="title_asc">Tiêu đề A → Z</option>
          </select>
        </div>
      </div>

      {/* Complaint List */}
      {isLoading ? (
        <div className="space-y-3">
          <Skeleton className="h-36 w-full rounded-2xl" />
          <Skeleton className="h-36 w-full rounded-2xl" />
        </div>
      ) : filteredComplaints.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-3">
            <div className="h-12 w-12 rounded-2xl bg-slate-100 text-slate-500 flex items-center justify-center mx-auto">
              <ShieldAlert className="h-6 w-6" />
            </div>
            <p className="font-semibold text-foreground">Chưa có đơn khiếu nại nào trong mục này</p>
            <p className="text-sm text-muted max-w-md mx-auto">
              Bạn có thể tạo đơn khiếu nại ngay tại đây hoặc trực tiếp từ danh sách học viên trong trang chi tiết JD Nội bộ đã duyệt.
            </p>
            <Button onClick={() => setIsCreateOpen(true)}>
              <Plus className="h-4 w-4 mr-1.5" />
              Tạo đơn khiếu nại
            </Button>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {filteredComplaints.map((c) => {
            const statusMeta = COMPLAINT_STATUS_META[c.status];
            const violationMeta = VIOLATION_META[c.effectiveViolationType] ?? VIOLATION_META.POLICY_VIOLATION;
            const actionMeta = c.proposedAction ? PROPOSED_ACTION_META[c.proposedAction] : null;
            return (
              <Card key={c.id} className="hover:border-slate-300 transition-colors">
                <CardContent className="p-5 space-y-4">
                  <div className="flex flex-col md:flex-row md:items-start md:justify-between gap-3">
                    <div className="space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className={cn("text-xs font-semibold px-2.5 py-0.5 rounded-full border", violationMeta.badgeClass)}>
                          {violationMeta.label}
                        </span>
                        <span className={cn("text-xs font-medium px-2.5 py-0.5 rounded-full border", statusMeta.badgeClass)}>
                          {statusMeta.label}
                        </span>
                        {c.revisionRound > 1 && (
                          <span className="text-xs px-2 py-0.5 rounded-full bg-slate-100 text-slate-700 border border-slate-200">
                            Vòng xử lý #{c.revisionRound}
                          </span>
                        )}
                      </div>
                      <h3 className="text-base font-semibold text-foreground">{c.title}</h3>
                      <p className="text-sm text-muted line-clamp-2">{c.description}</p>
                    </div>
                    <div className="text-xs text-muted shrink-0 md:text-right">
                      <p>Tạo lúc: {formatDateTime(c.createdAt)}</p>
                      {c.executedAt && (
                        <p className="text-emerald-700 font-medium mt-0.5">
                          Thực thi: {formatDateTime(c.executedAt)}
                        </p>
                      )}
                    </div>
                  </div>

                  {/* Metadata Row */}
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs bg-slate-50/80 rounded-xl p-3 border border-border-subtle">
                    <div className="flex items-start gap-2">
                      <UserMinus className="h-4 w-4 text-rose-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">Học viên bị khiếu nại</span>
                        <span className="font-semibold text-foreground">
                          {c.violatingUserName || c.violatingUserEmail || c.violatingUserId}
                        </span>
                      </div>
                    </div>
                    <div className="flex items-start gap-2">
                      <UserCheck className="h-4 w-4 text-emerald-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">Mentor phụ trách</span>
                        <span className="font-semibold text-foreground">
                          {c.mentorName || c.mentorEmail || "—"}
                        </span>
                      </div>
                    </div>
                    <div className="flex items-start gap-2">
                      <Building2 className="h-4 w-4 text-indigo-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">JD Nội bộ & Đợt IOC</span>
                        <Link
                          to={`/hr/jobs/${c.jobId}`}
                          className="font-semibold text-primary hover:underline inline-flex items-center gap-1"
                        >
                          <span>{c.jobTitle}</span>
                          <ExternalLink className="h-3 w-3" />
                        </Link>
                        <span className="block text-[11px] text-muted">
                          {c.iocBatchName || c.iocBatchId}
                        </span>
                      </div>
                    </div>
                  </div>

                  {/* Outcome / Status Callout */}
                  {c.status === "EXECUTED" && actionMeta && (
                    <div className="rounded-xl bg-emerald-50/80 border border-emerald-200 px-3.5 py-2.5 text-sm text-emerald-900 flex flex-wrap items-center gap-2">
                      <CheckCircle2 className="h-4 w-4 text-emerald-600 shrink-0" />
                      <span className="font-semibold">Kết quả thực thi:</span>
                      <span>{actionMeta.label}</span>
                      {c.proposedAction === "REMOVE_AND_REPLACE" && c.replacementUserName && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white border border-emerald-200 text-xs font-medium text-emerald-800">
                          <UserPlus className="h-3.5 w-3.5" />
                          Thay thế bởi: {c.replacementUserName}
                        </span>
                      )}
                    </div>
                  )}

                  {c.status === "REJECTED_BY_STAFF" && c.staffReviewNote && (
                    <div className="rounded-xl bg-slate-100 border border-slate-200 px-3.5 py-2.5 text-xs text-slate-700">
                      <span className="font-semibold">Lý do Staff từ chối:</span> {c.staffReviewNote}
                    </div>
                  )}

                  {/* Footer Actions */}
                  <div className="flex flex-wrap items-center justify-end gap-2 pt-1 border-t border-border-subtle">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setSelectedComplaint(c)}
                    >
                      <Eye className="h-4 w-4 mr-1.5" />
                      Chi tiết & Lịch sử ({c.histories?.length ?? 0})
                    </Button>
                    {c.status === "PENDING_STAFF_REVIEW" && (
                      <Button
                        variant="outline"
                        size="sm"
                        className="text-rose-600 border-rose-200 hover:bg-rose-50"
                        onClick={() => {
                          setCancellingComplaint(c);
                          setCancelReason("");
                        }}
                      >
                        <Ban className="h-4 w-4 mr-1.5" />
                        Hủy đơn
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {/* Detail & Timeline Modal */}
      <ComplaintTimelineModal
        complaint={selectedComplaint}
        onClose={() => setSelectedComplaint(null)}
      />

      {/* Create Complaint Modal */}
      <Modal
        isOpen={isCreateOpen}
        onClose={() => {
          setIsCreateOpen(false);
          resetCreateForm();
        }}
        size="lg"
        title="Tạo đơn khiếu nại học viên thực tập IOC"
        description="Chọn JD Nội bộ đã duyệt, học viên vi phạm và phân loại mức độ vi phạm để gửi Cán bộ vận hành (Staff) thẩm định."
        footer={
          <>
            <Button
              variant="outline"
              onClick={() => {
                setIsCreateOpen(false);
                resetCreateForm();
              }}
            >
              Đóng
            </Button>
            <Button
              onClick={() => createMutation.mutate()}
              disabled={!canSubmitCreate || createMutation.isPending}
            >
              {createMutation.isPending ? "Đang gửi..." : "Gửi khiếu nại tới Staff"}
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          {/* 1. Select Private Approved JD */}
          <div>
            <label className="block text-sm font-medium text-foreground mb-1.5">
              1. Chọn JD Thực tập nội bộ (Đã duyệt) <span className="text-rose-500">*</span>
            </label>
            {loadingJobs ? (
              <Skeleton className="h-10 w-full rounded-xl" />
            ) : privateApprovedJobs.length === 0 ? (
              <p className="text-xs text-amber-700 bg-amber-50 border border-amber-200 rounded-xl p-3">
                Doanh nghiệp hiện chưa có JD Nội bộ nào ở trạng thái Đã duyệt (APPROVED).
              </p>
            ) : (
              <select
                value={selectedJobId}
                onChange={(e) => {
                  setSelectedJobId(e.target.value);
                  setSelectedInternId("");
                }}
                className="w-full rounded-xl border border-border bg-white px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
              >
                <option value="">-- Chọn JD Nội bộ --</option>
                {privateApprovedJobs.map((job) => (
                  <option key={job.id} value={job.id}>
                    {job.title} {job.iocBatchName ? `(${job.iocBatchName})` : ""}
                  </option>
                ))}
              </select>
            )}
          </div>

          {/* 2. Select Active Enrolled Intern */}
          {selectedJobId && (
            <div>
              <label className="block text-sm font-medium text-foreground mb-1.5">
                2. Chọn học viên vi phạm <span className="text-rose-500">*</span>
              </label>
              {loadingInterns ? (
                <Skeleton className="h-10 w-full rounded-xl" />
              ) : activeInterns.length === 0 ? (
                <p className="text-xs text-muted bg-slate-50 border border-border rounded-xl p-3">
                  Không còn học viên nào đang hoạt động (ACTIVE) trong JD này.
                </p>
              ) : (
                <select
                  value={selectedInternId}
                  onChange={(e) => setSelectedInternId(e.target.value)}
                  className="w-full rounded-xl border border-border bg-white px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
                >
                  <option value="">-- Chọn học viên --</option>
                  {activeInterns.map((intern) => {
                    const hasOpen = openComplaintKeys.has(`${selectedJobId}:${intern.userId}`);
                    return (
                      <option
                        key={intern.userId}
                        value={intern.userId}
                        disabled={hasOpen}
                      >
                        {intern.fullName || intern.email || intern.userId}
                        {intern.email ? ` (${intern.email})` : ""}
                        {hasOpen ? " — [Đang có đơn khiếu nại mở]" : ""}
                      </option>
                    );
                  })}
                </select>
              )}
              {selectedJobEnrolled?.mentorName && (
                <p className="text-xs text-muted mt-1.5">
                  Mentor quản lý trực tiếp:{" "}
                  <strong className="text-foreground">{selectedJobEnrolled.mentorName}</strong>
                  {selectedJobEnrolled.mentorEmail ? ` (${selectedJobEnrolled.mentorEmail})` : ""}
                </p>
              )}
            </div>
          )}

          {/* 3. Violation Severity Tier */}
          <div>
            <label className="block text-sm font-medium text-foreground mb-1.5">
              3. Phân loại mức độ vi phạm <span className="text-rose-500">*</span>
            </label>
            <div className="space-y-2">
              {(["POLICY_VIOLATION", "SERIOUS_VIOLATION", "ETHICS_VIOLATION"] as ViolationType[]).map(
                (type) => {
                  const meta = VIOLATION_META[type];
                  const selected = violationType === type;
                  return (
                    <label
                      key={type}
                      className={cn(
                        "flex items-start gap-3 rounded-xl border p-3 cursor-pointer transition-colors",
                        selected
                          ? "border-primary bg-primary/5 ring-1 ring-primary/20"
                          : "border-border hover:bg-slate-50"
                      )}
                    >
                      <input
                        type="radio"
                        name="hr-violation-type"
                        checked={selected}
                        onChange={() => setViolationType(type)}
                        className="mt-1"
                      />
                      <div className="space-y-0.5">
                        <span className={cn("text-xs font-semibold px-2 py-0.5 rounded-full border inline-block", meta.badgeClass)}>
                          {meta.label}
                        </span>
                        <p className="text-xs text-muted">{meta.consequence}</p>
                      </div>
                    </label>
                  );
                }
              )}
            </div>
          </div>

          {/* 4. Title & Description */}
          <div>
            <label className="block text-sm font-medium text-foreground mb-1">
              Tiêu đề khiếu nại <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="VD: Vắng mặt không phép nhiều buổi liên tiếp / Vi phạm bảo mật source code"
              className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-foreground mb-1">
              Mô tả chi tiết hành vi vi phạm <span className="text-rose-500">*</span>
            </label>
            <textarea
              rows={4}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Mô tả rõ thời gian, bối cảnh, mức độ ảnh hưởng và các lần đã nhắc nhở (nếu có)..."
              className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-foreground mb-1">
              Minh chứng / Link tài liệu đối chiếu (không bắt buộc)
            </label>
            <textarea
              rows={2}
              value={evidenceNote}
              onChange={(e) => setEvidenceNote(e.target.value)}
              placeholder="Link ảnh chụp màn hình, biên bản họp hoặc ghi chú xác nhận..."
              className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>
        </div>
      </Modal>

      {/* Cancel Complaint Modal */}
      <Modal
        isOpen={Boolean(cancellingComplaint)}
        onClose={() => setCancellingComplaint(null)}
        size="sm"
        title="Xác nhận hủy đơn khiếu nại"
        description="Bạn chỉ có thể hủy đơn khi Staff chưa bắt đầu thẩm định."
        footer={
          <>
            <Button variant="outline" onClick={() => setCancellingComplaint(null)}>
              Giữ lại đơn
            </Button>
            <Button
              variant="danger"
              onClick={() => cancelMutation.mutate()}
              disabled={cancelMutation.isPending}
            >
              {cancelMutation.isPending ? "Đang hủy..." : "Xác nhận hủy"}
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div className="rounded-xl bg-amber-50 border border-amber-200 p-3 text-xs text-amber-900 flex items-start gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5 text-amber-600" />
            <span>
              Đơn khiếu nại đối với{" "}
              <strong>{cancellingComplaint?.violatingUserName || cancellingComplaint?.violatingUserEmail}</strong> sẽ chuyển sang trạng thái Đã hủy.
            </span>
          </div>
          <div>
            <label className="block text-xs font-medium text-foreground mb-1">
              Lý do hủy đơn (không bắt buộc)
            </label>
            <textarea
              rows={3}
              value={cancelReason}
              onChange={(e) => setCancelReason(e.target.value)}
              placeholder="VD: Hai bên đã trao đổi và giải quyết nội bộ..."
              className="w-full rounded-xl border border-border px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>
        </div>
      </Modal>
    </div>
  );
}
