import { useMemo } from "react";
import { useNavigate, useSearchParams, useLocation } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Briefcase, CalendarCheck, ChevronRight, Clock, FileText, Mail, RefreshCw, User } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import { offersApi } from "@/api/endpoints/offers.api";
import { hrJobsApi } from "@/api/endpoints/hrJobs.api";
import { candidatesApi } from "@/api/endpoints/candidates.api";
import type { RecruitmentStatus } from "@/api/endpoints/recruitment.api";

const STATUS_BADGE: Record<
  RecruitmentStatus,
  { label: string; variant: "default" | "primary" | "warning" | "danger" | "verified" }
> = {
  SUBMITTED: { label: "Mới nộp", variant: "default" },
  SCREENING: { label: "Sàng lọc", variant: "warning" },
  INTERVIEW: { label: "Phỏng vấn", variant: "primary" },
  OFFER: { label: "Đã gửi Offer", variant: "verified" },
  HIRED: { label: "Đã nhận việc (HIRED)", variant: "verified" },
  REJECTED: { label: "Từ chối", variant: "danger" },
  WITHDRAWN: { label: "Đã rút", variant: "danger" },
};

const FILTER_OPTIONS: { value: "" | RecruitmentStatus; label: string }[] = [
  { value: "", label: "Tất cả trạng thái" },
  { value: "INTERVIEW", label: "Đang phỏng vấn (INTERVIEW)" },
  { value: "OFFER", label: "Đã gửi Offer (OFFER)" },
  { value: "HIRED", label: "Đã tuyển (HIRED)" },
  { value: "SCREENING", label: "Sàng lọc (SCREENING)" },
  { value: "REJECTED", label: "Từ chối (REJECTED)" },
];

export function HrApplicationsPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();

  const rawStatus = searchParams.get("status");
  const rawPage = searchParams.get("page");

  const statusFilter: "" | RecruitmentStatus =
    rawStatus && FILTER_OPTIONS.some((o) => o.value === rawStatus)
      ? (rawStatus as RecruitmentStatus)
      : "";

  const page = rawPage && !isNaN(Number(rawPage)) ? Math.max(0, parseInt(rawPage, 10)) : 0;

  const setStatusFilter = (newStatus: "" | RecruitmentStatus) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        if (!newStatus) {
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

  const setPage = (newPage: number | ((prevPage: number) => number)) => {
    setSearchParams(
      (prev) => {
        const next = new URLSearchParams(prev);
        const resolvedPage = typeof newPage === "function" ? newPage(page) : newPage;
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

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["hrApplications", statusFilter, page],
    queryFn: () =>
      offersApi.listHrApplications({
        status: statusFilter || undefined,
        page,
      }),
  });

  const pageData = data?.data;
  const items = pageData?.content ?? [];

  const { data: myJobsRes } = useQuery({
    queryKey: ["hrCompanyJobsLookup"],
    queryFn: () => hrJobsApi.getMyJobs({ page: 0, size: 200 }),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  const { data: candidatesRes } = useQuery({
    queryKey: ["hrCandidatesLookup"],
    queryFn: () => candidatesApi.search({ size: 200 }),
    staleTime: 5 * 60 * 1000,
    retry: 1,
  });

  const jobTitleById = useMemo(() => {
    const map = new Map<string, string>();
    for (const job of myJobsRes?.data?.items ?? []) {
      map.set(job.id, job.title);
    }
    return map;
  }, [myJobsRes?.data?.items]);

  const candidateNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const c of candidatesRes?.data?.items ?? []) {
      const name = c.fullName || c.name;
      if (c.userId && name) map.set(c.userId, name);
      if (c.id && name) map.set(c.id, name);
    }
    return map;
  }, [candidatesRes?.data?.items]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2">
            <CalendarCheck className="h-6 w-6 text-primary" />
            Quản lý Phỏng vấn &amp; Offer
          </h1>
          <p className="text-sm text-muted mt-1">
            Theo dõi đơn ứng tuyển của doanh nghiệp, chấm vòng phỏng vấn, gửi Offer và xác nhận ứng viên đi làm.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          leftIcon={<RefreshCw className="h-4 w-4" />}
          onClick={() => refetch()}
        >
          Làm mới
        </Button>
      </div>

      {/* Bộ lọc trạng thái */}
      <div className="flex flex-wrap gap-2">
        {FILTER_OPTIONS.map((opt) => (
          <button
            key={opt.value || "ALL"}
            type="button"
            onClick={() => {
              setStatusFilter(opt.value);
            }}
            className={`px-3.5 py-1.5 rounded-full text-xs font-semibold border transition-colors cursor-pointer ${
              statusFilter === opt.value
                ? "bg-primary text-white border-primary"
                : "bg-surface text-foreground border-border hover:bg-slate-50"
            }`}
          >
            {opt.label}
          </button>
        ))}
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-base flex items-center gap-2">
            <FileText className="h-4 w-4 text-primary" />
            Danh sách đơn ứng tuyển ({pageData?.totalElements ?? items.length})
          </CardTitle>
        </CardHeader>
        <CardContent>
          {isLoading ? (
            <div className="space-y-3">
              <Skeleton className="h-14 w-full" />
              <Skeleton className="h-14 w-full" />
              <Skeleton className="h-14 w-full" />
            </div>
          ) : isError ? (
            <div className="py-10 text-center text-sm text-danger">
              Không thể tải danh sách đơn ứng tuyển. Vui lòng kiểm tra kết nối dịch vụ tuyển dụng.
            </div>
          ) : items.length === 0 ? (
            <div className="py-12 text-center text-sm text-muted">
              Chưa có đơn ứng tuyển nào phù hợp bộ lọc hiện tại.
            </div>
          ) : (
            <div className="divide-y divide-border">
              {items.map((app) => {
                const badge = STATUS_BADGE[app.status] || { label: app.status, variant: "default" as const };
                const candidateName =
                  candidateNameById.get(app.candidateId) ||
                  app.candidateEmail ||
                  `Ứng viên #${app.candidateId.substring(0, 8)}`;
                const jobTitle =
                  jobTitleById.get(app.jobId) || `Vị trí #${app.jobId.substring(0, 8)}`;
                return (
                  <div
                    key={app.id}
                    className="py-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 hover:bg-slate-50/70 px-3 -mx-3 rounded-xl transition-colors"
                  >
                    <div className="space-y-1 min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="font-semibold text-sm text-foreground flex items-center gap-1.5">
                          <User className="h-3.5 w-3.5 text-muted" />
                          {candidateName}
                        </span>
                        <Badge variant={badge.variant} size="sm">
                          {badge.label}
                        </Badge>
                      </div>
                      <p className="text-xs text-muted flex flex-wrap items-center gap-x-3 gap-y-1">
                        <span className="inline-flex items-center gap-1">
                          <Mail className="h-3 w-3 shrink-0" />
                          {app.candidateEmail || "Chưa có email"}
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <Briefcase className="h-3 w-3 shrink-0" />
                          {jobTitle}
                        </span>
                      </p>
                      <p className="text-xs text-muted flex items-center gap-1">
                        <Clock className="h-3 w-3 shrink-0" />
                        Ngày nộp: {new Date(app.createdAt).toLocaleString("vi-VN")}
                      </p>
                    </div>

                    <Button
                      size="sm"
                      variant="primary"
                      rightIcon={<ChevronRight className="h-4 w-4" />}
                      onClick={() =>
                        navigate(`/hr/applications/${app.id}`, {
                          state: { from: location.pathname + location.search },
                        })
                      }
                    >
                      Chi tiết &amp; Offer
                    </Button>
                  </div>
                );
              })}
            </div>
          )}

          {pageData && pageData.totalPages > 1 && (
            <div className="flex items-center justify-between pt-4 mt-4 border-t border-border">
              <span className="text-xs text-muted">
                Trang {pageData.number + 1} / {pageData.totalPages}
              </span>
              <div className="flex gap-2">
                <Button
                  size="sm"
                  variant="outline"
                  disabled={pageData.first}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Trang trước
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  disabled={pageData.last}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Trang sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
