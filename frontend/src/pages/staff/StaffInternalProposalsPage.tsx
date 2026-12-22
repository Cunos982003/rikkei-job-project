import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Building2,
  Clock,
  ExternalLink,
  Layers,
  Loader2,
  Mail,
  MessageSquare,
  Plus,
  RefreshCw,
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
  type ProposalResponse,
  type ProposalStatus,
} from "../../api/endpoints/internalProposals.api";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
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
    className: "bg-slate-100 text-slate-600 border-slate-200",
  },
};

function getStaffProposalBadge(p: ProposalResponse): { label: string; className: string } {
  const isStaffCreated = p.createdByRole === "STAFF";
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
  const [selectedProposalId, setSelectedProposalId] = useState<string | null>(null);
  const lastSeenMsgCountRef = useRef<number>(0);

  const { data: proposals = [], isLoading, isFetching, refetch } = useQuery({
    queryKey: ["staff-internal-proposals", statusFilter, sourceFilter],
    queryFn: async () => (await internalProposalsApi.listStaffProposals(statusFilter, sourceFilter)).data ?? [],
    refetchInterval: 5_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  });

  const { data: liveProposalDetail, isFetching: isLiveChatFetching } = useQuery({
    queryKey: ["internal-proposal-detail", selectedProposalId],
    queryFn: async () => (await internalProposalsApi.getProposalDetail(selectedProposalId!)).data ?? null,
    enabled: Boolean(selectedProposalId),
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
          <span className="text-xs font-semibold text-slate-500 mr-1">Nguồn JD:</span>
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
                  : "bg-white text-slate-600 border-slate-200 hover:bg-slate-50"
              )}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <span className="text-xs font-semibold text-slate-500 mr-1">Trạng thái:</span>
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
                  : "bg-white text-slate-600 border-slate-200 hover:bg-slate-50"
              )}
            >
              {tab.label}
            </button>
          ))}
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
            <p className="font-semibold text-slate-800">Chưa có đề xuất JD Nội bộ nào được gửi</p>
            <p className="text-sm text-slate-500 max-w-md mx-auto">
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
            return (
              <Card key={p.id} className="hover:border-primary/40 transition-colors">
                <CardContent className="p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div className="space-y-2 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-slate-900">{p.title}</h3>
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
                      {p.iocBatchId && (
                        <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-indigo-50 text-indigo-700 border border-indigo-200">
                          Đợt {p.iocBatchId}
                        </span>
                      )}
                    </div>

                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-slate-600">
                      <span className="inline-flex items-center gap-1.5">
                        <Building2 className="h-3.5 w-3.5 text-sky-600" />
                        Doanh nghiệp: <strong className="text-slate-900">{p.companyName}</strong>
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Mail className="h-3.5 w-3.5 text-amber-600" />
                        HR nhận:{" "}
                        <strong className="text-slate-900">
                          {p.targetHrName || p.targetHrEmail || "HR doanh nghiệp"}
                        </strong>
                        {p.targetHrEmail && p.targetHrName && (
                          <span className="text-slate-500">({p.targetHrEmail})</span>
                        )}
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                        Mentor: <strong className="text-slate-900">{p.mentorName || p.mentorEmail}</strong>
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Users className="h-3.5 w-3.5 text-slate-400" />
                        {p.candidates.length} học viên
                      </span>
                      <span className="inline-flex items-center gap-1.5 text-emerald-700 font-semibold">
                        <BadgeDollarSign className="h-3.5 w-3.5 text-emerald-600" />
                        Mức lương: {formatSalaryVND(p.salaryMin, p.salaryMax)}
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
                      <p className="text-xs text-slate-600 line-clamp-2 bg-slate-50 rounded-lg px-3 py-2 border border-slate-100">
                        “{p.message}”
                      </p>
                    )}

                    <div className="flex flex-wrap gap-1.5">
                      {p.candidates.map((c) => (
                        <button
                          key={c.userId}
                          type="button"
                          onClick={() => navigate(`/staff/candidates/${c.userId}`)}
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
          <div className="space-y-4 max-h-[75vh] overflow-y-auto pr-1">
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 rounded-xl bg-slate-50 border border-slate-200 p-3.5 text-xs">
              <div>
                <span className="text-slate-500">Doanh nghiệp:</span>
                <p className="font-semibold text-slate-900 mt-0.5">{selectedProposal.companyName}</p>
              </div>
              <div>
                <span className="text-slate-500">HR nhận đề xuất:</span>
                <p className="font-semibold text-slate-900 mt-0.5">
                  {selectedProposal.targetHrName || selectedProposal.targetHrEmail || "HR doanh nghiệp"}
                </p>
              </div>
              <div>
                <span className="text-slate-500">Đợt IOC &amp; Mentor:</span>
                <p className="font-semibold text-indigo-700 mt-0.5">
                  {selectedProposal.iocBatchId} • {selectedProposal.mentorName || selectedProposal.mentorEmail}
                </p>
              </div>
              <div className="sm:col-span-3">
                <span className="text-slate-500">Mức lương / Trợ cấp đề xuất:</span>
                <p className="font-semibold text-emerald-700 mt-0.5">
                  {formatSalaryVND(selectedProposal.salaryMin, selectedProposal.salaryMax)}
                </p>
              </div>
            </div>

            <ProposalChatPanel
              messages={selectedProposal.messages}
              participants={selectedProposal.participants}
              currentRole={chatRole}
              currentUserId={currentUser?.id}
              title="Trao đổi Staff ↔ HR & Mentor"
              canSend={selectedProposal.status !== "REJECTED" && selectedProposal.status !== "CANCELLED"}
              isSending={replyMutation.isPending}
              isLiveSyncing={isLiveChatFetching}
              placeholder="Nhắn tin trao đổi với HR về đề xuất JD Nội bộ này..."
              onSend={(content) => replyMutation.mutate({ id: selectedProposal.id, content })}
            />
          </div>
        )}
      </Modal>
    </div>
  );
}

export default StaffInternalProposalsPage;
