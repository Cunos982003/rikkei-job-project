import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertOctagon,
  AlertTriangle,
  Ban,
  Building2,
  CheckCircle2,
  Clock,
  Eye,
  MessageSquareWarning,
  RefreshCw,
  RotateCcw,
  Search,
  Send,
  ShieldAlert,
  ShieldCheck,
  UserCheck,
  UserMinus,
  UserPlus,
  XCircle,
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
import { ComplaintTimelineModal } from "../../components/ioc/ComplaintTimelineModal";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { cn } from "../../utils/cn";
import { shouldToastInCatch } from "@/utils/jobSafety";

type StaffTab = "ALL" | "STEP1" | "STEP2" | "IN_PROGRESS" | "COMPLETED" | "RESTRICTIONS";

const STAFF_TABS: { key: StaffTab; label: string }[] = [
  { key: "ALL", label: "Tất cả" },
  { key: "STEP1", label: "Chờ duyệt đơn (Vòng 1)" },
  { key: "STEP2", label: "Chờ duyệt phương án (Vòng 2)" },
  { key: "IN_PROGRESS", label: "Chờ Mentor / Lỗi thực thi" },
  { key: "COMPLETED", label: "Đã hoàn tất" },
  { key: "RESTRICTIONS", label: "Hạn chế kỷ luật" },
];

const TERMINAL_STATUSES = new Set<ComplaintStatus>([
  "EXECUTED",
  "REJECTED_BY_STAFF",
  "CANCELLED",
]);

function extractError(err: unknown, fallback: string): { status?: number; message: string } {
  const e = err as { response?: { status?: number; data?: { message?: string } }; message?: string };
  return {
    status: e?.response?.status,
    message: e?.response?.data?.message || e?.message || fallback,
  };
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

export function StaffInternComplaintsPage() {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<StaffTab>("ALL");
  const [keyword, setKeyword] = useState("");
  const [violationFilter, setViolationFilter] = useState<ViolationType | "">("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [timelineComplaint, setTimelineComplaint] = useState<InternComplaintResponse | null>(null);

  // Step 1 Review Modal
  const [step1Target, setStep1Target] = useState<InternComplaintResponse | null>(null);
  const [step1Decision, setStep1Decision] = useState<"APPROVE_TO_MENTOR" | "REJECT">("APPROVE_TO_MENTOR");
  const [step1Violation, setStep1Violation] = useState<ViolationType>("POLICY_VIOLATION");
  const [step1Note, setStep1Note] = useState("");

  // Step 2 Resolution Decision Modal
  const [step2Target, setStep2Target] = useState<InternComplaintResponse | null>(null);
  const [step2Decision, setStep2Decision] = useState<"APPROVE_AND_EXECUTE" | "REJECT_FOR_REVISION">("APPROVE_AND_EXECUTE");
  const [step2Violation, setStep2Violation] = useState<ViolationType>("POLICY_VIOLATION");
  const [step2ApprovalNote, setStep2ApprovalNote] = useState("");
  const [step2RejectionReason, setStep2RejectionReason] = useState("");
  const [step2Suggestion, setStep2Suggestion] = useState("");
  const [step2ConflictError, setStep2ConflictError] = useState<string | null>(null);

  // Cancel Modal
  const [cancelTarget, setCancelTarget] = useState<InternComplaintResponse | null>(null);
  const [cancelReason, setCancelReason] = useState("");

  const {
    data: complaints = [],
    isLoading,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: ["staff", "intern-complaints"],
    queryFn: async () => (await internComplaintsApi.listStaffComplaints({ size: 100 })).data?.items ?? [],
  });

  const {
    data: restrictions = [],
    isLoading: isRestrictionsLoading,
    refetch: refetchRestrictions,
  } = useQuery({
    queryKey: ["staff", "intern-restrictions"],
    queryFn: async () => (await internComplaintsApi.listActiveRestrictions()).data ?? [],
  });

  const liftRestrictionMutation = useMutation({
    mutationFn: (id: string) => internComplaintsApi.liftRestriction(id),
    onSuccess: () => {
      toast.success("Đã gỡ bỏ hạn chế thực tập cho học viên.");
      void queryClient.invalidateQueries({ queryKey: ["staff", "intern-restrictions"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractError(err, "Không thể gỡ bỏ hạn chế thực tập.").message);
      }
    },
  });

  const counts = useMemo(() => {
    let step1 = 0;
    let step2 = 0;
    let inProgress = 0;
    let completed = 0;
    for (const c of complaints) {
      if (c.status === "PENDING_STAFF_REVIEW") step1++;
      else if (c.status === "PENDING_STAFF_APPROVAL") step2++;
      else if (
        c.status === "ASSIGNED_TO_MENTOR" ||
        c.status === "REVISION_REQUIRED" ||
        c.status === "EXECUTION_FAILED"
      ) {
        inProgress++;
      } else {
        completed++;
      }
    }
    return {
      ALL: complaints.length,
      STEP1: step1,
      STEP2: step2,
      IN_PROGRESS: inProgress,
      COMPLETED: completed,
      RESTRICTIONS: restrictions.length,
    };
  }, [complaints, restrictions.length]);

  const filtered = useMemo(() => {
    const q = keyword.trim().toLowerCase();
    const list = complaints.filter((c) => {
      if (activeTab === "STEP1" && c.status !== "PENDING_STAFF_REVIEW") return false;
      if (activeTab === "STEP2" && c.status !== "PENDING_STAFF_APPROVAL") return false;
      if (
        activeTab === "IN_PROGRESS" &&
        c.status !== "ASSIGNED_TO_MENTOR" &&
        c.status !== "REVISION_REQUIRED" &&
        c.status !== "EXECUTION_FAILED"
      ) {
        return false;
      }
      if (activeTab === "COMPLETED" && !TERMINAL_STATUSES.has(c.status)) return false;
      if (violationFilter && (c.effectiveViolationType || c.violationType) !== violationFilter) {
        return false;
      }

      if (!q) return true;
      const haystack = [
        c.title,
        c.companyName,
        c.jobTitle,
        c.iocBatchId,
        c.iocBatchName,
        c.violatingUserName,
        c.violatingUserEmail,
        c.mentorName,
        c.mentorEmail,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase();
      return haystack.includes(q);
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

  const filteredRestrictions = useMemo(() => {
    const q = keyword.trim().toLowerCase();
    const list = q
      ? restrictions.filter((r) =>
          [r.userId, r.restrictionType, r.scopeBatchId, r.reason]
            .filter(Boolean)
            .join(" ")
            .toLowerCase()
            .includes(q)
        )
      : [...restrictions];
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "title_asc") {
        return (a.userId || "").localeCompare(b.userId || "");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [restrictions, keyword, sortBy]);

  const openStep1Modal = (c: InternComplaintResponse) => {
    setStep1Target(c);
    setStep1Decision("APPROVE_TO_MENTOR");
    setStep1Violation(c.effectiveViolationType || c.violationType);
    setStep1Note("");
  };

  const openStep2Modal = (
    c: InternComplaintResponse,
    defaultDecision: "APPROVE_AND_EXECUTE" | "REJECT_FOR_REVISION" = "APPROVE_AND_EXECUTE"
  ) => {
    setStep2Target(c);
    setStep2Decision(defaultDecision);
    setStep2Violation(c.effectiveViolationType || c.violationType);
    setStep2ApprovalNote("");
    setStep2RejectionReason("");
    setStep2Suggestion("");
    setStep2ConflictError(null);
  };

  const step1Mutation = useMutation({
    mutationFn: () => {
      if (!step1Target) throw new Error("Thiếu thông tin đơn");
      return internComplaintsApi.staffReviewStep1(step1Target.id, {
        decision: step1Decision,
        confirmedViolationType: step1Decision === "APPROVE_TO_MENTOR" ? step1Violation : undefined,
        note: step1Note.trim() || undefined,
      });
    },
    onSuccess: () => {
      toast.success(
        step1Decision === "APPROVE_TO_MENTOR"
          ? "Đã duyệt đơn và chuyển tới Mentor quản lý trực tiếp"
          : "Đã từ chối đơn khiếu nại và thông báo tới HR"
      );
      setStep1Target(null);
      queryClient.invalidateQueries({ queryKey: ["staff", "intern-complaints"] });
    },
    onError: (err) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractError(err, "Không thể xử lý bước duyệt đơn").message);
      }
    },
  });

  const step2Mutation = useMutation({
    mutationFn: () => {
      if (!step2Target) throw new Error("Thiếu thông tin đơn");
      return internComplaintsApi.staffResolutionDecision(step2Target.id, {
        decision: step2Decision,
        confirmedViolationType: step2Decision === "APPROVE_AND_EXECUTE" ? step2Violation : undefined,
        approvalNote: step2Decision === "APPROVE_AND_EXECUTE" ? step2ApprovalNote.trim() || undefined : undefined,
        rejectionReason: step2Decision === "REJECT_FOR_REVISION" ? step2RejectionReason.trim() : undefined,
        suggestion: step2Decision === "REJECT_FOR_REVISION" ? step2Suggestion.trim() || undefined : undefined,
      });
    },
    onSuccess: (res) => {
      const updated = res.data;
      if (step2Decision === "REJECT_FOR_REVISION") {
        toast.success("Đã từ chối phương án và gửi yêu cầu làm lại kèm đề xuất tới Mentor");
      } else if (updated?.status === "EXECUTION_FAILED") {
        toast.error("Phê duyệt ghi nhận nhưng đồng bộ thực thi gặp lỗi kỹ thuật. Bạn có thể bấm Thử thực thi lại.");
      } else {
        toast.success("Đã phê duyệt & thực thi thành công! Hệ thống đã gửi 2 thông báo tới HR và Mentor.");
      }
      setStep2Target(null);
      setStep2ConflictError(null);
      queryClient.invalidateQueries({ queryKey: ["staff", "intern-complaints"] });
    },
    onError: (err) => {
      const info = extractError(err, "Không thể xử lý phương án của Mentor");
      if (info.status === 409 && step2Decision === "APPROVE_AND_EXECUTE") {
        setStep2ConflictError(info.message);
      }
      if (shouldToastInCatch(err)) {
        toast.error(info.message);
      }
    },
  });

  const retryMutation = useMutation({
    mutationFn: (id: string) => internComplaintsApi.retryExecution(id),
    onSuccess: (res) => {
      if (res.data?.status === "EXECUTED") {
        toast.success("Thử thực thi lại thành công! Đã gửi 2 thông báo tới HR và Mentor.");
      } else {
        toast.error("Thực thi lại vẫn gặp lỗi kỹ thuật. Vui lòng kiểm tra chi tiết lỗi.");
      }
      queryClient.invalidateQueries({ queryKey: ["staff", "intern-complaints"] });
    },
    onError: (err) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractError(err, "Không thể thử thực thi lại").message);
      }
    },
  });

  const cancelMutation = useMutation({
    mutationFn: () => {
      if (!cancelTarget) throw new Error("Thiếu thông tin đơn");
      return internComplaintsApi.cancelComplaint(
        cancelTarget.id,
        cancelReason.trim() || "Staff hủy đơn khiếu nại"
      );
    },
    onSuccess: () => {
      toast.success("Đã hủy đơn khiếu nại và mở khóa trạng thái cho học viên");
      setCancelTarget(null);
      setCancelReason("");
      queryClient.invalidateQueries({ queryKey: ["staff", "intern-complaints"] });
    },
    onError: (err) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractError(err, "Không thể hủy đơn khiếu nại").message);
      }
    },
  });

  const step1Valid = step1Decision === "APPROVE_TO_MENTOR" || step1Note.trim().length >= 3;
  const step2Valid =
    step2Decision === "APPROVE_AND_EXECUTE" || step2RejectionReason.trim().length >= 3;

  return (
    <div className="w-full space-y-4">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-primary" />
            Quản lý & Phê duyệt Khiếu nại Học viên IOC
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Vòng 1: Thẩm định đơn từ HR & chuyển Mentor phụ trách • Vòng 2: Phê duyệt phương án của Mentor để thực thi (tự động gửi thông báo tới HR & Mentor) hoặc trả lại Mentor kèm lý do & đề xuất.
          </p>
        </div>
        <Button variant="outline" onClick={() => refetch()} disabled={isFetching}>
          <RefreshCw className={cn("h-4 w-4 mr-1.5", isFetching && "animate-spin")} />
          Làm mới
        </Button>
      </div>

      {/* KPI Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Chờ duyệt đơn (Vòng 1)</p>
              <p className="text-2xl font-bold text-amber-700 mt-1">{counts.STEP1}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center">
              <Clock className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Chờ duyệt phương án (Vòng 2)</p>
              <p className="text-2xl font-bold text-indigo-700 mt-1">{counts.STEP2}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center">
              <ShieldAlert className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Chờ Mentor / Lỗi thực thi</p>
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
              <p className="text-xs text-muted">Đã hoàn tất</p>
              <p className="text-2xl font-bold text-emerald-700 mt-1">{counts.COMPLETED}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center">
              <CheckCircle2 className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Filter Tabs + Search */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          {STAFF_TABS.map((tab) => {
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
                    : "bg-surface text-foreground border-border hover:bg-background/60"
                )}
              >
                <span>{tab.label}</span>
                <span
                  className={cn(
                    "text-xs px-1.5 py-0.5 rounded-full font-semibold",
                    active ? "bg-white/20 text-white" : "bg-slate-100 text-muted"
                  )}
                >
                  {counts[tab.key]}
                </span>
              </button>
            );
          })}
        </div>

        <div className="flex flex-wrap items-center gap-2 w-full lg:w-auto">
          <div className="relative flex-1 lg:w-64">
            <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Tìm công ty, học viên, mentor, JD..."
              className="w-full rounded-xl border border-border bg-surface text-foreground pl-9 pr-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>
          {activeTab !== "RESTRICTIONS" && (
            <select
              aria-label="Lọc theo loại vi phạm"
              value={violationFilter}
              onChange={(e) => setViolationFilter(e.target.value as ViolationType | "")}
              className="rounded-xl border border-border bg-surface text-foreground px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
            >
              <option value="">Tất cả loại vi phạm</option>
              {(Object.keys(VIOLATION_META) as ViolationType[]).map((vt) => (
                <option key={vt} value={vt}>
                  {VIOLATION_META[vt].label}
                </option>
              ))}
            </select>
          )}
          <select
            aria-label="Sắp xếp danh sách khiếu nại"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-xl border border-border bg-surface text-foreground px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
          >
            <option value="newest">Mới nhất</option>
            <option value="oldest">Cũ nhất</option>
            <option value="title_asc">Tiêu đề A → Z</option>
          </select>
        </div>
      </div>

      {/* Active Disciplinary Restrictions Tab */}
      {activeTab === "RESTRICTIONS" ? (
        isRestrictionsLoading ? (
          <div className="space-y-3">
            <Skeleton className="h-24 w-full rounded-2xl" />
            <Skeleton className="h-24 w-full rounded-2xl" />
          </div>
        ) : filteredRestrictions.length === 0 ? (
          <Card>
            <CardContent className="py-14 text-center space-y-2">
              <ShieldCheck className="h-10 w-10 text-emerald-500 mx-auto" />
              <p className="font-semibold text-foreground">Không có học viên nào đang bị hạn chế kỷ luật</p>
              <p className="text-sm text-muted">
                Các quyết định đình chỉ đợt thực tập hoặc thu hồi quyền thực tập nội bộ đang hiệu lực sẽ hiển thị tại đây.
              </p>
            </CardContent>
          </Card>
        ) : (
          <div className="space-y-3">
            <div className="flex justify-end">
              <Button
                variant="outline"
                size="sm"
                leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
                onClick={() => void refetchRestrictions()}
              >
                Làm mới danh sách hạn chế
              </Button>
            </div>
            {filteredRestrictions.map((r) => (
              <Card key={r.id}>
                <CardContent className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                  <div className="space-y-1.5 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="inline-flex items-center gap-1 rounded-full border border-rose-200 bg-rose-50 px-2.5 py-0.5 text-xs font-semibold text-rose-700">
                        <Ban className="h-3 w-3" />
                        {r.restrictionType === "GLOBAL_INTERNAL_REVOKED"
                          ? "Thu hồi quyền thực tập nội bộ"
                          : r.restrictionType === "BATCH_SUSPENDED"
                          ? `Đình chỉ đợt ${r.scopeBatchId || "IOC"}`
                          : r.restrictionType}
                      </span>
                      <span className="text-xs font-mono text-muted">User ID: {r.userId}</span>
                      {r.createdAt && (
                        <span className="text-xs text-muted">• Áp dụng: {formatDateTime(r.createdAt)}</span>
                      )}
                    </div>
                    <p className="text-sm text-foreground">{r.reason || "Hạn chế do xử lý khiếu nại kỷ luật thực tập."}</p>
                  </div>
                  <Button
                    variant="outline"
                    size="sm"
                    leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
                    isLoading={liftRestrictionMutation.isPending && liftRestrictionMutation.variables === r.id}
                    onClick={() => liftRestrictionMutation.mutate(r.id)}
                  >
                    Gỡ hạn chế
                  </Button>
                </CardContent>
              </Card>
            ))}
          </div>
        )
      ) : isLoading ? (
        <div className="space-y-3">
          <Skeleton className="h-40 w-full rounded-2xl" />
          <Skeleton className="h-40 w-full rounded-2xl" />
        </div>
      ) : filtered.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-2">
            <ShieldCheck className="h-10 w-10 text-slate-400 mx-auto" />
            <p className="font-semibold text-foreground">Không có đơn khiếu nại nào phù hợp bộ lọc</p>
            <p className="text-sm text-muted">
              Các đơn khiếu nại học viên vi phạm do HR gửi lên sẽ xuất hiện tại đây.
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {filtered.map((c) => {
            const statusMeta = COMPLAINT_STATUS_META[c.status];
            const violationMeta = VIOLATION_META[c.effectiveViolationType] ?? VIOLATION_META.POLICY_VIOLATION;
            const actionMeta = c.proposedAction ? PROPOSED_ACTION_META[c.proposedAction] : null;
            const isTerminal = TERMINAL_STATUSES.has(c.status);

            return (
              <Card
                key={c.id}
                className={cn(
                  "transition-colors",
                  c.status === "PENDING_STAFF_REVIEW" && "border-amber-200/90",
                  c.status === "PENDING_STAFF_APPROVAL" && "border-indigo-200/90",
                  c.status === "EXECUTION_FAILED" && "border-rose-300"
                )}
              >
                <CardContent className="p-5 space-y-4">
                  {/* Top Row */}
                  <div className="flex flex-col md:flex-row md:items-start md:justify-between gap-3">
                    <div className="space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className={cn("text-xs font-semibold px-2.5 py-0.5 rounded-full border", violationMeta.badgeClass)}>
                          {violationMeta.label}
                        </span>
                        <span className={cn("text-xs font-medium px-2.5 py-0.5 rounded-full border", statusMeta.badgeClass)}>
                          {statusMeta.label}
                        </span>
                        {c.revisionRound > 0 && (
                          <span className="text-xs px-2 py-0.5 rounded-full bg-slate-100 text-foreground/90 border border-border">
                            Vòng xử lý #{c.revisionRound}
                          </span>
                        )}
                      </div>
                      <h3 className="text-base font-semibold text-foreground">{c.title}</h3>
                      <p className="text-sm text-muted line-clamp-2">{c.description}</p>
                    </div>
                    <div className="text-xs text-muted shrink-0 md:text-right">
                      <p>Tạo lúc: {formatDateTime(c.createdAt)}</p>
                      <p>Cập nhật: {formatDateTime(c.updatedAt)}</p>
                    </div>
                  </div>

                  {/* Context Grid */}
                  <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs bg-background/60 rounded-xl p-3 border border-border-subtle">
                    <div className="flex items-start gap-2">
                      <Building2 className="h-4 w-4 text-sky-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">Doanh nghiệp & JD</span>
                        <span className="font-semibold text-foreground">{c.companyName}</span>
                        <span className="block text-muted">{c.jobTitle}</span>
                        <span className="block text-[11px] text-muted">{c.iocBatchName || c.iocBatchId}</span>
                      </div>
                    </div>
                    <div className="flex items-start gap-2">
                      <UserMinus className="h-4 w-4 text-rose-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">Học viên bị khiếu nại</span>
                        <span className="font-semibold text-foreground">
                          {c.violatingUserName || c.violatingUserId}
                        </span>
                        <span className="block text-[11px] text-muted">{c.violatingUserEmail || "—"}</span>
                      </div>
                    </div>
                    <div className="flex items-start gap-2">
                      <UserCheck className="h-4 w-4 text-emerald-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">Mentor trực tiếp</span>
                        <span className="font-semibold text-foreground">{c.mentorName || "—"}</span>
                        <span className="block text-[11px] text-muted">{c.mentorEmail || "—"}</span>
                      </div>
                    </div>
                  </div>

                  {/* Mentor Proposal Preview */}
                  {actionMeta && (
                    <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 px-3.5 py-3 text-sm space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-xs font-semibold text-indigo-900">Phương án Mentor đề xuất:</span>
                        <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-indigo-100 text-indigo-800 border border-indigo-200">
                          {actionMeta.label}
                        </span>
                        {c.proposedAction === "REMOVE_AND_REPLACE" && (
                          <span className="inline-flex items-center gap-1 text-xs font-medium px-2.5 py-0.5 rounded-full bg-surface border border-indigo-200 text-indigo-900">
                            <UserPlus className="h-3.5 w-3.5" />
                            Thay thế: {c.replacementUserName || c.replacementUserEmail || c.replacementUserId}
                          </span>
                        )}
                      </div>
                      {c.mentorResolutionNote && (
                        <p className="text-xs text-foreground/90 whitespace-pre-line">{c.mentorResolutionNote}</p>
                      )}
                    </div>
                  )}

                  {/* Revision Required Info */}
                  {c.status === "REVISION_REQUIRED" && c.staffRejectionReason && (
                    <div className="rounded-xl border border-orange-200 bg-orange-50/70 px-3.5 py-2.5 text-xs text-orange-900 space-y-1">
                      <p className="font-semibold flex items-center gap-1.5">
                        <MessageSquareWarning className="h-3.5 w-3.5" />
                        Đang chờ Mentor gửi lại phương án (sau khi Staff từ chối Vòng #{c.revisionRound}):
                      </p>
                      <p><span className="font-semibold">Lý do:</span> {c.staffRejectionReason}</p>
                      {c.staffSuggestion && (
                        <p><span className="font-semibold">Đề xuất:</span> {c.staffSuggestion}</p>
                      )}
                    </div>
                  )}

                  {/* Execution Failed Callout */}
                  {c.status === "EXECUTION_FAILED" && (
                    <div className="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-3 text-xs text-rose-800 space-y-1">
                      <p className="font-semibold flex items-center gap-1.5">
                        <AlertOctagon className="h-4 w-4" />
                        Lỗi đồng bộ khi thực thi phương án:
                      </p>
                      <p className="break-words">{c.executionError || "Lỗi không xác định"}</p>
                    </div>
                  )}

                  {/* Action Footer */}
                  <div className="flex flex-wrap items-center justify-end gap-2 pt-2 border-t border-border-subtle">
                    <Button variant="outline" size="sm" onClick={() => setTimelineComplaint(c)}>
                      <Eye className="h-4 w-4 mr-1.5" />
                      Chi tiết & Lịch sử ({c.histories?.length ?? 0})
                    </Button>

                    {c.status === "PENDING_STAFF_REVIEW" && (
                      <Button size="sm" onClick={() => openStep1Modal(c)}>
                        <Send className="h-4 w-4 mr-1.5" />
                        Thẩm định & Chuyển Mentor (Vòng 1)
                      </Button>
                    )}

                    {c.status === "PENDING_STAFF_APPROVAL" && (
                      <Button size="sm" onClick={() => openStep2Modal(c, "APPROVE_AND_EXECUTE")}>
                        <ShieldCheck className="h-4 w-4 mr-1.5" />
                        Duyệt / Trả lại phương án (Vòng 2)
                      </Button>
                    )}

                    {c.status === "EXECUTION_FAILED" && (
                      <>
                        <Button
                          size="sm"
                          onClick={() => retryMutation.mutate(c.id)}
                          disabled={retryMutation.isPending}
                        >
                          <RotateCcw className="h-4 w-4 mr-1.5" />
                          Thử thực thi lại
                        </Button>
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => openStep2Modal(c, "REJECT_FOR_REVISION")}
                        >
                          <MessageSquareWarning className="h-4 w-4 mr-1.5" />
                          Đẩy lại Mentor sửa
                        </Button>
                      </>
                    )}

                    {!isTerminal && (
                      <Button
                        variant="outline"
                        size="sm"
                        className="text-rose-600 border-rose-200 hover:bg-rose-50"
                        onClick={() => {
                          setCancelTarget(c);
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

      {/* Timeline Modal */}
      <ComplaintTimelineModal
        complaint={timelineComplaint}
        onClose={() => setTimelineComplaint(null)}
      />

      {/* Step 1 Review Modal */}
      <Modal
        isOpen={Boolean(step1Target)}
        onClose={() => setStep1Target(null)}
        size="lg"
        title="Thẩm định đơn khiếu nại (Vòng 1)"
        description="Kiểm tra nội dung từ HR, xác nhận mức độ vi phạm và quyết định chuyển sang Mentor trực tiếp hay từ chối đơn."
        footer={
          <>
            <Button variant="outline" onClick={() => setStep1Target(null)}>
              Hủy
            </Button>
            <Button
              variant={step1Decision === "REJECT" ? "danger" : "primary"}
              onClick={() => step1Mutation.mutate()}
              disabled={!step1Valid || step1Mutation.isPending}
            >
              {step1Mutation.isPending
                ? "Đang xử lý..."
                : step1Decision === "APPROVE_TO_MENTOR"
                  ? "Duyệt & Chuyển Mentor"
                  : "Xác nhận từ chối đơn"}
            </Button>
          </>
        }
      >
        {step1Target && (
          <div className="space-y-4">
            <div className="rounded-xl bg-background/60 border border-border-subtle p-3.5 text-sm space-y-1.5">
              <p className="font-semibold text-foreground">{step1Target.title}</p>
              <p className="text-xs text-muted">
                {step1Target.companyName} • JD: <strong>{step1Target.jobTitle}</strong> ({step1Target.iocBatchName || step1Target.iocBatchId})
              </p>
              <p className="text-xs text-muted">
                Học viên: <strong className="text-foreground">{step1Target.violatingUserName || step1Target.violatingUserEmail}</strong>{" "}
                • Mentor trực tiếp: <strong className="text-foreground">{step1Target.mentorName || step1Target.mentorEmail}</strong>
              </p>
              <p className="text-sm text-foreground/90 whitespace-pre-line pt-1">{step1Target.description}</p>
              {step1Target.evidenceNote && (
                <p className="text-xs text-muted bg-surface rounded-lg p-2 border border-border-subtle">
                  <strong>Minh chứng:</strong> {step1Target.evidenceNote}
                </p>
              )}
            </div>

            {/* Decision Selector */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <button
                type="button"
                onClick={() => setStep1Decision("APPROVE_TO_MENTOR")}
                className={cn(
                  "rounded-xl border p-3.5 text-left transition-colors cursor-pointer",
                  step1Decision === "APPROVE_TO_MENTOR"
                    ? "border-emerald-500 bg-emerald-50/70 ring-1 ring-emerald-300"
                    : "border-border hover:bg-background/60"
                )}
              >
                <div className="flex items-center gap-2 font-semibold text-emerald-900 text-sm">
                  <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                  Duyệt & Chuyển Mentor
                </div>
                <p className="text-xs text-muted mt-1">
                  Đơn hợp lệ. Gửi thông báo tới Mentor quản lý trực tiếp để đề xuất phương án xử lý.
                </p>
              </button>

              <button
                type="button"
                onClick={() => setStep1Decision("REJECT")}
                className={cn(
                  "rounded-xl border p-3.5 text-left transition-colors cursor-pointer",
                  step1Decision === "REJECT"
                    ? "border-rose-500 bg-rose-50/70 ring-1 ring-rose-300"
                    : "border-border hover:bg-background/60"
                )}
              >
                <div className="flex items-center gap-2 font-semibold text-rose-900 text-sm">
                  <XCircle className="h-4 w-4 text-rose-600" />
                  Từ chối đơn khiếu nại
                </div>
                <p className="text-xs text-muted mt-1">
                  Chưa đủ căn cứ hoặc không thuộc phạm vi vi phạm. Thông báo kết quả lại cho HR.
                </p>
              </button>
            </div>

            {/* Severity confirmation if approving */}
            {step1Decision === "APPROVE_TO_MENTOR" && (
              <div>
                <label className="block text-sm font-medium text-foreground mb-1.5">
                  Xác nhận / Điều chỉnh mức độ vi phạm
                </label>
                <div className="space-y-2">
                  {(["POLICY_VIOLATION", "SERIOUS_VIOLATION", "ETHICS_VIOLATION"] as ViolationType[]).map((vt) => {
                    const meta = VIOLATION_META[vt];
                    return (
                      <label
                        key={vt}
                        className={cn(
                          "flex items-start gap-2.5 rounded-xl border p-2.5 cursor-pointer",
                          step1Violation === vt ? "border-primary bg-primary/5" : "border-border hover:bg-background/60"
                        )}
                      >
                        <input
                          type="radio"
                          name="staff-step1-violation"
                          checked={step1Violation === vt}
                          onChange={() => setStep1Violation(vt)}
                          className="mt-1"
                        />
                        <div>
                          <span className={cn("text-xs font-semibold px-2 py-0.5 rounded-full border", meta.badgeClass)}>
                            {meta.label}
                          </span>
                          <p className="text-xs text-muted mt-0.5">{meta.consequence}</p>
                        </div>
                      </label>
                    );
                  })}
                </div>
              </div>
            )}

            <div>
              <label className="block text-sm font-medium text-foreground mb-1">
                {step1Decision === "REJECT" ? (
                  <>
                    Lý do từ chối đơn <span className="text-rose-500">*</span>
                  </>
                ) : (
                  "Ghi chú thẩm định gửi Mentor (không bắt buộc)"
                )}
              </label>
              <textarea
                rows={3}
                value={step1Note}
                onChange={(e) => setStep1Note(e.target.value)}
                placeholder={
                  step1Decision === "REJECT"
                    ? "Nêu rõ lý do từ chối đơn khiếu nại để HR nắm được..."
                    : "Ghi chú thêm cho Mentor lưu ý khi làm việc với học viên..."
                }
                className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>
          </div>
        )}
      </Modal>

      {/* Step 2 Resolution Decision Modal */}
      <Modal
        isOpen={Boolean(step2Target)}
        onClose={() => {
          setStep2Target(null);
          setStep2ConflictError(null);
        }}
        size="lg"
        title="Phê duyệt phương án của Mentor (Vòng 2)"
        description="Xem xét phương án Mentor trình lên. Phê duyệt để hệ thống thực thi đồng bộ ngay, hoặc từ chối kèm lý do & đề xuất để đẩy lại Mentor."
        footer={
          <>
            <Button
              variant="outline"
              onClick={() => {
                setStep2Target(null);
                setStep2ConflictError(null);
              }}
            >
              Đóng
            </Button>
            <Button
              variant={step2Decision === "REJECT_FOR_REVISION" ? "danger" : "primary"}
              onClick={() => step2Mutation.mutate()}
              disabled={!step2Valid || step2Mutation.isPending}
            >
              {step2Mutation.isPending
                ? "Đang thực thi..."
                : step2Decision === "APPROVE_AND_EXECUTE"
                  ? "Phê duyệt & Thực thi ngay"
                  : "Từ chối & Đẩy lại Mentor"}
            </Button>
          </>
        }
      >
        {step2Target && (
          <div className="space-y-4">
            {/* Conflict Warning if 409 occurred */}
            {step2ConflictError && (
              <div className="rounded-xl border border-rose-300 bg-rose-50 p-3.5 text-sm text-rose-900 space-y-1.5">
                <div className="font-semibold flex items-center gap-2">
                  <AlertTriangle className="h-4 w-4 text-rose-600 shrink-0" />
                  Không thể thực thi do xung đột nghiệp vụ (409)
                </div>
                <p className="text-xs text-rose-800">{step2ConflictError}</p>
                <p className="text-xs text-rose-700 font-medium">
                  Gợi ý: Hãy chọn mục &ldquo;Từ chối &amp; Đẩy lại Mentor&rdquo; bên dưới để yêu cầu Mentor chọn học viên thay thế khác hoặc điều chỉnh phương án.
                </p>
              </div>
            )}

            {/* Mentor's Proposed Resolution Summary */}
            <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 p-4 space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="text-xs font-semibold text-indigo-900">
                  Phương án Vòng #{Math.max(1, step2Target.revisionRound)} từ Mentor {step2Target.mentorName}
                </span>
                {step2Target.proposedAction && (
                  <span className="text-xs font-semibold px-2.5 py-0.5 rounded-full bg-indigo-100 text-indigo-800 border border-indigo-200">
                    {PROPOSED_ACTION_META[step2Target.proposedAction]?.label}
                  </span>
                )}
              </div>
              <p className="text-xs text-foreground/90">
                Học viên bị khiếu nại:{" "}
                <strong>{step2Target.violatingUserName || step2Target.violatingUserEmail}</strong> tại JD{" "}
                <strong>{step2Target.jobTitle}</strong> ({step2Target.iocBatchName || step2Target.iocBatchId})
              </p>
              {step2Target.proposedAction === "REMOVE_AND_REPLACE" && (
                <div className="rounded-lg bg-surface border border-indigo-200 px-3 py-2 text-xs">
                  <span className="text-muted">Học viên thay thế Mentor đề xuất: </span>
                  <strong className="text-foreground">
                    {step2Target.replacementUserName || step2Target.replacementUserEmail || step2Target.replacementUserId}
                  </strong>
                  {step2Target.replacementUserEmail && step2Target.replacementUserName && (
                    <span className="text-muted"> ({step2Target.replacementUserEmail})</span>
                  )}
                </div>
              )}
              {step2Target.mentorResolutionNote && (
                <p className="text-sm text-foreground bg-white/80 rounded-lg p-2.5 border border-indigo-100 whitespace-pre-line">
                  {step2Target.mentorResolutionNote}
                </p>
              )}
            </div>

            {/* Staff Step 2 Decision Switch */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <button
                type="button"
                onClick={() => setStep2Decision("APPROVE_AND_EXECUTE")}
                className={cn(
                  "rounded-xl border p-3.5 text-left transition-colors cursor-pointer",
                  step2Decision === "APPROVE_AND_EXECUTE"
                    ? "border-emerald-500 bg-emerald-50/70 ring-1 ring-emerald-300"
                    : "border-border hover:bg-background/60"
                )}
              >
                <div className="flex items-center gap-2 font-semibold text-emerald-900 text-sm">
                  <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                  Phê duyệt & Thực thi ngay
                </div>
                <p className="text-xs text-muted mt-1">
                  Tự động cập nhật danh sách JD/IOC/Hồ sơ, áp chế tài theo mức vi phạm và gửi 2 thông báo (HR + Mentor).
                </p>
              </button>

              <button
                type="button"
                onClick={() => setStep2Decision("REJECT_FOR_REVISION")}
                className={cn(
                  "rounded-xl border p-3.5 text-left transition-colors cursor-pointer",
                  step2Decision === "REJECT_FOR_REVISION"
                    ? "border-orange-500 bg-orange-50/70 ring-1 ring-orange-300"
                    : "border-border hover:bg-background/60"
                )}
              >
                <div className="flex items-center gap-2 font-semibold text-orange-900 text-sm">
                  <MessageSquareWarning className="h-4 w-4 text-orange-600" />
                  Từ chối & Đẩy lại Mentor
                </div>
                <p className="text-xs text-muted mt-1">
                  Nhập lý do từ chối và đề xuất (nếu có) để Mentor xây dựng phương án mới.
                </p>
              </button>
            </div>

            {step2Decision === "APPROVE_AND_EXECUTE" ? (
              <div className="space-y-3">
                {/* Confirm final severity tier */}
                <div>
                  <label className="block text-sm font-medium text-foreground mb-1.5">
                    Mức độ vi phạm áp dụng khi thực thi
                  </label>
                  <div className="space-y-2">
                    {(["POLICY_VIOLATION", "SERIOUS_VIOLATION", "ETHICS_VIOLATION"] as ViolationType[]).map((vt) => {
                      const meta = VIOLATION_META[vt];
                      return (
                        <label
                          key={vt}
                          className={cn(
                            "flex items-start gap-2.5 rounded-xl border p-2.5 cursor-pointer",
                            step2Violation === vt ? "border-primary bg-primary/5" : "border-border hover:bg-background/60"
                          )}
                        >
                          <input
                            type="radio"
                            name="staff-step2-violation"
                            checked={step2Violation === vt}
                            onChange={() => setStep2Violation(vt)}
                            className="mt-1"
                          />
                          <div>
                            <span className={cn("text-xs font-semibold px-2 py-0.5 rounded-full border", meta.badgeClass)}>
                              {meta.label}
                            </span>
                            <p className="text-xs text-muted mt-0.5">{meta.consequence}</p>
                          </div>
                        </label>
                      );
                    })}
                  </div>
                </div>

                {/* Execution Impact Preview */}
                <div className="rounded-xl bg-emerald-50/70 border border-emerald-200 p-3.5 text-xs text-emerald-950 space-y-1">
                  <p className="font-semibold">Tóm tắt tác động tự động khi nhấn Phê duyệt &amp; Thực thi:</p>
                  <ul className="list-disc pl-4 space-y-0.5">
                    {step2Target.proposedAction === "KEEP_INTERN" ? (
                      <li>Giữ nguyên học viên đang hoạt động trong JD và đợt thực tập; không áp chế tài kỷ luật.</li>
                    ) : (
                      <>
                        <li>
                          Gỡ <strong>{step2Target.violatingUserName || step2Target.violatingUserEmail}</strong> khỏi JD Nội bộ, hủy placement thực tập &amp; ẩn dự án IOC tương ứng.
                        </li>
                        <li>
                          Áp chế tài theo mức <strong>{VIOLATION_META[step2Violation].label}</strong>: {VIOLATION_META[step2Violation].consequence}
                        </li>
                        {step2Target.proposedAction === "REMOVE_AND_REPLACE" && (
                          <li>
                            Tự động ghi danh học viên thay thế{" "}
                            <strong>{step2Target.replacementUserName || step2Target.replacementUserEmail}</strong> vào JD &amp; đợt thực tập IOC này.
                          </li>
                        )}
                      </>
                    )}
                    <li>
                      Tự động gửi <strong>2 thông báo riêng biệt</strong>: (1) tới HR doanh nghiệp và (2) tới Mentor trực tiếp.
                    </li>
                  </ul>
                </div>

                <div>
                  <label className="block text-sm font-medium text-foreground mb-1">
                    Ghi chú phê duyệt (không bắt buộc)
                  </label>
                  <textarea
                    rows={2}
                    value={step2ApprovalNote}
                    onChange={(e) => setStep2ApprovalNote(e.target.value)}
                    placeholder="Ghi chú xác nhận phê duyệt lưu vào hồ sơ lịch sử..."
                    className="w-full rounded-xl border border-border px-3.5 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
                  />
                </div>
              </div>
            ) : (
              <div className="space-y-3">
                <div>
                  <label className="block text-sm font-medium text-foreground mb-1">
                    Lý do từ chối phương án <span className="text-rose-500">*</span>
                  </label>
                  <textarea
                    rows={3}
                    value={step2RejectionReason}
                    onChange={(e) => setStep2RejectionReason(e.target.value)}
                    placeholder="Nêu rõ lý do chưa duyệt phương án hiện tại của Mentor..."
                    className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium text-foreground mb-1">
                    Đề xuất hướng xử lý cho Mentor (không bắt buộc)
                  </label>
                  <textarea
                    rows={3}
                    value={step2Suggestion}
                    onChange={(e) => setStep2Suggestion(e.target.value)}
                    placeholder="VD: Đề xuất giữ lại nhân sự với cam kết kỷ luật hoặc chọn học viên thay thế có điểm Spring Boot ≥ 70..."
                    className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
                  />
                </div>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Cancel Modal */}
      <Modal
        isOpen={Boolean(cancelTarget)}
        onClose={() => setCancelTarget(null)}
        size="sm"
        title="Hủy đơn khiếu nại"
        description="Hủy đơn sẽ kết thúc luồng xử lý hiện tại và mở khóa cho phép tạo khiếu nại mới nếu cần."
        footer={
          <>
            <Button variant="outline" onClick={() => setCancelTarget(null)}>
              Đóng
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
        <div>
          <label className="block text-xs font-medium text-foreground mb-1">
            Lý do hủy đơn
          </label>
          <textarea
            rows={3}
            value={cancelReason}
            onChange={(e) => setCancelReason(e.target.value)}
            placeholder="Nhập lý do hủy đơn khiếu nại..."
            className="w-full rounded-xl border border-border px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
          />
        </div>
      </Modal>
    </div>
  );
}
