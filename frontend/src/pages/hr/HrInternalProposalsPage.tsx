import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  CheckCircle2,
  XCircle,
  MessageSquare,
  Users,
  Layers,
  Clock,
  RefreshCw,
  Loader2,
  ExternalLink,
  UserCheck,
  ShieldCheck,
  Pencil,
  Mail,
  Search,
  Send,
  BadgeDollarSign,
} from "lucide-react";
import { toast } from "sonner";
import { hrJobsApi } from "../../api/endpoints/hrJobs.api";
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
import { useAuthStore } from "../../store/useAuthStore";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

const STATUS_META: Record<ProposalStatus, { label: string; className: string }> = {
  PENDING: { label: "Mới gửi • Chờ duyệt", className: "bg-amber-50 text-amber-800 border-amber-200" },
  IN_DISCUSSION: { label: "Đang trao đổi", className: "bg-blue-50 text-blue-700 border-blue-200" },
  ACCEPTED: { label: "Đã chấp nhận & Tạo JD", className: "bg-emerald-50 text-emerald-700 border-emerald-200" },
  REJECTED: { label: "Đã từ chối", className: "bg-rose-50 text-rose-700 border-rose-200" },
  CANCELLED: { label: "Mentor đã hủy", className: "bg-slate-100 text-slate-600 border-slate-200" },
};

function getLiveStatusMeta(p: ProposalResponse): { label: string; className: string } {
  const isBilateral = isBilateralProposal(p);
  if (isBilateral) {
    if (p.status === "REJECTED") {
      return {
        label: "Đã từ chối đề xuất",
        className: "bg-rose-50 text-rose-700 border-rose-200",
      };
    }
    if (p.status === "CANCELLED") {
      return STATUS_META.CANCELLED;
    }
    if (p.awaitingParty === "HR") {
      if (!isProposalJdComplete(p.jdDraft)) {
        return {
          label: "Staff đã gửi thiết lập • Chờ HR tạo & gửi JD",
          className: "bg-amber-50 text-amber-800 border-amber-200",
        };
      }
      return {
        label:
          p.createdByRole === "STAFF" && (p.revisionCount ?? 0) === 0
            ? "Staff gửi sẵn JD • Chờ HR xác nhận"
            : "Staff đã cập nhật • Chờ HR xác nhận",
        className: "bg-amber-50 text-amber-800 border-amber-200",
      };
    }
    if (p.awaitingParty === "STAFF") {
      return {
        label: !isProposalSetupComplete(p)
          ? "Chờ Staff chọn Đợt IOC, Mentor & Ứng viên"
          : "Đã gửi JD • Chờ Staff xác nhận cuối",
        className: "bg-blue-50 text-blue-700 border-blue-200",
      };
    }
  }
  const isStaffProposal = p.createdByRole === "STAFF";
  if (isStaffProposal) {
    if (p.status === "ACCEPTED" || p.createdJobStatus === "APPROVED") {
      return {
        label: "Đã phê duyệt & Kích hoạt JD",
        className: "bg-emerald-50 text-emerald-700 border-emerald-200",
      };
    }
    if (p.status === "REJECTED") {
      return {
        label: "HR đã từ chối đề xuất",
        className: "bg-rose-50 text-rose-700 border-rose-200",
      };
    }
    if (p.createdJobStatus === "PENDING") {
      return {
        label: "HR đã sửa • Chờ Staff duyệt lại",
        className: "bg-amber-50 text-amber-800 border-amber-200",
      };
    }
    if (p.createdJobStatus === "REJECTED") {
      return {
        label: "Staff trả lại bản sửa JD",
        className: "bg-rose-50 text-rose-700 border-rose-200",
      };
    }
    if (p.hrModified && p.createdJobStatus === "DRAFT") {
      return {
        label: "HR đã sửa nháp • Cần gửi Staff duyệt",
        className: "bg-amber-50 text-amber-800 border-amber-200",
      };
    }
    if (p.status === "IN_DISCUSSION") {
      return {
        label: "Đề xuất từ Staff • Đang trao đổi",
        className: "bg-blue-50 text-blue-700 border-blue-200",
      };
    }
    return {
      label: "Đề xuất từ Staff • Chờ HR xác nhận",
      className: "bg-sky-50 text-sky-800 border-sky-200",
    };
  }
  if (p.createdJobId) {
    switch (p.createdJobStatus) {
      case "APPROVED":
        return {
          label: "Đã được Staff phê duyệt",
          className: "bg-emerald-50 text-emerald-700 border-emerald-200",
        };
      case "PENDING":
        return {
          label: "JD Nội bộ chờ Staff duyệt",
          className: "bg-amber-50 text-amber-800 border-amber-200",
        };
      case "REJECTED":
        return {
          label: "JD bị Staff trả lại",
          className: "bg-rose-50 text-rose-700 border-rose-200",
        };
      case "CLOSED":
        return {
          label: "JD Nội bộ đã đóng",
          className: "bg-slate-100 text-slate-700 border-slate-200",
        };
      case "DRAFT":
        return {
          label: "JD đang lưu nháp",
          className: "bg-blue-50 text-blue-700 border-blue-200",
        };
      default:
        break;
    }
  }
  return STATUS_META[p.status] ?? STATUS_META.PENDING;
}

export function HrInternalProposalsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const currentUser = useAuthStore((s) => s.user);

  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [page, setPage] = useState(0);
  const [selectedProposalId, setSelectedProposalId] = useState<string | null>(null);
  const [rejectingProposal, setRejectingProposal] = useState<ProposalResponse | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [acceptingProposalId, setAcceptingProposalId] = useState<string | null>(null);
  const [confirmingProposalId, setConfirmingProposalId] = useState<string | null>(null);
  const [resubmittingJobId, setResubmittingJobId] = useState<string | null>(null);
  const lastSeenMsgCountRef = useRef<number>(0);

  const { data: proposalPage, isLoading, isFetching, refetch } = useQuery({
    queryKey: ["hr-internal-proposals", statusFilter, page],
    queryFn: async () => {
      const data = (await internalProposalsApi.listHrProposals(statusFilter, page, 20)).data ?? null;
      for (const item of data?.items ?? []) {
        queryClient.setQueryData(["internal-proposal-detail", item.id], item);
      }
      return data;
    },
    refetchInterval: 5_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });
  const rawProposals = useMemo(() => proposalPage?.items ?? [], [proposalPage?.items]);
  const proposals = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = q
      ? rawProposals.filter((p) =>
          [p.title, p.jdDraft?.title, p.iocBatchId, p.mentorName, p.companyName]
            .filter(Boolean)
            .join(" ")
            .toLowerCase()
            .includes(q)
        )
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
  const pagination = proposalPage?.pagination;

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
    liveProposalDetail ?? (selectedProposalId ? proposals.find((p) => p.id === selectedProposalId) ?? null : null);

  useEffect(() => {
    const count = selectedProposal?.messages?.length ?? 0;
    if (selectedProposalId && count > lastSeenMsgCountRef.current && lastSeenMsgCountRef.current > 0) {
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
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
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi tin nhắn trao đổi"));
      }
    },
  });

  const acceptStaffMutation = useMutation({
    mutationFn: (id: string) => internalProposalsApi.acceptStaffProposal(id),
    onMutate: (id) => {
      setAcceptingProposalId(id);
    },
    onSuccess: (res) => {
      toast.success(
        "Đã chấp nhận & kích hoạt JD Nội bộ thành công! Hệ thống đã đồng bộ ghi danh học viên vào đợt IOC."
      );
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể chấp nhận đề xuất JD Nội bộ"));
      }
    },
    onSettled: () => {
      setAcceptingProposalId(null);
    },
  });

  const confirmProposalMutation = useMutation({
    mutationFn: (id: string) => internalProposalsApi.confirmProposal(id),
    onMutate: (id) => {
      setConfirmingProposalId(id);
    },
    onSuccess: (res) => {
      toast.success(
        "Hai bên đã thống nhất hoàn toàn! Hệ thống đã tạo & kích hoạt JD Nội bộ vào đợt thực tập IOC."
      );
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-detail", res.data.id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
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

  const resubmitEditedStaffJobMutation = useMutation({
    mutationFn: (jobId: string) => hrJobsApi.submitJob(jobId),
    onMutate: (jobId) => {
      setResubmittingJobId(jobId);
    },
    onSuccess: () => {
      toast.success("Đã gửi bản chỉnh sửa JD Nội bộ tới Cán bộ vận hành (Staff) chờ phê duyệt!");
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
      if (selectedProposalId) {
        queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail", selectedProposalId] });
      }
    },
    onError: (err: unknown) => {
      const apiErr = err as { response?: { data?: { detail?: string; message?: string } } };
      if (shouldToastInCatch(err)) {
        toast.error(
        apiErr?.response?.data?.detail ||
          apiErr?.response?.data?.message ||
          "Không thể gửi lại JD cho Staff duyệt"
      );
      }
    },
    onSettled: () => {
      setResubmittingJobId(null);
    },
  });

  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      internalProposalsApi.rejectProposal(id, reason),
    onSuccess: (_res, vars) => {
      const isStaffOrig = rejectingProposal?.id === vars.id && rejectingProposal?.createdByRole === "STAFF";
      toast.success(
        isStaffOrig
          ? "Đã từ chối đề xuất và thông báo cho Cán bộ vận hành (Staff)"
          : "Đã từ chối đề xuất và thông báo cho Mentor"
      );
      setRejectingProposal(null);
      setRejectReason("");
      setSelectedProposalId(null);
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể từ chối đề xuất"));
      }
    },
  });

  const handleAcceptAndCreatePrivateJd = (proposal: ProposalResponse) => {
    navigate(`/hr/jobs/new?proposalId=${proposal.id}&visibility=PRIVATE&type=INTERNSHIP`);
  };

  return (
    <div className="w-full space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground">Đề Xuất Thực Tập Nội Bộ (Mentor &amp; Staff)</h1>
          <p className="mt-1 text-sm text-muted">
            Trao đổi với Mentor và Cán bộ vận hành (Staff), xem danh sách ứng viên đề xuất và xác nhận/kích hoạt JD Nội bộ (Private) gắn Đợt thực tập IOC.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => void refetch()}
            leftIcon={<RefreshCw className={cn("h-4 w-4", isFetching && "animate-spin")} />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            onClick={() => navigate("/hr/jobs/new?visibility=PRIVATE&type=INTERNSHIP")}
          >
            Tạo JD Nội bộ trực tiếp
          </Button>
        </div>
      </div>

      {/* Filter pills + Search & Sort */}
      <div className="space-y-2.5">
        <div className="flex flex-wrap items-center gap-2">
          {[
            { value: "ALL", label: "Tất cả" },
            { value: "PENDING", label: "Chờ duyệt" },
            { value: "IN_DISCUSSION", label: "Đang trao đổi" },
            { value: "ACCEPTED", label: "Đã tạo JD Private" },
            { value: "REJECTED", label: "Đã từ chối" },
          ].map((tab) => (
            <button
              key={tab.value}
              type="button"
              onClick={() => {
                setStatusFilter(tab.value);
                setPage(0);
              }}
              className={cn(
                "px-3.5 py-1.5 rounded-lg text-xs font-semibold border transition-all cursor-pointer",
                statusFilter === tab.value
                  ? "bg-primary text-white border-primary"
                  : "bg-white text-slate-600 border-slate-200 hover:bg-slate-50"
              )}
            >
              {tab.label}
            </button>
          ))}
        </div>
        <div className="flex flex-col sm:flex-row gap-2">
          <div className="relative flex-1">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm theo tiêu đề JD, đợt IOC, mentor..."
              className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Sắp xếp đề xuất thực tập nội bộ"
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
            <Loader2 className="h-4 w-4 animate-spin" /> Đang tải đề xuất thực tập nội bộ...
          </CardContent>
        </Card>
      ) : proposals.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-2">
            <Layers className="h-10 w-10 text-slate-300 mx-auto" />
            <p className="font-semibold text-slate-800">Chưa có đề xuất thực tập nội bộ nào</p>
            <p className="text-sm text-slate-500">
              Khi Mentor hoặc Cán bộ vận hành (Staff) gửi đề xuất JD thực tập nội bộ cho bạn/doanh nghiệp, yêu cầu sẽ hiển thị tại đây.
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {proposals.map((p) => {
            const liveMeta = getLiveStatusMeta(p);
            const isStaffProposal = p.createdByRole === "STAFF";
            const isHrOrigin = p.createdByRole === "HR";
            const hasLinkedJob = Boolean(p.createdJobId);
            const isBilateral = isBilateralProposal(p);
            const isBilateralActive =
              isBilateral && (p.status === "PENDING" || p.status === "IN_DISCUSSION");
            const isHrTurn = isBilateralActive && p.awaitingParty === "HR";
            const isStaffTurn = isBilateralActive && p.awaitingParty === "STAFF";
            const jdComplete = isProposalJdComplete(p.jdDraft);
            const setupComplete = isProposalSetupComplete(p);
            const displaySalaryMin = p.jdDraft?.salaryMin ?? p.salaryMin;
            const displaySalaryMax = p.jdDraft?.salaryMax ?? p.salaryMax;

            // Nhánh tương thích ngược cho proposal legacy đã có createdJobId / Mentor
            const canActMentor = !isBilateral && !isStaffProposal && (p.status === "PENDING" || p.status === "IN_DISCUSSION") && !hasLinkedJob;
            const canDirectAcceptStaff =
              !isBilateral &&
              isStaffProposal &&
              (p.status === "PENDING" || p.status === "IN_DISCUSSION") &&
              p.createdJobStatus === "DRAFT" &&
              !p.hrModified;
            const canSubmitEditedStaffDraft =
              !isBilateral &&
              isStaffProposal &&
              (p.status === "PENDING" || p.status === "IN_DISCUSSION") &&
              p.createdJobStatus === "DRAFT" &&
              Boolean(p.hrModified);
            const canActStaff = canDirectAcceptStaff || canSubmitEditedStaffDraft;
            return (
              <Card
                key={p.id}
                className={cn(
                  "hover:border-primary/40 transition-colors",
                  (isHrTurn || (isStaffProposal && canActStaff)) && "border-sky-200/90 bg-sky-50/15"
                )}
              >
                <CardContent className="p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div className="space-y-2 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-slate-900">{p.jdDraft?.title || p.title}</h3>
                      {isStaffProposal && (
                        <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-sky-100 text-sky-800 border border-sky-200">
                          <ShieldCheck className="h-3.5 w-3.5" />
                          Đề xuất từ Staff
                        </span>
                      )}
                      {isHrOrigin && (
                        <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-100 text-indigo-800 border border-indigo-200">
                          <ShieldCheck className="h-3.5 w-3.5" />
                          HR khởi tạo JD Nội bộ
                        </span>
                      )}
                      <span className={cn("px-2.5 py-0.5 rounded-full text-xs font-semibold border", liveMeta.className)}>
                        {liveMeta.label}
                      </span>
                      {(p.revisionCount ?? 0) > 0 && (
                        <span className="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-slate-100 text-slate-700 border border-slate-200">
                          Vòng trao đổi #{p.revisionCount}
                        </span>
                      )}
                      {p.iocBatchId ? (
                        <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-indigo-50 text-indigo-700 border border-indigo-200">
                          Đợt {p.iocBatchId}
                        </span>
                      ) : (
                        <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-slate-100 text-slate-600 border border-slate-200">
                          Chưa chọn Đợt IOC
                        </span>
                      )}
                    </div>

                    <div className="flex flex-wrap items-center gap-4 text-xs text-slate-600">
                      {isStaffProposal && p.createdByName && (
                        <span className="inline-flex items-center gap-1.5">
                          <ShieldCheck className="h-3.5 w-3.5 text-sky-600" />
                          Cán bộ đề xuất: <strong className="text-slate-900">{p.createdByName}</strong>
                        </span>
                      )}
                      {isStaffProposal && (p.targetHrName || p.targetHrEmail) && (
                        <span className="inline-flex items-center gap-1.5">
                          <Mail className="h-3.5 w-3.5 text-indigo-600" />
                          Gửi đích danh:{" "}
                          <strong className="text-slate-900">{p.targetHrName || p.targetHrEmail}</strong>
                        </span>
                      )}
                      <span className="inline-flex items-center gap-1.5">
                        <UserCheck className="h-3.5 w-3.5 text-primary" />
                        Mentor:{" "}
                        {p.mentorName || p.mentorEmail ? (
                          <strong className="text-slate-900">
                            {p.mentorName || p.mentorEmail}
                            {p.mentorEmail ? ` (${p.mentorEmail})` : ""}
                          </strong>
                        ) : (
                          <span className="italic text-slate-500">Chờ Staff chọn Mentor</span>
                        )}
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Users className="h-3.5 w-3.5 text-slate-400" />
                        {p.candidates.length > 0
                          ? `${p.candidates.length} ứng viên tham gia`
                          : "Chờ Staff chọn ứng viên"}
                      </span>
                      {(isStaffProposal || isHrOrigin || displaySalaryMin != null || displaySalaryMax != null) && (
                        <span className="inline-flex items-center gap-1.5 text-emerald-700 font-semibold">
                          <BadgeDollarSign className="h-3.5 w-3.5 text-emerald-600" />
                          Mức lương: {formatSalaryVND(displaySalaryMin, displaySalaryMax)}
                        </span>
                      )}
                      <span className="inline-flex items-center gap-1.5 text-slate-400">
                        <Clock className="h-3.5 w-3.5" />
                        {new Date(p.createdAt).toLocaleDateString("vi-VN")}
                      </span>
                      {!isStaffProposal && p.createdJobStatus === "APPROVED" && p.createdJobReviewedBy && (
                        <span className="inline-flex items-center gap-1 text-emerald-700 font-medium">
                          <CheckCircle2 className="h-3.5 w-3.5" />
                          Duyệt bởi {p.createdJobReviewedBy}
                        </span>
                      )}
                    </div>

                    {p.createdJobStatus === "REJECTED" && p.createdJobRejectedReason && (
                      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-800">
                        <strong>Lý do Staff trả lại JD:</strong> {p.createdJobRejectedReason}
                      </div>
                    )}

                    {isStaffProposal && p.status === "REJECTED" && p.hrNote && (
                      <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-800">
                        <strong>Lý do bạn đã từ chối:</strong> {p.hrNote}
                      </div>
                    )}

                    {p.message && (
                      <p className="text-xs text-slate-600 line-clamp-2 bg-slate-50 rounded-lg px-3 py-2 border border-slate-100">
                        “{p.message}”
                      </p>
                    )}

                    <div className="flex flex-wrap gap-1.5">
                      {p.candidates.map((c) => (
                        <button
                          key={c.userId}
                          type="button"
                          onClick={() => navigate(`/hr/candidates/${c.userId}`)}
                          className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-md bg-slate-100 hover:bg-primary/10 hover:text-primary text-slate-700 text-xs font-medium transition-colors cursor-pointer"
                          title="Xem hồ sơ ứng viên"
                        >
                          {c.candidateName || c.candidateEmail || c.userId.slice(0, 8)}
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 shrink-0">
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
                    {isHrTurn && (
                      <>
                        <Button
                          variant="outline"
                          size="sm"
                          className="text-rose-600 border-rose-200 hover:bg-rose-50"
                          leftIcon={<XCircle className="h-3.5 w-3.5" />}
                          onClick={() => setRejectingProposal(p)}
                        >
                          Từ chối
                        </Button>
                        {!jdComplete ? (
                          <Button
                            variant="primary"
                            size="sm"
                            leftIcon={<Pencil className="h-3.5 w-3.5" />}
                            onClick={() =>
                              navigate(`/hr/jobs/new?proposalId=${p.id}&visibility=PRIVATE&type=INTERNSHIP`)
                            }
                          >
                            Kiểm tra &amp; Tạo JD
                          </Button>
                        ) : (
                          <>
                            <Button
                              variant="outline"
                              size="sm"
                              leftIcon={<Pencil className="h-3.5 w-3.5" />}
                              onClick={() =>
                                navigate(`/hr/jobs/new?proposalId=${p.id}&visibility=PRIVATE&type=INTERNSHIP`)
                              }
                            >
                              Sửa đề xuất JD
                            </Button>
                            {setupComplete && (
                              <Button
                                variant="primary"
                                size="sm"
                                isLoading={confirmingProposalId === p.id}
                                leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                                onClick={() => confirmProposalMutation.mutate(p.id)}
                              >
                                Xác nhận &amp; Tạo JD
                              </Button>
                            )}
                          </>
                        )}
                      </>
                    )}
                    {isStaffTurn && (
                      <span className="inline-flex items-center gap-1.5 rounded-lg border border-blue-200 bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700">
                        <Clock className="h-3.5 w-3.5" />
                        Chờ Staff xác nhận
                      </span>
                    )}
                    {canActStaff && (
                      <>
                        {hasLinkedJob && (
                          <Button
                            variant="outline"
                            size="sm"
                            leftIcon={<Pencil className="h-3.5 w-3.5" />}
                            onClick={() => navigate(`/hr/jobs/${p.createdJobId}/edit`)}
                          >
                            {canSubmitEditedStaffDraft ? "Tiếp tục sửa JD" : "Xem & Sửa JD"}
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
                        {canDirectAcceptStaff ? (
                          <Button
                            variant="primary"
                            size="sm"
                            isLoading={acceptingProposalId === p.id}
                            leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                            onClick={() => acceptStaffMutation.mutate(p.id)}
                          >
                            Chấp nhận &amp; Kích hoạt JD
                          </Button>
                        ) : (
                          p.createdJobId && (
                            <Button
                              variant="primary"
                              size="sm"
                              isLoading={resubmittingJobId === p.createdJobId}
                              leftIcon={<Send className="h-3.5 w-3.5" />}
                              onClick={() => resubmitEditedStaffJobMutation.mutate(p.createdJobId!)}
                            >
                              Gửi lại Staff duyệt
                            </Button>
                          )
                        )}
                      </>
                    )}
                    {canActMentor && (
                      <>
                        <Button
                          variant="outline"
                          size="sm"
                          className="text-rose-600 border-rose-200 hover:bg-rose-50"
                          leftIcon={<XCircle className="h-3.5 w-3.5" />}
                          onClick={() => setRejectingProposal(p)}
                        >
                          Từ chối
                        </Button>
                        <Button
                          variant="primary"
                          size="sm"
                          leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                          onClick={() => handleAcceptAndCreatePrivateJd(p)}
                        >
                          Chấp nhận &amp; Tạo JD Private
                        </Button>
                      </>
                    )}
                    {hasLinkedJob && !canActStaff && (
                      <Button
                        variant={p.createdJobStatus === "REJECTED" ? "primary" : "outline"}
                        size="sm"
                        leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                        onClick={() =>
                          navigate(
                            p.createdJobStatus === "REJECTED" || p.createdJobStatus === "DRAFT"
                              ? `/hr/jobs/${p.createdJobId}/edit`
                              : `/hr/jobs/${p.createdJobId}`
                          )
                        }
                      >
                        {p.createdJobStatus === "REJECTED" ? "Sửa & gửi lại JD" : "Xem JD Nội bộ"}
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {!isLoading && pagination && ((pagination.totalPages ?? 1) > 1 || page > 0) && (
        <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-border">
          <p className="text-xs text-muted">
            Trang {(pagination.page ?? page) + 1} / {Math.max(1, pagination.totalPages ?? 1)} • Tổng{" "}
            {pagination.totalElements ?? proposals.length} đề xuất
          </p>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={page <= 0 || isFetching}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Trang trước
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={pagination.hasNext === false || (page + 1) >= (pagination.totalPages ?? 1) || isFetching}
              onClick={() => setPage((p) => p + 1)}
            >
              Trang sau
            </Button>
          </div>
        </div>
      )}

      {/* Discussion Modal */}
      <Modal
        isOpen={Boolean(selectedProposal)}
        onClose={() => {
          setSelectedProposalId(null);
          lastSeenMsgCountRef.current = 0;
        }}
        title={selectedProposal?.title || "Trao đổi với Mentor"}
        size="lg"
      >
        {selectedProposal && (
          <div className="space-y-4 max-h-[78vh] overflow-y-auto pr-1">
            <ProposalDetailsSummary
              proposal={selectedProposal}
              showCompanyAndHr={false}
              showInternship={true}
              showJd={true}
              highlightReadOnlyInternship={isBilateralProposal(selectedProposal)}
            />

            <ProposalChatPanel
              messages={selectedProposal.messages}
              participants={selectedProposal.participants}
              currentRole="HR"
              currentUserId={currentUser?.id}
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
                  : selectedProposal.createdByRole === "STAFF"
                  ? "Nhắn tin phản hồi cho Cán bộ vận hành (Staff) & Mentor (nhấn Enter để gửi)..."
                  : "Nhắn tin phản hồi cho Mentor (nhấn Enter để gửi)..."
              }
              onSend={(content) => replyMutation.mutate({ id: selectedProposal.id, content })}
            />

            {isBilateralProposal(selectedProposal) &&
              (selectedProposal.status === "PENDING" || selectedProposal.status === "IN_DISCUSSION") && (
              <div className="flex flex-wrap items-center justify-end gap-2 pt-2 border-t border-border">
                {selectedProposal.awaitingParty === "HR" ? (
                  <>
                    <Button
                      variant="outline"
                      size="sm"
                      className="text-rose-600 border-rose-200"
                      onClick={() => setRejectingProposal(selectedProposal)}
                    >
                      Từ chối
                    </Button>
                    <Button
                      variant={isProposalJdComplete(selectedProposal.jdDraft) ? "outline" : "primary"}
                      size="sm"
                      leftIcon={<Pencil className="h-3.5 w-3.5" />}
                      onClick={() => {
                        setSelectedProposalId(null);
                        navigate(
                          `/hr/jobs/new?proposalId=${selectedProposal.id}&visibility=PRIVATE&type=INTERNSHIP`
                        );
                      }}
                    >
                      {isProposalJdComplete(selectedProposal.jdDraft)
                        ? "Sửa đề xuất JD"
                        : "Kiểm tra & Tạo JD"}
                    </Button>
                    {isProposalJdComplete(selectedProposal.jdDraft) &&
                      isProposalSetupComplete(selectedProposal) && (
                        <Button
                          variant="primary"
                          size="sm"
                          isLoading={confirmingProposalId === selectedProposal.id}
                          leftIcon={<CheckCircle2 className="h-4 w-4" />}
                          onClick={() => confirmProposalMutation.mutate(selectedProposal.id)}
                        >
                          Xác nhận &amp; Tạo JD
                        </Button>
                      )}
                  </>
                ) : (
                  <span className="inline-flex items-center gap-1.5 rounded-lg border border-blue-200 bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700">
                    <Clock className="h-3.5 w-3.5" />
                    Đã gửi sang Cán bộ vận hành (Staff) — Đang chờ Staff kiểm tra &amp; xác nhận
                  </span>
                )}
              </div>
            )}

            {!isBilateralProposal(selectedProposal) &&
              selectedProposal.createdByRole === "STAFF" &&
              (selectedProposal.status === "PENDING" || selectedProposal.status === "IN_DISCUSSION") &&
              selectedProposal.createdJobStatus === "DRAFT" && (
              <div className="flex flex-wrap justify-end gap-2 pt-2 border-t border-border">
                {selectedProposal.createdJobId && (
                  <Button
                    variant="outline"
                    size="sm"
                    leftIcon={<Pencil className="h-3.5 w-3.5" />}
                    onClick={() => navigate(`/hr/jobs/${selectedProposal.createdJobId}/edit`)}
                  >
                    {selectedProposal.hrModified ? "Tiếp tục sửa JD" : "Xem & Sửa JD"}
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
                {!selectedProposal.hrModified ? (
                  <Button
                    variant="primary"
                    size="sm"
                    isLoading={acceptingProposalId === selectedProposal.id}
                    leftIcon={<CheckCircle2 className="h-4 w-4" />}
                    onClick={() => acceptStaffMutation.mutate(selectedProposal.id)}
                  >
                    Chấp nhận &amp; Kích hoạt JD
                  </Button>
                ) : (
                  selectedProposal.createdJobId && (
                    <Button
                      variant="primary"
                      size="sm"
                      isLoading={resubmittingJobId === selectedProposal.createdJobId}
                      leftIcon={<Send className="h-4 w-4" />}
                      onClick={() => resubmitEditedStaffJobMutation.mutate(selectedProposal.createdJobId!)}
                    >
                      Gửi lại Staff duyệt
                    </Button>
                  )
                )}
              </div>
            )}

            {selectedProposal.createdByRole === "STAFF" &&
              selectedProposal.createdJobId &&
              (selectedProposal.createdJobStatus === "PENDING" ||
                selectedProposal.createdJobStatus === "REJECTED") && (
              <div className="flex items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-900">
                <span>
                  {selectedProposal.createdJobStatus === "REJECTED"
                    ? `Bản chỉnh sửa JD đã bị Staff trả lại${selectedProposal.createdJobRejectedReason ? `: ${selectedProposal.createdJobRejectedReason}` : "."}`
                    : "Bạn đã chỉnh sửa JD Nội bộ và gửi lại Cán bộ vận hành (Staff) chờ phê duyệt."}
                </span>
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                  onClick={() =>
                    navigate(
                      selectedProposal.createdJobStatus === "REJECTED"
                        ? `/hr/jobs/${selectedProposal.createdJobId}/edit`
                        : `/hr/jobs/${selectedProposal.createdJobId}`
                    )
                  }
                >
                  {selectedProposal.createdJobStatus === "REJECTED" ? "Sửa & gửi lại" : "Xem JD Nội bộ"}
                </Button>
              </div>
            )}

            {selectedProposal.createdByRole !== "STAFF" &&
              (selectedProposal.status === "PENDING" || selectedProposal.status === "IN_DISCUSSION") &&
              !selectedProposal.createdJobId && (
              <div className="flex justify-end gap-2 pt-2 border-t border-border">
                <Button
                  variant="outline"
                  size="sm"
                  className="text-rose-600 border-rose-200"
                  onClick={() => setRejectingProposal(selectedProposal)}
                >
                  Từ chối
                </Button>
                <Button
                  variant="primary"
                  size="sm"
                  leftIcon={<CheckCircle2 className="h-4 w-4" />}
                  onClick={() => handleAcceptAndCreatePrivateJd(selectedProposal)}
                >
                  Chấp nhận &amp; Tạo JD Private
                </Button>
              </div>
            )}

            {selectedProposal.createdByRole !== "STAFF" &&
              selectedProposal.createdJobId &&
              selectedProposal.createdJobStatus !== "APPROVED" && (
              <div className="flex items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-900">
                <span>
                  {selectedProposal.createdJobStatus === "REJECTED"
                    ? `JD Nội bộ đã bị Staff trả lại${selectedProposal.createdJobRejectedReason ? `: ${selectedProposal.createdJobRejectedReason}` : "."}`
                    : selectedProposal.createdJobStatus === "CLOSED"
                      ? "JD Nội bộ đã được đóng."
                      : "JD Nội bộ đã được khởi tạo và đang chờ Cán bộ vận hành (Staff) phê duyệt."}
                </span>
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                  onClick={() =>
                    navigate(
                      selectedProposal.createdJobStatus === "REJECTED" || selectedProposal.createdJobStatus === "DRAFT"
                        ? `/hr/jobs/${selectedProposal.createdJobId}/edit`
                        : `/hr/jobs/${selectedProposal.createdJobId}`
                    )
                  }
                >
                  {selectedProposal.createdJobStatus === "REJECTED" ? "Sửa JD" : "Xem JD Nội bộ"}
                </Button>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Reject Reason Modal */}
      <Modal
        isOpen={Boolean(rejectingProposal)}
        onClose={() => {
          setRejectingProposal(null);
          setRejectReason("");
        }}
        title="Từ chối đề xuất thực tập nội bộ"
        size="sm"
      >
        <div className="space-y-4">
          <p className="text-sm text-slate-600">
            {rejectingProposal?.createdByRole === "STAFF" ? (
              <>
                Vui lòng nhập lý do từ chối để thông báo lại cho Cán bộ vận hành (Staff){" "}
                <strong>{rejectingProposal?.createdByName || "Staff"}</strong> (các học viên đang gán nháp sẽ được trả về danh sách rảnh):
              </>
            ) : (
              <>
                Vui lòng nhập lý do từ chối để thông báo lại cho Mentor{" "}
                <strong>{rejectingProposal?.mentorName || rejectingProposal?.mentorEmail}</strong>:
              </>
            )}
          </p>
          <textarea
            rows={3}
            value={rejectReason}
            onChange={(e) => setRejectReason(e.target.value)}
            placeholder="VD: Đợt IOC này công ty đã đủ chỉ tiêu..."
            className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-white outline-none focus:border-primary"
          />
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setRejectingProposal(null)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              isLoading={rejectMutation.isPending}
              disabled={!rejectReason.trim()}
              onClick={() =>
                rejectingProposal &&
                rejectMutation.mutate({ id: rejectingProposal.id, reason: rejectReason.trim() })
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
