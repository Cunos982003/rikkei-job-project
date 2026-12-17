import { useEffect, useRef, useState } from "react";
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
} from "lucide-react";
import { toast } from "sonner";
import {
  internalProposalsApi,
  type ProposalResponse,
  type ProposalStatus,
} from "../../api/endpoints/internalProposals.api";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { cn } from "../../utils/cn";

const STATUS_META: Record<ProposalStatus, { label: string; className: string }> = {
  PENDING: { label: "Mới gửi • Chờ duyệt", className: "bg-amber-50 text-amber-800 border-amber-200" },
  IN_DISCUSSION: { label: "Đang trao đổi", className: "bg-blue-50 text-blue-700 border-blue-200" },
  ACCEPTED: { label: "Đã chấp nhận & Tạo JD", className: "bg-emerald-50 text-emerald-700 border-emerald-200" },
  REJECTED: { label: "Đã từ chối", className: "bg-rose-50 text-rose-700 border-rose-200" },
  CANCELLED: { label: "Mentor đã hủy", className: "bg-slate-100 text-slate-600 border-slate-200" },
};

function getLiveStatusMeta(p: ProposalResponse): { label: string; className: string } {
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

  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [selectedProposalId, setSelectedProposalId] = useState<string | null>(null);
  const [rejectingProposal, setRejectingProposal] = useState<ProposalResponse | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const lastSeenMsgCountRef = useRef<number>(0);

  const { data: proposals = [], isLoading, isFetching, refetch } = useQuery({
    queryKey: ["hr-internal-proposals", statusFilter],
    queryFn: async () => (await internalProposalsApi.listHrProposals(statusFilter)).data ?? [],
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
    onError: () => toast.error("Không thể gửi tin nhắn trao đổi"),
  });

  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      internalProposalsApi.rejectProposal(id, reason),
    onSuccess: () => {
      toast.success("Đã từ chối đề xuất và thông báo cho Mentor");
      setRejectingProposal(null);
      setRejectReason("");
      setSelectedProposalId(null);
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
    },
    onError: () => toast.error("Không thể từ chối đề xuất"),
  });

  const handleAcceptAndCreatePrivateJd = (proposal: ProposalResponse) => {
    navigate(`/hr/jobs/new?proposalId=${proposal.id}&visibility=PRIVATE&type=INTERNSHIP`);
  };

  return (
    <div className="w-full space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground">Đề Xuất Thực Tập Nội Bộ Từ Mentor</h1>
          <p className="mt-1 text-sm text-muted">
            Trao đổi với Mentor, xem danh sách ứng viên đề xuất và chấp nhận khởi tạo JD Nội bộ (Private) gắn Mentor & Đợt thực tập IOC.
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

      {/* Filter pills */}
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

      {isLoading ? (
        <Card>
          <CardContent className="py-12 text-center text-sm text-muted flex items-center justify-center gap-2">
            <Loader2 className="h-4 w-4 animate-spin" /> Đang tải đề xuất từ Mentor...
          </CardContent>
        </Card>
      ) : proposals.length === 0 ? (
        <Card>
          <CardContent className="py-14 text-center space-y-2">
            <Layers className="h-10 w-10 text-slate-300 mx-auto" />
            <p className="font-semibold text-slate-800">Chưa có đề xuất thực tập nội bộ nào</p>
            <p className="text-sm text-slate-500">
              Khi Mentor gửi đề xuất kèm danh sách ứng viên cho doanh nghiệp của bạn, yêu cầu sẽ hiển thị tại đây.
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {proposals.map((p) => {
            const liveMeta = getLiveStatusMeta(p);
            const hasLinkedJob = Boolean(p.createdJobId);
            const canAct = (p.status === "PENDING" || p.status === "IN_DISCUSSION") && !hasLinkedJob;
            return (
              <Card key={p.id} className="hover:border-primary/40 transition-colors">
                <CardContent className="p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div className="space-y-2 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-slate-900">{p.title}</h3>
                      <span className={cn("px-2.5 py-0.5 rounded-full text-xs font-semibold border", liveMeta.className)}>
                        {liveMeta.label}
                      </span>
                      <span className="px-2.5 py-0.5 rounded-full text-xs font-medium bg-indigo-50 text-indigo-700 border border-indigo-200">
                        Đợt {p.iocBatchId}
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-4 text-xs text-slate-600">
                      <span className="inline-flex items-center gap-1.5">
                        <UserCheck className="h-3.5 w-3.5 text-primary" />
                        Mentor: <strong className="text-slate-900">{p.mentorName || p.mentorEmail}</strong> ({p.mentorEmail})
                      </span>
                      <span className="inline-flex items-center gap-1.5">
                        <Users className="h-3.5 w-3.5 text-slate-400" />
                        {p.candidates.length} ứng viên đang tham gia
                      </span>
                      <span className="inline-flex items-center gap-1.5 text-slate-400">
                        <Clock className="h-3.5 w-3.5" />
                        {new Date(p.createdAt).toLocaleDateString("vi-VN")}
                      </span>
                      {p.createdJobStatus === "APPROVED" && p.createdJobReviewedBy && (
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
                    {canAct && (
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
                          Chấp nhận & Tạo JD Private
                        </Button>
                      </>
                    )}
                    {hasLinkedJob && (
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
          <div className="space-y-4 max-h-[75vh] overflow-y-auto pr-1">
            <div className="grid grid-cols-2 gap-3 rounded-xl bg-slate-50 border border-slate-200 p-3.5 text-xs">
              <div>
                <span className="text-slate-500">Mentor đề xuất:</span>
                <p className="font-semibold text-slate-900 mt-0.5">
                  {selectedProposal.mentorName || selectedProposal.mentorEmail}
                </p>
              </div>
              <div>
                <span className="text-slate-500">Đợt thực tập IOC:</span>
                <p className="font-semibold text-indigo-700 mt-0.5">
                  {selectedProposal.iocBatchId} {selectedProposal.iocBatchName ? `• ${selectedProposal.iocBatchName}` : ""}
                  {selectedProposal.durationWeeks ? ` (${selectedProposal.durationWeeks} tuần)` : ""}
                </p>
              </div>
            </div>

            <ProposalChatPanel
              messages={selectedProposal.messages}
              currentRole="HR"
              canSend={selectedProposal.status !== "REJECTED" && selectedProposal.status !== "CANCELLED"}
              isSending={replyMutation.isPending}
              isLiveSyncing={isLiveChatFetching}
              placeholder="Nhắn tin phản hồi cho Mentor (nhấn Enter để gửi)..."
              onSend={(content) => replyMutation.mutate({ id: selectedProposal.id, content })}
            />

            {(selectedProposal.status === "PENDING" || selectedProposal.status === "IN_DISCUSSION") &&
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
                  Chấp nhận & Tạo JD Private
                </Button>
              </div>
            )}

            {selectedProposal.createdJobId &&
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
            Vui lòng nhập lý do từ chối để thông báo lại cho Mentor{" "}
            <strong>{rejectingProposal?.mentorName || rejectingProposal?.mentorEmail}</strong>:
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
