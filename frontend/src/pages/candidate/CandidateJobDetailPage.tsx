import { useState, useMemo, useCallback } from "react";
import { useParams, useNavigate, useSearchParams, Link } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  Building2,
  MapPin,
  DollarSign,
  Clock,
  ArrowLeft,
  Heart,
  Send,
  ClipboardCheck,
  CheckCircle2,
  FileCheck,
  Compass,
  Flag,
} from "lucide-react";
import axios from "axios";
import { toast } from "sonner";
import { jobsApi, type JobPostingItem } from "../../api/endpoints/jobs.api";
import { candidateJobsApi } from "../../api/endpoints/candidateJobs.api";
import { recruitmentApi } from "../../api/endpoints/recruitment.api";
import { internshipsApi } from "../../api/endpoints/internships.api";
import { candidateKeys } from "../../api/queryKeys";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { ViolationReportModal } from "../../components/common/ViolationReportModal";
import { QuickCompetenceDrawer } from "./components/QuickCompetenceDrawer";
import { ApplyJobModal } from "./components/ApplyJobModal";
import { cn } from "../../utils/cn";
import { useAuthStore } from "../../store/useAuthStore";
import { MatchScorePanel } from "../../components/match/MatchScorePanel";
import { extractJobErrorMessage, shouldToastInCatch, toSafeExternalUrl } from "../../utils/jobSafety";
import { useSmartBack } from "../../hooks/useSmartBack";

function getCompanyInitials(name?: string): string {
  if (!name) return "RJ";
  const words = name.trim().split(/\s+/);
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase();
  return (words[0][0] + words[words.length - 1][0]).toUpperCase();
}

export function CandidateJobDetailPage() {
  const { id } = useParams<{ id: string }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const handleBack = useSmartBack("/candidate/jobs");
  const queryClient = useQueryClient();

  const { user } = useAuthStore();
  const isCandidate = user?.role === "CANDIDATE";

  const [isDrawerOpen, setIsDrawerOpen] = useState(() => searchParams.get("analyze") === "true");
  const [isApplyModalOpen, setIsApplyModalOpen] = useState(false);
  const [reportTarget, setReportTarget] = useState<{
    targetType: "JOB_POSTING" | "COMPANY";
    targetId: string;
    targetLabel: string;
  } | null>(null);

  // 1. Lấy chi tiết công việc
  const { data: jobRes, isLoading, isError, error, refetch } = useQuery({
    queryKey: candidateKeys.jobs.detail(id),
    queryFn: async () => {
      if (!id) return null;
      return jobsApi.getJobById(id);
    },
    retry: false,
    staleTime: 5 * 60 * 1000,
  });

  const errorStatus = axios.isAxiosError(error) ? error.response?.status : undefined;

  const job: JobPostingItem | undefined = errorStatus === 404 ? undefined : jobRes?.data;

  // 2. Lấy danh sách việc làm đã lưu
  const { data: savedJobsRes } = useQuery({
    queryKey: candidateKeys.jobs.saved(),
    queryFn: () =>
      candidateJobsApi.getSavedJobs().catch(() => ({ success: true, statusCode: 200, message: "", data: [] })),
    staleTime: 60 * 1000,
    retry: false,
  });

  const isSaved = useMemo(() => {
    if (!job || !Array.isArray(savedJobsRes?.data)) return false;
    return savedJobsRes.data.some((j: { id: string }) => j.id === job.id);
  }, [savedJobsRes, job]);

  // 3. Lấy danh sách ứng tuyển
  const { data: recruitmentsRes } = useQuery({
    queryKey: candidateKeys.recruitments.all(),
    queryFn: () => recruitmentApi.getMyRecruitments().catch(() => ({ data: [] } as any)),
    staleTime: 5 * 60 * 1000,
  });

  const isApplied = useMemo(() => {
    if (!job) return false;
    const list = (recruitmentsRes as any)?.data ?? recruitmentsRes;
    if (Array.isArray(list)) {
      return list.some((r: any) => r?.jobId === job.id && r?.status !== "WITHDRAWN");
    }
    return false;
  }, [recruitmentsRes, job]);

  const { data: activeInternshipRes } = useQuery({
    queryKey: ["candidate", "active-internship"],
    queryFn: () => internshipsApi.getMyActiveInternship().catch(() => null),
    enabled: Boolean(user && user.role === "CANDIDATE"),
    staleTime: 60 * 1000,
  });

  const activeInternship = activeInternshipRes?.data?.hasActiveInternship ? activeInternshipRes.data : null;
  const isInternshipBlocked =
    job?.jobType === "INTERNSHIP" && Boolean(activeInternship) && !isApplied;

  // 5. Thao tác Lưu / Bỏ lưu
  const toggleSaveMutation = useMutation({
    mutationFn: async (currentlySaved: boolean) => {
      if (!job) return;
      return currentlySaved
        ? candidateJobsApi.unsaveJob(job.id)
        : candidateJobsApi.saveJob(job.id);
    },
    onMutate: async (currentlySaved: boolean) => {
      if (!job) return;
      await queryClient.cancelQueries({ queryKey: candidateKeys.jobs.saved() });
      const previous = queryClient.getQueryData(candidateKeys.jobs.saved());

      queryClient.setQueryData(candidateKeys.jobs.saved(), (old: any) => {
        const currentData = Array.isArray(old?.data) ? old.data : [];
        if (currentlySaved) {
          return { ...old, data: currentData.filter((j: any) => j.id !== job.id) };
        } else {
          return { ...old, data: [...currentData, job] };
        }
      });

      return { previous };
    },
    onError: (err, _currentlySaved, context) => {
      if (context?.previous) {
        queryClient.setQueryData(candidateKeys.jobs.saved(), context.previous);
      }
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể cập nhật danh sách việc làm đã lưu!"));
      }
    },
    onSuccess: (_res, currentlySaved) => {
      if (currentlySaved) {
        toast.info("Đã bỏ lưu việc làm.");
      } else {
        toast.success("Đã lưu việc làm vào danh sách theo dõi!");
      }
      queryClient.invalidateQueries({ queryKey: candidateKeys.jobs.saved() });
    },
  });

  // 6. Nộp đơn ứng tuyển
  const applyMutation = useMutation({
    mutationFn: ({ coverLetter, cvId }: { coverLetter: string; cvId: string }) => {
      if (!job) throw new Error("Chưa chọn việc làm");
      return recruitmentApi.applyJob(job.id, { cvId, coverLetter: coverLetter || undefined });
    },
    onSuccess: () => {
      toast.success("Nộp đơn ứng tuyển thành công! HR doanh nghiệp sẽ liên hệ với bạn.");
      setIsApplyModalOpen(false);
      queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
      queryClient.invalidateQueries({ queryKey: ["candidate", "active-internship"] });
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể nộp đơn ứng tuyển. Vui lòng thử lại."));
      }
    },
  });

  const formatSalary = useCallback((min?: number, max?: number) => {
    if (!min && !max) return "Thoả thuận";
    if (min && max) {
      return `${(min / 1000000).toFixed(0)} - ${(max / 1000000).toFixed(0)} triệu đ/tháng`;
    }
    return `${((min || max)! / 1000000).toFixed(0)} triệu đ/tháng`;
  }, []);

  if (isLoading) {
    return (
      <div className="max-w-7xl mx-auto py-8 px-4 space-y-6 animate-pulse">
        <div className="h-6 w-32 bg-slate-200 rounded-lg" />
        <div className="h-48 bg-slate-200 rounded-3xl" />
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <div className="lg:col-span-2 h-96 bg-slate-200 rounded-3xl" />
          <div className="h-96 bg-slate-200 rounded-3xl" />
        </div>
      </div>
    );
  }

  if (!job) {
    const isNotFound = !isError || errorStatus === 404;

    return (
      <div className="max-w-2xl mx-auto py-16 px-4 text-center space-y-4">
        <h2 className="text-xl font-bold text-foreground">
          {isNotFound ? "Không tìm thấy tin tuyển dụng" : "Không thể tải thông tin tin tuyển dụng"}
        </h2>
        <p className="text-sm text-muted">
          {isNotFound
            ? "Tin tuyển dụng không tồn tại, đã đóng hoặc bạn không có quyền xem tin này."
            : "Đã xảy ra sự cố khi kết nối máy chủ. Vui lòng thử lại sau."}
        </p>
        <div className="flex items-center justify-center gap-2">
          <Button variant="primary" onClick={handleBack}>
            Quay lại danh sách việc làm
          </Button>
          {!isNotFound && (
            <Button variant="outline" onClick={() => void refetch()}>
              Thử lại
            </Button>
          )}
        </div>
      </div>
    );
  }

  const initials = getCompanyInitials(job.companyName);
  const safeCompanyWebsite = toSafeExternalUrl(job.companyWebsite);

  return (
    <div className="max-w-7xl mx-auto py-1 sm:py-2 space-y-4 pb-6">
      {/* 1. Breadcrumbs & Back Navigation */}
      <div className="flex items-center justify-between text-xs text-muted">
        <button
          type="button"
          onClick={handleBack}
          className="inline-flex items-center gap-1.5 font-medium hover:text-primary transition-colors cursor-pointer"
        >
          <ArrowLeft className="h-4 w-4" />
          <span>Quay lại</span>
        </button>

        <div className="flex items-center gap-2 hidden sm:flex">
          <Link to="/candidate/jobs" className="hover:text-primary">
            Cơ hội việc làm
          </Link>
          <span>/</span>
          <span className="text-foreground font-semibold truncate max-w-[200px]">
            {job.title}
          </span>
        </div>
      </div>

      {/* 2. Top Banner Card (TopCV Hero Header) */}
      <div className="bg-surface border border-border rounded-2xl p-4 sm:p-6 shadow-xs space-y-4">
        <div className="flex flex-col md:flex-row items-start justify-between gap-4">
          <div className="flex items-start gap-3.5 flex-1">
            <div className="w-14 h-14 sm:w-16 sm:h-16 rounded-2xl bg-gradient-to-br from-primary to-indigo-700 text-white font-extrabold text-lg sm:text-xl flex items-center justify-center shrink-0 shadow-sm">
              {initials}
            </div>

            <div className="space-y-2 flex-1 min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <h1 className="text-xl sm:text-2xl font-extrabold text-foreground tracking-tight">
                  {job.title}
                </h1>
                {isApplied && (
                  <span className="inline-flex items-center gap-1 text-xs font-semibold px-2.5 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200">
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    Đã nộp đơn
                  </span>
                )}
              </div>

              <div className="flex items-center gap-4 text-xs text-muted flex-wrap">
                <span className="flex items-center gap-1.5 font-semibold text-slate-800">
                  <Building2 className="h-4 w-4 text-muted" />
                  {job.companyName}
                </span>
                <span className="flex items-center gap-1.5">
                  <MapPin className="h-4 w-4 text-muted" />
                  {job.location}
                </span>
                {job.expiresAt && (
                  <span className="flex items-center gap-1.5 text-slate-500">
                    <Clock className="h-4 w-4 text-muted" />
                    Hạn nộp: {new Date(job.expiresAt).toLocaleDateString("vi-VN")}
                  </span>
                )}
              </div>

              {/* Salary highlight */}
              <div className="pt-1 flex items-center gap-3 flex-wrap">
                <span className="inline-flex items-center gap-1.5 text-sm sm:text-base font-extrabold px-3 py-1 rounded-xl bg-emerald-50 text-emerald-700 border border-emerald-200">
                  <DollarSign className="h-4 w-4" />
                  {formatSalary(job.salaryMin, job.salaryMax)}
                </span>

                <Badge variant="verified">
                  {job.jobType === "INTERNSHIP" ? "Thực tập" : "Toàn thời gian"}
                </Badge>

                {job.workMode && (
                  <span className="text-xs font-medium px-2.5 py-1 rounded-lg bg-slate-100 text-slate-700">
                    {job.workMode}
                  </span>
                )}
              </div>
            </div>
          </div>

          {/* Action buttons stack */}
          <div className="flex items-center md:flex-col gap-3 w-full md:w-auto shrink-0 pt-4 md:pt-0 border-t md:border-t-0 border-border">
            {isApplied ? (
              <div className="flex-1 md:w-48 h-10 inline-flex items-center justify-center gap-2 text-xs font-bold text-emerald-700 bg-emerald-50 border border-emerald-300 rounded-xl">
                <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                Đã nộp đơn ứng tuyển
              </div>
            ) : job.status === "CLOSED" || job.status === "EXPIRED" ? (
              <Button
                variant="outline"
                size="md"
                disabled
                className="flex-1 md:w-48 justify-center font-bold text-sm"
              >
                {job.status === "CLOSED" ? "Tin tuyển dụng đã đóng" : "Tin đã hết hạn nộp"}
              </Button>
            ) : (
              <Button
                variant="primary"
                size="md"
                disabled={isInternshipBlocked}
                title={
                  isInternshipBlocked
                    ? `Bạn đang tham gia thực tập (${activeInternship?.jobTitle || activeInternship?.batchId || "hiện tại"})`
                    : undefined
                }
                onClick={() => setIsApplyModalOpen(true)}
                leftIcon={<Send className="h-4 w-4" />}
                className="flex-1 md:w-48 justify-center shadow-md font-bold text-sm"
              >
                {isInternshipBlocked ? "Đang tham gia thực tập" : "Nộp đơn ứng tuyển"}
              </Button>
            )}
            {isInternshipBlocked && activeInternship && (
              <p className="md:w-48 text-[11px] leading-snug text-amber-700 bg-amber-50 border border-amber-200 rounded-lg px-2.5 py-1.5">
                Bạn đang có vị trí thực tập ({activeInternship.jobTitle || activeInternship.batchId || "hiện tại"}), không thể ứng tuyển thêm vị trí thực tập khác.
              </p>
            )}

            <Button
              variant="outline"
              size="md"
              onClick={() => setIsDrawerOpen(true)}
              leftIcon={<ClipboardCheck className="h-4 w-4 text-primary" />}
              className="flex-1 md:w-48 justify-center text-xs font-semibold hover:border-primary/60 hover:text-primary"
            >
              Phân tích năng lực
            </Button>

            <Button
              variant="outline"
              size="md"
              onClick={() => navigate(`/candidate/learning?jobId=${encodeURIComponent(job.id)}&tab=gap`)}
              leftIcon={<Compass className="h-4 w-4 text-primary" />}
              className="flex-1 md:w-48 justify-center text-xs font-semibold hover:border-primary/60 hover:text-primary"
            >
              Phân tích so với JD này
            </Button>

            {(() => {
              const isSaveBlocked =
                !isSaved && (job.status === "CLOSED" || job.status === "EXPIRED");
              return (
                <button
                  type="button"
                  disabled={toggleSaveMutation.isPending || isSaveBlocked}
                  title={
                    isSaveBlocked
                      ? job.status === "CLOSED"
                        ? "Tin tuyển dụng đã đóng, không thể lưu mới"
                        : "Tin tuyển dụng đã hết hạn, không thể lưu mới"
                      : undefined
                  }
                  onClick={() => toggleSaveMutation.mutate(isSaved)}
                  className={cn(
                    "p-2.5 rounded-xl border transition-all flex items-center justify-center md:w-48 gap-2 text-xs font-semibold",
                    isSaveBlocked
                      ? "bg-surface text-muted border-border opacity-60 cursor-not-allowed"
                      : isSaved
                      ? "bg-rose-50 text-rose-600 border-rose-200 hover:bg-rose-100 cursor-pointer"
                      : "bg-surface text-slate-600 border-border hover:bg-slate-50 hover:text-rose-600 cursor-pointer"
                  )}
                >
                  <Heart className={cn("h-4 w-4", isSaved ? "fill-rose-600" : "")} />
                  <span>{isSaved ? "Đã lưu việc làm" : "Lưu việc làm"}</span>
                </button>
              );
            })()}

            <div className="flex items-center md:w-48 gap-2">
              <button
                type="button"
                onClick={() =>
                  setReportTarget({
                    targetType: "JOB_POSTING",
                    targetId: job.id,
                    targetLabel: job.title,
                  })
                }
                className="flex-1 p-2.5 rounded-xl border border-border bg-surface text-muted hover:text-rose-500 hover:border-rose-300 transition-all cursor-pointer flex items-center justify-center gap-1.5 text-xs font-semibold"
              >
                <Flag className="h-3.5 w-3.5" />
                <span>Báo cáo tin</span>
              </button>
              {job.companyId && (
                <button
                  type="button"
                  onClick={() =>
                    setReportTarget({
                      targetType: "COMPANY",
                      targetId: job.companyId,
                      targetLabel: job.companyName,
                    })
                  }
                  className="p-2.5 rounded-xl border border-border bg-surface text-muted hover:text-rose-500 hover:border-rose-300 transition-all cursor-pointer flex items-center justify-center text-xs font-semibold"
                  title="Báo cáo doanh nghiệp vi phạm"
                >
                  <Building2 className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          </div>
        </div>
      </div>

      {/* 3. Main Grid (70% Content Left - 30% Widgets Right) */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
        {/* Left Column: Chi tiết JD */}
        <div className="lg:col-span-2 space-y-6">
          {/* Card: Chi tiết công việc */}
          <div className="bg-surface border border-border rounded-3xl p-6 sm:p-8 shadow-xs space-y-8">
            {/* Mô tả công việc */}
            <div className="space-y-3">
              <h2 className="text-base font-bold text-foreground flex items-center gap-2 border-l-4 border-primary pl-3">
                Mô tả công việc
              </h2>
              <div className="text-xs sm:text-sm text-slate-700 leading-relaxed whitespace-pre-line pl-4">
                {job.description}
              </div>
            </div>

            {/* Yêu cầu ứng viên */}
            {job.requirements && (
              <div className="space-y-3">
                <h2 className="text-base font-bold text-foreground flex items-center gap-2 border-l-4 border-primary pl-3">
                  Yêu cầu ứng viên
                </h2>
                <div className="text-xs sm:text-sm text-slate-700 leading-relaxed whitespace-pre-line pl-4">
                  {job.requirements}
                </div>
              </div>
            )}

            {/* Quyền lợi được hưởng */}
            {job.benefits && (
              <div className="space-y-3">
                <h2 className="text-base font-bold text-foreground flex items-center gap-2 border-l-4 border-emerald-500 pl-3">
                  Quyền lợi được hưởng
                </h2>
                <div className="text-xs sm:text-sm text-slate-700 leading-relaxed whitespace-pre-line pl-4">
                  {job.benefits}
                </div>
              </div>
            )}

            {/* Kỹ năng yêu cầu & Điểm chuẩn */}
            <div className="space-y-3">
              <h2 className="text-base font-bold text-foreground flex items-center gap-2 border-l-4 border-primary pl-3">
                Kỹ năng chuyên môn & Điểm chuẩn tối thiểu
              </h2>

              <p className="text-xs text-muted pl-4">
                Mức điểm đánh giá dựa trên tiêu chuẩn sát hạch và bài thi thực tế từ học viện Rikkei LMS:
              </p>

              <div className="pl-4 grid grid-cols-1 sm:grid-cols-2 gap-3 pt-1">
                {(job.jobSkills && job.jobSkills.length > 0
                  ? job.jobSkills
                  : (job.requiredSkills || []).map((s) => ({
                      skillId: s,
                      skillName: s,
                      minScore: 70,
                      isMandatory: true,
                    }))
                ).map((sk) => (
                  <div
                    key={sk.skillId}
                    className="p-3 rounded-2xl border border-border bg-slate-50/70 flex items-center justify-between text-xs"
                  >
                    <div>
                      <p className="font-bold text-foreground">{sk.skillName}</p>
                      <span className="text-[11px] text-muted">
                        {(sk.isMandatory ?? sk.required) ? (
                          <span className="text-danger font-medium">* Bắt buộc</span>
                        ) : (
                          "Kỹ năng bổ trợ"
                        )}
                      </span>
                    </div>

                    <div className="text-right">
                      <span className="text-xs font-bold px-2 py-0.5 rounded-lg bg-primary-light text-primary">
                        ≥ {sk.minScore} điểm
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            </div>

            {/* Bottom Apply CTA bar */}
            <div className="pt-6 border-t border-border flex items-center justify-between gap-4">
              <div>
                <p className="text-xs font-bold text-foreground">Bạn đã sẵn sàng cho cơ hội này?</p>
                <p className="text-[11px] text-muted">Hồ sơ sẽ được gửi trực tiếp tới phòng nhân sự Rikkei.</p>
              </div>

              {!isApplied && (
                <Button
                  variant="primary"
                  size="sm"
                  onClick={() => setIsApplyModalOpen(true)}
                  leftIcon={<Send className="h-3.5 w-3.5" />}
                  className="shadow-xs font-bold"
                >
                  Nộp đơn ngay
                </Button>
              )}
            </div>
          </div>
        </div>

        {/* Right Column: Widgets */}
        <div className="space-y-4 lg:sticky lg:top-4 self-start">
          {/* Widget 1: Độ khớp kỹ năng */}
          {isCandidate && (
            <MatchScorePanel jobId={job.id} mode="me" />
          )}

          {/* Widget 2: Thông tin công ty */}
          <div className="bg-surface border border-border rounded-3xl p-6 shadow-xs space-y-4">
            <div className="flex items-center gap-3">
              {job.companyLogoUrl ? (
                <img
                  src={job.companyLogoUrl}
                  alt={job.companyName}
                  className="w-12 h-12 rounded-xl object-cover shrink-0 border border-border bg-white"
                  onError={(e) => {
                    (e.currentTarget as HTMLImageElement).style.display = "none";
                  }}
                />
              ) : (
                <div className="w-12 h-12 rounded-xl bg-slate-100 flex items-center justify-center text-primary font-bold text-base border border-border">
                  {initials}
                </div>
              )}
              <div className="min-w-0">
                <h3 className="text-sm font-bold text-foreground truncate">{job.companyName}</h3>
                <p className="text-xs text-muted">Doanh nghiệp đối tác tuyển dụng</p>
              </div>
            </div>

            <div className="space-y-2.5 text-xs text-slate-700 pt-2 border-t border-border-subtle">
              {(job.companyAddress || job.location) && (
                <div className="flex items-start gap-2">
                  <MapPin className="h-4 w-4 text-muted shrink-0 mt-0.5" />
                  <span>{job.companyAddress || job.location}</span>
                </div>
              )}
              {job.companyWebsite && (
                <div className="flex items-center gap-2">
                  <Building2 className="h-4 w-4 text-muted shrink-0" />
                  {safeCompanyWebsite ? (
                    <a
                      href={safeCompanyWebsite}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-primary hover:underline truncate"
                    >
                      {job.companyWebsite}
                    </a>
                  ) : (
                    <span className="text-muted truncate">{job.companyWebsite}</span>
                  )}
                </div>
              )}
              {job.companyDescription && (
                <p className="text-xs text-muted leading-relaxed pt-1 border-t border-border-subtle whitespace-pre-line">
                  {job.companyDescription}
                </p>
              )}
              <div className="flex items-center gap-2">
                <FileCheck className="h-4 w-4 text-muted shrink-0" />
                <span>Xác thực doanh nghiệp chính thức</span>
              </div>
            </div>
          </div>

          {/* Widget 3: Tóm tắt thông tin việc làm */}
          <div className="bg-surface border border-border rounded-3xl p-6 shadow-xs space-y-3">
            <h3 className="text-xs font-bold text-foreground uppercase tracking-wider">
              Tổng quan tuyển dụng
            </h3>

            <div className="space-y-2.5 text-xs text-slate-700">
              <div className="flex items-center justify-between">
                <span className="text-muted">Cấp bậc:</span>
                <span className="font-semibold text-foreground">{job.experienceLevel || "Fresher / Junior"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-muted">Hình thức:</span>
                <span className="font-semibold text-foreground">{job.workMode || "Toàn thời gian"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-muted">Ngày đăng tin:</span>
                <span className="font-semibold text-foreground">
                  {job.createdAt ? new Date(job.createdAt).toLocaleDateString("vi-VN") : "—"}
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* 4. Sliding Drawer Phân tích năng lực tại chỗ */}
      <QuickCompetenceDrawer
        isOpen={isDrawerOpen}
        onClose={() => setIsDrawerOpen(false)}
        jobId={job.id}
        jobTitle={job.title}
        companyName={job.companyName}
        jobSkills={job.jobSkills}
        requiredSkills={job.requiredSkills}
        isApplied={isApplied}
        onOpenApply={() => setIsApplyModalOpen(true)}
      />

      {/* 5. Modal Nộp đơn ứng tuyển độc lập */}
      <ApplyJobModal
        isOpen={isApplyModalOpen}
        job={job}
        isSubmitting={applyMutation.isPending}
        onClose={() => setIsApplyModalOpen(false)}
        onSubmit={(_jobId, coverLetter, cvId) => applyMutation.mutate({ coverLetter, cvId })}
      />

      {/* 6. Modal Báo cáo vi phạm (Tin tuyển dụng / Doanh nghiệp) */}
      {reportTarget && (
        <ViolationReportModal
          isOpen={Boolean(reportTarget)}
          onClose={() => setReportTarget(null)}
          targetType={reportTarget.targetType}
          targetId={reportTarget.targetId}
          targetLabel={reportTarget.targetLabel}
        />
      )}
    </div>
  );
}

export default CandidateJobDetailPage;