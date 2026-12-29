import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Building2,
  CheckCircle2,
  Clock,
  ExternalLink,
  Layers,
  Loader2,
  Mail,
  MessageSquare,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
  UserCheck,
  Users,
  XCircle,
  BadgeDollarSign,
} from "lucide-react";
import { toast } from "sonner";
import { formatSalaryVND } from "../../utils/jobLabels";
import {
  internalProposalsApi,
  isBilateralProposal,
  isProposalJdComplete,
  isProposalSetupComplete,
  type ProposalResponse,
  type ProposalStatus,
} from "../../api/endpoints/internalProposals.api";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import { ProposalDetailsSummary } from "../../components/ioc/ProposalDetailsSummary";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

const STAFF_PROPOSAL_STATUS_META: Record<ProposalStatus, { label: string; className: string }> = {
  PENDING: {
    label: "Chờ HR xác nhận",
    className: "bg-amber-50 text-amber-800 border-amber-200",
  },
  IN_DISCUSSION: {
    label: "Đang trao đổi với HR",
    className: "bg-blue-50 text-blue-700 border-blue-200",
  },
  ACCEPTED: {
    label: "HR đã chấp nhận & Kích hoạt",
    className: "bg-emerald-50 text-emerald-700 border-emerald-200",
  },
  REJECTED: {
    label: "HR đã từ chối",
    className: "bg-rose-50 text-rose-700 border-rose-200",
  },
  CANCELLED: {
    label: "Đã hủy",
    className: "bg-slate-100 text-muted border-border",
  },
};

function getStaffProposalBadge(p: ProposalResponse): { label: string; className: string } {
  const isStaffCreated = p.createdByRole === "STAFF";
  const isBilateral = isBilateralProposal(p);
  if (p.status === "ACCEPTED" || p.createdJobStatus === "APPROVED") {
    return isStaffCreated
      ? STAFF_PROPOSAL_STATUS_META.ACCEPTED
      : {
          label: "Đã duyệt & Kích hoạt JD",
          className: "bg-emerald-50 text-emerald-700 border-emerald-200",
        };
  }
  if (p.status === "REJECTED") {
    return STAFF_PROPOSAL_STATUS_META.REJECTED;
  }
  if (isBilateral) {
    if (p.awaitingParty === "STAFF") {
      return {
        label: !isProposalSetupComplete(p)
          ? "HR gửi JD • Chờ Staff chọn Đợt, Mentor & Ứng viên"
          : "HR đã cập nhật JD • Chờ Staff xác nhận",
        className: "bg-amber-50 text-amber-800 border-amber-200",
      };
    }
    if (p.awaitingParty === "HR") {
      return {
        label: !isProposalJdComplete(p.jdDraft)
          ? "Chờ HR kiểm tra & tạo JD"
          : "Đã gửi lại • Chờ HR xác nhận cuối",
        className: "bg-blue-50 text-blue-700 border-blue-200",
      };
    }
  }
  if (p.createdJobStatus === "PENDING") {
    return {
      label: isStaffCreated ? "HR đã chỉnh sửa • Chờ Staff duyệt" : "Chờ Staff phê duyệt & kích hoạt",
      className: "bg-amber-50 text-amber-800 border-amber-200",
    };
  }
  if (p.createdJobStatus === "REJECTED") {
    return {
      label: "Staff đã trả lại bản sửa",
      className: "bg-rose-50 text-rose-700 border-rose-200",
    };
  }
  if (p.hrModified && p.createdJobStatus === "DRAFT") {
    return {
      label: "HR đang chỉnh sửa nháp",
      className: "bg-blue-50 text-blue-700 border-blue-200",
    };
  }
  if (!isStaffCreated && p.status === "IN_DISCUSSION") {
    return {
      label: "Đang trao đổi (HR / Mentor)",
      className: "bg-blue-50 text-blue-700 border-blue-200",
    };
  }
  return STAFF_PROPOSAL_STATUS_META[p.status] ?? STAFF_PROPOSAL_STATUS_META.PENDING;
}

function getOriginBadge(p: ProposalResponse): { label: string; className: string } {
  if (p.createdByRole === "STAFF") {
    return {
      label: "Staff đề xuất tới HR",
      className: "bg-indigo-50 text-indigo-700 border-indigo-200",
    };
  }
  if (p.createdByRole === "HR") {
    return {
      label: "HR tạo JD Nội bộ",
      className: "bg-sky-50 text-sky-700 border-sky-200",
    };
  }
  return {
    label: "Mentor đề xuất IOC",
    className: "bg-purple-50 text-purple-700 border-purple-200",
  };
}

export function StaffInternalProposalsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const currentUser = useAuthStore((s) => s.user);
  const chatRole = normalizeRole(currentUser?.role) === "ADMIN" ? "ADMIN" : "STAFF";

  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [sourceFilter, setSourceFilter] = useState<string>("ALL");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [selectedProposalId, setSelectedProposalId] = useState<string | null>(null);
  const [confirmingProposalId, setConfirmingProposalId] = useState<string | null>(null);
  const [rejectingProposal, setRejectingProposal] = useState<ProposalResponse | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const lastSeenMsgCountRef = useRef<number>(0);

  const { data: rawProposals = [], isLoading, isFetching, refetch } = useQuery({
    queryKey: ["staff-internal-proposals", statusFilter, sourceFilter],
    queryFn: async () => {
      const list = (await internalProposalsApi.listStaffProposals(statusFilter, sourceFilter)).data ?? [];
      for (const item of list) {
        queryClient.setQueryData(["internal-proposal-detail", item.id], item);
      }
      return list;
    },
    refetchInterval: 5_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });

  const proposals = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = q
      ? rawProposals.filter((p) => {
          const hay = [
            p.title,
            p.companyName,
            p.iocBatchId,
            p.mentorName,
            p.targetHrEmail,
            p.jdDraft?.title,
          ]
            .filter(Boolean)
            .join(" ")
            .toLowerCase();
          return hay.includes(q);
        })
      : [...rawProposals];
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.updatedAt || a.createdAt || 0).getTime() - new Date(b.updatedAt || b.createdAt || 0).getTime();
      }
      if (sortBy === "title_asc") {
        return (a.jdDraft?.title || a.title || "").localeCompare(b.jdDraft?.title || b.title || "", "vi");
      }
      return new Date(b.updatedAt || b.createdAt || 0).getTime() - new Date(a.updatedAt || a.createdAt || 0).getTime();
    });
    return list;
  }, [rawProposals, searchQuery, sortBy]);

  const { data: liveProposalDetail, isFetching: isLiveChatFetching } = useQuery({
    queryKey: ["internal-proposal-detail", selectedProposalId],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(selectedProposalId!)).data ?? null,
    enabled: Boolean(selectedProposalId),
    staleTime: 0,
    refetchOnMount: "always",
    refetchInterval: 2_500,
    refetchIntervalInBackground: false,
  });

  const selectedProposal: ProposalResponse | null =
    liveProposalDetail ??
    (selectedProposalId ? proposals.find((p) => p.id === selectedProposalId) ?? null : null);

  useEffect(() => {
    const count = selectedProposal?.messages?.length ?? 0;
    if (selectedProposalId && count > lastSeenMsgCountRef.current && lastSeenMsgCountRef.current > 0) {
      queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
    }
    lastSeenMsgCountRef.current = count;
  }, [selectedProposal?.messages?.length, selectedProposalId, queryClient]);

  const replyMutation = useMutation({
    mutationFn: ({ id, content }: { id: string; content: string }) =>
      internalProposalsApi.postMessage(id, content),
    onSuccess: (res) => {
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi tin nhắn trao đổi"));
      }
    },
  });

  const confirmMutation = useMutation({
    mutationFn: (id: string) => internalProposalsApi.confirmProposal(id),
    onMutate: (id) => {
      setConfirmingProposalId(id);
    },
    onSuccess: (res) => {
      toast.success(
        "Hai bên đã thống nhất hoàn toàn! Hệ thống đã tạo & kích hoạt JD Nội bộ vào đợt IOC."
      );
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể xác nhận chốt đề xuất JD Nội bộ"));
      }
    },
    onSettled: () => {
      setConfirmingProposalId(null);
    },
  });

  const rejectByStaffMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      internalProposalsApi.rejectProposalByStaff(id, reason),
    onSuccess: () => {
      toast.success("Đã từ chối đề xuất và thông báo lại cho HR doanh nghiệp");
      setRejectingProposal(null);
      setRejectReason("");
      setSelectedProposalId(null);
      queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể từ chối đề xuất"));
      }
    },
  });

  return (
    <div className="w-full space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2">
            <ShieldCheck className="h-6 w-6 text-indigo-600" />
            Quản Lý Đề Xuất &amp; JD Thực Tập Nội Bộ
          </h1>
          <p className="mt-1 text-sm text-muted">
            Đồng bộ toàn bộ JD thực tập nội bộ từ HR, Mentor và các đề xuất do Cán bộ vận hành gửi tới doanh nghiệp.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => void refetch()}
            leftIcon={<RefreshCw className={cn("h-4 w-4", isFetching && "animate-spin")} />}
          >
            Làm mới
          </Button>
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<MessageSquare className="h-4 w-4" />}
            onClick={() => navigate("/staff/internal-discussions")}
          >
            Kênh trao đổi realtime
          </Button>
          <Button
            variant="primary"
            leftIcon={<Plus className="h-4 w-4" />}
            onClick={() => navigate("/staff/internal-proposals/new")}
          >
            Đề xuất JD Nội bộ mới
          </Button>
        </div>
      </div>

      {/* Filter Tabs */}
      <div className="space-y-2.5">
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-xs font-semibold text-muted mr-1">Nguồn JD:</span>
          {[
            { value: "ALL", label: "Tất cả nguồn" },
            { value: "INBOUND", label: "Từ HR / Mentor gửi" },
            { value: "STAFF", label: "Staff đề xuất" },
          ].map((tab) => (
            <button
              key={tab.value}
              type="button"
              onClick={() => setSourceFilter(tab.value)}
              className={cn(
                "px-3 py-1 rounded-full text-xs font-semibold border transition-all cursor-pointer",
                sourceFilter === tab.value
                  ? "bg-indigo-600 text-white border-indigo-600"
                  : "bg-surface text-muted border-border hover:bg-background/60"
              )}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <span className="text-xs font-semibold text-muted mr-1">Trạng thái:</span>
          {[
            { value: "ALL", label: "Tất cả" },
            { value: "PENDING", label: "Chờ xác nhận / duyệt" },
            { value: "IN_DISCUSSION", label: "Đang trao đổi" },
            { value: "ACCEPTED", label: "Đã chấp nhận & Kích hoạt" },
            { value: "REJECTED", label: "Đã từ chối" },
          ].map((tab) => (
            <button
              key={tab.value}
              type="button"
              onClick={() => setStatusFilter(tab.value)}
              className={cn(
                "px-3.5 py-1.5 rounded-lg text-xs font-semibold border transition-all cursor-pointer",
                statusFilter === tab.value
                  ? "bg-primary text-white border-primary"
                  : "bg-surface text-muted border-border hover:bg-background/60"
              )}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-col sm:flex-row gap-2.5 pt-1">
          <div className="relative flex-1">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm theo tiêu đề JD, doanh nghiệp, đợt IOC, mentor..."
              className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Sắp xếp đề xuất JD nội bộ"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary sm:w-44"
          >
            <option value="newest">Cập nhật mới nhất</option>
            <option value="oldest">Cũ nhất</option>
            <option value="title_asc">Tiêu đề A → Z</option>
          </select>
        </div>
      </div>

      {isLoading ? (
        <Card>
          <CardContent className="py-12 text-center text-sm text-muted flex items-center justify-center gap-2">
            <Loader2 className="h-4 w-4 animate-spin" /> Đang tải danh sách đề xuất JD nội bộ...
          </CardContent>
        </Card>
      ) : proposals.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-3">
            <Layers className="h-10 w-10 text-slate-300 mx-auto" />
            <p className="font-semibold text-foreground">Chưa có đề xuất JD Nội bộ nào được gửi</p>
            <p className="text-sm text-muted max-w-md mx-auto">
              Nhấn nút bên dưới để chọn Công ty, chọn tài khoản HR của công ty đó và khởi tạo đề xuất JD Nội bộ kèm Mentor &amp; danh sách học viên.
            </p>
            <Button
              variant="primary"
              leftIcon={<Plus className="h-4 w-4" />}
              onClick={() => navigate("/staff/internal-proposals/new")}
            >
              Tạo đề xuất JD Nội bộ đầu tiên
            </Button>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {proposals.map((p) => {
            const badge = getStaffProposalBadge(p);
            const isBilateral = isBilateralProposal(p);
            const isBilateralActive =
              isBilateral && (p.status === "PENDING" || p.status === "IN_DISCUSSION");
            const isStaffTurn = isBilateralActive && p.awaitingParty === "STAFF";
            const isHrTurn = isBilateralActive && p.awaitingParty === "HR";
            const setupComplete = isProposalSetupComplete(p);
            const jdComplete = isProposalJdComplete(p.jdDraft);
            const displaySalaryMin = p.jdDraft?.salaryMin ?? p.salaryMin;
            const displaySalaryMax = p.jdDraft?.salaryMax ?? p.salaryMax;
            return (
              <Card
                key={p.id}
                className={cn(
                  "hover:border-primary/40 transition-colors",
                  isStaffTurn && "border-amber-200/90 bg-amber-50/15"
                )}
              >
                <CardContent className="p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div className="space-y-2 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-foreground">{p.jdDraft?.title || p.title}</h3>
                      {(() => {
                        const originBadge = getOriginBadge(p);
                        return (
                          <span className={cn("px-2.5 py-0.5 rounded-full text-xs font-semibold border", originBadge.className)}>
                            {originBadge.label}
                          </span>
                        );
                      })()}
                      <span className={cn("px-2.5 py-0.5 rounded-full text-xs font-semibold border", badge.className)}>
                        {badge.label}
                      </span>
                      {(p.revisionCount ?? 0) > 0 && (
                        <span className="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-slate-100 text-foreground/90 border border-border">
                          Vòng trao đổi #{p.revisionCount}
                        </span>
                      )}
                      {p.iocBatchId ? (
                        <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-indigo-50 text-indigo-700 border border-indigo-200">
                          Đợt {p.iocBatchId}
                        </span>
                      ) : (
                        <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-slate-100 text-muted border border-border">
                          Chưa chọn Đợt IOC
                        </span>
                      )}
                    </div>

                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <Building2 className="h-3.5 w-3.5 text-sky-600" />
                        Doanh nghiệp: <strong className="text-foreground">{p.companyName}</strong>
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Mail className="h-3.5 w-3.5 text-amber-600" />
                        HR nhận:{" "}
                        <strong className="text-foreground">
                          {p.targetHrName || p.targetHrEmail || "HR doanh nghiệp"}
                        </strong>
                        {p.targetHrEmail && p.targetHrName && (
                          <span className="text-muted">({p.targetHrEmail})</span>
                        )}
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                        Mentor:{" "}
                        {p.mentorName || p.mentorEmail ? (
                          <strong className="text-foreground">{p.mentorName || p.mentorEmail}</strong>
                        ) : (
                          <span className="italic text-muted">Chưa phân công</span>
                        )}
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Users className="h-3.5 w-3.5 text-slate-400" />
                        {p.candidates.length} học viên
                      </span>
                      <span className="inline-flex items-center gap-1.5 text-emerald-700 font-semibold">
                        <BadgeDollarSign className="h-3.5 w-3.5 text-emerald-600" />
                        Mức lương: {formatSalaryVND(displaySalaryMin, displaySalaryMax)}
                      </span>
                      <span className="inline-flex items-center gap-1.5 text-slate-400">
                        <Clock className="h-3.5 w-3.5" />
                        {new Date(p.createdAt).toLocaleDateString("vi-VN")}
                      </span>
                    </div>

                    {p.status === "REJECTED" && p.hrNote && (
                      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-800 flex items-start gap-2">
                        <XCircle className="h-4 w-4 text-rose-600 shrink-0 mt-0.5" />
                        <span>
                          <strong>Lý do HR từ chối:</strong> {p.hrNote}
                        </span>
                      </div>
                    )}

                    {p.createdJobStatus === "REJECTED" && p.createdJobRejectedReason && (
                      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-800 flex items-start gap-2">
                        <XCircle className="h-4 w-4 text-rose-600 shrink-0 mt-0.5" />
                        <span>
                          <strong>Lý do Staff trả lại bản chỉnh sửa:</strong> {p.createdJobRejectedReason}
                        </span>
                      </div>
                    )}

                    {p.message && (
                      <p className="text-xs text-muted line-clamp-2 bg-background/60 rounded-lg px-3 py-2 border border-slate-100">
                        “{p.message}”
                      </p>
                    )}

                    <div className="flex flex-wrap gap-1.5">
                      {p.candidates.map((c) => (
                        <button
                          key={c.userId}
                          type="button"
                          onClick={() => navigate(`/staff/candidates/${c.userId}`)}
                          className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-md bg-slate-100 hover:bg-primary/10 hover:text-primary text-foreground/90 text-xs font-medium transition-colors cursor-pointer"
                          title="Xem hồ sơ ứng viên"
                        >
                          {c.candidateName || c.candidateEmail || c.userId.slice(0, 8)}
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    <Button
                      variant="outline"
                      size="sm"
                      leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                      onClick={() => navigate(`/staff/internal-discussions?proposalId=${p.id}`)}
                    >
                      Mở trong hub chat
                    </Button>
                    <Button
                      variant="secondary"
                      size="sm"
                      leftIcon={<MessageSquare className="h-3.5 w-3.5" />}
                      onClick={() => {
                        lastSeenMsgCountRef.current = p.messages.length;
                        setSelectedProposalId(p.id);
                      }}
                    >
                      Trao đổi ({p.messages.length})
                    </Button>
                    {isStaffTurn && (
                      <>
                        <Button
                          variant={setupComplete ? "outline" : "primary"}
                          size="sm"
                          leftIcon={<Pencil className="h-3.5 w-3.5" />}
                          onClick={() => navigate(`/staff/internal-proposals/${p.id}/edit`)}
                        >
                          {setupComplete ? "Sửa đề xuất (JD & Thực tập)" : "Chọn Đợt, Mentor & Sửa đề xuất"}
                        </Button>
                        {setupComplete && jdComplete && (
                          <Button
                            variant="primary"
                            size="sm"
                            isLoading={confirmingProposalId === p.id}
                            leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                            onClick={() => confirmMutation.mutate(p.id)}
                          >
                            Xác nhận &amp; Tạo JD
                          </Button>
                        )}
                        <Button
                          variant="outline"
                          size="sm"
                          className="text-rose-600 border-rose-200 hover:bg-rose-50"
                          leftIcon={<XCircle className="h-3.5 w-3.5" />}
                          onClick={() => setRejectingProposal(p)}
                        >
                          Từ chối
                        </Button>
                      </>
                    )}
                    {isHrTurn && (
                      <span className="inline-flex items-center gap-1.5 rounded-lg border border-blue-200 bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700">
                        <Clock className="h-3.5 w-3.5" />
                        Chờ HR xử lý / xác nhận
                      </span>
                    )}
                    {p.createdJobId && (
                      <Button
                        variant={p.createdJobStatus === "PENDING" ? "primary" : "outline"}
                        size="sm"
                        leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                        onClick={() => navigate(`/staff/jobs/${p.createdJobId}`)}
                      >
                        {p.createdJobStatus === "PENDING" ? "Xem & Duyệt JD" : "Xem JD Nội bộ"}
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {/* Zalo Chat Modal */}
      <Modal
        isOpen={Boolean(selectedProposal)}
        onClose={() => {
          setSelectedProposalId(null);
          lastSeenMsgCountRef.current = 0;
        }}
        title={selectedProposal?.title || "Trao đổi đề xuất JD Nội bộ"}
        size="lg"
      >
        {selectedProposal && (
          <div className="space-y-4 max-h-[78vh] overflow-y-auto pr-1">
            <ProposalDetailsSummary
              proposal={selectedProposal}
              showCompanyAndHr={true}
              showInternship={true}
              showJd={true}
            />

            <ProposalChatPanel
              messages={selectedProposal.messages}
              participants={selectedProposal.participants}
              currentRole={chatRole}
              currentUserId={currentUser?.id}
              title="Trao đổi Staff ↔ HR & Mentor"
              canSend={
                selectedProposal.status !== "REJECTED" &&
                selectedProposal.status !== "CANCELLED" &&
                selectedProposal.createdJobStatus !== "CLOSED"
              }
              isSending={replyMutation.isPending}
              isLiveSyncing={isLiveChatFetching}
              placeholder={
                selectedProposal.createdJobStatus === "CLOSED"
                  ? "JD nội bộ đã đóng — cuộc trao đổi ở chế độ chỉ đọc."
                  : "Nhắn tin trao đổi với HR về đề xuất JD Nội bộ này..."
              }
              onSend={(content) => replyMutation.mutate({ id: selectedProposal.id, content })}
            />

            {isBilateralProposal(selectedProposal) &&
              (selectedProposal.status === "PENDING" || selectedProposal.status === "IN_DISCUSSION") && (
              <div className="flex flex-wrap items-center justify-end gap-2 pt-2 border-t border-border">
                {selectedProposal.awaitingParty === "STAFF" ? (
                  <>
                    <Button
                      variant="outline"
                      size="sm"
                      leftIcon={<Pencil className="h-3.5 w-3.5" />}
                      onClick={() => {
                        setSelectedProposalId(null);
                        navigate(`/staff/internal-proposals/${selectedProposal.id}/edit`);
                      }}
                    >
                      Sửa đề xuất (JD &amp; Thực tập)
                    </Button>
                    {isProposalSetupComplete(selectedProposal) &&
                      isProposalJdComplete(selectedProposal.jdDraft) && (
                        <Button
                          variant="primary"
                          size="sm"
                          isLoading={confirmingProposalId === selectedProposal.id}
                          leftIcon={<CheckCircle2 className="h-4 w-4" />}
                          onClick={() => confirmMutation.mutate(selectedProposal.id)}
                        >
                          Xác nhận &amp; Tạo JD
                        </Button>
                      )}
                    <Button
                      variant="outline"
                      size="sm"
                      className="text-rose-600 border-rose-200"
                      onClick={() => setRejectingProposal(selectedProposal)}
                    >
                      Từ chối
                    </Button>
                  </>
                ) : (
                  <span className="inline-flex items-center gap-1.5 rounded-lg border border-blue-200 bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700">
                    <Clock className="h-3.5 w-3.5" />
                    Chờ HR xử lý / xác nhận
                  </span>
                )}
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Modal Staff từ chối đề xuất */}
      <Modal
        isOpen={Boolean(rejectingProposal)}
        onClose={() => {
          setRejectingProposal(null);
          setRejectReason("");
        }}
        title="Từ chối đề xuất JD Nội bộ"
        size="sm"
      >
        <div className="space-y-4">
          <p className="text-sm text-muted">
            Nhập lý do từ chối để thông báo lại cho HR doanh nghiệp{" "}
            <strong>{rejectingProposal?.companyName}</strong>:
          </p>
          <textarea
            rows={3}
            value={rejectReason}
            onChange={(e) => setRejectReason(e.target.value)}
            placeholder="VD: Hiện chưa đủ học viên phù hợp trong đợt IOC này..."
            className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-surface outline-none focus:border-primary"
          />
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setRejectingProposal(null)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              isLoading={rejectByStaffMutation.isPending}
              disabled={!rejectReason.trim()}
              onClick={() =>
                rejectingProposal &&
                rejectByStaffMutation.mutate({ id: rejectingProposal.id, reason: rejectReason.trim() })
              }
            >
              Xác nhận từ chối
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}

export default StaffInternalProposalsPage;
