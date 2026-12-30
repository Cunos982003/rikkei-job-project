import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertTriangle,
  Building2,
  CheckCircle2,
  Clock,
  Eye,
  MessageSquareWarning,
  RefreshCw,
  Search,
  Send,
  ShieldAlert,
  UserCheck,
  UserMinus,
  UserPlus,
  X,
} from "lucide-react";
import { toast } from "sonner";
import {
  COMPLAINT_STATUS_META,
  PROPOSED_ACTION_META,
  VIOLATION_META,
  internComplaintsApi,
  type InternComplaintResponse,
  type ProposedAction,
  type ViolationType,
} from "../../api/endpoints/internComplaints.api";
import {
  internalProposalsApi,
  type CandidateEligibilityDto,
} from "../../api/endpoints/internalProposals.api";
import { ComplaintTimelineModal } from "../../components/ioc/ComplaintTimelineModal";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { cn } from "../../utils/cn";
import { shouldToastInCatch } from "@/utils/jobSafety";

type MentorTab = "ACTION_REQUIRED" | "PENDING_STAFF_APPROVAL" | "COMPLETED" | "ALL";

const MENTOR_TABS: { key: MentorTab; label: string }[] = [
  { key: "ACTION_REQUIRED", label: "Cần xử lý" },
  { key: "PENDING_STAFF_APPROVAL", label: "Chờ Staff duyệt" },
  { key: "COMPLETED", label: "Đã hoàn tất" },
  { key: "ALL", label: "Tất cả" },
];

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

export function MentorInternComplaintsPage() {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<MentorTab>("ACTION_REQUIRED");
  const [keyword, setKeyword] = useState("");
  const [violationFilter, setViolationFilter] = useState<ViolationType | "">("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [timelineComplaint, setTimelineComplaint] = useState<InternComplaintResponse | null>(null);

  // Resolution Modal State
  const [resolvingComplaint, setResolvingComplaint] = useState<InternComplaintResponse | null>(null);
  const [proposedAction, setProposedAction] = useState<ProposedAction>("REMOVE_ONLY");
  const [resolutionNote, setResolutionNote] = useState("");
  const [candidateKeyword, setCandidateKeyword] = useState("");
  const [selectedReplacement, setSelectedReplacement] = useState<CandidateEligibilityDto | null>(null);

  const {
    data: complaints = [],
    isLoading,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: ["mentor", "intern-complaints"],
    queryFn: async () => (await internComplaintsApi.listMentorComplaints(undefined, 0, 100)).data?.items ?? [],
  });

  const { data: rawCandidates = [], isLoading: loadingCandidates } = useQuery({
    queryKey: [
      "mentor",
      "complaint-replacement-candidates",
      resolvingComplaint?.iocBatchId,
      candidateKeyword,
    ],
    queryFn: async () =>
      (
        await internalProposalsApi.listCandidateEligibility({
          batchId: resolvingComplaint?.iocBatchId,
          // Không truyền jobId để hệ thống KHÔNG bỏ qua các học viên đã nằm trong chính JD hiện tại
          keyword: candidateKeyword.trim() || undefined,
        })
      ).data ?? [],
    enabled: Boolean(resolvingComplaint) && proposedAction === "REMOVE_AND_REPLACE",
  });

  // Deduplicate, loại bỏ học viên vi phạm và TỰ ĐỘNG ẨN toàn bộ học viên đang thực tập / không đủ điều kiện
  const { replacementCandidates, hiddenIneligibleCount, eligibilityByUserId } = useMemo(() => {
    const seen = new Set<string>();
    const byId = new Map<string, CandidateEligibilityDto>();
    const available: CandidateEligibilityDto[] = [];
    let hidden = 0;
    for (const c of rawCandidates) {
      if (resolvingComplaint && c.userId === resolvingComplaint.violatingUserId) continue;
      const key = (c.email || c.userId).trim().toLowerCase();
      if (seen.has(key)) continue;
      seen.add(key);
      byId.set(c.userId, c);
      if (c.eligible && !c.hasActiveInternship) {
        available.push(c);
      } else {
        hidden += 1;
      }
    }
    return { replacementCandidates: available, hiddenIneligibleCount: hidden, eligibilityByUserId: byId };
  }, [rawCandidates, resolvingComplaint]);

  const selectedReplacementEligibility = selectedReplacement
    ? eligibilityByUserId.get(selectedReplacement.userId)
    : undefined;
  const selectedReplacementInvalidReason =
    selectedReplacement && selectedReplacementEligibility && (!selectedReplacementEligibility.eligible || selectedReplacementEligibility.hasActiveInternship)
      ? selectedReplacementEligibility.ineligibleReason ||
        "Học viên này hiện đang tham gia thực tập hoặc không đủ điều kiện thay thế"
      : null;

  const counts = useMemo(() => {
    let actionRequired = 0;
    let pendingApproval = 0;
    let completed = 0;
    for (const c of complaints) {
      if (c.status === "ASSIGNED_TO_MENTOR" || c.status === "REVISION_REQUIRED") {
        actionRequired++;
      } else if (c.status === "PENDING_STAFF_APPROVAL") {
        pendingApproval++;
      } else if (c.status === "EXECUTED" || c.status === "CANCELLED") {
        completed++;
      }
    }
    return {
      ACTION_REQUIRED: actionRequired,
      PENDING_STAFF_APPROVAL: pendingApproval,
      COMPLETED: completed,
      ALL: complaints.length,
    };
  }, [complaints]);

  const filtered = useMemo(() => {
    const q = keyword.trim().toLowerCase();
    const list = complaints.filter((c) => {
      if (activeTab === "ACTION_REQUIRED" && c.status !== "ASSIGNED_TO_MENTOR" && c.status !== "REVISION_REQUIRED") {
        return false;
      }
      if (activeTab === "PENDING_STAFF_APPROVAL" && c.status !== "PENDING_STAFF_APPROVAL") {
        return false;
      }
      if (activeTab === "COMPLETED" && c.status !== "EXECUTED" && c.status !== "CANCELLED") {
        return false;
      }
      if (violationFilter && (c.effectiveViolationType || c.violationType) !== violationFilter) {
        return false;
      }
      if (!q) return true;
      return [
        c.title,
        c.companyName,
        c.jobTitle,
        c.iocBatchId,
        c.violatingUserName,
        c.violatingUserEmail,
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

  const openResolveModal = (c: InternComplaintResponse) => {
    setResolvingComplaint(c);
    setProposedAction(c.proposedAction || "REMOVE_ONLY");
    setResolutionNote(c.mentorResolutionNote || "");
    setCandidateKeyword("");
    if (c.proposedAction === "REMOVE_AND_REPLACE" && c.replacementUserId) {
      setSelectedReplacement({
        userId: c.replacementUserId,
        fullName: c.replacementUserName,
        email: c.replacementUserEmail,
        eligible: true,
        alreadyActiveInBatch: false,
        batchSuspended: false,
        globalRevoked: false,
      });
    } else {
      setSelectedReplacement(null);
    }
  };

  const proposeMutation = useMutation({
    mutationFn: () => {
      if (!resolvingComplaint) throw new Error("Thiếu thông tin đơn khiếu nại");
      return internComplaintsApi.mentorProposeResolution(resolvingComplaint.id, {
        proposedAction,
        resolutionNote: resolutionNote.trim(),
        replacementUserId:
          proposedAction === "REMOVE_AND_REPLACE" ? selectedReplacement?.userId : undefined,
      });
    },
    onSuccess: () => {
      toast.success("Đã gửi phương án xử lý lên Cán bộ vận hành (Staff) chờ phê duyệt");
      setResolvingComplaint(null);
      setSelectedReplacement(null);
      setResolutionNote("");
      queryClient.invalidateQueries({ queryKey: ["mentor", "intern-complaints"] });
    },
    onError: (err) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractErrorMessage(err, "Không thể gửi phương án xử lý"));
      }
    },
  });

  const canSubmitProposal =
    resolutionNote.trim().length >= 5 &&
    (proposedAction !== "REMOVE_AND_REPLACE" ||
      (Boolean(selectedReplacement?.userId) && !selectedReplacementInvalidReason));

  return (
    <div className="w-full space-y-4">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <ShieldAlert className="h-5 w-5 text-rose-600" />
            Khiếu nại học viên IOC từ Doanh nghiệp
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Tiếp nhận đơn khiếu nại đã được Staff thẩm định đối với học viên bạn quản lý trực tiếp, đề xuất phương án (loại bỏ, loại bỏ &amp; thay thế, hoặc giữ lại) để Staff duyệt &amp; thực thi.
          </p>
        </div>
        <Button variant="outline" onClick={() => refetch()} disabled={isFetching}>
          <RefreshCw className={cn("h-4 w-4 mr-1.5", isFetching && "animate-spin")} />
          Làm mới
        </Button>
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-3 gap-4">
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Cần Mentor xử lý / Làm lại</p>
              <p className="text-2xl font-bold text-orange-700 mt-1">{counts.ACTION_REQUIRED}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-orange-50 text-orange-600 flex items-center justify-center">
              <MessageSquareWarning className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Đã gửi — Chờ Staff duyệt</p>
              <p className="text-2xl font-bold text-indigo-700 mt-1">{counts.PENDING_STAFF_APPROVAL}</p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center">
              <Clock className="h-5 w-5" />
            </div>
          </CardContent>
        </Card>
        <Card className="col-span-2 lg:col-span-1">
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs text-muted">Đã thực thi</p>
              <p className="text-2xl font-bold text-emerald-700 mt-1">{counts.COMPLETED}</p>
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
          {MENTOR_TABS.map((tab) => {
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
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 sm:w-56">
            <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Tìm tiêu đề, học viên, công ty, JD..."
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

      {/* List */}
      {isLoading ? (
        <div className="space-y-3">
          <Skeleton className="h-40 w-full rounded-2xl" />
          <Skeleton className="h-40 w-full rounded-2xl" />
        </div>
      ) : filtered.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-2">
            <UserCheck className="h-10 w-10 text-slate-400 mx-auto" />
            <p className="font-semibold text-foreground">Không có đơn khiếu nại nào trong mục này</p>
            <p className="text-sm text-muted">
              Khi Staff thẩm định và chuyển đơn khiếu nại học viên thuộc quyền quản lý của bạn, đơn sẽ hiển thị tại đây.
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {filtered.map((c) => {
            const statusMeta = COMPLAINT_STATUS_META[c.status];
            const violationMeta = VIOLATION_META[c.effectiveViolationType] ?? VIOLATION_META.POLICY_VIOLATION;
            const actionMeta = c.proposedAction ? PROPOSED_ACTION_META[c.proposedAction] : null;
            const canRespond = c.status === "ASSIGNED_TO_MENTOR" || c.status === "REVISION_REQUIRED";

            return (
              <Card
                key={c.id}
                className={cn(
                  "transition-colors",
                  c.status === "REVISION_REQUIRED" && "border-orange-300 shadow-xs",
                  c.status === "ASSIGNED_TO_MENTOR" && "border-blue-200"
                )}
              >
                <CardContent className="p-5 space-y-4">
                  {/* Top Header */}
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
                      <p className="text-sm text-muted whitespace-pre-line">{c.description}</p>
                    </div>
                    <div className="text-xs text-muted shrink-0 md:text-right">
                      <p>Tạo lúc: {formatDateTime(c.createdAt)}</p>
                      {c.staffReviewedAt && <p>Staff chuyển: {formatDateTime(c.staffReviewedAt)}</p>}
                    </div>
                  </div>

                  {/* Staff Rejection + Suggestion Alert for REVISION_REQUIRED */}
                  {c.status === "REVISION_REQUIRED" && (
                    <div className="rounded-xl border border-orange-300 bg-orange-50 p-4 space-y-2">
                      <div className="flex items-center gap-2 text-orange-950 font-semibold text-sm">
                        <MessageSquareWarning className="h-4 w-4 text-orange-600 shrink-0" />
                        <span>Staff đã từ chối phương án Vòng #{c.revisionRound} — Vui lòng gửi phương án mới</span>
                      </div>
                      {c.staffRejectionReason && (
                        <p className="text-sm text-orange-950">
                          <span className="font-semibold">Lý do từ chối:</span> {c.staffRejectionReason}
                        </p>
                      )}
                      {c.staffSuggestion && (
                        <div className="rounded-lg bg-white/90 border border-orange-200 px-3 py-2 text-sm text-orange-900">
                          <span className="font-semibold block text-xs text-orange-700 mb-0.5">
                            Đề xuất từ Staff:
                          </span>
                          {c.staffSuggestion}
                        </div>
                      )}
                    </div>
                  )}

                  {/* Context */}
                  <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs bg-background/60 rounded-xl p-3 border border-border-subtle">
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
                      <Building2 className="h-4 w-4 text-sky-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">Doanh nghiệp & HR</span>
                        <span className="font-semibold text-foreground">{c.companyName}</span>
                        <span className="block text-[11px] text-muted">{c.hrName || "HR doanh nghiệp"}</span>
                      </div>
                    </div>
                    <div className="flex items-start gap-2">
                      <ShieldAlert className="h-4 w-4 text-indigo-600 shrink-0 mt-0.5" />
                      <div>
                        <span className="text-muted block">JD Nội bộ & Đợt IOC</span>
                        <span className="font-semibold text-foreground">{c.jobTitle}</span>
                        <span className="block text-[11px] text-muted">{c.iocBatchName || c.iocBatchId}</span>
                      </div>
                    </div>
                  </div>

                  {/* Staff Step 1 note */}
                  {c.staffReviewNote && (
                    <p className="text-xs text-muted bg-background/60 border border-border-subtle rounded-lg px-3 py-2">
                      <span className="font-semibold">Ghi chú từ Staff (Vòng 1):</span> {c.staffReviewNote}
                    </p>
                  )}

                  {/* Current Mentor Proposal Summary */}
                  {actionMeta && c.status !== "REVISION_REQUIRED" && (
                    <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 px-3.5 py-2.5 text-xs text-indigo-950 flex flex-wrap items-center gap-2">
                      <span className="font-semibold">Phương án đã gửi:</span>
                      <span className="px-2 py-0.5 rounded-full bg-indigo-100 border border-indigo-200 font-semibold">
                        {actionMeta.label}
                      </span>
                      {c.proposedAction === "REMOVE_AND_REPLACE" && c.replacementUserName && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-surface border border-indigo-200 font-medium">
                          <UserPlus className="h-3.5 w-3.5" />
                          Thay thế bởi: {c.replacementUserName}
                        </span>
                      )}
                    </div>
                  )}

                  {/* Footer */}
                  <div className="flex flex-wrap items-center justify-end gap-2 pt-2 border-t border-border-subtle">
                    <Button variant="outline" size="sm" onClick={() => setTimelineComplaint(c)}>
                      <Eye className="h-4 w-4 mr-1.5" />
                      Chi tiết & Lịch sử ({c.histories?.length ?? 0})
                    </Button>
                    {canRespond && (
                      <Button size="sm" onClick={() => openResolveModal(c)}>
                        <Send className="h-4 w-4 mr-1.5" />
                        {c.status === "REVISION_REQUIRED"
                          ? `Đề xuất phương án mới (Vòng #${c.revisionRound + 1})`
                          : "Đề xuất phương án xử lý"}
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

      {/* Mentor Propose Resolution Modal */}
      <Modal
        isOpen={Boolean(resolvingComplaint)}
        onClose={() => setResolvingComplaint(null)}
        size="lg"
        title={
          resolvingComplaint?.status === "REVISION_REQUIRED"
            ? `Gửi phương án xử lý mới (Vòng #${resolvingComplaint.revisionRound + 1})`
            : "Đề xuất phương án xử lý học viên vi phạm"
        }
        description="Phương án của bạn sẽ được gửi lên Staff thẩm định và phê duyệt trước khi hệ thống thực thi."
        footer={
          <>
            <Button variant="outline" onClick={() => setResolvingComplaint(null)}>
              Hủy
            </Button>
            <Button
              onClick={() => proposeMutation.mutate()}
              disabled={!canSubmitProposal || proposeMutation.isPending}
            >
              {proposeMutation.isPending ? "Đang gửi..." : "Gửi phương án lên Staff duyệt"}
            </Button>
          </>
        }
      >
        {resolvingComplaint && (
          <div className="space-y-4">
            {/* Staff feedback reminder when in REVISION_REQUIRED */}
            {resolvingComplaint.status === "REVISION_REQUIRED" && (
              <div className="rounded-xl border border-orange-300 bg-orange-50 p-3.5 text-xs text-orange-950 space-y-1.5">
                <p className="font-semibold flex items-center gap-1.5">
                  <MessageSquareWarning className="h-4 w-4 text-orange-600" />
                  Phản hồi từ Staff (Vòng #{resolvingComplaint.revisionRound}):
                </p>
                {resolvingComplaint.staffRejectionReason && (
                  <p>
                    <span className="font-semibold">Lý do từ chối:</span> {resolvingComplaint.staffRejectionReason}
                  </p>
                )}
                {resolvingComplaint.staffSuggestion && (
                  <p className="bg-white/80 rounded-lg px-2.5 py-1.5 border border-orange-200">
                    <span className="font-semibold">Đề xuất:</span> {resolvingComplaint.staffSuggestion}
                  </p>
                )}
              </div>
            )}

            {/* Case summary */}
            <div className="rounded-xl bg-background/60 border border-border-subtle p-3.5 text-xs space-y-1">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-foreground text-sm">
                  {resolvingComplaint.violatingUserName || resolvingComplaint.violatingUserEmail}
                </span>
                <span
                  className={cn(
                    "font-semibold px-2 py-0.5 rounded-full border",
                    VIOLATION_META[resolvingComplaint.effectiveViolationType].badgeClass
                  )}
                >
                  {VIOLATION_META[resolvingComplaint.effectiveViolationType].label}
                </span>
              </div>
              <p className="text-muted">
                JD: <strong className="text-foreground">{resolvingComplaint.jobTitle}</strong> ({resolvingComplaint.iocBatchName || resolvingComplaint.iocBatchId}) • {resolvingComplaint.companyName}
              </p>
              <p className="text-foreground/90 pt-1">
                <span className="font-semibold">Chế tài nếu gỡ học viên:</span>{" "}
                {VIOLATION_META[resolvingComplaint.effectiveViolationType].consequence}
              </p>
            </div>

            {/* Action Selection */}
            <div>
              <label className="block text-sm font-medium text-foreground mb-1.5">
                1. Chọn phương án xử lý <span className="text-rose-500">*</span>
              </label>
              <div className="space-y-2">
                {(["REMOVE_ONLY", "REMOVE_AND_REPLACE", "KEEP_INTERN"] as ProposedAction[]).map((action) => {
                  const meta = PROPOSED_ACTION_META[action];
                  const selected = proposedAction === action;
                  return (
                    <label
                      key={action}
                      className={cn(
                        "flex items-start gap-3 rounded-xl border p-3 cursor-pointer transition-colors",
                        selected
                          ? "border-primary bg-primary/5 ring-1 ring-primary/20"
                          : "border-border hover:bg-background/60"
                      )}
                    >
                      <input
                        type="radio"
                        name="mentor-proposed-action"
                        checked={selected}
                        onChange={() => setProposedAction(action)}
                        className="mt-1"
                      />
                      <div>
                        <p className="font-semibold text-sm text-foreground">{meta.label}</p>
                        <p className="text-xs text-muted mt-0.5">{meta.description}</p>
                      </div>
                    </label>
                  );
                })}
              </div>
            </div>

            {/* Replacement Intern Picker when REMOVE_AND_REPLACE */}
            {proposedAction === "REMOVE_AND_REPLACE" && (
              <div className="rounded-xl border border-indigo-200 bg-indigo-50/40 p-3.5 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <label className="text-sm font-semibold text-indigo-950 flex items-center gap-1.5">
                    <UserPlus className="h-4 w-4 text-indigo-600" />
                    2. Chọn học viên mới thay thế <span className="text-rose-500">*</span>
                  </label>
                  <div className="flex items-center gap-1.5">
                    {hiddenIneligibleCount > 0 && (
                      <span className="text-[11px] font-medium text-indigo-700 bg-surface border border-indigo-200 rounded-full px-2 py-0.5">
                        Đã lọc bỏ {hiddenIneligibleCount} HV đang thực tập / không đủ ĐK
                      </span>
                    )}
                    <span className="text-[11px] text-muted">
                      Đợt {resolvingComplaint.iocBatchId}
                    </span>
                  </div>
                </div>

                {selectedReplacement && (
                  <div
                    className={cn(
                      "flex items-center justify-between rounded-lg bg-surface border px-3 py-2 text-sm",
                      selectedReplacementInvalidReason ? "border-rose-300 bg-rose-50/60" : "border-emerald-300"
                    )}
                  >
                    <div className="min-w-0">
                      <span
                        className={cn(
                          "text-xs font-semibold block",
                          selectedReplacementInvalidReason ? "text-rose-700" : "text-emerald-700"
                        )}
                      >
                        {selectedReplacementInvalidReason
                          ? "Học viên đã chọn trước đó không đủ điều kiện thay thế:"
                          : "Đã chọn thay thế:"}
                      </span>
                      <span className="font-semibold text-foreground">
                        {selectedReplacement.fullName || selectedReplacement.email || selectedReplacement.userId}
                      </span>
                      {selectedReplacement.email && (
                        <span className="text-xs text-muted ml-2">({selectedReplacement.email})</span>
                      )}
                      {selectedReplacementInvalidReason && (
                        <p className="text-xs text-rose-700 mt-0.5">
                          {selectedReplacementInvalidReason}. Vui lòng chọn học viên khác bên dưới.
                        </p>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => setSelectedReplacement(null)}
                      className="p-1 text-muted hover:text-foreground rounded-lg hover:bg-slate-100 cursor-pointer shrink-0"
                      aria-label="Bỏ chọn học viên thay thế"
                    >
                      <X className="h-4 w-4" />
                    </button>
                  </div>
                )}

                <div className="relative">
                  <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    value={candidateKeyword}
                    onChange={(e) => setCandidateKeyword(e.target.value)}
                    placeholder="Tìm học viên thay thế theo tên hoặc email..."
                    className="w-full rounded-xl border border-border bg-surface pl-9 pr-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
                  />
                </div>

                <div className="max-h-52 overflow-y-auto rounded-xl border border-border bg-surface divide-y divide-border-subtle">
                  {loadingCandidates ? (
                    <div className="p-3 space-y-2">
                      <Skeleton className="h-8 w-full rounded-lg" />
                      <Skeleton className="h-8 w-full rounded-lg" />
                    </div>
                  ) : replacementCandidates.length === 0 ? (
                    <p className="p-4 text-xs text-muted text-center">
                      {candidateKeyword.trim()
                        ? "Không tìm thấy học viên chưa tham gia thực tập khớp với từ khóa."
                        : hiddenIneligibleCount > 0
                          ? "Tất cả học viên trong danh sách hiện đã tham gia thực tập hoặc đang bị hạn chế."
                          : "Không tìm thấy học viên nào phù hợp."}
                    </p>
                  ) : (
                    replacementCandidates.map((cand) => {
                      const isSelected = selectedReplacement?.userId === cand.userId;
                      const disabled = !cand.eligible;
                      return (
                        <button
                          key={cand.userId}
                          type="button"
                          disabled={disabled}
                          onClick={() => setSelectedReplacement(cand)}
                          className={cn(
                            "w-full px-3 py-2.5 text-left flex items-center justify-between gap-2 transition-colors",
                            disabled
                              ? "opacity-55 bg-background/60 cursor-not-allowed"
                              : isSelected
                                ? "bg-emerald-50 cursor-pointer"
                                : "hover:bg-background/60 cursor-pointer"
                          )}
                        >
                          <div className="min-w-0">
                            <p className="text-sm font-medium text-foreground truncate">
                              {cand.fullName || cand.email || cand.userId}
                            </p>
                            <p className="text-xs text-muted truncate">
                              {cand.email || "—"} {cand.classCode ? `• ${cand.classCode}` : ""}
                            </p>
                          </div>
                          <div className="shrink-0 flex items-center gap-1.5">
                            {cand.globalRevoked ? (
                              <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-rose-50 text-rose-700 border border-rose-200">
                                Thu hồi quyền nội bộ
                              </span>
                            ) : cand.batchSuspended ? (
                              <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-orange-50 text-orange-800 border border-orange-200">
                                Đình chỉ đợt này
                              </span>
                            ) : cand.alreadyActiveInBatch ? (
                              <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-amber-50 text-amber-800 border border-amber-200">
                                Đang thực tập đợt này
                              </span>
                            ) : isSelected ? (
                              <span className="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-emerald-100 text-emerald-800 border border-emerald-200">
                                Đã chọn
                              </span>
                            ) : (
                              <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-slate-100 text-muted">
                                Đủ điều kiện
                              </span>
                            )}
                          </div>
                        </button>
                      );
                    })
                  )}
                </div>

                {!selectedReplacement && (
                  <p className="text-xs text-amber-700 flex items-center gap-1">
                    <AlertTriangle className="h-3.5 w-3.5" />
                    Vui lòng chọn 1 học viên đủ điều kiện để thay thế.
                  </p>
                )}
              </div>
            )}

            {/* Resolution Note */}
            <div>
              <label className="block text-sm font-medium text-foreground mb-1">
                Giải trình & Phương án chi tiết gửi Staff <span className="text-rose-500">*</span>
              </label>
              <textarea
                rows={4}
                value={resolutionNote}
                onChange={(e) => setResolutionNote(e.target.value)}
                placeholder="Trình bày kết quả làm việc với học viên, lý do chọn phương án này và kế hoạch bàn giao / khắc phục (tối thiểu 5 ký tự)..."
                className="w-full rounded-xl border border-border px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
