import { useState, useMemo } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  Search,
  Briefcase,
  CheckCircle2,
  XCircle,
  AlertTriangle,
  User,
  GraduationCap,
  Sparkles,
  ChevronLeft,
  ChevronRight,
  Clock,
  Heart,
} from "lucide-react";
import { hrJobsApi, type JobListItem } from "../../api/endpoints/hrJobs.api";
import {
  jobCandidatesApi,
  getVisibleApplicationStatusMeta,
  type JobCandidateItem,
} from "../../api/endpoints/jobCandidates.api";
import { useDebounce } from "../../hooks/useDebounce";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { ListErrorState } from "../../components/feedback/ListErrorState";
import { InternshipBlock } from "../../features/profile/components/InternshipBlock";

export function HrCandidatesPage() {
  const navigate = useNavigate();
  const [selectedJobId, setSelectedJobId] = useState<string>("");
  const [searchInput, setSearchInput] = useState<string>("");
  const [minScoreFilter, setMinScoreFilter] = useState<number>(0);
  const [applicationFilter, setApplicationFilter] = useState<"ALL" | "NOT_APPLIED" | "APPLIED">("ALL");
  const [sortBy, setSortBy] = useState<"score_desc" | "score_asc" | "name_asc">("score_desc");
  const [page, setPage] = useState<number>(0);
  const [pageSize] = useState<number>(20);
  const [responseTimeMs, setResponseTimeMs] = useState<number | null>(null);
  const [previewInternship, setPreviewInternship] = useState<{
    userId: string;
    fullName: string;
  } | null>(null);

  // NT-16: Debounce 300ms
  const debouncedKeyword = useDebounce(searchInput, 300);

  // 1. Lấy danh sách việc làm đã duyệt (APPROVED) của HR
  const {
    data: jobsData,
    isLoading: isLoadingJobs,
    isError: isErrorJobs,
    refetch: refetchJobs,
    isFetching: isFetchingJobs,
  } = useQuery({
    queryKey: ["hr-my-jobs-approved"],
    queryFn: async () => {
      const res = await hrJobsApi.getMyJobs({ status: "APPROVED", size: 50 });
      return res.data?.items || [];
    },
  });

  const jobsList: JobListItem[] = useMemo(
    () => (Array.isArray(jobsData) ? jobsData : []),
    [jobsData]
  );

  // Tự động chọn JD đầu tiên nếu người dùng chưa chọn
  const effectiveJobId = selectedJobId || jobsList[0]?.id || "";

  // 2. Tìm kiếm ứng viên qua endpoint chuẩn DN-03 (/jobs/:id/candidates), truyền AbortSignal để hủy request cũ
  const {
    data: candidatesData,
    isLoading: isLoadingCandidates,
    isFetching: isFetchingCandidates,
    isError: isErrorCandidates,
    refetch: refetchCandidates,
  } = useQuery({
    queryKey: ["matched-candidates", effectiveJobId, page, pageSize, debouncedKeyword],
    queryFn: async ({ signal }) => {
      if (!effectiveJobId) {
        return {
          items: [] as JobCandidateItem[],
          pagination: {
            page: 0,
            size: pageSize,
            totalElements: 0,
            totalPages: 0,
            isFirst: true,
            isLast: true,
            hasNext: false,
            hasPrevious: false,
          },
        };
      }

      const t0 = performance.now();
      const res = await jobCandidatesApi.searchCandidates(
        effectiveJobId,
        {
          page,
          size: pageSize,
          keyword: debouncedKeyword.trim() || undefined,
        },
        signal
      );
      setResponseTimeMs(Math.round(performance.now() - t0));
      return res.data;
    },
    enabled: Boolean(effectiveJobId),
  });

  const candidatesList: JobCandidateItem[] = useMemo(() => {
    const raw = candidatesData?.items || [];
    const list = raw.filter((c) => {
      if (minScoreFilter > 0 && (c.score ?? 0) < minScoreFilter) {
        return false;
      }
      const hasVisibleApp = Boolean(getVisibleApplicationStatusMeta(c.applicationStatus));
      if (applicationFilter === "APPLIED" && !hasVisibleApp) {
        return false;
      }
      if (applicationFilter === "NOT_APPLIED" && hasVisibleApp) {
        return false;
      }
      return true;
    });
    list.sort((a, b) => {
      if (sortBy === "score_asc") return (a.score ?? 0) - (b.score ?? 0);
      if (sortBy === "name_asc") return (a.fullName || "").localeCompare(b.fullName || "", "vi");
      return (b.score ?? 0) - (a.score ?? 0);
    });
    return list;
  }, [candidatesData?.items, minScoreFilter, applicationFilter, sortBy]);
  const totalElements = candidatesData?.pagination?.totalElements || 0;
  const totalPages = candidatesData?.pagination?.totalPages || 0;

  const currentJob = jobsList.find((j) => j.id === effectiveJobId);

  return (
    <div className="space-y-4">
      {/* Header & Tiêu đề */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <Sparkles className="h-5 w-5 text-primary" />
            Tìm ứng viên theo JD (AI Match)
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Xếp hạng ứng viên công khai phù hợp nhất theo điểm kỹ năng và chỉ số xác thực từ hệ thống.
          </p>
        </div>

        {/* Badge đo thời gian phản hồi */}
        {responseTimeMs !== null && (
          <div className="flex items-center gap-2 px-3 py-1.5 bg-emerald-500/10 border border-emerald-500/30 rounded-lg text-emerald-600 dark:text-emerald-400 text-xs font-semibold self-start sm:self-auto">
            <Clock className="h-4 w-4 shrink-0" />
            <span>Thời gian tìm kiếm: {responseTimeMs}ms</span>
          </div>
        )}
      </div>

      {/* Thanh lọc & Chọn JD */}
      <Card className="border border-border shadow-xs">
        <CardContent className="p-4 sm:p-5">
          <div className="grid grid-cols-1 md:grid-cols-12 gap-4 items-end">
            {/* Chọn tin tuyển dụng */}
            <div className="md:col-span-5 space-y-1.5">
              <label className="text-xs font-semibold text-foreground/90 flex items-center gap-1.5">
                <Briefcase className="h-3.5 w-3.5 text-primary" />
                Chọn tin tuyển dụng (JD)
              </label>
              {isLoadingJobs ? (
                <Skeleton className="h-10 w-full" />
              ) : isErrorJobs ? (
                <div className="flex items-center justify-between gap-2 text-xs text-danger bg-rose-50 p-2.5 rounded-lg border border-rose-200">
                  <span>Không thể tải danh sách tin tuyển dụng.</span>
                  <Button
                    variant="outline"
                    size="sm"
                    isLoading={isFetchingJobs}
                    onClick={() => void refetchJobs()}
                  >
                    Thử lại
                  </Button>
                </div>
              ) : jobsList.length === 0 ? (
                <div className="flex items-center justify-between gap-2 text-xs text-amber-700 bg-amber-50 p-2.5 rounded-lg border border-amber-200">
                  <span>Doanh nghiệp chưa có tin tuyển dụng nào được duyệt.</span>
                  <Button variant="outline" size="sm" onClick={() => navigate("/hr/jobs/new")}>
                    Tạo tin ngay
                  </Button>
                </div>
              ) : (
                <select
                  value={effectiveJobId}
                  onChange={(e) => {
                    setSelectedJobId(e.target.value);
                    setPage(0);
                  }}
                  className="w-full h-10 px-3 bg-surface border border-border rounded-lg text-sm font-medium text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                >
                  {jobsList.map((job) => (
                    <option key={job.id} value={job.id}>
                      {job.title} ({job.position} - {job.level})
                    </option>
                  ))}
                </select>
              )}
            </div>

            {/* Ô tìm kiếm theo từ khóa */}
            <div className="md:col-span-5 space-y-1.5">
              <label className="text-xs font-semibold text-foreground/90 flex items-center gap-1.5">
                <Search className="h-3.5 w-3.5 text-primary" />
                Tìm kiếm ứng viên (tên, kỹ năng)
              </label>
              <div className="relative">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400" />
                <input
                  type="text"
                  placeholder="Gõ tên ứng viên, Java, React..."
                  value={searchInput}
                  onChange={(e) => {
                    setSearchInput(e.target.value);
                    setPage(0);
                  }}
                  className="w-full h-10 pl-9 pr-3 bg-surface border border-border rounded-lg text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                />
              </div>
            </div>

            {/* Tổng số kết quả & Link quản lý chi tiết DN-03 */}
            <div className="md:col-span-2 flex flex-col items-start md:items-end justify-end gap-1.5 text-xs text-muted">
              <span>
                Tìm thấy <strong className="text-foreground">{totalElements}</strong> ứng viên
              </span>
              {effectiveJobId && (
                <button
                  type="button"
                  onClick={() => navigate(`/hr/jobs/${effectiveJobId}/candidates`)}
                  className="text-[11px] font-semibold text-primary hover:underline cursor-pointer"
                >
                  Quản lý shortlist / mời →
                </button>
              )}
            </div>
          </div>

          <div className="mt-3 pt-3 border-t border-border flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-2">
              <label htmlFor="hr-cand-min-score" className="text-xs font-medium text-muted">
                Điểm khớp tối thiểu:
              </label>
              <select
                id="hr-cand-min-score"
                value={minScoreFilter}
                onChange={(e) => setMinScoreFilter(Number(e.target.value))}
                className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
              >
                <option value={0}>Tất cả mức điểm</option>
                <option value={50}>Từ 50% trở lên</option>
                <option value={70}>Từ 70% trở lên</option>
                <option value={85}>Từ 85% trở lên</option>
              </select>
            </div>
            <div className="flex items-center gap-2">
              <label htmlFor="hr-cand-app-filter" className="text-xs font-medium text-muted">
                Ứng tuyển:
              </label>
              <select
                id="hr-cand-app-filter"
                value={applicationFilter}
                onChange={(e) => setApplicationFilter(e.target.value as typeof applicationFilter)}
                className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
              >
                <option value="ALL">Tất cả ứng viên</option>
                <option value="NOT_APPLIED">Chưa ứng tuyển</option>
                <option value="APPLIED">Đã ứng tuyển</option>
              </select>
            </div>
            <div className="flex items-center gap-2">
              <label htmlFor="hr-cand-sort" className="text-xs font-medium text-muted">
                Sắp xếp:
              </label>
              <select
                id="hr-cand-sort"
                value={sortBy}
                onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
                className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
              >
                <option value="score_desc">Độ phù hợp cao nhất</option>
                <option value="score_asc">Độ phù hợp thấp nhất</option>
                <option value="name_asc">Tên ứng viên A → Z</option>
              </select>
            </div>
          </div>
        </CardContent>
      </Card>

      {/* Thông tin nhanh JD đang chọn */}
      {currentJob && (
        <div className="flex flex-wrap items-center gap-2 text-xs text-muted bg-background/60 border border-border px-3.5 py-2.5 rounded-lg">
          <span className="font-semibold text-foreground">{currentJob.title}:</span>
          <span className="bg-surface px-2 py-0.5 rounded border border-border font-mono">
            {currentJob.position}
          </span>
          <span className="bg-surface px-2 py-0.5 rounded border border-border">
            {currentJob.level}
          </span>
          <span className="bg-surface px-2 py-0.5 rounded border border-border">
            {currentJob.type}
          </span>
          {currentJob.city && (
            <span className="bg-surface px-2 py-0.5 rounded border border-border">
              {currentJob.city}
            </span>
          )}
        </div>
      )}

      {/* Danh sách ứng viên */}
      <div className="space-y-4">
        {isLoadingCandidates || isFetchingCandidates ? (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {Array.from({ length: 6 }).map((_, i) => (
              <Card key={i} className="border border-border">
                <CardContent className="p-5 space-y-4">
                  <div className="flex items-center gap-3">
                    <Skeleton className="h-12 w-12 rounded-full" />
                    <div className="space-y-2 flex-1">
                      <Skeleton className="h-4 w-1/2" />
                      <Skeleton className="h-3 w-3/4" />
                    </div>
                  </div>
                  <Skeleton className="h-8 w-full" />
                  <div className="flex gap-2">
                    <Skeleton className="h-6 w-20" />
                    <Skeleton className="h-6 w-20" />
                    <Skeleton className="h-6 w-20" />
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        ) : isErrorCandidates ? (
          <ListErrorState
            title="Không thể tải danh sách ứng viên phù hợp"
            message="Đã xảy ra lỗi khi tìm kiếm ứng viên cho tin tuyển dụng này. Vui lòng thử lại."
            onRetry={() => void refetchCandidates()}
            isRetrying={isFetchingCandidates}
          />
        ) : candidatesList.length === 0 ? (
          <Card className="border border-dashed border-border text-center py-12">
            <CardContent className="space-y-3">
              <User className="h-12 w-12 text-slate-400 mx-auto" />
              <div>
                <h3 className="text-base font-semibold text-foreground">
                  Không tìm thấy ứng viên phù hợp
                </h3>
                <p className="text-xs text-muted mt-1 max-w-md mx-auto">
                  Hiện chưa có ứng viên công khai nào khớp với tiêu chuẩn của JD này hoặc từ khoá tìm kiếm.
                </p>
              </div>
              {searchInput && (
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    setSearchInput("");
                    setPage(0);
                  }}
                >
                  Xóa từ khóa tìm kiếm
                </Button>
              )}
            </CardContent>
          </Card>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {candidatesList.map((cand) => {
              const scoreNum = Number(cand.score) || 0;
              const isHighMatch = scoreNum >= 80;
              const isMediumMatch = scoreNum >= 50 && scoreNum < 80;
              const appStatusMeta = getVisibleApplicationStatusMeta(cand.applicationStatus);

              return (
                <Card
                  key={cand.userId}
                  className="border border-border hover:border-primary/40 hover:shadow-md transition-all duration-200 bg-surface"
                >
                  <CardContent className="p-5 flex flex-col justify-between h-full space-y-4">
                    {/* Header thông tin ứng viên */}
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-start gap-3">
                        <div className="w-12 h-12 rounded-full bg-slate-100 border border-border flex items-center justify-center font-bold text-foreground/90 text-base shrink-0 overflow-hidden">
                          {cand.avatarUrl ? (
                            <img
                              src={cand.avatarUrl}
                              alt={cand.fullName}
                              className="w-full h-full object-cover"
                            />
                          ) : (
                            cand.fullName?.charAt(0).toUpperCase() || "U"
                          )}
                        </div>

                        <div>
                          <div className="flex flex-wrap items-center gap-1.5">
                            <h3 className="text-base font-bold text-foreground leading-snug">
                              {cand.fullName}
                            </h3>
                            {cand.shortlisted && (
                              <Heart className="h-3.5 w-3.5 text-rose-500 fill-rose-500" />
                            )}
                            {appStatusMeta && (
                              <span
                                className={`inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-semibold border ${appStatusMeta.className}`}
                              >
                                {appStatusMeta.label}
                              </span>
                            )}
                          </div>
                          <p className="text-xs text-muted font-medium">
                            {cand.title || "Chuyên viên phát triển phần mềm"}
                          </p>
                          {cand.program && (
                            <div className="flex items-center gap-1 text-[11px] text-slate-400 mt-1">
                              <GraduationCap className="h-3 w-3" />
                              <span>{cand.program}</span>
                            </div>
                          )}
                        </div>
                      </div>

                      {/* Điểm số Match Score Badge */}
                      <div className="text-right shrink-0">
                        <div
                          className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-bold border ${
                            cand.belowMinimum
                              ? "bg-rose-50 text-rose-700 border-rose-200"
                              : isHighMatch
                              ? "bg-emerald-50 text-emerald-700 border-emerald-200"
                              : isMediumMatch
                              ? "bg-amber-50 text-amber-700 border-amber-200"
                              : "bg-slate-100 text-foreground/90 border-border"
                          }`}
                        >
                          <Sparkles className="h-3.5 w-3.5" />
                          <span>{scoreNum.toFixed(1)}%</span>
                        </div>
                        {cand.belowMinimum && (
                          <div className="flex items-center justify-end gap-1 text-[10px] text-rose-600 font-semibold mt-1">
                            <AlertTriangle className="h-3 w-3" />
                            <span>Dưới điểm sàn</span>
                          </div>
                        )}
                      </div>
                    </div>

                    {/* Kỹ năng đáp ứng / Kỹ năng thiếu */}
                    <div className="space-y-2 text-xs">
                      {cand.met && cand.met.length > 0 && (
                        <div>
                          <span className="text-[11px] font-semibold text-emerald-700 flex items-center gap-1 mb-1">
                            <CheckCircle2 className="h-3 w-3" /> Kỹ năng đạt yêu cầu:
                          </span>
                          <div className="flex flex-wrap gap-1.5">
                            {cand.met.map((s) => (
                              <span
                                key={s.skillCode}
                                className="px-2 py-0.5 bg-emerald-50 text-emerald-800 border border-emerald-200 rounded text-[11px] font-medium"
                              >
                                {s.skill}: {s.candidateScore}/{s.minScore}
                              </span>
                            ))}
                          </div>
                        </div>
                      )}

                      {cand.missing && cand.missing.length > 0 && (
                        <div>
                          <span className="text-[11px] font-semibold text-rose-600 flex items-center gap-1 mb-1">
                            <XCircle className="h-3 w-3" /> Kỹ năng chưa đạt / thiếu:
                          </span>
                          <div className="flex flex-wrap gap-1.5">
                            {cand.missing.map((s) => (
                              <span
                                key={s.skillCode}
                                className="px-2 py-0.5 bg-rose-50 text-rose-800 border border-rose-200 rounded text-[11px] font-medium"
                              >
                                {s.skill}: {s.candidateScore || 0}/{s.minScore}
                              </span>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>

                    {/* Nút thao tác */}
                    <div className="pt-2 border-t border-border flex items-center justify-between gap-2">
                      {cand.invitationStatus ? (
                        <span className="text-[11px] text-muted">
                          Lời mời: <strong>{cand.invitationStatus}</strong>
                        </span>
                      ) : (
                        <span />
                      )}
                      <div className="flex items-center gap-2">
                        <Button
                          size="sm"
                          variant="outline"
                          onClick={() =>
                            setPreviewInternship({
                              userId: cand.userId,
                              fullName: cand.fullName,
                            })
                          }
                        >
                          Thực tập IOC
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() =>
                            navigate(`/hr/candidates/${cand.userId}?jobId=${effectiveJobId}`, {
                              state: {
                                candidate: cand,
                                jobTitle: jobsList.find((j) => j.id === effectiveJobId)?.title,
                              },
                            })
                          }
                        >
                          {appStatusMeta ? "Xem hồ sơ" : "Chi tiết & Mời ứng tuyển"}
                        </Button>
                      </div>
                    </div>
                  </CardContent>
                </Card>
              );
            })}
          </div>
        )}
      </div>

      {/* Phân trang Pagination */}
      {totalPages > 1 && (
        <div className="flex items-center justify-between border-t border-border pt-4">
          <span className="text-xs text-muted">
            Trang <strong className="text-foreground">{page + 1}</strong> trên{" "}
            <strong className="text-foreground">{totalPages}</strong> ({totalElements} ứng viên)
          </span>

          <div className="flex items-center gap-2">
            <Button
              variant="secondary"
              size="sm"
              disabled={page <= 0 || isFetchingCandidates}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              leftIcon={<ChevronLeft className="h-4 w-4" />}
            >
              Trang trước
            </Button>
            <Button
              variant="secondary"
              size="sm"
              disabled={page >= totalPages - 1 || isFetchingCandidates}
              onClick={() => setPage((p) => p + 1)}
              rightIcon={<ChevronRight className="h-4 w-4" />}
            >
              Trang sau
            </Button>
          </div>
        </div>
      )}

      <Modal
        isOpen={previewInternship !== null}
        onClose={() => setPreviewInternship(null)}
        title="Thông tin thực tập IOC"
        description={previewInternship ? `Ứng viên: ${previewInternship.fullName}` : undefined}
        size="lg"
      >
        {previewInternship && (
          <InternshipBlock
            userId={previewInternship.userId}
            internName={previewInternship.fullName}
            readOnly
          />
        )}
      </Modal>
    </div>
  );
}

export default HrCandidatesPage;
