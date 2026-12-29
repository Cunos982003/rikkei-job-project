import { useMemo, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertCircle,
  AlertTriangle,
  Award,
  CalendarDays,
  CheckCircle2,
  ClipboardCheck,
  ExternalLink,
  Eye,
  Kanban,
  Loader2,
  Lock,
  MessageSquare,
  Pencil,
  ShieldAlert,
  UserCheck,
  Users,
} from "lucide-react";
import { toast } from "sonner";
import { hrJobsApi, type EnrolledInternDetailItem } from "../../api/endpoints/hrJobs.api";
import { internalProposalsApi } from "../../api/endpoints/internalProposals.api";
import {
  COMPLAINT_STATUS_META,
  VIOLATION_META,
  internComplaintsApi,
  type InternComplaintResponse,
  type ViolationType,
} from "../../api/endpoints/internComplaints.api";
import { JobDetailView } from "../../components/job/JobDetailView";
import { JobApplicantsSection } from "../../components/hr/JobApplicantsSection";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import { useAuthStore } from "../../store/useAuthStore";
import { getEnrolledInternStatusMeta } from "../../utils/jobSafety";
import { useSmartBack } from "../../hooks/useSmartBack";
import { Button } from "../../components/common/Button";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

const OPEN_COMPLAINT_STATUSES = new Set([
  "PENDING_STAFF_REVIEW",
  "ASSIGNED_TO_MENTOR",
  "PENDING_STAFF_APPROVAL",
  "REVISION_REQUIRED",
  "EXECUTION_FAILED",
]);

export function HrJobDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const handleBack = useSmartBack("/hr/jobs", { excludeSuffixes: ["/edit", "/board"] });
  const queryClient = useQueryClient();
  const currentUser = useAuthStore((s) => s.user);
  const [isCloseOpen, setIsCloseOpen] = useState(false);
  const [internTab, setInternTab] = useState<"ACTIVE" | "REMOVED">("ACTIVE");

  // Complaint modal state
  const [complainingIntern, setComplainingIntern] = useState<EnrolledInternDetailItem | null>(null);
  const [violationType, setViolationType] = useState<ViolationType>("POLICY_VIOLATION");
  const [complaintTitle, setComplaintTitle] = useState("");
  const [complaintDesc, setComplaintDesc] = useState("");
  const [complaintEvidence, setComplaintEvidence] = useState("");

  const { data: response, isLoading, isError, refetch } = useQuery({
    queryKey: ["hr", "jobs", "detail", id],
    queryFn: async () => {
      const res = await hrJobsApi.getJob(id!);
      return res.data;
    },
    enabled: Boolean(id),
  });

  const isPrivateJob = response?.visibility === "PRIVATE";
  const isLockedPrivateApproved = isPrivateJob && response?.status === "APPROVED";

  const { data: enrolledDetail, isLoading: loadingInterns } = useQuery({
    queryKey: ["hr", "jobs", "enrolled-interns", id],
    queryFn: async () => (await hrJobsApi.getEnrolledInterns(id!)).data ?? null,
    enabled: Boolean(id) && isPrivateJob,
  });

  const {
    data: discussionProposal,
    isLoading: loadingDiscussion,
    isFetching: syncingDiscussion,
  } = useQuery({
    queryKey: ["internal-proposal-by-job", id],
    queryFn: async () => (await internalProposalsApi.getProposalByJob(id!)).data ?? null,
    enabled: Boolean(id) && isPrivateJob,
    refetchInterval: 2_500,
    refetchIntervalInBackground: false,
  });

  const sendMessageMutation = useMutation({
    mutationFn: (content: string) => internalProposalsApi.postMessageByJob(id!, content),
    onSuccess: (res) => {
      if (res.data) {
        queryClient.setQueryData(["internal-proposal-by-job", id], res.data);
      }
      queryClient.invalidateQueries({ queryKey: ["internal-proposal-by-job", id] });
      queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi tin nhắn trao đổi"));
      }
    },
  });

  const { data: jobComplaints = [] } = useQuery({
    queryKey: ["hr", "intern-complaints", "by-job", id],
    queryFn: async () => (await internComplaintsApi.listHrComplaints({ jobId: id!, size: 100 })).data?.items ?? [],
    enabled: Boolean(id) && isLockedPrivateApproved,
  });

  const openComplaintByUser = useMemo(() => {
    const map = new Map<string, InternComplaintResponse>();
    for (const c of jobComplaints) {
      if (OPEN_COMPLAINT_STATUSES.has(c.status) && !map.has(c.violatingUserId)) {
        map.set(c.violatingUserId, c);
      }
    }
    return map;
  }, [jobComplaints]);

  const closeMutation = useMutation({
    mutationFn: () => hrJobsApi.closeJob(id!),
    onSuccess: () => {
      toast.success("Đã đóng tin tuyển dụng thành công");
      setIsCloseOpen(false);
      queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
      refetch();
    },
  });

  const createComplaintMutation = useMutation({
    mutationFn: () => {
      if (!id || !complainingIntern) throw new Error("Thiếu thông tin học viên");
      return internComplaintsApi.createHrComplaint({
        jobId: id,
        violatingUserId: complainingIntern.userId,
        violationType,
        title: complaintTitle.trim(),
        description: complaintDesc.trim(),
        evidenceNote: complaintEvidence.trim() || undefined,
      });
    },
    onSuccess: () => {
      toast.success("Đã gửi đơn khiếu nại học viên tới Cán bộ vận hành (Staff)");
      setComplainingIntern(null);
      setViolationType("POLICY_VIOLATION");
      setComplaintTitle("");
      setComplaintDesc("");
      setComplaintEvidence("");
      queryClient.invalidateQueries({ queryKey: ["hr", "intern-complaints"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi đơn khiếu nại học viên"));
      }
    },
  });

  if (isLoading) {
    return (
      <div className="mx-auto max-w-7xl space-y-6 py-6">
        <Skeleton className="h-6 w-52" />
        <Skeleton className="h-56 rounded-3xl" />
        <div className="grid gap-6 lg:grid-cols-3">
          <Skeleton className="h-96 rounded-3xl lg:col-span-2" />
          <Skeleton className="h-72 rounded-3xl" />
        </div>
      </div>
    );
  }

  if (isError || !response) {
    return (
      <div className="mx-auto max-w-2xl space-y-4 py-16 text-center">
        <AlertCircle className="mx-auto h-12 w-12 text-danger" />
        <h2 className="text-lg font-semibold text-foreground">Không tìm thấy tin tuyển dụng</h2>
        <p className="text-xs text-muted">Tin không tồn tại hoặc bạn không có quyền xem thông tin này.</p>
        <div className="flex justify-center gap-2">
          <Button variant="outline" size="sm" onClick={handleBack}>
            Quay lại
          </Button>
          <Button variant="primary" size="sm" onClick={() => refetch()}>
            Thử lại
          </Button>
        </div>
      </div>
    );
  }

  const isJobClosed = response.status === "CLOSED";
  const canEdit = !isLockedPrivateApproved && response.status !== "PENDING" && !isJobClosed && response.status !== "EXPIRED";
  const allInterns = enrolledDetail?.interns ?? [];
  const activeInterns = allInterns.filter((i) => i.status === "ACTIVE");
  const removedInterns = allInterns.filter((i) => i.status !== "ACTIVE");
  const visibleInterns = internTab === "ACTIVE" ? activeInterns : removedInterns;

  const jdRequiredSkillMap = new Map<string, number>();
  for (const sk of response.skills || []) {
    if (sk.skillName) jdRequiredSkillMap.set(sk.skillName.toLowerCase(), sk.minScore);
  }

  const privateInternsPanel = isPrivateJob ? (
    <Card className="rounded-3xl border-indigo-200/80 overflow-hidden">
      <CardHeader className="bg-gradient-to-r from-indigo-50/90 via-white to-white border-b border-indigo-100">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
          <div>
            <CardTitle className="text-base font-bold text-indigo-950 flex items-center gap-2">
              <Users className="h-5 w-5 text-indigo-600" />
              Thực tập nội bộ IOC &amp; Danh sách học viên tham gia ({activeInterns.length})
            </CardTitle>
            <div className="mt-1.5 flex flex-wrap items-center gap-3 text-xs text-muted">
              <span className="inline-flex items-center gap-1">
                <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                Mentor phụ trách:{" "}
                <strong className="text-foreground">
                  {enrolledDetail?.mentorName || response.assignedMentorName || enrolledDetail?.mentorEmail || response.assignedMentorEmail || "Chưa gán"}
                </strong>
              </span>
              {(enrolledDetail?.iocBatchId || response.iocBatchId) && (
                <span className="inline-flex items-center gap-1">
                  <CalendarDays className="h-3.5 w-3.5 text-indigo-600" />
                  Đợt: <strong>{enrolledDetail?.iocBatchId || response.iocBatchId}</strong>
                  {(enrolledDetail?.iocBatchName || response.iocBatchName) && (
                    <span>({enrolledDetail?.iocBatchName || response.iocBatchName})</span>
                  )}
                  {enrolledDetail?.batchStartDate && enrolledDetail?.batchEndDate && (
                    <span className="text-indigo-700 font-semibold">
                      • {new Date(enrolledDetail.batchStartDate).toLocaleDateString("vi-VN")} →{" "}
                      {new Date(enrolledDetail.batchEndDate).toLocaleDateString("vi-VN")}
                    </span>
                  )}
                  {(enrolledDetail?.durationWeeks || response.durationWeeks) && (
                    <span className="px-1.5 py-0.5 rounded bg-indigo-100 text-indigo-800 font-bold">
                      {enrolledDetail?.durationWeeks || response.durationWeeks} tuần
                    </span>
                  )}
                </span>
              )}
              {response.evaluationTemplateName && (
                <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-surface border border-indigo-200 text-indigo-800">
                  <ClipboardCheck className="h-3.5 w-3.5 text-indigo-600" />
                  Mẫu đánh giá: <strong>{response.evaluationTemplateName}</strong>
                </span>
              )}
            </div>
          </div>

          <div className="flex items-center gap-2">
            {isLockedPrivateApproved && (
              <span className="inline-flex items-center gap-1.5 rounded-full border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-800">
                <Lock className="h-3.5 w-3.5" />
                Đã phê duyệt • Khóa chỉnh sửa
              </span>
            )}
            <Button
              variant="outline"
              size="sm"
              leftIcon={<ShieldAlert className="h-3.5 w-3.5 text-rose-600" />}
              onClick={() => navigate("/hr/intern-complaints")}
            >
              Đơn khiếu nại ({jobComplaints.length})
            </Button>
          </div>
        </div>
      </CardHeader>

      <CardContent className="p-5 space-y-4">
        <div className="flex items-center gap-2 border-b border-border pb-3">
          <button
            type="button"
            onClick={() => setInternTab("ACTIVE")}
            className={cn(
              "px-3 py-1.5 rounded-lg text-xs font-semibold border cursor-pointer transition-colors",
              internTab === "ACTIVE"
                ? "bg-primary text-white border-primary"
                : "bg-surface text-muted border-border hover:bg-background/60"
            )}
          >
            Đang tham gia thực tập ({activeInterns.length})
          </button>
          <button
            type="button"
            onClick={() => setInternTab("REMOVED")}
            className={cn(
              "px-3 py-1.5 rounded-lg text-xs font-semibold border cursor-pointer transition-colors",
              internTab === "REMOVED"
                ? "bg-slate-800 text-white border-slate-800"
                : "bg-surface text-muted border-border hover:bg-background/60"
            )}
          >
            Đã rời / Đã gỡ ({removedInterns.length})
          </button>
        </div>

        {loadingInterns ? (
          <div className="space-y-3">
            <Skeleton className="h-24 w-full rounded-2xl" />
            <Skeleton className="h-24 w-full rounded-2xl" />
          </div>
        ) : visibleInterns.length === 0 ? (
          <p className="py-8 text-center text-xs text-muted">
            {internTab === "ACTIVE"
              ? "Chưa có học viên nào đang tham gia thực tập trên JD này."
              : "Chưa có học viên nào bị gỡ khỏi JD này."}
          </p>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {visibleInterns.map((intern) => {
              const openComplaint = openComplaintByUser.get(intern.userId);
              const openMeta = openComplaint ? COMPLAINT_STATUS_META[openComplaint.status] : null;
              return (
                <div
                  key={intern.userId}
                  className={cn(
                    "rounded-2xl border p-4 space-y-3 transition-colors",
                    intern.status === "ACTIVE"
                      ? "border-border bg-surface hover:border-indigo-300"
                      : "border-border bg-background/60"
                  )}
                >
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <p className="font-bold text-sm text-foreground truncate">
                          {intern.fullName || intern.email || "Ứng viên"}
                        </p>
                        {intern.classCode && (
                          <span className="px-2 py-0.5 rounded bg-slate-100 text-muted text-[11px] font-medium">
                            {intern.classCode}
                          </span>
                        )}
                        {intern.overallScore != null && (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200 text-[11px] font-bold">
                            <Award className="h-3 w-3" /> {intern.overallScore}/100
                          </span>
                        )}
                      </div>
                      {intern.email && <p className="text-xs text-muted mt-0.5 truncate">{intern.email}</p>}
                      {intern.headline && (
                        <p className="text-xs text-muted mt-1 line-clamp-1">{intern.headline}</p>
                      )}
                    </div>

                    <span
                      className={cn(
                        "shrink-0 px-2 py-0.5 rounded-full text-[11px] font-semibold border",
                        getEnrolledInternStatusMeta(intern.status, true).badgeClassName
                      )}
                    >
                      {getEnrolledInternStatusMeta(intern.status, true).label}
                    </span>
                  </div>

                  {/* Skills & scores */}
                  <div className="space-y-1.5">
                    <p className="text-[11px] font-semibold uppercase tracking-wider text-muted">
                      Kỹ năng hiện có ({(intern.skills ?? []).length})
                    </p>
                    {(intern.skills ?? []).length === 0 ? (
                      <p className="text-xs text-muted italic">Chưa có dữ liệu kỹ năng tổng hợp.</p>
                    ) : (
                      <div className="flex flex-wrap gap-1.5">
                        {(intern.skills ?? []).slice(0, 8).map((sk) => {
                          const requiredMin = jdRequiredSkillMap.get(sk.name.toLowerCase());
                          const meetsJd = requiredMin != null && sk.score != null && sk.score >= requiredMin;
                          return (
                            <span
                              key={`${intern.userId}-${sk.name}`}
                              className={cn(
                                "inline-flex items-center gap-1 rounded-lg border px-2 py-0.5 text-[11px] font-medium",
                                meetsJd
                                  ? "border-emerald-200 bg-emerald-50 text-emerald-800"
                                  : "border-border bg-background/60 text-foreground/90"
                              )}
                            >
                              {sk.verified && <CheckCircle2 className="h-3 w-3 text-emerald-600" />}
                              <span>{sk.name}</span>
                              {sk.score != null && <strong className="ml-0.5">{sk.score}</strong>}
                            </span>
                          );
                        })}
                      </div>
                    )}
                  </div>

                  {intern.status !== "ACTIVE" && intern.removalReason && (
                    <div className="rounded-lg border border-rose-200 bg-rose-50/70 px-3 py-2 text-xs text-rose-800">
                      <strong>Lý do gỡ:</strong> {intern.removalReason}
                    </div>
                  )}

                  <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-border">
                    <div className="flex items-center gap-1.5">
                      <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                        onClick={() => navigate(`/hr/candidates/${intern.userId}`)}
                      >
                        Hồ sơ &amp; Kỹ năng
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => navigate(`/hr/interns/${intern.userId}`)}
                      >
                        Tiến độ IOC
                      </Button>
                    </div>

                    {isLockedPrivateApproved && !isJobClosed && intern.status === "ACTIVE" && (
                      openComplaint && openMeta ? (
                        <button
                          type="button"
                          onClick={() => navigate("/hr/intern-complaints")}
                          className={cn(
                            "inline-flex items-center gap-1 rounded-lg border px-2.5 py-1 text-[11px] font-semibold cursor-pointer",
                            openMeta.badgeClass
                          )}
                        >
                          <AlertTriangle className="h-3 w-3" />
                          {openMeta.label}
                        </button>
                      ) : (
                        <Button
                          variant="outline"
                          size="sm"
                          className="border-rose-200 text-rose-700 hover:bg-rose-50"
                          leftIcon={<ShieldAlert className="h-3.5 w-3.5" />}
                          onClick={() => {
                            setComplainingIntern(intern);
                            setViolationType("POLICY_VIOLATION");
                            setComplaintTitle("");
                            setComplaintDesc("");
                            setComplaintEvidence("");
                          }}
                        >
                          Khiếu nại vi phạm
                        </Button>
                      )
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </CardContent>
    </Card>
  ) : null;

  const messageCount = discussionProposal?.messages?.length ?? 0;

  const scrollToChat = () => {
    const el = document.getElementById("hr-staff-chat-panel");
    if (el) {
      el.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  };

  const privateExtraContent = isPrivateJob ? (
    <div className="space-y-6">
      {privateInternsPanel}
      <div id="hr-staff-chat-panel">
        {loadingDiscussion ? (
          <Card className="rounded-2xl">
            <CardContent className="py-10 flex items-center justify-center gap-2 text-xs text-muted">
              <Loader2 className="h-4 w-4 animate-spin" /> Đang tải lịch sử trao đổi...
            </CardContent>
          </Card>
        ) : (
          <ProposalChatPanel
            messages={discussionProposal?.messages ?? []}
            participants={discussionProposal?.participants}
            currentRole="HR"
            currentUserId={currentUser?.id}
            title="Trao đổi HR ↔ Cán bộ vận hành (Staff) & Mentor"
            canSend={
              discussionProposal?.status !== "REJECTED" &&
              discussionProposal?.status !== "CANCELLED" &&
              !isJobClosed
            }
            isSending={sendMessageMutation.isPending}
            isLiveSyncing={syncingDiscussion}
            placeholder="Nhập tin nhắn phản hồi cho Staff hoặc Mentor về thông tin JD nội bộ..."
            onSend={(content) => sendMessageMutation.mutate(content)}
          />
        )}
      </div>
    </div>
  ) : null;

  return (
    <>
      <JobDetailView
        job={response}
        viewer="hr"
        backTo={{ label: "Quay lại danh sách", onClick: handleBack }}
        extraContent={
          <div className="space-y-6">
            {privateExtraContent}
            {id && <JobApplicantsSection jobId={id} />}
          </div>
        }
        actions={
          <>
            {isPrivateJob && (
              <Button
                variant="secondary"
                size="sm"
                leftIcon={<MessageSquare className="h-4 w-4" />}
                onClick={scrollToChat}
              >
                Trao đổi Staff ({messageCount})
              </Button>
            )}
            <Button
              variant="outline"
              size="sm"
              leftIcon={<Kanban className="h-4 w-4" />}
              onClick={() => navigate(`/hr/jobs/${id}/board`)}
            >
              Bảng Kanban
            </Button>
            {!isLockedPrivateApproved && (
              <Button
                variant="outline"
                size="sm"
                leftIcon={canEdit ? <Pencil className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                onClick={() => navigate(`/hr/jobs/${id}/edit`)}
              >
                {canEdit ? "Sửa tin" : "Xem biểu mẫu"}
              </Button>
            )}
            {response.status !== "CLOSED" && (
              <Button
                variant="danger"
                size="sm"
                className="border border-rose-300 bg-surface text-danger hover:bg-rose-50"
                leftIcon={<Lock className="h-4 w-4" />}
                onClick={() => setIsCloseOpen(true)}
              >
                Đóng tin
              </Button>
            )}
          </>
        }
      />

      {/* Close Job Modal */}
      <Modal
        isOpen={isCloseOpen}
        onClose={() => setIsCloseOpen(false)}
        title="Xác nhận đóng tin tuyển dụng"
        description="Bạn có chắc chắn muốn đóng tin tuyển dụng này không?"
        footer={
          <div className="flex justify-end gap-2">
            <Button variant="outline" size="sm" disabled={closeMutation.isPending} onClick={() => setIsCloseOpen(false)}>
              Hủy
            </Button>
            <Button variant="danger" size="sm" isLoading={closeMutation.isPending} onClick={() => closeMutation.mutate()}>
              Xác nhận đóng tin
            </Button>
          </div>
        }
      >
        <p className="text-sm text-foreground">
          Tin tuyển dụng: <strong>{response.title}</strong>
        </p>
        <p className="mt-2 text-xs text-muted">Sau khi đóng, tin sẽ chuyển sang chế độ chỉ xem ở cả phía doanh nghiệp và ứng viên, không thể thay đổi thêm dữ liệu.</p>
      </Modal>

      {/* Create Intern Violation Complaint Modal */}
      <Modal
        isOpen={Boolean(complainingIntern)}
        onClose={() => setComplainingIntern(null)}
        title="Gửi khiếu nại học viên vi phạm tới Staff"
        size="lg"
      >
        {complainingIntern && (
          <div className="space-y-4">
            <div className="rounded-xl border border-border bg-background/60 p-3.5 text-xs grid grid-cols-1 sm:grid-cols-2 gap-2">
              <div>
                <span className="text-muted">Học viên bị khiếu nại:</span>
                <p className="font-bold text-foreground mt-0.5">
                  {complainingIntern.fullName || complainingIntern.email}
                </p>
              </div>
              <div>
                <span className="text-muted">JD / Đợt thực tập IOC:</span>
                <p className="font-semibold text-indigo-700 mt-0.5">
                  {response.title} ({response.iocBatchId || "IOC"})
                </p>
              </div>
            </div>

            <div className="space-y-2">
              <label className="block text-xs font-semibold text-foreground">
                Phân loại mức độ vi phạm <span className="text-danger">*</span>
              </label>
              <div className="grid grid-cols-1 gap-2">
                {(Object.keys(VIOLATION_META) as ViolationType[]).map((vt) => {
                  const meta = VIOLATION_META[vt];
                  const active = violationType === vt;
                  return (
                    <button
                      key={vt}
                      type="button"
                      onClick={() => setViolationType(vt)}
                      className={cn(
                        "rounded-xl border p-3 text-left transition-all cursor-pointer",
                        active
                          ? "border-primary bg-primary/5 ring-2 ring-primary/15"
                          : "border-border bg-surface hover:bg-background/60"
                      )}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-bold text-foreground">{meta.label}</span>
                        <span className={cn("px-2 py-0.5 rounded-full text-[10px] font-semibold border", meta.badgeClass)}>
                          {vt}
                        </span>
                      </div>
                      <p className="text-[11px] text-muted mt-1">{meta.consequence}</p>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">
                Tiêu đề khiếu nại <span className="text-danger">*</span>
              </label>
              <input
                type="text"
                value={complaintTitle}
                onChange={(e) => setComplaintTitle(e.target.value)}
                placeholder="VD: Nghỉ không phép liên tục 5 buổi / Không bàn giao task..."
                className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface outline-none focus:border-primary"
              />
            </div>

            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">
                Mô tả chi tiết hành vi vi phạm <span className="text-danger">*</span>
              </label>
              <textarea
                rows={3}
                value={complaintDesc}
                onChange={(e) => setComplaintDesc(e.target.value)}
                placeholder="Trình bày thời gian, hành vi cụ thể và mức độ ảnh hưởng đến dự án..."
                className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-surface outline-none focus:border-primary"
              />
            </div>

            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">
                Ghi chú minh chứng (tùy chọn)
              </label>
              <input
                type="text"
                value={complaintEvidence}
                onChange={(e) => setComplaintEvidence(e.target.value)}
                placeholder="VD: Link log chấm công, biên bản nhắc nhở, ảnh chụp..."
                className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface outline-none focus:border-primary"
              />
            </div>

            <div className="flex justify-end gap-2 pt-2 border-t border-border">
              <Button variant="ghost" size="sm" onClick={() => setComplainingIntern(null)}>
                Hủy
              </Button>
              <Button
                variant="primary"
                size="sm"
                isLoading={createComplaintMutation.isPending}
                disabled={!complaintTitle.trim() || !complaintDesc.trim()}
                onClick={() => createComplaintMutation.mutate()}
              >
                Gửi đơn khiếu nại lên Staff
              </Button>
            </div>
          </div>
        )}
      </Modal>
    </>
  );
}

export default HrJobDetailPage;
