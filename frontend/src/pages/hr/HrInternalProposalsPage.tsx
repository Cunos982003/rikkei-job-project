import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  CheckCircle2,
  XCircle,
  MessageSquare,
  Users,
  Layers,
  Send,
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

export function HrInternalProposalsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [selectedProposal, setSelectedProposal] = useState<ProposalResponse | null>(null);
  const [replyText, setReplyText] = useState("");
  const [rejectingProposal, setRejectingProposal] = useState<ProposalResponse | null>(null);
  const [rejectReason, setRejectReason] = useState("");

  const { data: proposals = [], isLoading, isFetching, refetch } = useQuery({
    queryKey: ["hr-internal-proposals", statusFilter],
    queryFn: async () => (await internalProposalsApi.listHrProposals(statusFilter)).data ?? [],
  });

  const replyMutation = useMutation({
    mutationFn: ({ id, content }: { id: string; content: string }) =>
      internalProposalsApi.postMessage(id, content),
    onSuccess: (res) => {
      setReplyText("");
      if (res.data) setSelectedProposal(res.data);
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
      toast.success("Đã gửi phản hồi tới Mentor");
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
      setSelectedProposal(null);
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
            const meta = STATUS_META[p.status] ?? STATUS_META.PENDING;
            const canAct = p.status === "PENDING" || p.status === "IN_DISCUSSION";
            return (
              <Card key={p.id} className="hover:border-primary/40 transition-colors">
                <CardContent className="p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div className="space-y-2 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="text-base font-bold text-slate-900">{p.title}</h3>
                      <span className={cn("px-2.5 py-0.5 rounded-full text-xs font-semibold border", meta.className)}>
                        {meta.label}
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
                        {p.candidates.length} ứng viên tham gia
                      </span>
                      <span className="inline-flex items-center gap-1.5 text-slate-400">
                        <Clock className="h-3.5 w-3.5" />
                        {new Date(p.createdAt).toLocaleDateString("vi-VN")}
                      </span>
                    </div>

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
                      onClick={() => setSelectedProposal(p)}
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
                    {p.status === "ACCEPTED" && p.createdJobId && (
                      <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                        onClick={() => navigate(`/hr/jobs/${p.createdJobId}/edit`)}
                      >
                        Xem JD Nội bộ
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
        onClose={() => setSelectedProposal(null)}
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
                </p>
              </div>
            </div>

            <div className="space-y-2 max-h-60 overflow-y-auto rounded-xl border border-slate-200 bg-slate-50/70 p-3">
              {selectedProposal.messages.map((m) => (
                <div
                  key={m.id}
                  className={cn(
                    "rounded-lg px-3 py-2 text-xs border",
                    m.senderRole === "HR"
                      ? "bg-red-50/70 border-red-100 ml-6"
                      : "bg-white border-slate-200 mr-6"
                  )}
                >
                  <div className="flex items-center justify-between gap-2 mb-1">
                    <span className="font-bold text-slate-800">
                      {m.senderName || m.senderRole} ({m.senderRole})
                    </span>
                    <span className="text-[11px] text-slate-400">
                      {new Date(m.createdAt).toLocaleString("vi-VN")}
                    </span>
                  </div>
                  <p className="text-slate-700 whitespace-pre-wrap">{m.content}</p>
                </div>
              ))}
            </div>

            {(selectedProposal.status === "PENDING" || selectedProposal.status === "IN_DISCUSSION") && (
              <div className="space-y-3">
                <div className="flex gap-2">
                  <input
                    type="text"
                    value={replyText}
                    onChange={(e) => setReplyText(e.target.value)}
                    placeholder="Phản hồi lại cho Mentor..."
                    className="flex-1 h-9 px-3 text-sm rounded-lg border border-slate-200 bg-white outline-none focus:border-primary"
                  />
                  <Button
                    variant="secondary"
                    size="sm"
                    isLoading={replyMutation.isPending}
                    disabled={!replyText.trim()}
                    leftIcon={<Send className="h-3.5 w-3.5" />}
                    onClick={() =>
                      replyMutation.mutate({ id: selectedProposal.id, content: replyText.trim() })
                    }
                  >
                    Gửi
                  </Button>
                </div>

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
