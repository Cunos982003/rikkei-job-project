import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery, keepPreviousData } from "@tanstack/react-query";
import {
  Briefcase,
  CalendarClock,
  ChevronLeft,
  ChevronRight,
  ExternalLink,
  FileText,
  RotateCcw,
  Search,
  UserCheck,
  Users,
} from "lucide-react";
import {
  recruitmentApi,
  type ApplicantWorkPhase,
  type HrJobApplicantItem,
  type RecruitmentStatus,
} from "../../api/endpoints/recruitment.api";
import { Card, CardContent, CardHeader, CardTitle } from "../common/Card";
import { Button } from "../common/Button";
import { Badge } from "../common/Badge";
import { Skeleton } from "../feedback/Skeleton";
import { cn } from "../../utils/cn";

interface JobApplicantsSectionProps {
  jobId: string;
}

const PHASE_BADGE: Record<
  HrJobApplicantItem["workPhase"],
  { label: string; badgeClass: string }
> = {
  WORKING: {
    label: "Đang làm",
    badgeClass: "bg-emerald-50 text-emerald-700 border-emerald-200 dark:bg-emerald-500/15 dark:text-emerald-300 dark:border-emerald-500/30",
  },
  COMPLETED: {
    label: "Đã hoàn thành",
    badgeClass: "bg-sky-50 text-sky-700 border-sky-200 dark:bg-sky-500/15 dark:text-sky-300 dark:border-sky-500/30",
  },
  PASSED: {
    label: "Đạt",
    badgeClass: "bg-indigo-50 text-indigo-700 border-indigo-200 dark:bg-indigo-500/15 dark:text-indigo-300 dark:border-indigo-500/30",
  },
  IN_PROGRESS: {
    label: "Đang xét duyệt",
    badgeClass: "bg-amber-50 text-amber-700 border-amber-200 dark:bg-amber-500/15 dark:text-amber-300 dark:border-amber-500/30",
  },
  FAILED: {
    label: "Trượt / Đã rút",
    badgeClass: "bg-rose-50 text-rose-700 border-rose-200 dark:bg-rose-500/15 dark:text-rose-300 dark:border-rose-500/30",
  },
};

const RECRUITMENT_STATUS_LABEL: Record<RecruitmentStatus, string> = {
  SUBMITTED: "Mới nộp",
  SCREENING: "Sàng lọc",
  INTERVIEW: "Phỏng vấn",
  OFFER: "Đã gửi Offer",
  HIRED: "Đã tuyển (HIRED)",
  REJECTED: "Từ chối",
  WITHDRAWN: "Đã rút đơn",
};

const PHASE_TABS: Array<{ key: ApplicantWorkPhase; label: string }> = [
  { key: "ALL", label: "Tất cả" },
  { key: "WORKING", label: "Đang làm" },
  { key: "COMPLETED", label: "Đã hoàn thành" },
  { key: "PASSED", label: "Đạt / Offer" },
  { key: "IN_PROGRESS", label: "Đang xét duyệt" },
  { key: "FAILED", label: "Trượt / Đã rút" },
];

export function JobApplicantsSection({ jobId }: JobApplicantsSectionProps) {
  const navigate = useNavigate();
  const [searchInput, setSearchInput] = useState("");
  const [debouncedKeyword, setDebouncedKeyword] = useState("");
  const [workPhase, setWorkPhase] = useState<ApplicantWorkPhase>("ALL");
  const [statusFilter, setStatusFilter] = useState<RecruitmentStatus | "">("");
  const [page, setPage] = useState(0);

  useEffect(() => {
    const trimmed = searchInput.trim();
    if (trimmed === debouncedKeyword) {
      return;
    }
    const timer = window.setTimeout(() => {
      setDebouncedKeyword(trimmed);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput, debouncedKeyword]);

  const { data: res, isLoading, isFetching, isError, refetch } = useQuery({
    queryKey: ["hr", "job-applicants", jobId, debouncedKeyword, workPhase, statusFilter, page],
    queryFn: async () =>
      (
        await recruitmentApi.listJobApplicants(jobId, {
          keyword: debouncedKeyword,
          workPhase,
          status: statusFilter,
          page,
          size: 15,
        })
      ).data,
    enabled: Boolean(jobId),
    placeholderData: keepPreviousData,
  });

  const items = res?.items ?? [];
  const counts = res?.counts ?? {
    all: 0,
    working: 0,
    completed: 0,
    passed: 0,
    inProgress: 0,
    failed: 0,
  };
  const totalPages = res?.totalPages ?? 0;
  const totalItems = res?.totalItems ?? 0;

  const getTabCount = (key: ApplicantWorkPhase): number => {
    switch (key) {
      case "ALL":
        return counts.all;
      case "WORKING":
        return counts.working;
      case "COMPLETED":
        return counts.completed;
      case "PASSED":
        return counts.passed;
      case "IN_PROGRESS":
        return counts.inProgress;
      case "FAILED":
        return counts.failed;
    }
  };

  const hasFilters = Boolean(debouncedKeyword || workPhase !== "ALL" || statusFilter);

  const resetFilters = () => {
    setSearchInput("");
    setDebouncedKeyword("");
    setWorkPhase("ALL");
    setStatusFilter("");
    setPage(0);
  };

  const openApplicationDetail = (applicationId: string) => {
    navigate(`/hr/applications/${applicationId}`, {
      state: { from: `/hr/jobs/${jobId}` },
    });
  };

  return (
    <Card className="rounded-3xl border-border overflow-hidden">
      <CardHeader className="border-b border-border bg-background/70">
        <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
          <div>
            <CardTitle className="flex items-center gap-2 text-base font-bold text-foreground">
              <Users className="h-5 w-5 text-primary" />
              Danh sách ứng viên đã ứng tuyển ({counts.all})
            </CardTitle>
            <p className="mt-1 text-xs text-muted">
              Theo dõi toàn bộ hồ sơ đã từng nộp vào tin tuyển dụng này (đang xét duyệt, đạt, đang làm hoặc trượt).
            </p>
          </div>
          {hasFilters && (
            <Button
              variant="ghost"
              size="sm"
              leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
              onClick={resetFilters}
            >
              Xóa bộ lọc
            </Button>
          )}
        </div>
      </CardHeader>

      <CardContent className="space-y-4 p-5">
        {/* Tabs lọc theo nhóm kết quả */}
        <div className="flex flex-wrap items-center gap-2">
          {PHASE_TABS.filter((tab) => tab.key !== "COMPLETED" || counts.completed > 0 || workPhase === "COMPLETED").map(
            (tab) => {
              const active = workPhase === tab.key;
              const tabCount = getTabCount(tab.key);
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => {
                    setWorkPhase(tab.key);
                    setPage(0);
                  }}
                  className={cn(
                    "inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-semibold transition-colors cursor-pointer",
                    active
                      ? "border-primary bg-primary text-white shadow-sm"
                      : "border-border bg-surface text-foreground hover:bg-background"
                  )}
                >
                  <span>{tab.label}</span>
                  <span
                    className={cn(
                      "rounded-full px-1.5 py-0.5 text-[10px] font-bold",
                      active ? "bg-white/20 text-white" : "bg-background text-muted"
                    )}
                  >
                    {tabCount}
                  </span>
                </button>
              );
            }
          )}
        </div>

        {/* Thanh tìm kiếm & lọc chi tiết vòng tuyển dụng */}
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
            <input
              type="text"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Tìm ứng viên theo họ tên hoặc email..."
              className="h-9 w-full rounded-xl border border-border bg-surface pl-9 pr-3 text-sm text-foreground outline-none focus:border-primary"
            />
          </div>

          <select
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as RecruitmentStatus | "");
              setPage(0);
            }}
            aria-label="Lọc theo trạng thái chi tiết"
            className="h-9 rounded-xl border border-border bg-surface px-3 text-xs font-medium text-foreground outline-none focus:border-primary sm:w-52"
          >
            <option value="">Tất cả bước tuyển dụng</option>
            {(Object.keys(RECRUITMENT_STATUS_LABEL) as RecruitmentStatus[]).map((st) => (
              <option key={st} value={st}>
                {RECRUITMENT_STATUS_LABEL[st]}
              </option>
            ))}
          </select>
        </div>

        {/* Bảng danh sách */}
        {isLoading ? (
          <div className="space-y-2.5">
            <Skeleton className="h-14 w-full rounded-xl" />
            <Skeleton className="h-14 w-full rounded-xl" />
            <Skeleton className="h-14 w-full rounded-xl" />
          </div>
        ) : isError ? (
          <div className="rounded-2xl border border-rose-200 bg-rose-50/70 p-6 text-center space-y-2">
            <p className="text-xs font-medium text-rose-700">
              Không thể tải danh sách ứng viên lúc này.
            </p>
            <Button variant="outline" size="sm" onClick={() => refetch()}>
              Thử lại
            </Button>
          </div>
        ) : items.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-border bg-background/60 py-10 text-center">
            <Users className="mx-auto mb-2 h-8 w-8 text-muted" />
            <p className="text-sm font-medium text-foreground">
              {hasFilters
                ? "Không tìm thấy ứng viên nào khớp với bộ lọc hiện tại"
                : "Chưa có ứng viên nào ứng tuyển vào tin tuyển dụng này"}
            </p>
          </div>
        ) : (
          <div className={cn("overflow-x-auto rounded-2xl border border-border", isFetching && "opacity-75")}>
            <table className="min-w-[680px] w-full text-left text-xs">
              <thead className="border-b border-border bg-background text-muted">
                <tr>
                  <th className="px-4 py-3 font-semibold">Ứng viên</th>
                  <th className="px-4 py-3 font-semibold">Kết quả / Tình trạng</th>
                  <th className="px-4 py-3 font-semibold">Bước hiện tại</th>
                  <th className="px-4 py-3 font-semibold">Ngày nộp</th>
                  <th className="px-4 py-3 text-right font-semibold">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border bg-surface">
                {items.map((item) => {
                  const phaseMeta = PHASE_BADGE[item.workPhase];
                  const statusLabel =
                    RECRUITMENT_STATUS_LABEL[item.recruitmentStatus] || item.recruitmentStatus;
                  return (
                    <tr
                      key={item.applicationId}
                      onClick={() => openApplicationDetail(item.applicationId)}
                      className="cursor-pointer transition-colors hover:bg-background/80"
                    >
                      <td className="px-4 py-3.5">
                        <div className="flex flex-col gap-0.5">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <span className="font-semibold text-sm text-foreground">
                              {item.candidateName}
                            </span>
                            {item.source === "INTERNAL_IOC" && (
                              <span className="rounded bg-indigo-50 px-1.5 py-0.5 text-[10px] font-semibold text-indigo-700 border border-indigo-200">
                                Nội bộ IOC
                              </span>
                            )}
                          </div>
                          {item.candidateEmail && (
                            <span className="text-xs text-muted">{item.candidateEmail}</span>
                          )}
                        </div>
                      </td>

                      <td className="px-4 py-3.5">
                        <div className="flex flex-col items-start gap-1">
                          <Badge
                            variant="outline"
                            className={cn("text-[11px] font-semibold", phaseMeta.badgeClass)}
                          >
                            {phaseMeta.label}
                          </Badge>
                          {item.workPhase === "WORKING" && item.onboardStartDate && (
                            <span className="inline-flex items-center gap-1 text-[11px] text-emerald-700">
                              <Briefcase className="h-3 w-3" />
                              Từ {new Date(item.onboardStartDate).toLocaleDateString("vi-VN")}
                            </span>
                          )}
                          {item.batchId && (
                            <span className="text-[11px] text-indigo-700">Đợt {item.batchId}</span>
                          )}
                        </div>
                      </td>

                      <td className="px-4 py-3.5">
                        <div className="flex flex-col gap-1">
                          <span className="font-medium text-foreground">{statusLabel}</span>
                          {item.nextInterviewAt && item.recruitmentStatus === "INTERVIEW" && (
                            <span className="inline-flex items-center gap-1 text-[11px] text-primary">
                              <CalendarClock className="h-3 w-3" />
                              {new Date(item.nextInterviewAt).toLocaleString("vi-VN")}
                            </span>
                          )}
                        </div>
                      </td>

                      <td className="px-4 py-3.5 text-muted whitespace-nowrap">
                        {item.appliedAt
                          ? new Date(item.appliedAt).toLocaleDateString("vi-VN")
                          : "—"}
                      </td>

                      <td
                        className="px-4 py-3.5 text-right whitespace-nowrap"
                        onClick={(e) => e.stopPropagation()}
                      >
                        <div className="inline-flex items-center gap-1.5">
                          <Button
                            variant="outline"
                            size="sm"
                            leftIcon={<FileText className="h-3.5 w-3.5" />}
                            onClick={() => openApplicationDetail(item.applicationId)}
                          >
                            Chi tiết đơn
                          </Button>
                          {item.candidateId && (
                            <Button
                              variant="ghost"
                              size="sm"
                              leftIcon={<UserCheck className="h-3.5 w-3.5 text-primary" />}
                              onClick={() => navigate(`/hr/candidates/${item.candidateId}`)}
                              title="Xem hồ sơ năng lực ứng viên"
                            >
                              Hồ sơ
                              <ExternalLink className="ml-1 h-3 w-3 text-muted" />
                            </Button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}

        {/* Phân trang */}
        {totalPages > 1 && (
          <div className="flex items-center justify-between pt-2 text-xs text-muted">
            <span>
              Hiển thị {items.length} / {totalItems} ứng viên
            </span>
            <div className="inline-flex items-center gap-2">
              <Button
                variant="outline"
                size="sm"
                disabled={page <= 0}
                leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
              >
                Trước
              </Button>
              <span className="font-medium text-foreground">
                Trang {page + 1} / {totalPages}
              </span>
              <Button
                variant="outline"
                size="sm"
                disabled={page + 1 >= totalPages}
                rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                onClick={() => setPage((p) => p + 1)}
              >
                Sau
              </Button>
            </div>
          </div>
        )}
      </CardContent>
    </Card>
  );
}
