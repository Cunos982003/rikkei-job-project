import { useMemo, useState, useEffect } from "react";
import { Link, useNavigate, useSearchParams, useLocation } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowRight,
  Briefcase,
  Clock,
  FileText,
  Mail,
  Search,
  Send,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import {
  interviewsApi,
  type CompanyInterviewItem,
} from "@/api/endpoints/interviews.api";
import { companiesApi } from "@/api/endpoints/companies.api";
import { hrJobsApi, type JobListItem } from "@/api/endpoints/hrJobs.api";
import {
  recruitmentApi,
  type RecruitmentStaffSummary,
  type RecruitmentStatus,
} from "@/api/endpoints/recruitment.api";
import { InterviewCalendarSection } from "@/features/hr-interviews/InterviewCalendarSection";
import { InterviewDetailModal } from "@/features/hr-interviews/InterviewDetailModal";
import { QuickScheduleModal } from "@/features/hr-interviews/QuickScheduleModal";
import {
  addDays,
  getMonday,
  toDayKey,
} from "@/features/hr-interviews/interviewCalendarUtils";
import { MEET_ROOM_RETURN_MESSAGE } from "@/features/interview-room/meetLinkUtils";

const APP_STATUS_META: Record<
  RecruitmentStatus,
  { label: string; variant: "default" | "primary" | "warning" | "danger" | "verified" }
> = {
  SUBMITTED: { label: "Mới nộp", variant: "default" },
  SCREENING: { label: "Sàng lọc", variant: "warning" },
  INTERVIEW: { label: "Đang phỏng vấn", variant: "primary" },
  OFFER: { label: "Đã gửi Offer", variant: "verified" },
  HIRED: { label: "Đã tuyển", variant: "verified" },
  REJECTED: { label: "Từ chối", variant: "danger" },
  WITHDRAWN: { label: "Đã rút đơn", variant: "danger" },
};

const FILTER_TABS: { value: RecruitmentStatus | "ALL"; label: string }[] = [
  { value: "ALL", label: "Tất cả trạng thái" },
  { value: "INTERVIEW", label: "Đang phỏng vấn (INTERVIEW)" },
  { value: "OFFER", label: "Đã gửi Offer (OFFER)" },
  { value: "HIRED", label: "Đã tuyển (HIRED)" },
  { value: "SCREENING", label: "Sàng lọc (SCREENING)" },
  { value: "REJECTED", label: "Từ chối (REJECTED)" },
];

export function HrInterviewSchedulePage() {
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();

  useEffect(() => {
    const handleMeetReturn = (event: MessageEvent) => {
      if (event.origin !== window.location.origin) return;
      if (event.data?.type === MEET_ROOM_RETURN_MESSAGE) {
        void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
        void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
        void queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
        void queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
      }
    };
    window.addEventListener("message", handleMeetReturn);
    return () => window.removeEventListener("message", handleMeetReturn);
  }, [queryClient]);

  const [weekStart, setWeekStart] = useState<Date>(() => getMonday(new Date()));
  const [appSearch, setAppSearch] = useState("");
  const [appSort, setAppSort] = useState<"newest" | "oldest" | "email_asc">("newest");
  const [detailItem, setDetailItem] = useState<CompanyInterviewItem | null>(null);
  const [quickAddState, setQuickAddState] = useState<{
    isOpen: boolean;
    targetDate: Date | null;
  }>({ isOpen: false, targetDate: null });

  const rawStatus = searchParams.get("status");
  const rawPage = searchParams.get("page");

  // Restore filter state from sessionStorage on initial load if not in URL
  useEffect(() => {
    const savedStatus = sessionStorage.getItem("hr_interview_status");
    const savedPage = sessionStorage.getItem("hr_interview_page");
    if (!rawStatus && savedStatus && FILTER_TABS.some((t) => t.value === savedStatus)) {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          next.set("status", savedStatus);
          if (savedPage && savedPage !== "0") next.set("page", savedPage);
          return next;
        },
        { replace: true }
      );
    }
  }, [rawStatus, setSearchParams]);

  // Save current filter state to sessionStorage
  useEffect(() => {
    if (rawStatus) {
      sessionStorage.setItem("hr_interview_status", rawStatus);
    } else {
      sessionStorage.removeItem("hr_interview_status");
    }
  }, [rawStatus]);

  useEffect(() => {
    if (rawPage) {
      sessionStorage.setItem("hr_interview_page", rawPage);
    } else {
      sessionStorage.removeItem("hr_interview_page");
    }
  }, [rawPage]);

  const statusFilter: RecruitmentStatus | "ALL" =
    rawStatus && FILTER_TABS.some((t) => t.value === rawStatus)
      ? (rawStatus as RecruitmentStatus)
      : "ALL";

  const appPage = rawPage && !isNaN(Number(rawPage)) ? Math.max(0, parseInt(rawPage, 10)) : 0;

  const setStatusFilter = (newStatus: RecruitmentStatus | "ALL") => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        if (newStatus === "ALL") {
          next.delete("status");
        } else {
          next.set("status", newStatus);
        }
        next.delete("page");
        return next;
      },
      { replace: true }
    );
  };

  const setAppPage = (newPage: number | ((prevPage: number) => number)) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        const resolvedPage = typeof newPage === "function" ? newPage(appPage) : newPage;
        if (resolvedPage === 0) {
          next.delete("page");
        } else {
          next.set("page", String(resolvedPage));
        }
        return next;
      },
      { replace: true }
    );
  };

  const weekEnd = useMemo(() => {
    const end = addDays(weekStart, 6);
    end.setHours(23, 59, 59, 999);
    return end;
  }, [weekStart]);

  const weekDays = useMemo(
    () => Array.from({ length: 7 }, (_, i) => addDays(weekStart, i)),
    [weekStart]
  );

  // 1. Lịch phỏng vấn theo tuần (UT-06)
  const {
    data: scheduleRes,
    isLoading: scheduleLoading,
    isError: scheduleError,
    refetch: refetchSchedules,
    isFetching: scheduleFetching,
  } = useQuery({
    queryKey: ["companyInterviews", weekStart.toISOString(), weekEnd.toISOString()],
    queryFn: () =>
      interviewsApi.listCompanyInterviews(weekStart.toISOString(), weekEnd.toISOString()),
    staleTime: 10_000,
    refetchOnMount: true,
    refetchInterval: (query) =>
      (query.state.data?.data ?? []).some((item) => item.recordingStatus === "PROCESSING")
        ? 3000
        : false,
    refetchIntervalInBackground: false,
  });

  // 2. Thông tin công ty & danh sách JD của công ty để hiển thị tên công ty / vị trí trên thẻ lịch
  const { data: companyRes } = useQuery({
    queryKey: ["hrCompanyProfile"],
    queryFn: () => companiesApi.getMyCompany(),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  const { data: myJobsRes } = useQuery({
    queryKey: ["hrCompanyJobsLookup"],
    queryFn: () => hrJobsApi.getMyJobs({ page: 0, size: 200 }),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  // 3. Danh sách chi tiết các đơn ứng tuyển & Offer của doanh nghiệp
  const {
    data: appsRes,
    isLoading: appsLoading,
    isError: appsError,
    refetch: refetchApps,
    isFetching: appsFetching,
  } = useQuery({
    queryKey: ["hrApplications", statusFilter, appPage],
    queryFn: () =>
      recruitmentApi.listForHr({
        status: statusFilter === "ALL" ? undefined : statusFilter,
        page: appPage,
      }),
  });

  const schedules: CompanyInterviewItem[] = useMemo(
    () => scheduleRes?.data ?? [],
    [scheduleRes?.data]
  );

  const jobsById = useMemo(() => {
    const map = new Map<string, JobListItem>();
    for (const job of myJobsRes?.data?.items ?? []) {
      map.set(job.id, job);
    }
    return map;
  }, [myJobsRes?.data?.items]);

  const companyName = companyRes?.data?.name;
  const appsPageData = appsRes?.data;
  const rawApplications: RecruitmentStaffSummary[] = useMemo(
    () => appsPageData?.content ?? [],
    [appsPageData?.content]
  );
  const applications: RecruitmentStaffSummary[] = useMemo(() => {
    const q = appSearch.trim().toLowerCase();
    const list = q
      ? rawApplications.filter((a) => {
          const jobTitle = jobsById.get(a.jobId)?.title ?? "";
          return (
            (a.candidateEmail || "").toLowerCase().includes(q) ||
            a.id.toLowerCase().includes(q) ||
            jobTitle.toLowerCase().includes(q)
          );
        })
      : [...rawApplications];
    list.sort((a, b) => {
      if (appSort === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (appSort === "email_asc") {
        return (a.candidateEmail || "").localeCompare(b.candidateEmail || "", "vi");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [rawApplications, appSearch, appSort, jobsById]);
  const totalApplications = appsPageData?.totalElements ?? 0;
  const totalPages = appsPageData?.totalPages ?? 0;

  const schedulesByDay = useMemo(() => {
    const map: Record<string, CompanyInterviewItem[]> = {};
    for (const day of weekDays) {
      map[toDayKey(day)] = [];
    }
    for (const item of schedules) {
      const key = toDayKey(new Date(item.startAt));
      if (!map[key]) map[key] = [];
      map[key].push(item);
    }
    return map;
  }, [schedules, weekDays]);

  const [todayKey] = useState(() => toDayKey(new Date()));

  const handleRefreshAll = () => {
    void refetchSchedules();
    void refetchApps();
  };

  const openApplicationDetail = (recruitmentId: string) => {
    setDetailItem(null);
    navigate(`/hr/applications/${recruitmentId}`, {
      state: { from: location.pathname + location.search },
    });
  };

  return (
    <div className="space-y-6 pb-12">
      <div className="border-b border-border pb-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-foreground">
            Lịch phỏng vấn doanh nghiệp
          </h1>
          <p className="mt-1 text-sm text-muted">
            Theo dõi các buổi phỏng vấn của doanh nghiệp, đề xuất khung giờ, tạo phòng Rikkei Meet và quản lý đơn ứng tuyển.
          </p>
        </div>

        <Link
          to="/hr/interview-invitations"
          className="inline-flex items-center gap-1.5 self-start sm:self-auto px-3.5 py-2 rounded-xl border border-border bg-surface hover:bg-slate-50 text-xs font-semibold text-foreground transition-colors whitespace-nowrap"
        >
          <Send className="h-3.5 w-3.5 text-primary" />
          <span>Lịch phỏng vấn đã gửi</span>
        </Link>
      </div>

      {/* ==================== PHẦN 1: LỊCH PHỎNG VẤN TUẦN (UT-06) ==================== */}
      <InterviewCalendarSection
        weekStart={weekStart}
        weekEnd={weekEnd}
        weekDays={weekDays}
        todayKey={todayKey}
        schedules={schedules}
        schedulesByDay={schedulesByDay}
        companyName={companyName}
        jobsById={jobsById}
        isLoading={scheduleLoading}
        isError={scheduleError}
        isFetching={scheduleFetching || appsFetching}
        onPrevWeek={() => setWeekStart((prev) => addDays(prev, -7))}
        onNextWeek={() => setWeekStart((prev) => addDays(prev, 7))}
        onSelectWeek={(monday) => setWeekStart(monday)}
        onRefresh={handleRefreshAll}
        onAddInterview={(targetDate) =>
          setQuickAddState({ isOpen: true, targetDate: targetDate ?? null })
        }
        onSelectDetail={setDetailItem}
      />

      {/* ==================== PHẦN 2: DANH SÁCH ĐƠN ỨNG TUYỂN & OFFER ==================== */}
      <section className="space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pt-2 border-t border-border">
          <div>
            <h2 className="text-lg font-bold text-foreground flex items-center gap-2">
              <Briefcase className="h-5 w-5 text-primary" />
              Danh sách chi tiết đơn ứng tuyển & Offer ({totalApplications})
            </h2>
            <p className="text-xs text-muted mt-0.5">
              Chọn bất kỳ đơn ứng tuyển nào để xem vòng phỏng vấn, đề xuất / đổi khung giờ, chấm kết quả hoặc theo dõi trạng thái Offer.
            </p>
          </div>
        </div>

        {/* Status Filter Chips + Search & Sort */}
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
          <div className="flex flex-wrap gap-2">
            {FILTER_TABS.map((tab) => {
              const active = statusFilter === tab.value;
              return (
                <button
                  key={tab.value}
                  type="button"
                  onClick={() => setStatusFilter(tab.value)}
                  className={`px-3.5 py-1.5 rounded-full text-xs font-medium border transition-colors cursor-pointer ${
                    active
                      ? "bg-primary text-white border-primary shadow-xs"
                      : "bg-surface text-foreground border-border hover:bg-slate-50"
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative flex-1 sm:w-56">
              <Search className="h-3.5 w-3.5 text-muted absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={appSearch}
                onChange={(e) => setAppSearch(e.target.value)}
                placeholder="Tìm email ứng viên, JD, mã đơn..."
                className="w-full pl-8 pr-3 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
              />
            </div>
            <select
              aria-label="Sắp xếp đơn ứng tuyển"
              value={appSort}
              onChange={(e) => setAppSort(e.target.value as typeof appSort)}
              className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="email_asc">Email A → Z</option>
            </select>
          </div>
        </div>

        <Card>
          <CardHeader className="border-b border-border-subtle py-3 px-4">
            <CardTitle className="text-sm font-semibold flex items-center gap-2">
              <FileText className="h-4 w-4 text-primary" />
              Đơn ứng tuyển của doanh nghiệp ({totalApplications})
            </CardTitle>
          </CardHeader>
          <CardContent className="p-0">
            {appsLoading ? (
              <div className="p-4 space-y-3">
                <Skeleton className="h-14 rounded-lg" />
                <Skeleton className="h-14 rounded-lg" />
                <Skeleton className="h-14 rounded-lg" />
              </div>
            ) : appsError ? (
              <div className="p-8 text-center space-y-2">
                <p className="text-xs text-danger font-medium">
                  Không thể tải danh sách đơn ứng tuyển. Vui lòng kiểm tra kết nối dịch vụ tuyển dụng.
                </p>
                <Button size="sm" variant="outline" onClick={() => void refetchApps()}>
                  Thử lại
                </Button>
              </div>
            ) : applications.length === 0 ? (
              <div className="p-10 text-center text-xs text-muted">
                Không có đơn ứng tuyển nào khớp bộ lọc trạng thái hiện tại.
              </div>
            ) : (
              <div className="divide-y divide-border-subtle">
                {applications.map((app) => {
                  const statusCfg = APP_STATUS_META[app.status] || {
                    label: app.status,
                    variant: "default" as const,
                  };
                  const job = jobsById.get(app.jobId);
                  return (
                    <div
                      key={app.id}
                      className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 hover:bg-slate-50/70 transition-colors"
                    >
                      <div className="space-y-1 min-w-0">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="text-sm font-semibold text-foreground">
                            {job ? job.title : `Đơn #${app.id.substring(0, 8)}`}
                          </span>
                          <Badge variant={statusCfg.variant} size="sm">
                            {statusCfg.label}
                          </Badge>
                        </div>
                        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted">
                          <span className="flex items-center gap-1">
                            <Mail className="h-3.5 w-3.5" />
                            {app.candidateEmail || "Chưa cập nhật email"}
                          </span>
                          <span className="flex items-center gap-1">
                            <Clock className="h-3.5 w-3.5" />
                            Nộp lúc: {new Date(app.createdAt).toLocaleString("vi-VN")}
                          </span>
                          <span className="text-[11px] font-mono text-muted/80">
                            Đơn #{app.id.substring(0, 8)}
                          </span>
                        </div>
                      </div>

                      <div className="flex items-center gap-2 shrink-0">
                        <Button
                          size="sm"
                          variant="outline"
                          rightIcon={<ArrowRight className="h-3.5 w-3.5" />}
                          onClick={() => openApplicationDetail(app.id)}
                        >
                          Xem chi tiết & Đặt lịch
                        </Button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}

            {/* Pagination */}
            {totalPages > 1 && (
              <div className="p-3 border-t border-border-subtle flex items-center justify-between text-xs text-muted">
                <span>
                  Trang {appPage + 1} / {totalPages}
                </span>
                <div className="flex items-center gap-2">
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={appPage <= 0}
                    onClick={() => setAppPage((p) => Math.max(0, p - 1))}
                  >
                    Trang trước
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={appPage + 1 >= totalPages}
                    onClick={() => setAppPage((p) => p + 1)}
                  >
                    Trang sau
                  </Button>
                </div>
              </div>
            )}
          </CardContent>
        </Card>
      </section>

      {/* Modals */}
      <InterviewDetailModal
        item={detailItem}
        companyName={companyName}
        job={detailItem ? jobsById.get(detailItem.jobId) : undefined}
        allSchedules={scheduleRes?.data ?? []}
        jobsById={jobsById}
        onClose={() => setDetailItem(null)}
        onOpenApplication={openApplicationDetail}
      />

      <QuickScheduleModal
        isOpen={quickAddState.isOpen}
        initialDate={quickAddState.targetDate}
        jobsById={jobsById}
        onClose={() => setQuickAddState({ isOpen: false, targetDate: null })}
      />
    </div>
  );
}
