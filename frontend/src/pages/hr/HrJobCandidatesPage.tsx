import { useMemo, useState } from "react";
import { useParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertCircle,
  Heart,
  HeartOff,
  Mail,
  RefreshCw,
  Search,
  Users,
  ChevronLeft,
  ChevronRight,
  Clock,
  Lock,
} from "lucide-react";
import { toast } from "sonner";
import { hrJobsApi } from "../../api/endpoints/hrJobs.api";
import {
  jobCandidatesApi,
  getVisibleApplicationStatusMeta,
  type JobCandidateItem,
  type ShortlistItem,
} from "../../api/endpoints/jobCandidates.api";
import { jobCandidateKeys } from "../../api/queryKeys";
import { useDebounce } from "../../hooks/useDebounce";
import { SignedFileImage } from "../../components/common/SignedFileImage";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import { InternshipBlock } from "../../features/profile/components/InternshipBlock";
import { extractJobErrorMessage, shouldToastInCatch } from "../../utils/jobSafety";
import { useSmartBack } from "../../hooks/useSmartBack";

export function HrJobCandidatesPage() {
  const { id } = useParams<{ id: string }>();
  const handleBack = useSmartBack("/hr/jobs/overview");
  const queryClient = useQueryClient();
  const [minScore, setMinScore] = useState(0);
  const [previewInternship, setPreviewInternship] = useState<{
    userId: string;
    fullName: string;
  } | null>(null);
  const [skillInput, setSkillInput] = useState("");
  const [keywordInput, setKeywordInput] = useState("");
  const [sortBy, setSortBy] = useState<"score_desc" | "score_asc" | "name_asc">("score_desc");
  const [pageSize, setPageSize] = useState(20);
  const [tab, setTab] = useState<"candidates" | "shortlist">("candidates");
  const [inviteCandidate, setInviteCandidate] = useState<{ userId: string; name: string } | null>(null);
  const [message, setMessage] = useState("");
  const [responseTimeMs, setResponseTimeMs] = useState<number | null>(null);

  // NT-16: Debounce 300ms cho ô tìm kiếm để không gửi request theo từng phím gõ
  const debouncedSkills = useDebounce(skillInput, 300);
  const debouncedKeyword = useDebounce(keywordInput, 300);

  const filterKey = `${minScore}|${debouncedSkills.trim()}|${debouncedKeyword.trim()}|${pageSize}`;
  const [pageState, setPageState] = useState<{ page: number; filterKey: string }>({
    page: 0,
    filterKey,
  });
  const page = pageState.filterKey === filterKey ? pageState.page : 0;
  const setPage = (nextPage: number) => setPageState({ page: nextPage, filterKey });

  const jobQuery = useQuery({
    queryKey: ["hr", "jobs", "detail", id],
    queryFn: async () => (await hrJobsApi.getJob(id!)).data,
    enabled: Boolean(id),
  });

  const searchParams = useMemo(
    () => ({
      minScore: minScore > 0 ? minScore : undefined,
      skills: debouncedSkills.trim() || undefined,
      keyword: debouncedKeyword.trim() || undefined,
      page,
      size: pageSize,
    }),
    [minScore, debouncedSkills, debouncedKeyword, page, pageSize]
  );

  // NT-16: Truyền AbortSignal từ React Query để hủy request cũ khi người dùng gõ tiếp
  const candidatesQuery = useQuery({
    queryKey: jobCandidateKeys.search(id!, searchParams),
    queryFn: async ({ signal }) => {
      const t0 = performance.now();
      const res = await jobCandidatesApi.searchCandidates(id!, searchParams, signal);
      setResponseTimeMs(Math.round(performance.now() - t0));
      return res.data;
    },
    enabled: Boolean(id) && tab === "candidates",
  });

  const shortlistQuery = useQuery({
    queryKey: jobCandidateKeys.shortlist(id!),
    queryFn: async () => (await jobCandidatesApi.getShortlist(id!)).data,
    enabled: Boolean(id) && tab === "shortlist",
  });

  const invalidateCandidateData = () => {
    queryClient.invalidateQueries({ queryKey: jobCandidateKeys.search(id!, undefined) });
    queryClient.invalidateQueries({ queryKey: jobCandidateKeys.shortlist(id!) });
    queryClient.invalidateQueries({ queryKey: jobCandidateKeys.invitations(id!) });
  };

  const shortlistMutation = useMutation({
    mutationFn: ({ userId, shortlisted }: { userId: string; shortlisted: boolean }) =>
      shortlisted
        ? jobCandidatesApi.removeShortlist(id!, userId)
        : jobCandidatesApi.addShortlist(id!, userId),
    onMutate: async ({ userId, shortlisted }) => {
      await queryClient.cancelQueries({ queryKey: jobCandidateKeys.search(id!, undefined) });
      const keyPrefix = jobCandidateKeys.search(id!, undefined);
      const previous = queryClient.getQueriesData({ queryKey: keyPrefix });
      queryClient.setQueriesData(
        { queryKey: keyPrefix },
        (old: { items: JobCandidateItem[]; pagination: unknown } | undefined) =>
          old
            ? {
                ...old,
                items: old.items.map((item) =>
                  item.userId === userId ? { ...item, shortlisted: !shortlisted } : item
                ),
              }
            : old
      );
      return { previous };
    },
    onError: (error, _vars, context) => {
      context?.previous.forEach(([key, data]) => queryClient.setQueryData(key, data));
      if (shouldToastInCatch(error)) {
        toast.error(extractJobErrorMessage(error, "Không thể cập nhật danh sách quan tâm"));
      }
    },
    onSuccess: () => {
      toast.success("Đã cập nhật danh sách quan tâm");
      invalidateCandidateData();
    },
  });

  const removeShortlistMutation = useMutation({
    mutationFn: (userId: string) => jobCandidatesApi.removeShortlist(id!, userId),
    onSuccess: () => {
      toast.success("Đã bỏ ứng viên khỏi danh sách quan tâm");
      invalidateCandidateData();
    },
    onError: (error: unknown) => {
      if (shouldToastInCatch(error)) {
        toast.error(extractJobErrorMessage(error, "Không thể bỏ ứng viên khỏi danh sách quan tâm"));
      }
    },
  });

  const inviteMutation = useMutation({
    mutationFn: ({ userId, message }: { userId: string; message: string }) =>
      jobCandidatesApi.inviteCandidate(id!, userId, message),
    onSuccess: () => {
      toast.success("Đã mời ứng viên ứng tuyển");
      setInviteCandidate(null);
      setMessage("");
      invalidateCandidateData();
    },
    onError: (error: unknown) => {
      if (shouldToastInCatch(error)) {
        const status =
          typeof error === "object" && error !== null && "response" in error
            ? (error as { response?: { status?: number } }).response?.status
            : undefined;
        toast.error(
          extractJobErrorMessage(
            error,
            status === 409 ? "Bạn đã mời ứng viên này" : "Không thể gửi lời mời ứng tuyển"
          )
        );
      }
    },
  });

  const clearFilters = () => {
    setMinScore(0);
    setSkillInput("");
    setKeywordInput("");
    setPage(0);
  };

  const candidates = useMemo(() => {
    const raw = candidatesQuery.data?.items ?? [];
    const list = [...raw];
    list.sort((a, b) => {
      if (sortBy === "score_asc") return (a.score ?? 0) - (b.score ?? 0);
      if (sortBy === "name_asc") return (a.fullName || "").localeCompare(b.fullName || "", "vi");
      return (b.score ?? 0) - (a.score ?? 0);
    });
    return list;
  }, [candidatesQuery.data?.items, sortBy]);
  const isJobClosed = jobQuery.data?.status === "CLOSED";
  const isJobStopped = isJobClosed || jobQuery.data?.status === "EXPIRED";
  const pagination = candidatesQuery.data?.pagination;
  const totalElements = pagination?.totalElements ?? 0;
  const totalPages = pagination?.totalPages ?? (totalElements > 0 ? Math.ceil(totalElements / pageSize) : 0);

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div className="flex flex-col gap-3 border-b border-border pb-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <button
            type="button"
            className="mb-2 text-xs font-medium text-primary cursor-pointer"
            onClick={handleBack}
          >
            ← Quay lại
          </button>
          <h1 className="text-2xl font-bold text-foreground">Tìm ứng viên theo JD</h1>
          <p className="mt-1 text-sm text-muted">
            {jobQuery.data?.title ?? "Đang tải tên tin tuyển dụng..."}
          </p>
        </div>

        {responseTimeMs !== null && tab === "candidates" && (
          <div className="flex items-center gap-2 self-start rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-1.5 text-xs font-semibold text-emerald-800 sm:self-auto">
            <Clock className="h-4 w-4 text-emerald-600" />
            <span>Thời gian tìm: {responseTimeMs}ms</span>
          </div>
        )}
      </div>

      {isJobStopped && (
        <div className="flex items-center gap-2.5 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-2.5 text-xs text-amber-800 dark:text-amber-200">
          <Lock className="h-4 w-4 shrink-0 text-amber-600 dark:text-amber-400" />
          <span>
            {isJobClosed
              ? "Tin tuyển dụng đã đóng — bạn chỉ có thể xem thông tin ứng viên, lọc/tìm kiếm và xem Thực tập IOC."
              : "Tin tuyển dụng đã hết hạn nhận hồ sơ — không thể lưu thêm danh sách quan tâm hoặc gửi lời mời ứng tuyển mới."}
          </span>
        </div>
      )}

      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border">
        <div className="flex gap-2">
        <button
          type="button"
          onClick={() => setTab("candidates")}
          className={
            tab === "candidates"
              ? "border-b-2 border-primary px-4 py-2 text-sm font-semibold text-primary cursor-pointer"
              : "px-4 py-2 text-sm font-medium text-muted cursor-pointer"
          }
        >
          <Users className="mr-2 inline h-4 w-4" />
          Ứng viên phù hợp
        </button>
        <button
          type="button"
          onClick={() => setTab("shortlist")}
          className={
            tab === "shortlist"
              ? "border-b-2 border-primary px-4 py-2 text-sm font-semibold text-primary cursor-pointer"
              : "px-4 py-2 text-sm font-medium text-muted cursor-pointer"
          }
        >
          <Heart className="mr-2 inline h-4 w-4" />
          Danh sách quan tâm
        </button>
        </div>
        {tab === "candidates" && (
          <div className="flex items-center gap-2 pb-1.5">
            <label htmlFor="hr-job-cand-sort" className="text-xs font-medium text-muted">
              Sắp xếp:
            </label>
            <select
              id="hr-job-cand-sort"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="score_desc">Độ phù hợp cao nhất</option>
              <option value="score_asc">Độ phù hợp thấp nhất</option>
              <option value="name_asc">Tên ứng viên A → Z</option>
            </select>
          </div>
        )}
      </div>

      {tab === "candidates" ? (
        <>
          <Card>
            <CardContent className="grid gap-4 py-5 md:grid-cols-[170px_1fr_1fr_110px_auto]">
              <div>
                <label className="mb-2 block text-xs font-semibold text-foreground">
                  Điểm tối thiểu: {minScore}
                </label>
                <input
                  type="range"
                  min={0}
                  max={100}
                  value={minScore}
                  onChange={(event) => {
                    setMinScore(Number(event.target.value));
                    setPage(0);
                  }}
                  className="w-full"
                />
                <input
                  type="number"
                  min={0}
                  max={100}
                  value={minScore}
                  onChange={(event) => {
                    setMinScore(Math.max(0, Math.min(100, Number(event.target.value) || 0)));
                    setPage(0);
                  }}
                  className="mt-2 w-full rounded-lg border border-border px-3 py-2 text-sm"
                />
              </div>

              <div>
                <label className="mb-2 block text-xs font-semibold text-foreground">
                  Tìm theo tên / kỹ năng
                </label>
                <div className="relative">
                  <Search className="absolute left-3 top-2.5 h-4 w-4 text-muted" />
                  <input
                    value={keywordInput}
                    onChange={(event) => {
                      setKeywordInput(event.target.value);
                      setPage(0);
                    }}
                    placeholder="Gõ tên ứng viên, Java, React..."
                    className="w-full rounded-lg border border-border py-2 pl-9 pr-3 text-sm"
                  />
                </div>
              </div>

              <div>
                <label className="mb-2 block text-xs font-semibold text-foreground">Mã kỹ năng</label>
                <div className="relative">
                  <Search className="absolute left-3 top-2.5 h-4 w-4 text-muted" />
                  <input
                    value={skillInput}
                    onChange={(event) => {
                      setSkillInput(event.target.value);
                      setPage(0);
                    }}
                    placeholder="Ví dụ: JAVA,SQL"
                    className="w-full rounded-lg border border-border py-2 pl-9 pr-3 text-sm"
                  />
                </div>
              </div>

              <div>
                <label className="mb-2 block text-xs font-semibold text-foreground">Hiển thị</label>
                <select
                  value={pageSize}
                  onChange={(event) => {
                    setPageSize(Number(event.target.value));
                    setPage(0);
                  }}
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm"
                >
                  <option value={10}>10 / trang</option>
                  <option value={20}>20 / trang</option>
                  <option value={50}>50 / trang</option>
                </select>
              </div>

              <div className="flex items-end">
                <Button variant="outline" onClick={clearFilters}>
                  Xóa lọc
                </Button>
              </div>
            </CardContent>
          </Card>

          {jobQuery.isError ? (
            <Card>
              <CardContent className="py-10 text-center text-sm text-muted">
                Không thể tải thông tin JD.
              </CardContent>
            </Card>
          ) : candidatesQuery.isLoading || candidatesQuery.isFetching ? (
            <div className="grid gap-4 lg:grid-cols-2">
              {Array.from({ length: 6 }).map((_, index) => (
                <Card key={index}>
                  <CardContent className="space-y-4 p-5">
                    <div className="flex items-start gap-4">
                      <Skeleton className="h-14 w-14 rounded-full" />
                      <div className="flex-1 space-y-2">
                        <Skeleton className="h-4 w-1/2" />
                        <Skeleton className="h-3 w-3/4" />
                      </div>
                      <Skeleton className="h-12 w-16 rounded-xl" />
                    </div>
                    <div className="flex gap-2">
                      <Skeleton className="h-6 w-20 rounded-full" />
                      <Skeleton className="h-6 w-24 rounded-full" />
                      <Skeleton className="h-6 w-16 rounded-full" />
                    </div>
                    <div className="flex justify-end gap-2">
                      <Skeleton className="h-8 w-24 rounded-lg" />
                      <Skeleton className="h-8 w-28 rounded-lg" />
                    </div>
                  </CardContent>
                </Card>
              ))}
            </div>
          ) : candidatesQuery.isError ? (
            <div className="flex items-center justify-between rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-danger">
              <div className="flex items-center gap-2">
                <AlertCircle className="h-5 w-5" />
                Không thể tải danh sách ứng viên.
              </div>
              <Button
                size="sm"
                variant="outline"
                leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
                onClick={() => candidatesQuery.refetch()}
              >
                Thử lại
              </Button>
            </div>
          ) : candidates.length === 0 ? (
            <Card>
              <CardContent className="py-16 text-center">
                <Users className="mx-auto h-10 w-10 text-muted" />
                <h3 className="mt-3 font-semibold">Không tìm thấy ứng viên phù hợp</h3>
                <p className="mt-1 text-sm text-muted">
                  Hãy thay đổi điểm tối thiểu, từ khóa hoặc mã kỹ năng.
                </p>
              </CardContent>
            </Card>
          ) : (
            <div className="grid gap-4 lg:grid-cols-2">
              {candidates.map((candidate) => (
                <CandidateCard
                  key={candidate.userId}
                  candidate={candidate}
                  isJobStopped={isJobStopped}
                  onShortlist={() =>
                    shortlistMutation.mutate({
                      userId: candidate.userId,
                      shortlisted: candidate.shortlisted,
                    })
                  }
                  onInvite={() => {
                    setInviteCandidate({ userId: candidate.userId, name: candidate.fullName });
                    setMessage("");
                  }}
                  onViewInternship={() =>
                    setPreviewInternship({
                      userId: candidate.userId,
                      fullName: candidate.fullName,
                    })
                  }
                />
              ))}
            </div>
          )}

          {pagination && totalElements > 0 && (
            <div className="flex items-center justify-between text-xs text-muted">
              <span>Tổng số {totalElements} ứng viên</span>
              {totalPages > 1 && (
                <div className="flex items-center gap-2">
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={page === 0 || candidatesQuery.isFetching}
                    leftIcon={<ChevronLeft className="h-4 w-4" />}
                    onClick={() => setPage(page - 1)}
                  >
                    Trước
                  </Button>
                  <span>
                    Trang {page + 1} / {totalPages}
                  </span>
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={page >= totalPages - 1 || candidatesQuery.isFetching}
                    rightIcon={<ChevronRight className="h-4 w-4" />}
                    onClick={() => setPage(page + 1)}
                  >
                    Sau
                  </Button>
                </div>
              )}
            </div>
          )}
        </>
      ) : (
        <>
          {shortlistQuery.isLoading ? (
            <div className="grid gap-4 lg:grid-cols-2">
              {Array.from({ length: 4 }).map((_, index) => (
                <Card key={index}>
                  <CardContent className="flex items-center gap-4 p-5">
                    <Skeleton className="h-12 w-12 rounded-full" />
                    <div className="flex-1 space-y-2">
                      <Skeleton className="h-4 w-1/2" />
                      <Skeleton className="h-3 w-1/3" />
                    </div>
                  </CardContent>
                </Card>
              ))}
            </div>
          ) : shortlistQuery.isError ? (
            <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-danger">
              Không thể tải danh sách quan tâm.
            </div>
          ) : (shortlistQuery.data?.length ?? 0) === 0 ? (
            <Card>
              <CardContent className="py-16 text-center">
                <Heart className="mx-auto h-10 w-10 text-muted" />
                <h3 className="mt-3 font-semibold">Chưa có ứng viên quan tâm</h3>
              </CardContent>
            </Card>
          ) : (
            <div className="grid gap-4 lg:grid-cols-2">
              {shortlistQuery.data?.map((item: ShortlistItem) => (
                <ShortlistCard
                  key={item.userId}
                  item={item}
                  isJobStopped={isJobStopped}
                  onRemove={() => removeShortlistMutation.mutate(item.userId)}
                  onInvite={() => {
                    setInviteCandidate({ userId: item.userId, name: item.fullName });
                    setMessage("");
                  }}
                  onViewInternship={() =>
                    setPreviewInternship({
                      userId: item.userId,
                      fullName: item.fullName,
                    })
                  }
                />
              ))}
            </div>
          )}
        </>
      )}

      <Modal
        isOpen={inviteCandidate !== null}
        onClose={() => setInviteCandidate(null)}
        title="Mời ứng tuyển"
        description={inviteCandidate ? `Gửi lời mời đến ${inviteCandidate.name}` : undefined}
        size="md"
        footer={
          <div className="flex justify-end gap-2">
            <Button variant="outline" size="sm" onClick={() => setInviteCandidate(null)}>
              Hủy
            </Button>
            <Button
              size="sm"
              isLoading={inviteMutation.isPending}
              onClick={() =>
                inviteCandidate && inviteMutation.mutate({ userId: inviteCandidate.userId, message })
              }
            >
              Gửi lời mời
            </Button>
          </div>
        }
      >
        <textarea
          value={message}
          onChange={(event) => setMessage(event.target.value.slice(0, 500))}
          rows={5}
          maxLength={500}
          placeholder="Nhập lời nhắn cho ứng viên..."
          className="w-full rounded-lg border border-border px-3 py-2 text-sm"
        />
        <p className="mt-1 text-right text-xs text-muted">{message.length}/500</p>
      </Modal>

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

function scoreStyle(score: number) {
  if (score >= 70) return "text-emerald-700 bg-emerald-50 border-emerald-200";
  if (score >= 50) return "text-amber-700 bg-amber-50 border-amber-200";
  return "text-rose-700 bg-rose-50 border-rose-200";
}

function CandidateCard({
  candidate,
  isJobStopped = false,
  onShortlist,
  onInvite,
  onViewInternship,
}: {
  candidate: JobCandidateItem;
  isJobStopped?: boolean;
  onShortlist: () => void;
  onInvite: () => void;
  onViewInternship: () => void;
}) {
  const initials =
    candidate.fullName
      ?.trim()
      .split(/\s+/)
      .map((part) => part[0])
      .slice(-2)
      .join("")
      .toUpperCase() || "UV";
  const appStatusMeta = getVisibleApplicationStatusMeta(candidate.applicationStatus);

  return (
    <Card>
      <CardContent className="space-y-4 p-5">
        <div className="flex items-start gap-4">
          <div className="flex h-14 w-14 shrink-0 items-center justify-center overflow-hidden rounded-full bg-primary-light text-lg font-bold text-primary">
            <SignedFileImage
              rawSrc={candidate.avatarUrl}
              alt=""
              className="h-full w-full object-cover"
              fallback={initials}
            />
          </div>
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <h3 className="truncate font-semibold text-foreground">{candidate.fullName}</h3>
              {appStatusMeta && (
                <span
                  className={`inline-flex items-center rounded-full border px-2 py-0.5 text-[11px] font-semibold ${appStatusMeta.className}`}
                >
                  {appStatusMeta.label}
                </span>
              )}
            </div>
            <p className="mt-1 text-xs text-muted">
              {candidate.title || candidate.program || "Ứng viên"}
            </p>
            {candidate.belowMinimum && (
              <span className="mt-2 inline-block rounded-md border border-rose-200 bg-rose-50 px-2 py-1 text-[11px] font-semibold text-rose-700">
                Dưới mức tối thiểu
              </span>
            )}
          </div>
          <div className={`rounded-xl border px-3 py-2 text-center ${scoreStyle(candidate.score)}`}>
            <div className="text-xl font-bold">{candidate.score.toFixed(1)}</div>
            <div className="text-[10px]">Điểm khớp</div>
          </div>
        </div>
        <div>
          <p className="mb-2 text-xs font-semibold text-emerald-700">
            Kỹ năng đạt ({candidate.met.length})
          </p>
          <div className="flex flex-wrap gap-1.5">
            {candidate.met.map((item) => (
              <span
                key={item.skillCode}
                className="rounded-full border border-emerald-200 bg-emerald-50 px-2 py-1 text-[11px] text-emerald-800"
              >
                {item.skill || item.skillCode}
              </span>
            ))}
            {candidate.met.length === 0 && (
              <span className="text-xs text-muted">Không có kỹ năng đạt</span>
            )}
          </div>
        </div>
        <div>
          <p className="mb-2 text-xs font-semibold text-rose-700">
            Kỹ năng thiếu ({candidate.missing.length})
          </p>
          <div className="flex flex-wrap gap-1.5">
            {candidate.missing.map((item) => (
              <span
                key={item.skillCode}
                className="rounded-full border border-rose-200 bg-rose-50 px-2 py-1 text-[11px] text-rose-800"
              >
                {item.skill || item.skillCode}
              </span>
            ))}
            {candidate.missing.length === 0 && (
              <span className="text-xs text-muted">Không có kỹ năng thiếu</span>
            )}
          </div>
        </div>
        {candidate.invitationStatus && (
          <p className="text-xs text-muted">
            Trạng thái lời mời:{" "}
            <strong>
              {candidate.invitationStatus === "PENDING"
                ? "Chờ phản hồi"
                : candidate.invitationStatus === "APPLIED"
                ? "Đã ứng tuyển"
                : "Đã từ chối"}
            </strong>
          </p>
        )}
        <div className="flex flex-wrap justify-end gap-2">
          <Button size="sm" variant="outline" onClick={onViewInternship}>
            Thực tập IOC
          </Button>
          {!isJobStopped && (
            <>
              <Button
                size="sm"
                variant={candidate.shortlisted ? "outline" : "secondary"}
                leftIcon={
                  candidate.shortlisted ? (
                    <HeartOff className="h-3.5 w-3.5" />
                  ) : (
                    <Heart className="h-3.5 w-3.5" />
                  )
                }
                onClick={onShortlist}
              >
                {candidate.shortlisted ? "Bỏ quan tâm" : "Quan tâm"}
              </Button>
              <Button
                size="sm"
                disabled={Boolean(candidate.invitationStatus) || Boolean(appStatusMeta)}
                leftIcon={<Mail className="h-3.5 w-3.5" />}
                onClick={onInvite}
              >
                {appStatusMeta
                  ? appStatusMeta.label
                  : candidate.invitationStatus
                  ? "Đã mời"
                  : "Mời ứng tuyển"}
              </Button>
            </>
          )}
        </div>
      </CardContent>
    </Card>
  );
}

function ShortlistCard({
  item,
  isJobStopped = false,
  onRemove,
  onInvite,
  onViewInternship,
}: {
  item: ShortlistItem;
  isJobStopped?: boolean;
  onRemove: () => void;
  onInvite: () => void;
  onViewInternship: () => void;
}) {
  const initials =
    item.fullName
      ?.trim()
      .split(/\s+/)
      .map((part) => part[0])
      .slice(-2)
      .join("")
      .toUpperCase() || "UV";

  return (
    <Card>
      <CardContent className="flex items-center gap-4 p-5">
        <div className="flex h-12 w-12 items-center justify-center overflow-hidden rounded-full bg-primary-light font-bold text-primary">
          <SignedFileImage
            rawSrc={item.avatarUrl}
            alt=""
            className="h-full w-full object-cover"
            fallback={initials}
          />
        </div>
        <div className="min-w-0 flex-1">
          <h3 className="truncate font-semibold">{item.fullName}</h3>
          <p className="text-xs text-muted">{item.title || item.program || "Ứng viên"}</p>
        </div>
        <div className={`rounded-lg border px-3 py-2 text-sm font-bold ${scoreStyle(item.score)}`}>
          {item.score.toFixed(1)}
        </div>
        <div className="flex flex-wrap gap-2">
          <Button size="sm" variant="outline" onClick={onViewInternship}>
            Thực tập IOC
          </Button>
          {!isJobStopped && (
            <>
              <Button
                size="sm"
                variant="outline"
                leftIcon={<HeartOff className="h-3.5 w-3.5" />}
                onClick={onRemove}
              >
                Bỏ quan tâm
              </Button>
              <Button size="sm" leftIcon={<Mail className="h-3.5 w-3.5" />} onClick={onInvite}>
                Mời ứng tuyển
              </Button>
            </>
          )}
        </div>
      </CardContent>
    </Card>
  );
}
