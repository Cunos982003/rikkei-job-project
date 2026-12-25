import React, { useState, useMemo, useCallback, useEffect } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { useQuery, useMutation, useQueryClient, keepPreviousData } from "@tanstack/react-query";
import {
  Briefcase,
  Sparkles,
  TrendingUp,
  RotateCcw,
  RefreshCw,
  ArrowRight,
  AlertCircle,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { toast } from "sonner";
import { jobsApi, type JobPostingItem, type JobFilterParams } from "../../api/endpoints/jobs.api";
import { candidateJobsApi } from "../../api/endpoints/candidateJobs.api";
import { recruitmentApi } from "../../api/endpoints/recruitment.api";
import { internshipsApi } from "../../api/endpoints/internships.api";
import { candidateKeys } from "../../api/queryKeys";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import { useRecommendations } from "../../features/career/hooks/useRecommendations";
import { formatScore } from "../../features/career/careerUtils";
import { Button } from "../../components/common/Button";
import { JobCardItem } from "./components/JobCardItem";
import { JobFilterBar, type JobFilters } from "./components/JobFilterBar";
import { ApplyJobModal } from "./components/ApplyJobModal";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";

const VALID_LEVELS = new Set(["INTERN", "FRESHER", "JUNIOR", "MID", "MIDDLE", "SENIOR"]);
const VALID_TYPES = new Set(["FULL_TIME", "PART_TIME", "INTERNSHIP"]);
const VALID_SORTS = new Set(["newest", "match"]);
const PAGE_SIZE = 10;

function parseFiltersFromParams(sp: URLSearchParams, isCandidate: boolean): { filters: JobFilters; page: number } {
  const q = sp.get("q") ?? "";
  const position = sp.get("position") ?? "";
  const city = sp.get("city") ?? "";
  const rawLevel = (sp.get("level") ?? "").toUpperCase();
  const level = VALID_LEVELS.has(rawLevel) ? (rawLevel === "MID" ? "MIDDLE" : rawLevel) : "";
  const rawType = (sp.get("type") ?? "").toUpperCase();
  const type = VALID_TYPES.has(rawType) ? rawType : "";
  const rawSkills = sp.get("skillIds") ?? "";
  const skillIds = rawSkills
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  const rawSort = (sp.get("sort") ?? "newest").toLowerCase();
  const sort: "newest" | "match" =
    VALID_SORTS.has(rawSort) && (rawSort !== "match" || isCandidate) ? (rawSort as "newest" | "match") : "newest";
  const rawPage = Number(sp.get("page") ?? "0");
  const page = Number.isInteger(rawPage) && rawPage >= 0 ? rawPage : 0;

  return {
    filters: { q, position, city, type, level, skillIds, sort },
    page,
  };
}

export const CandidateJobsPage: React.FC = () => {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();
  const user = useAuthStore((s) => s.user);
  const isCandidate = normalizeRole(user?.role) === "CANDIDATE";

  const parsed = useMemo(() => parseFiltersFromParams(searchParams, isCandidate), [searchParams, isCandidate]);
  const parsedKey = `${searchParams.toString()}|${isCandidate}`;
  const [draftOverride, setDraftOverride] = useState<{ key: string; filters: JobFilters } | null>(null);
  const draftFilters =
    draftOverride && draftOverride.key === parsedKey ? draftOverride.filters : parsed.filters;
  const setDraftFilters = useCallback(
    (next: JobFilters) => setDraftOverride({ key: parsedKey, filters: next }),
    [parsedKey]
  );
  const [applyJob, setApplyJob] = useState<JobPostingItem | null>(null);

  const updateUrlParams = useCallback(
    (nextFilters: JobFilters, nextPage: number) => {
      const next = new URLSearchParams();
      if (nextFilters.q.trim()) next.set("q", nextFilters.q.trim());
      if (nextFilters.position.trim()) next.set("position", nextFilters.position.trim());
      if (nextFilters.city) next.set("city", nextFilters.city);
      if (nextFilters.type) next.set("type", nextFilters.type);
      if (nextFilters.level) next.set("level", nextFilters.level);
      if (nextFilters.skillIds.length > 0) next.set("skillIds", nextFilters.skillIds.join(","));
      if (nextFilters.sort && nextFilters.sort !== "newest") next.set("sort", nextFilters.sort);
      if (nextPage > 0) next.set("page", String(nextPage));
      setSearchParams(next, { replace: true });
    },
    [setSearchParams]
  );

  // Debounce 400ms cho q và position
  useEffect(() => {
    const qChanged = draftFilters.q.trim() !== parsed.filters.q.trim();
    const posChanged = draftFilters.position.trim() !== parsed.filters.position.trim();
    if (!qChanged && !posChanged) return;

    const timer = window.setTimeout(() => {
      updateUrlParams(draftFilters, 0);
    }, 400);
    return () => window.clearTimeout(timer);
  }, [draftFilters, parsed.filters.q, parsed.filters.position, updateUrlParams]);

  const handleFiltersChange = useCallback(
    (next: JobFilters) => {
      const textOnlyChanged =
        (next.q !== draftFilters.q || next.position !== draftFilters.position) &&
        next.city === draftFilters.city &&
        next.type === draftFilters.type &&
        next.level === draftFilters.level &&
        next.sort === draftFilters.sort &&
        next.skillIds.join(",") === draftFilters.skillIds.join(",");

      setDraftFilters(next);
      if (!textOnlyChanged) {
        updateUrlParams(next, 0);
      }
    },
    [draftFilters, setDraftFilters, updateUrlParams]
  );

  const handleResetFilters = useCallback(() => {
    const reset: JobFilters = { q: "", position: "", city: "", type: "", level: "", skillIds: [], sort: "newest" };
    setDraftFilters(reset);
    updateUrlParams(reset, 0);
  }, [setDraftFilters, updateUrlParams]);

  const handleDropOneFilter = useCallback(() => {
    const next = { ...parsed.filters };
    if (next.skillIds.length > 0) next.skillIds = [];
    else if (next.level) next.level = "";
    else if (next.type) next.type = "";
    else if (next.city) next.city = "";
    else if (next.position) next.position = "";
    else if (next.q) next.q = "";
    setDraftFilters(next);
    updateUrlParams(next, 0);
  }, [parsed.filters, setDraftFilters, updateUrlParams]);

  const {
    data: aiRecommendations = [],
    isFetching: isAiFetching,
    refetch: refetchAiRecommendations,
  } = useRecommendations(5);

  const { data: savedJobsRes } = useQuery({
    queryKey: candidateKeys.jobs.saved(),
    queryFn: () =>
      candidateJobsApi.getSavedJobs().catch(() => ({ success: true, statusCode: 200, message: "", data: [] })),
    staleTime: 60 * 1000,
    retry: false,
    enabled: isCandidate,
  });

  const savedJobIds = useMemo(() => {
    const list = savedJobsRes?.data;
    if (Array.isArray(list)) {
      return new Set(list.map((j: { id: string }) => j.id));
    }
    return new Set<string>();
  }, [savedJobsRes]);

  const { data: myRecruitmentsRes } = useQuery({
    queryKey: candidateKeys.recruitments.all(),
    queryFn: () => recruitmentApi.getMyRecruitments().catch(() => ({ data: [] } as any)),
    staleTime: 5 * 60 * 1000,
    enabled: isCandidate,
  });

  const appliedJobIds = useMemo(() => {
    const set = new Set<string>();
    const list = (myRecruitmentsRes as any)?.data ?? myRecruitmentsRes;
    if (Array.isArray(list)) {
      list.forEach((app: any) => {
        if (app.jobId) set.add(String(app.jobId));
      });
    }
    return set;
  }, [myRecruitmentsRes]);

  const apiParams: JobFilterParams = useMemo(
    () => ({
      q: parsed.filters.q.trim() || undefined,
      position: parsed.filters.position.trim() || undefined,
      level: parsed.filters.level || undefined,
      type: parsed.filters.type || undefined,
      city: parsed.filters.city || undefined,
      skillIds: parsed.filters.skillIds.length > 0 ? parsed.filters.skillIds.join(",") : undefined,
      sort: parsed.filters.sort,
      page: parsed.page,
      size: PAGE_SIZE,
    }),
    [parsed]
  );

  const {
    data: jobsRes,
    isLoading,
    isError,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: candidateKeys.jobs.list(apiParams as Record<string, unknown>),
    queryFn: () => jobsApi.getJobs(apiParams),
    placeholderData: keepPreviousData,
    staleTime: 30 * 1000,
  });

  const { jobs, total, totalPages } = useMemo(() => {
    const data: any = jobsRes?.data ?? jobsRes;
    const items: JobPostingItem[] = Array.isArray(data?.items)
      ? data.items
      : Array.isArray(data?.content)
        ? data.content
        : Array.isArray(data)
          ? data
          : [];
    const totalCount: number = data?.pagination?.totalElements ?? data?.total ?? items.length;
    const pages: number = data?.pagination?.totalPages ?? Math.max(1, Math.ceil(totalCount / PAGE_SIZE));
    return { jobs: items, total: totalCount, totalPages: pages };
  }, [jobsRes]);

  const toggleSaveMutation = useMutation({
    mutationFn: async ({ jobId, currentlySaved }: { jobId: string; currentlySaved: boolean }) => {
      if (currentlySaved) {
        return candidateJobsApi.unsaveJob(jobId);
      }
      return candidateJobsApi.saveJob(jobId);
    },
    onSuccess: (_data, variables) => {
      queryClient.invalidateQueries({ queryKey: candidateKeys.jobs.saved() });
      toast.success(variables.currentlySaved ? "Đã bỏ lưu việc làm" : "Đã lưu việc làm");
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể cập nhật trạng thái lưu việc làm."));
      }
    },
  });

  const { data: activeInternshipRes } = useQuery({
    queryKey: ["candidate", "active-internship"],
    queryFn: () => internshipsApi.getMyActiveInternship().catch(() => null),
    enabled: isCandidate,
    staleTime: 60 * 1000,
  });
  const activeInternship = activeInternshipRes?.data?.hasActiveInternship ? activeInternshipRes.data : null;

  const applyMutation = useMutation({
    mutationFn: ({ coverLetter, cvId }: { coverLetter?: string; cvId: string }) => {
      if (!applyJob) throw new Error("Missing job");
      return recruitmentApi.applyJob(applyJob.id, {
        cvId,
        coverLetter: coverLetter || undefined,
      });
    },
    onSuccess: () => {
      toast.success("Ứng tuyển thành công!");
      queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
      queryClient.invalidateQueries({ queryKey: ["candidate", "active-internship"] });
      setApplyJob(null);
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể gửi hồ sơ ứng tuyển. Vui lòng thử lại."));
      }
    },
  });

  const formatSalary = useCallback((min?: number, max?: number) => {
    if (!min && !max) return "Thỏa thuận";
    const fmt = (v: number) => `${(v / 1000000).toFixed(0)} triệu`;
    if (min && max) return `${fmt(min)} - ${fmt(max)}`;
    if (min) return `Từ ${fmt(min)}`;
    return `Tới ${fmt(max!)}`;
  }, []);

  const hasAnyFilter = Boolean(
    parsed.filters.q ||
      parsed.filters.position ||
      parsed.filters.city ||
      parsed.filters.type ||
      parsed.filters.level ||
      parsed.filters.skillIds.length > 0
  );

  return (
    <div className="space-y-4 pb-4">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-border">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <Briefcase className="h-5 w-5 text-primary" />
            <span>Cơ Hội Việc Làm Dành Cho Bạn</span>
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Khám phá các vị trí tuyển dụng IT mới nhất và kiểm tra độ phù hợp với hồ sơ kỹ năng của bạn.
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          leftIcon={<RefreshCw className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`} />}
          onClick={() => refetch()}
        >
          Làm mới
        </Button>
      </div>

      {isCandidate && activeInternship && (
        <div className="flex items-start gap-2.5 rounded-2xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-800">
          <AlertCircle className="h-4 w-4 text-amber-600 shrink-0 mt-0.5" />
          <span>
            Bạn đang tham gia vị trí thực tập{" "}
            <strong className="font-semibold">
              {activeInternship.jobTitle || activeInternship.batchId || "hiện tại"}
            </strong>
            . Bạn vẫn có thể ứng tuyển các vị trí Full-time / Part-time, nhưng không thể ứng tuyển thêm vị trí Thực tập khác.
          </span>
        </div>
      )}

      {/* AI Recommendations Strip (nếu có) */}
      {isCandidate && aiRecommendations.length > 0 && (
        <div className="bg-gradient-to-r from-primary/5 via-surface to-surface border border-primary/20 rounded-2xl p-4">
          <div className="flex items-center justify-between gap-2 mb-3">
            <div className="flex items-center gap-2">
              <Sparkles className="h-4 w-4 text-primary" />
              <h2 className="text-sm font-bold text-foreground">Gợi ý AI phù hợp nhất</h2>
            </div>
            <button
              type="button"
              onClick={() => refetchAiRecommendations()}
              className="text-xs text-primary hover:underline flex items-center gap-1 cursor-pointer"
            >
              <RefreshCw className={`h-3 w-3 ${isAiFetching ? "animate-spin" : ""}`} />
              Làm mới gợi ý
            </button>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
            {(() => {
              const seenRoles = new Set<string>();
              const uniquePositions: Array<{ roleTitle: string; matchScore: number | null }> = [];
              for (const rec of aiRecommendations) {
                const rawTitle = String(rec.jobTitle || "").trim();
                const roleTitle = rawTitle
                  .replace(/\s*#\d+\s*$/, "")
                  .replace(/\s*\(Đợt\s*\d+\)\s*$/i, "")
                  .replace(/\s*\((INTERN|FRESHER|JUNIOR|MID|MIDDLE|SENIOR|LEAD)\)\s*$/i, "")
                  .replace(/\s+[-–]?\s*\d{4,}\s*$/, "")
                  .trim();
                if (!roleTitle) continue;
                const key = roleTitle.toLowerCase();
                if (seenRoles.has(key)) continue;
                seenRoles.add(key);
                uniquePositions.push({
                  roleTitle,
                  matchScore: rec.score ?? null,
                });
                if (uniquePositions.length >= 3) break;
              }
              return uniquePositions.map((pos) => {
                const isSelected =
                  draftFilters.position.trim().toLowerCase() === pos.roleTitle.toLowerCase();
                return (
                  <button
                    key={pos.roleTitle}
                    type="button"
                    onClick={() =>
                      handleFiltersChange({
                        ...draftFilters,
                        position: isSelected ? "" : pos.roleTitle,
                      })
                    }
                    className={`p-3 rounded-xl border text-left cursor-pointer transition-all flex flex-col justify-between gap-2 ${
                      isSelected
                        ? "bg-primary/10 border-primary shadow-xs"
                        : "bg-surface border-border hover:border-primary/40"
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2 w-full">
                      <span className="text-xs font-bold text-foreground line-clamp-1">
                        {pos.roleTitle}
                      </span>
                      {pos.matchScore != null && (
                        <span className="text-[11px] font-bold text-primary shrink-0 flex items-center gap-0.5">
                          <TrendingUp className="h-3 w-3" />
                          {formatScore(pos.matchScore)}
                        </span>
                      )}
                    </div>
                    <span className="text-[11px] font-semibold text-primary flex items-center gap-1">
                      {isSelected ? "Đang lọc vị trí này (bấm để bỏ)" : "Lọc công việc vị trí này"}
                      <ArrowRight className="h-3 w-3" />
                    </span>
                  </button>
                );
              });
            })()}
          </div>
        </div>
      )}

      {/* Filter Bar */}
      <JobFilterBar
        filters={draftFilters}
        isCandidate={isCandidate}
        onChange={handleFiltersChange}
        onReset={handleResetFilters}
        totalResults={total}
      />

      {/* Danh sách JD */}
      {isLoading ? (
        <div className="space-y-4">
          {Array.from({ length: 4 }).map((_, idx) => (
            <div key={idx} className="h-36 rounded-2xl bg-surface border border-border animate-pulse p-5" />
          ))}
        </div>
      ) : isError ? (
        <div className="bg-surface border border-border rounded-2xl p-10 text-center space-y-3">
          <AlertCircle className="h-10 w-10 text-danger mx-auto" />
          <h3 className="text-base font-bold text-foreground">Không thể tải danh sách việc làm</h3>
          <p className="text-xs text-muted">Đã xảy ra lỗi khi kết nối tới máy chủ. Vui lòng thử lại.</p>
          <Button variant="primary" size="sm" onClick={() => refetch()}>
            Thử lại
          </Button>
        </div>
      ) : jobs.length === 0 ? (
        <div className="bg-surface border border-border rounded-2xl p-10 text-center space-y-4">
          <Briefcase className="h-10 w-10 text-muted/50 mx-auto" />
          <div className="space-y-1">
            <h3 className="text-base font-bold text-foreground">Không tìm thấy tin tuyển dụng phù hợp</h3>
            <p className="text-xs text-muted">
              {hasAnyFilter
                ? "Không có tin tuyển dụng nào khớp với các bộ lọc bạn đang chọn."
                : "Hiện chưa có tin tuyển dụng nào đang mở."}
            </p>
          </div>
          {hasAnyFilter && (
            <div className="flex flex-wrap items-center justify-center gap-2 pt-1">
              <Button variant="outline" size="sm" onClick={handleDropOneFilter}>
                Bỏ bớt bộ lọc
              </Button>
              <Button
                variant="primary"
                size="sm"
                leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
                onClick={handleResetFilters}
              >
                Xóa tất cả bộ lọc
              </Button>
            </div>
          )}
        </div>
      ) : (
        <div className="space-y-4">
          {jobs.map((job) => (
            <JobCardItem
              key={job.id}
              job={job}
              isApplied={appliedJobIds.has(job.id)}
              isSaved={savedJobIds.has(job.id)}
              onApply={(j) => {
                if (j.jobType === "INTERNSHIP" && activeInternship) {
                  const label = activeInternship.jobTitle || activeInternship.batchId || "hiện tại";
                  toast.warning(`Bạn đang có vị trí thực tập (${label}), không thể ứng tuyển thêm vị trí thực tập khác.`);
                  return;
                }
                setApplyJob(j);
              }}
              onAnalyze={(jobId) => navigate(`/candidate/jobs/${jobId}`)}
              onToggleSave={(jobId) =>
                toggleSaveMutation.mutate({ jobId, currentlySaved: savedJobIds.has(jobId) })
              }
              formatSalary={formatSalary}
            />
          ))}

          {/* Phân trang */}
          {totalPages > 1 && (
            <div className="flex flex-col sm:flex-row items-center justify-between gap-3 pt-4 border-t border-border">
              <span className="text-xs text-muted">
                Trang <strong className="text-foreground">{parsed.page + 1}</strong> /{" "}
                <strong className="text-foreground">{totalPages}</strong> (Tổng{" "}
                <strong className="text-foreground">{total}</strong> tin)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={parsed.page <= 0}
                  leftIcon={<ChevronLeft className="h-4 w-4" />}
                  onClick={() => updateUrlParams(parsed.filters, Math.max(0, parsed.page - 1))}
                >
                  Trang trước
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={parsed.page + 1 >= totalPages}
                  rightIcon={<ChevronRight className="h-4 w-4" />}
                  onClick={() => updateUrlParams(parsed.filters, parsed.page + 1)}
                >
                  Trang sau
                </Button>
              </div>
            </div>
          )}
        </div>
      )}

      {applyJob && (
        <ApplyJobModal
          job={applyJob}
          isOpen={Boolean(applyJob)}
          onClose={() => setApplyJob(null)}
          isSubmitting={applyMutation.isPending}
          onSubmit={(_jobId, coverLetter, cvId) => applyMutation.mutate({ coverLetter, cvId })}
        />
      )}
    </div>
  );
};

export default CandidateJobsPage;
