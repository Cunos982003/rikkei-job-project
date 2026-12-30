import { useState } from "react";
import { useParams, useSearchParams, useLocation } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  User,
  Sparkles,
  CheckCircle2,
  XCircle,
  Heart,
  HeartOff,
  Send,
  GraduationCap,
  ShieldCheck,
  AlertCircle,
} from "lucide-react";
import { toast } from "sonner";
import { Card, CardHeader, CardTitle, CardContent } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { Skeleton } from "@/components/feedback/Skeleton";
import { InternshipBlock } from "@/features/profile/components/InternshipBlock";
import { ContactAccessSection } from "@/components/hr/ContactAccessSection";
import { candidatesApi, type CandidateSearchItem } from "@/api/endpoints/candidates.api";
import { useSignedFileUrl } from "@/hooks/useSignedFileUrl";
import { hrJobsApi } from "@/api/endpoints/hrJobs.api";
import {
  jobCandidatesApi,
  getVisibleApplicationStatusMeta,
  type JobCandidateItem,
} from "@/api/endpoints/jobCandidates.api";
import { useSmartBack } from "@/hooks/useSmartBack";
import { shouldToastInCatch } from "@/utils/jobSafety";

interface LocationState {
  candidate?: JobCandidateItem;
  jobTitle?: string;
}

export function HrCandidateDetailPage() {
  const { userId } = useParams<{ userId: string }>();
  const [searchParams] = useSearchParams();
  const location = useLocation();
  const queryClient = useQueryClient();

  const jobId = searchParams.get("jobId") || "";
  const handleBack = useSmartBack(jobId ? `/hr/candidates?jobId=${jobId}` : "/hr/candidates");
  const state = (location.state as LocationState | null) ?? null;
  const matchedCandidate = state?.candidate;
  const jobTitle = state?.jobTitle;

  const [inviteOpen, setInviteOpen] = useState(false);
  const [inviteMessage, setInviteMessage] = useState("");
  const [localInvitationStatus, setLocalInvitationStatus] = useState<string | null>(
    matchedCandidate?.invitationStatus ?? null
  );
  const [localShortlisted, setLocalShortlisted] = useState<boolean>(
    Boolean(matchedCandidate?.shortlisted)
  );

  const candidateQuery = useQuery({
    queryKey: ["hr", "candidate-detail", userId],
    queryFn: async () => {
      const res = await candidatesApi.getCandidateById(userId!);
      return res.data;
    },
    enabled: Boolean(userId),
    retry: 1,
  });

  const jobDetailQuery = useQuery({
    queryKey: ["hr", "job", jobId],
    queryFn: async () => {
      const res = await hrJobsApi.getJob(jobId!);
      return res.data;
    },
    enabled: Boolean(jobId),
    retry: 1,
  });

  const shortlistMutation = useMutation({
    mutationFn: async () => {
      if (!jobId || !userId) throw new Error("Thiếu thông tin tin tuyển dụng");
      if (localShortlisted) {
        return jobCandidatesApi.removeShortlist(jobId, userId);
      }
      return jobCandidatesApi.addShortlist(jobId, userId);
    },
    onSuccess: () => {
      const next = !localShortlisted;
      setLocalShortlisted(next);
      toast.success(next ? "Đã lưu ứng viên vào shortlist" : "Đã bỏ ứng viên khỏi shortlist");
      queryClient.invalidateQueries({ queryKey: ["hr", "candidates"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể cập nhật shortlist");
      }
    },
  });

  const inviteMutation = useMutation({
    mutationFn: async () => {
      if (!jobId || !userId) throw new Error("Vui lòng chọn tin tuyển dụng để gửi lời mời");
      return jobCandidatesApi.inviteCandidate(jobId, userId, inviteMessage);
    },
    onSuccess: (res) => {
      setLocalInvitationStatus(res.data?.status || "PENDING");
      setInviteOpen(false);
      setInviteMessage("");
      toast.success("Đã gửi lời mời ứng tuyển tới ứng viên");
      queryClient.invalidateQueries({ queryKey: ["hr", "candidates"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể gửi lời mời ứng tuyển");
      }
    },
  });

  const profile: Partial<CandidateSearchItem> | undefined = candidateQuery.data;
  const displayName = profile?.fullName || matchedCandidate?.fullName || "Ứng viên";
  const displayHeadline = profile?.headline || profile?.title || matchedCandidate?.title || "Chuyên viên phát triển phần mềm";
  const displayProgram = profile?.program || matchedCandidate?.program;
  const rawAvatar = profile?.avatarUrl || matchedCandidate?.avatarUrl;
  const displayAvatar = useSignedFileUrl(rawAvatar);
  const matchScore = matchedCandidate?.score ?? profile?.overallScore ?? null;
  const belowMinimum = matchedCandidate?.belowMinimum ?? false;
  const appStatusMeta = getVisibleApplicationStatusMeta(matchedCandidate?.applicationStatus);
  const jobStatus = jobDetailQuery.data?.status;
  const isJobClosedOrExpired = jobStatus === "CLOSED" || jobStatus === "EXPIRED";

  return (
    <div className="container mx-auto py-6 px-4 max-w-6xl space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <Button
            variant="ghost"
            size="sm"
            onClick={handleBack}
            leftIcon={<ArrowLeft className="h-4 w-4" />}
          >
            Quay lại
          </Button>
          <div>
            <h1 className="text-xl sm:text-2xl font-bold text-slate-900">
              Chi tiết hồ sơ ứng viên
            </h1>
            {jobTitle && (
              <p className="text-xs text-muted mt-0.5">
                Đang đối chiếu với vị trí: <strong className="text-slate-700">{jobTitle}</strong>
              </p>
            )}
          </div>
        </div>

        <div className="flex items-center gap-2">
          {appStatusMeta ? (
            <span
              className={`inline-flex items-center rounded-full border px-3 py-1 text-xs font-semibold ${appStatusMeta.className}`}
            >
              {appStatusMeta.label}
            </span>
          ) : localInvitationStatus ? (
            <Badge variant={localInvitationStatus === "APPLIED" ? "verified" : localInvitationStatus === "DECLINED" ? "danger" : "warning"}>
              Lời mời:{" "}
              {localInvitationStatus === "PENDING"
                ? "Chờ phản hồi"
                : localInvitationStatus === "APPLIED"
                ? "Đã ứng tuyển"
                : localInvitationStatus === "DECLINED"
                ? "Đã từ chối"
                : localInvitationStatus}
            </Badge>
          ) : (
            <Badge variant="default">Chưa mời ứng tuyển</Badge>
          )}
        </div>
      </div>

      {candidateQuery.isLoading && !matchedCandidate ? (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <Skeleton className="h-64 lg:col-span-2 rounded-xl" />
          <Skeleton className="h-64 rounded-xl" />
        </div>
      ) : candidateQuery.isError && !matchedCandidate ? (
        <Card className="p-8 text-center space-y-3">
          <AlertCircle className="h-10 w-10 text-danger mx-auto" />
          <p className="font-semibold text-foreground">Không thể tải chi tiết ứng viên</p>
          <Button variant="secondary" size="sm" onClick={() => candidateQuery.refetch()}>
            Thử lại
          </Button>
        </Card>
      ) : (
        <>
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {/* Cột trái: Thông tin ứng viên & kỹ năng */}
            <Card className="lg:col-span-2 shadow-2xs border-border">
              <CardHeader className="border-b border-border/60 pb-4">
                <CardTitle className="text-base flex items-center gap-2">
                  <User className="h-4 w-4 text-primary" />
                  Thông tin ứng viên & Hồ sơ năng lực
                </CardTitle>
              </CardHeader>
              <CardContent className="pt-5 space-y-5">
                <div className="flex items-start gap-4">
                  <div className="h-14 w-14 rounded-full bg-slate-100 border border-slate-200 overflow-hidden shrink-0 flex items-center justify-center">
                    {displayAvatar ? (
                      <img src={displayAvatar} alt={displayName} className="h-full w-full object-cover" />
                    ) : (
                      <span className="text-lg font-bold text-slate-600">
                        {displayName.charAt(0).toUpperCase()}
                      </span>
                    )}
                  </div>
                  <div className="min-w-0 flex-1">
                    <h2 className="text-lg font-bold text-slate-900">{displayName}</h2>
                    <p className="text-sm text-slate-600">{displayHeadline}</p>
                    {displayProgram && (
                      <p className="text-xs text-muted mt-1 inline-flex items-center gap-1.5">
                        <GraduationCap className="h-3.5 w-3.5" />
                        {displayProgram}
                      </p>
                    )}
                  </div>
                </div>

                {userId && (
                  <ContactAccessSection
                    key={userId}
                    candidateId={userId}
                    jobId={jobId || undefined}
                    initialContactStatus={
                      profile?.contactAccessStatus === "UNLOCKED" || Boolean(profile?.email || profile?.phone)
                        ? "unlocked"
                        : profile?.contactAccessStatus === "PENDING"
                          ? "pending"
                          : "locked"
                    }
                    initialEmail={profile?.email}
                    initialPhone={profile?.phone}
                  />
                )}

                {/* Kỹ năng đối chiếu JD (nếu có từ AI Match) */}
                {matchedCandidate && ((matchedCandidate.met?.length ?? 0) > 0 || (matchedCandidate.missing?.length ?? 0) > 0) && (
                  <div className="space-y-3">
                    {matchedCandidate.met?.length > 0 && (
                      <div>
                        <p className="text-xs font-semibold text-emerald-700 flex items-center gap-1.5 mb-2">
                          <CheckCircle2 className="h-3.5 w-3.5" /> Kỹ năng đạt yêu cầu JD
                        </p>
                        <div className="flex flex-wrap gap-1.5">
                          {matchedCandidate.met.map((s) => (
                            <span
                              key={s.skillCode || s.skill}
                              className="inline-flex items-center px-2.5 py-1 rounded-md text-xs font-medium bg-emerald-50 text-emerald-700 border border-emerald-200"
                            >
                              {s.skill}: {Math.round(s.candidateScore)}/{Math.round(s.minScore)}
                            </span>
                          ))}
                        </div>
                      </div>
                    )}
                    {matchedCandidate.missing?.length > 0 && (
                      <div>
                        <p className="text-xs font-semibold text-rose-700 flex items-center gap-1.5 mb-2">
                          <XCircle className="h-3.5 w-3.5" /> Kỹ năng chưa đạt / thiếu
                        </p>
                        <div className="flex flex-wrap gap-1.5">
                          {matchedCandidate.missing.map((s) => (
                            <span
                              key={s.skillCode || s.skill}
                              className="inline-flex items-center px-2.5 py-1 rounded-md text-xs font-medium bg-rose-50 text-rose-700 border border-rose-200"
                            >
                              {s.skill}: {Math.round(s.candidateScore)}/{Math.round(s.minScore)}
                            </span>
                          ))}
                        </div>
                      </div>
                    )}
                  </div>
                )}

                {/* Tất cả kỹ năng trong hồ sơ */}
                {profile?.skills && profile.skills.length > 0 && (
                  <div>
                    <p className="text-xs font-semibold text-slate-700 mb-2">Kỹ năng trong hồ sơ</p>
                    <div className="flex flex-wrap gap-2">
                      {profile.skills.map((sk) => (
                        <span
                          key={sk.name}
                          className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-xs font-medium bg-slate-100 text-slate-800 border border-slate-200"
                        >
                          {sk.verified && <ShieldCheck className="h-3.5 w-3.5 text-emerald-600" />}
                          {sk.name}: <strong>{sk.score}</strong>
                        </span>
                      ))}
                    </div>
                  </div>
                )}
              </CardContent>
            </Card>

            {/* Cột phải: Điểm khớp năng lực (AI) & Hành động mời ứng tuyển */}
            <Card className="shadow-2xs border-border">
              <CardHeader className="border-b border-border/60 pb-4">
                <CardTitle className="text-base flex items-center gap-2">
                  <Sparkles className="h-4 w-4 text-amber-500" />
                  Điểm khớp năng lực (AI)
                </CardTitle>
              </CardHeader>
              <CardContent className="pt-5 space-y-4">
                <div
                  className={`rounded-xl p-6 text-center border ${
                    belowMinimum
                      ? "bg-rose-50/70 border-rose-200"
                      : "bg-amber-50/70 border-amber-200"
                  }`}
                >
                  <p
                    className={`text-4xl font-bold ${
                      belowMinimum ? "text-rose-600" : "text-amber-600"
                    }`}
                  >
                    {matchScore != null ? `${Number(matchScore).toFixed(1)}%` : "—"}
                  </p>
                  <p
                    className={`text-xs font-medium mt-1 ${
                      belowMinimum ? "text-rose-700" : "text-amber-700"
                    }`}
                  >
                    {belowMinimum ? "Dưới điểm sàn yêu cầu" : "Độ phù hợp hồ sơ với vị trí"}
                  </p>
                </div>

                <p className="text-xs text-muted text-center">
                  Điểm số tính toán tự động dựa trên từ khóa kỹ năng, kinh nghiệm và yêu cầu công việc.
                </p>

                {jobId && (
                  <div className="space-y-2.5 pt-2 border-t border-border/60">
                    {isJobClosedOrExpired && (
                      <div className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-800 flex items-start gap-2">
                        <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
                        <span>
                          {jobStatus === "EXPIRED"
                            ? "Tin tuyển dụng đã hết hạn nên không thể gửi lời mời ứng tuyển mới."
                            : "Tin tuyển dụng đã đóng nên không thể gửi lời mời ứng tuyển mới."}
                        </span>
                      </div>
                    )}
                    <Button
                      variant="primary"
                      className="w-full"
                      disabled={
                        isJobClosedOrExpired ||
                        Boolean(appStatusMeta) ||
                        localInvitationStatus === "APPLIED" ||
                        localInvitationStatus === "PENDING"
                      }
                      onClick={() => setInviteOpen(true)}
                      leftIcon={<Send className="h-4 w-4" />}
                    >
                      {isJobClosedOrExpired
                        ? jobStatus === "EXPIRED"
                          ? "Tin tuyển dụng đã hết hạn"
                          : "Tin tuyển dụng đã đóng"
                        : appStatusMeta
                          ? `Trạng thái: ${appStatusMeta.label}`
                          : localInvitationStatus === "PENDING"
                            ? "Đã gửi lời mời ứng tuyển"
                            : localInvitationStatus === "APPLIED"
                              ? "Ứng viên đã nộp đơn"
                              : "Mời ứng tuyển"}
                    </Button>

                    <Button
                      variant="secondary"
                      className="w-full"
                      isLoading={shortlistMutation.isPending}
                      onClick={() => shortlistMutation.mutate()}
                      leftIcon={
                        localShortlisted ? (
                          <HeartOff className="h-4 w-4 text-rose-600" />
                        ) : (
                          <Heart className="h-4 w-4 text-rose-600" />
                        )
                      }
                    >
                      {localShortlisted ? "Bỏ khỏi Shortlist" : "Lưu vào Shortlist"}
                    </Button>
                  </div>
                )}
              </CardContent>
            </Card>
          </div>

          {/* Khối Thực tập IOC giống hình 2 */}
          {userId && <InternshipBlock userId={userId} internName={displayName} />}
        </>
      )}

      {/* Modal mời ứng tuyển */}
      <Modal
        isOpen={inviteOpen}
        onClose={() => setInviteOpen(false)}
        title={`Mời ứng tuyển: ${displayName}`}
        size="md"
        footer={
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setInviteOpen(false)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              isLoading={inviteMutation.isPending}
              onClick={() => inviteMutation.mutate()}
              leftIcon={<Send className="h-4 w-4" />}
            >
              Gửi lời mời
            </Button>
          </div>
        }
      >
        <div className="space-y-3">
          <p className="text-sm text-slate-600">
            Gửi lời mời ứng tuyển trực tiếp cho <strong>{displayName}</strong>
            {jobTitle ? ` vào vị trí "${jobTitle}"` : ""}.
          </p>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">
              Lời nhắn kèm theo (không bắt buộc)
            </label>
            <textarea
              rows={4}
              value={inviteMessage}
              onChange={(e) => setInviteMessage(e.target.value)}
              placeholder="Ví dụ: Hồ sơ của bạn rất phù hợp với vị trí Frontend React Developer tại công ty chúng tôi..."
              className="w-full rounded-lg border border-input bg-surface px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>
        </div>
      </Modal>
    </div>
  );
}

export default HrCandidateDetailPage;
