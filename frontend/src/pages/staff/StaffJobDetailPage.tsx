import { useMemo, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertCircle,
  Award,
  CalendarDays,
  Check,
  CheckCircle2,
  ClipboardCheck,
  ExternalLink,
  Kanban,
  Loader2,
  MessageSquare,
  UserCheck,
  Users,
  X,
} from "lucide-react";
import { toast } from "sonner";
import { hrJobsApi } from "../../api/endpoints/hrJobs.api";
import { staffJobsApi, type ApproveJobPayload } from "../../api/endpoints/staffJobs.api";
import { internalProposalsApi, type CandidateLookupDto } from "../../api/endpoints/internalProposals.api";
import { JobDetailView } from "../../components/job/JobDetailView";
import { ProposalChatPanel } from "../../components/ioc/ProposalChatPanel";
import {
  InternalInternshipSetupCard,
  type InternalInternshipSetupErrors,
} from "../../components/ioc/InternalInternshipSetupCard";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import { useSmartBack } from "../../hooks/useSmartBack";
import { Button } from "../../components/common/Button";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { cn } from "../../utils/cn";

export function StaffJobDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const handleBack = useSmartBack("/staff/jobs");
  const queryClient = useQueryClient();
  const currentUser = useAuthStore((s) => s.user);
  const chatRole = normalizeRole(currentUser?.role) === "ADMIN" ? "ADMIN" : "STAFF";
  const [isRejectOpen, setIsRejectOpen] = useState(false);
  const [rejectReason, setRejectReason] = useState("");
  const [internTab, setInternTab] = useState<"ACTIVE" | "REMOVED">("ACTIVE");
  const [batchDraft, setBatchDraft] = useState<{
    id: string;
    name: string;
    durationWeeks?: number;
  } | undefined>(undefined);
  const [mentorIdDraft, setMentorIdDraft] = useState<string | undefined>(undefined);
  const [templateDraft, setTemplateDraft] = useState<{ id: string; name: string } | undefined>(undefined);
  const [enrolledDraft, setEnrolledDraft] = useState<CandidateLookupDto[] | undefined>(undefined);
  const [setupErrors, setSetupErrors] = useState<InternalInternshipSetupErrors>({});

  const { data: response, isLoading, isError, refetch } = useQuery({
    queryKey: ["staff", "jobs", "detail", id],
    queryFn: async () => {
      const res = await hrJobsApi.getJob(id!);
      return res.data;
    },
    enabled: Boolean(id),
  });

  const isPrivateJob = response?.visibility === "PRIVATE";

  const { data: enrolledDetail, isLoading: loadingInterns } = useQuery({
    queryKey: ["staff", "jobs", "enrolled-interns", id],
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
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi tin nhắn trao đổi"));
      }
    },
  });

  const approveMutation = useMutation({
    mutationFn: (payload?: ApproveJobPayload) => staffJobsApi.approveJob(id!, payload),
    onSuccess: () => {
      toast.success(
        response?.visibility === "PRIVATE"
          ? "Đã phê duyệt JD Nội bộ và kích hoạt ghi danh học viên vào đợt IOC!"
          : "Phê duyệt tin tuyển dụng thành công!"
      );
      queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
      navigate("/staff/jobs");
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể phê duyệt tin"));
      }
    },
  });

  const rejectMutation = useMutation({
    mutationFn: (reason: string) => staffJobsApi.rejectJob(id!, reason),
    onSuccess: () => {
      toast.success("Đã từ chối tin tuyển dụng.");
      setIsRejectOpen(false);
      setRejectReason("");
      queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
      navigate("/staff/jobs");
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể từ chối tin"));
      }
    },
  });

  const effectiveBatchId = batchDraft !== undefined ? batchDraft.id : (response?.iocBatchId ?? "");
  const effectiveBatchName =
    batchDraft !== undefined ? batchDraft.name : (response?.iocBatchName ?? response?.iocBatchId ?? "");
  const effectiveDurationWeeks =
    batchDraft !== undefined ? batchDraft.durationWeeks : (response?.durationWeeks ?? undefined);
  const effectiveMentorId =
    mentorIdDraft !== undefined ? mentorIdDraft : (response?.assignedMentorId ?? "");
  const effectiveTemplateId =
    templateDraft !== undefined ? templateDraft.id : (response?.evaluationTemplateId ?? "");
  const effectiveTemplateName =
    templateDraft !== undefined ? templateDraft.name : (response?.evaluationTemplateName ?? "");
  const initialEnrolledCandidates = useMemo<CandidateLookupDto[]>(
    () =>
      (response?.enrolledCandidates ?? []).map((c) => ({
        userId: c.userId,
        fullName: c.candidateName || c.candidateEmail || c.userId,
        email: c.candidateEmail || "",
        classCode: null,
      })),
    [response?.enrolledCandidates]
  );
  const effectiveEnrolledCandidates =
    enrolledDraft !== undefined ? enrolledDraft : initialEnrolledCandidates;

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
          <Button variant="outline" size="sm" onClick={handleBack}>Quay lại</Button>
          <Button variant="primary" size="sm" onClick={() => refetch()}>Thử lại</Button>
        </div>
      </div>
    );
  }

  const openReject = () => {
    setRejectReason("");
    setIsRejectOpen(true);
  };

  const scrollToChat = () => {
    const el = document.getElementById("staff-hr-chat-panel");
    if (el) {
      el.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  };

  const handleApprove = () => {
    if (!isPrivateJob) {
      approveMutation.mutate(undefined);
      return;
    }

    const nextErrors: InternalInternshipSetupErrors = {};
    if (!effectiveBatchId.trim()) {
      nextErrors.batch = "Vui lòng chọn Đợt thực tập IOC";
    }
    if (!effectiveMentorId) {
      nextErrors.mentor = "Vui lòng chọn Giảng viên / Mentor phụ trách";
    }
    if (effectiveEnrolledCandidates.length === 0) {
      nextErrors.candidates = "Vui lòng chọn ít nhất 1 ứng viên tham gia JD & Đợt thực tập";
    }
    setSetupErrors(nextErrors);

    if (nextErrors.batch || nextErrors.mentor || nextErrors.candidates) {
      const firstErr = nextErrors.batch || nextErrors.mentor || nextErrors.candidates!;
      const elId = nextErrors.batch
        ? "staff-approve-jd-batch"
        : nextErrors.mentor
          ? "staff-approve-jd-mentor"
          : "staff-approve-jd-candidates";
      document.getElementById(elId)?.scrollIntoView({ behavior: "smooth", block: "center" });
      toast.error(firstErr);
      return;
    }

    approveMutation.mutate({
      iocBatchId: effectiveBatchId.trim(),
      iocBatchName: effectiveBatchName.trim() || effectiveBatchId.trim(),
      durationWeeks: effectiveDurationWeeks,
      assignedMentorId: effectiveMentorId,
      evaluationTemplateId: effectiveTemplateId || undefined,
      evaluationTemplateName: effectiveTemplateName || undefined,
      enrolledCandidateIds: effectiveEnrolledCandidates.map((c) => c.userId),
    });
  };

  const allInterns = enrolledDetail?.interns ?? [];
  const activeInterns = allInterns.filter((i) => i.status === "ACTIVE");
  const removedInterns = allInterns.filter((i) => i.status !== "ACTIVE");
  const visibleInterns = internTab === "ACTIVE" ? activeInterns : removedInterns;

  const jdRequiredSkillMap = new Map<string, number>();
  for (const sk of response.skills || []) {
    if (sk.skillName) jdRequiredSkillMap.set(sk.skillName.toLowerCase(), sk.minScore);
  }

  const messageCount = discussionProposal?.messages?.length ?? 0;

  const isPendingPrivateSetup = isPrivateJob && response.status === "PENDING";

  const privateExtraContent = isPrivateJob ? (
    <div className="space-y-6">
      {isPendingPrivateSetup ? (
        <InternalInternshipSetupCard
          queryPrefix="staff-approve"
          idPrefix="staff-approve-jd"
          excludeJobId={id}
          selectedBatchId={effectiveBatchId}
          onBatchChange={({ id: bId, name: bName, durationWeeks: wks }) => {
            setBatchDraft({ id: bId, name: bName, durationWeeks: wks });
            setTemplateDraft({ id: "", name: "" });
            if (bId.trim()) {
              setSetupErrors((curr) => (curr.batch ? { ...curr, batch: undefined } : curr));
            }
          }}
          assignedMentorId={effectiveMentorId}
          onMentorChange={(mId) => {
            setMentorIdDraft(mId);
            if (mId) {
              setSetupErrors((curr) => (curr.mentor ? { ...curr, mentor: undefined } : curr));
            }
          }}
          selectedTemplateId={effectiveTemplateId}
          onTemplateSelect={(tpl) => {
            setTemplateDraft(tpl ? { id: tpl.id, name: tpl.name } : { id: "", name: "" });
          }}
          enrolledCandidates={effectiveEnrolledCandidates}
          onEnrolledCandidatesChange={(updater) => {
            const next = updater(effectiveEnrolledCandidates);
            setEnrolledDraft(next);
            if (next.length > 0) {
              setSetupErrors((curr) => (curr.candidates ? { ...curr, candidates: undefined } : curr));
            }
          }}
          errors={setupErrors}
        />
      ) : (
      /* Chi tiết học viên tham gia JD nội bộ */
      <Card className="rounded-3xl border-indigo-200/80 overflow-hidden">
        <CardHeader className="bg-gradient-to-r from-indigo-50/90 via-white to-white border-b border-indigo-100">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
            <div>
              <CardTitle className="text-base font-bold text-indigo-950 flex items-center gap-2">
                <Users className="h-5 w-5 text-indigo-600" />
                Chi tiết học viên tham gia JD Nội bộ ({activeInterns.length || response.enrolledCandidates?.length || 0})
              </CardTitle>
              <div className="mt-1.5 flex flex-wrap items-center gap-3 text-xs text-slate-600">
                <span className="inline-flex items-center gap-1">
                  <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                  Mentor phụ trách:{" "}
                  <strong className="text-slate-900">
                    {enrolledDetail?.mentorName ||
                      response.assignedMentorName ||
                      enrolledDetail?.mentorEmail ||
                      response.assignedMentorEmail ||
                      "Chưa gán"}
                  </strong>
                  {(enrolledDetail?.mentorEmail || response.assignedMentorEmail) &&
                    (enrolledDetail?.mentorName || response.assignedMentorName) && (
                      <span className="text-slate-500">
                        ({enrolledDetail?.mentorEmail || response.assignedMentorEmail})
                      </span>
                    )}
                </span>
                {(enrolledDetail?.iocBatchId || response.iocBatchId) && (
                  <span className="inline-flex items-center gap-1">
                    <CalendarDays className="h-3.5 w-3.5 text-indigo-600" />
                    Đợt: <strong>{enrolledDetail?.iocBatchId || response.iocBatchId}</strong>
                    {(enrolledDetail?.iocBatchName || response.iocBatchName) &&
                      (enrolledDetail?.iocBatchName || response.iocBatchName) !==
                        (enrolledDetail?.iocBatchId || response.iocBatchId) && (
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
                  <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-white border border-indigo-200 text-indigo-800">
                    <ClipboardCheck className="h-3.5 w-3.5 text-indigo-600" />
                    Mẫu đánh giá: <strong>{response.evaluationTemplateName}</strong>
                  </span>
                )}
              </div>
            </div>

            <Button
              variant="secondary"
              size="sm"
              leftIcon={<MessageSquare className="h-3.5 w-3.5" />}
              onClick={scrollToChat}
            >
              Trao đổi với HR ({messageCount})
            </Button>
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
                  : "bg-white text-slate-600 border-slate-200 hover:bg-slate-50"
              )}
            >
              Đang tham gia / Đăng ký ({activeInterns.length})
            </button>
            <button
              type="button"
              onClick={() => setInternTab("REMOVED")}
              className={cn(
                "px-3 py-1.5 rounded-lg text-xs font-semibold border cursor-pointer transition-colors",
                internTab === "REMOVED"
                  ? "bg-slate-800 text-white border-slate-800"
                  : "bg-white text-slate-600 border-slate-200 hover:bg-slate-50"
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
                ? "Chưa có học viên nào được ghi danh vào JD này."
                : "Chưa có học viên nào bị gỡ khỏi JD này."}
            </p>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {visibleInterns.map((intern) => {
                const initials = (intern.fullName || intern.email || "UV")
                  .trim()
                  .split(/\s+/)
                  .slice(0, 2)
                  .map((w) => w[0]?.toUpperCase() || "")
                  .join("");
                return (
                  <div
                    key={intern.userId}
                    className={cn(
                      "rounded-2xl border p-4 space-y-3 transition-colors",
                      intern.status === "ACTIVE"
                        ? "border-border bg-white hover:border-indigo-300"
                        : "border-slate-200 bg-slate-50/80"
                    )}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-start gap-3 min-w-0">
                        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-indigo-100 text-indigo-700 font-bold text-xs overflow-hidden">
                          {intern.avatarUrl ? (
                            <img
                              src={intern.avatarUrl}
                              alt={intern.fullName || "Ứng viên"}
                              className="h-full w-full object-cover"
                            />
                          ) : (
                            initials || "UV"
                          )}
                        </div>
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <p className="font-bold text-sm text-foreground truncate">
                              {intern.fullName || intern.email || "Ứng viên"}
                            </p>
                            {intern.classCode && (
                              <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-600 text-[11px] font-medium">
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
                            <p className="text-xs text-slate-600 mt-1 line-clamp-1">{intern.headline}</p>
                          )}
                        </div>
                      </div>

                      <span
                        className={cn(
                          "shrink-0 px-2 py-0.5 rounded-full text-[11px] font-semibold border",
                          intern.status === "ACTIVE"
                            ? "bg-emerald-50 text-emerald-700 border-emerald-200"
                            : "bg-rose-50 text-rose-700 border-rose-200"
                        )}
                      >
                        {intern.status === "ACTIVE"
                          ? response.status === "APPROVED"
                            ? "Đang thực tập"
                            : "Chờ duyệt ghi danh"
                          : "Đã gỡ"}
                      </span>
                    </div>

                    <div className="space-y-1.5">
                      <p className="text-[11px] font-semibold uppercase tracking-wider text-muted">
                        Kỹ năng hiện có ({(intern.skills ?? []).length})
                      </p>
                      {(intern.skills ?? []).length === 0 ? (
                        <p className="text-xs text-muted italic">Chưa có dữ liệu kỹ năng tổng hợp.</p>
                      ) : (
                        <div className="flex flex-wrap gap-1.5">
                          {(intern.skills ?? []).slice(0, 10).map((sk) => {
                            const requiredMin = jdRequiredSkillMap.get(sk.name.toLowerCase());
                            const meetsJd = requiredMin != null && sk.score != null && sk.score >= requiredMin;
                            return (
                              <span
                                key={`${intern.userId}-${sk.name}`}
                                className={cn(
                                  "inline-flex items-center gap-1 rounded-lg border px-2 py-0.5 text-[11px] font-medium",
                                  meetsJd
                                    ? "border-emerald-200 bg-emerald-50 text-emerald-800"
                                    : "border-slate-200 bg-slate-50 text-slate-700"
                                )}
                              >
                                {sk.verified && <CheckCircle2 className="h-3 w-3 text-emerald-600" />}
                                <span>{sk.name}</span>
                                {sk.score != null && <strong className="ml-0.5">{sk.score}đ</strong>}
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

                    <div className="flex items-center justify-between gap-2 pt-2 border-t border-border text-xs">
                      <span className="text-[11px] text-muted">
                        {intern.enrolledAt
                          ? `Ghi danh: ${new Date(intern.enrolledAt).toLocaleDateString("vi-VN")}`
                          : "Ứng viên đề xuất"}
                      </span>
                      <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<ExternalLink className="h-3.5 w-3.5" />}
                        onClick={() => navigate(`/staff/candidates/${intern.userId}`)}
                      >
                        Xem hồ sơ &amp; Kỹ năng
                      </Button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>
      )}

      {/* Khung trao đổi trực tiếp Staff ↔ HR (phong cách Zalo, tự động cập nhật) */}
      <div id="staff-hr-chat-panel">
        {loadingDiscussion ? (
          <Card className="rounded-2xl">
            <CardContent className="py-10 flex items-center justify-center gap-2 text-xs text-muted">
              <Loader2 className="h-4 w-4 animate-spin" /> Đang tải cuộc trao đổi với HR...
            </CardContent>
          </Card>
        ) : (
          <ProposalChatPanel
            messages={discussionProposal?.messages ?? []}
            participants={discussionProposal?.participants}
            currentRole={chatRole}
            currentUserId={currentUser?.id}
            title="Trao đổi Staff ↔ HR & Mentor (JD Nội bộ)"
            canSend={
              discussionProposal?.status !== "REJECTED" && discussionProposal?.status !== "CANCELLED"
            }
            isSending={sendMessageMutation.isPending}
            isLiveSyncing={syncingDiscussion}
            placeholder="Nhập tin nhắn trao đổi với HR về lương, phúc lợi, yêu cầu hoặc ứng viên..."
            onSend={(content) => sendMessageMutation.mutate(content)}
          />
        )}
      </div>
    </div>
  ) : undefined;

  return (
    <>
      <JobDetailView
        job={response}
        viewer="staff"
        backTo={{ label: "Quay lại danh sách", onClick: handleBack }}
        extraContent={privateExtraContent}
        actions={
          <>
            {isPrivateJob && (
              <Button
                variant="secondary"
                size="sm"
                leftIcon={<MessageSquare className="h-4 w-4" />}
                onClick={scrollToChat}
              >
                Trao đổi HR ({messageCount})
              </Button>
            )}
            <Button
              variant="outline"
              size="sm"
              leftIcon={<Kanban className="h-4 w-4" />}
              onClick={() => navigate(`/staff/jobs/${id}/board`)}
            >
              Bảng Kanban
            </Button>
            {response.status === "PENDING" ? (
              <>
                <Button
                  variant="outline"
                  size="sm"
                  className="border-rose-200 text-danger hover:bg-rose-50"
                  leftIcon={<X className="h-4 w-4" />}
                  disabled={approveMutation.isPending || rejectMutation.isPending}
                  onClick={openReject}
                >
                  Từ chối (kèm lý do)
                </Button>
                <Button
                  variant="primary"
                  size="sm"
                  leftIcon={<Check className="h-4 w-4" />}
                  isLoading={approveMutation.isPending}
                  disabled={rejectMutation.isPending}
                  onClick={handleApprove}
                >
                  {isPendingPrivateSetup ? "Phê duyệt & Kích hoạt JD" : "Phê duyệt tin"}
                </Button>
              </>
            ) : undefined}
          </>
        }
      />

      <Modal
        isOpen={isRejectOpen}
        onClose={() => {
          if (!rejectMutation.isPending) {
            setIsRejectOpen(false);
            setRejectReason("");
          }
        }}
        title="Từ chối tin tuyển dụng"
        description={`Nhập lý do từ chối cho tin: "${response.title}"`}
        footer={
          <div className="flex justify-end gap-2">
            <Button variant="outline" size="sm" disabled={rejectMutation.isPending} onClick={() => { setIsRejectOpen(false); setRejectReason(""); }}>Hủy</Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={rejectMutation.isPending}
              disabled={!rejectReason.trim()}
              onClick={() => rejectMutation.mutate(rejectReason.trim())}
            >
              Xác nhận từ chối
            </Button>
          </div>
        }
      >
        <div className="space-y-2">
          <label className="block text-xs font-semibold text-foreground">Lý do từ chối <span className="text-danger">*</span></label>
          <textarea
            maxLength={1000}
            rows={4}
            className="w-full resize-none rounded-lg border border-border bg-surface p-2.5 text-xs text-foreground outline-none focus:border-danger focus:ring-1 focus:ring-danger/20"
            placeholder="Ví dụ: Mô tả công việc chưa rõ ràng, mức lương chưa phù hợp với cấp bậc..."
            value={rejectReason}
            onChange={(e) => setRejectReason(e.target.value)}
          />
          <p className="text-right text-[11px] text-muted">{rejectReason.length}/1000</p>
        </div>
      </Modal>
    </>
  );
}

export default StaffJobDetailPage;
