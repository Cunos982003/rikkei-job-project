import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertCircle, ArrowRight, Lock, Mail, RefreshCw } from "lucide-react";
import { toast } from "sonner";
import { jobCandidatesApi, type JobInvitationItem } from "../../api/endpoints/jobCandidates.api";
import { jobCandidateKeys } from "../../api/queryKeys";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { shouldToastInCatch } from "@/utils/jobSafety";

function statusLabel(status: JobInvitationItem["status"]) {
  if (status === "PENDING") return "Chờ phản hồi";
  if (status === "APPLIED") return "Đã ứng tuyển";
  return "Đã từ chối";
}

function statusStyle(status: JobInvitationItem["status"]) {
  if (status === "PENDING") return "border-amber-200 bg-amber-50 text-amber-800";
  if (status === "APPLIED") return "border-emerald-200 bg-emerald-50 text-emerald-800";
  return "border-slate-200 bg-slate-100 text-slate-700";
}

export function CandidateInvitationsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [declining, setDeclining] = useState<JobInvitationItem | null>(null);

  const query = useQuery({
    queryKey: jobCandidateKeys.candidateInvitations(),
    queryFn: async () => (await jobCandidatesApi.getMyInvitations()).data,
  });

  const declineMutation = useMutation({
    mutationFn: (id: string) => jobCandidatesApi.declineInvitation(id),
    onSuccess: () => {
      toast.success("Đã từ chối lời mời ứng tuyển");
      setDeclining(null);
      queryClient.invalidateQueries({ queryKey: jobCandidateKeys.candidateInvitations() });
    },
    onError: (err: unknown) => {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        "Không thể từ chối lời mời lúc này";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
  });

  if (query.isLoading) return <Card><CardContent className="py-12 text-center text-sm text-muted">Đang tải lời mời ứng tuyển...</CardContent></Card>;
  if (query.isError) return <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-danger flex items-center justify-between"><div className="flex items-center gap-2"><AlertCircle className="h-5 w-5" />Không thể tải danh sách lời mời.</div><Button size="sm" variant="outline" leftIcon={<RefreshCw className="h-3.5 w-3.5" />} onClick={() => query.refetch()}>Thử lại</Button></div>;

  const invitations = query.data ?? [];

  return <div className="mx-auto max-w-5xl space-y-6"><div className="border-b border-border pb-4"><h1 className="text-2xl font-bold text-foreground">Lời mời ứng tuyển</h1><p className="mt-1 text-sm text-muted">Các lời mời vị trí công việc dành cho bạn.</p></div>{invitations.length === 0 ? <Card><CardContent className="py-16 text-center"><Mail className="mx-auto h-10 w-10 text-muted" /><h3 className="mt-3 font-semibold">Chưa có lời mời ứng tuyển</h3></CardContent></Card> : <div className="grid gap-4">{invitations.map(invitation => { const isJobClosed = invitation.jobStatus === "CLOSED"; const isJobExpired = invitation.jobStatus === "EXPIRED"; const isJobStopped = isJobClosed || isJobExpired; return <Card key={invitation.id}><CardContent className="p-5"><div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between"><div className="min-w-0"><div className="flex flex-wrap items-center gap-2"><h2 className="font-semibold text-foreground">{invitation.jobTitle || "Vị trí tuyển dụng"}</h2><span className={`rounded-md border px-2 py-1 text-[11px] font-semibold ${statusStyle(invitation.status)}`}>{statusLabel(invitation.status)}</span>{isJobClosed && <span className="inline-flex items-center gap-1 rounded-md border border-amber-500/30 bg-amber-500/10 px-2 py-1 text-[11px] font-semibold text-amber-700 dark:text-amber-300"><Lock className="h-3 w-3" />Tin đã đóng • Chỉ xem</span>}{isJobExpired && <span className="rounded-md border border-slate-400/30 bg-slate-500/10 px-2 py-1 text-[11px] font-semibold text-muted">Tin đã hết hạn nộp</span>}</div><p className="mt-1 text-sm text-muted">{invitation.companyName || "Công ty"}</p>{invitation.message && <p className="mt-3 rounded-lg border border-border bg-background/60 p-3 text-sm text-foreground">“{invitation.message}”</p>}<p className="mt-3 text-xs text-muted">Ngày mời: {invitation.createdAt ? new Date(invitation.createdAt).toLocaleDateString("vi-VN") : "—"}</p></div><div className="flex shrink-0 gap-2">{!isJobStopped ? <Button size="sm" variant="outline" rightIcon={<ArrowRight className="h-3.5 w-3.5" />} onClick={() => navigate(`/candidate/jobs/${invitation.jobId}`)}>Xem JD &amp; ứng tuyển</Button> : <span className="text-xs text-muted self-center">{isJobClosed ? "Tin tuyển dụng đã đóng" : "Tin tuyển dụng đã hết hạn"}</span>}{invitation.status === "PENDING" && !isJobClosed && <Button size="sm" variant="danger" onClick={() => setDeclining(invitation)}>Từ chối</Button>}</div></div></CardContent></Card>; })}</div>}<Modal isOpen={declining !== null} onClose={() => setDeclining(null)} title="Từ chối lời mời ứng tuyển" description="Bạn có chắc chắn muốn từ chối lời mời này không?" footer={<div className="flex justify-end gap-2"><Button size="sm" variant="outline" onClick={() => setDeclining(null)}>Hủy</Button><Button size="sm" variant="danger" isLoading={declineMutation.isPending} onClick={() => declining && declineMutation.mutate(declining.id)}>Xác nhận từ chối</Button></div>}><p className="text-sm">Vị trí: <strong>{declining?.jobTitle || "Ứng tuyển"}</strong></p></Modal></div>;
}

