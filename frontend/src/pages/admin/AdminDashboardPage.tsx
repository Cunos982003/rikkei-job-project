import React, { useState } from "react";
import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  Activity,
  AlertTriangle,
  ArrowRight,
  BellRing,
  Briefcase,
  Building2,
  CheckCircle2,
  Clock,
  Inbox,
  LayoutDashboard,
  RefreshCw,
  ShieldAlert,
  Sparkles,
  TrendingUp,
  Users,
} from "lucide-react";
import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import {
  adminDashboardApi,
  type AdminDashboardAlerts,
  type AdminDashboardSummary,
  type AdminDashboardTrends,
  type DashboardAlertItem,
  type DashboardTrendsRange,
} from "../../api/endpoints/admin-dashboard.api";
import { Badge } from "../../components/common/Badge";
import { Button } from "../../components/common/Button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../../components/common/Card";
import { Skeleton } from "../../components/ui/skeleton";

const ROLE_LABELS: Record<string, string> = {
  CANDIDATE: "Ứng viên",
  HR: "HR",
  MENTOR: "Mentor",
  STAFF: "Cán bộ",
  ADMIN: "Admin",
};

const SOURCE_LABELS: Record<string, string> = {
  auth: "Auth Service",
  job: "Job Service",
  recruitment: "Recruitment Service",
  ai: "AI Career Service",
};

function formatTimestamp(iso?: string): string {
  if (!iso) return "—";
  try {
    return new Date(iso).toLocaleString("vi-VN");
  } catch {
    return iso;
  }
}

function getSeverityMeta(severity: DashboardAlertItem["severity"]) {
  switch (severity) {
    case "HIGH":
      return { variant: "danger" as const, label: "Mức cao" };
    case "MEDIUM":
      return { variant: "warning" as const, label: "Trung bình" };
    default:
      return { variant: "default" as const, label: "Theo dõi" };
  }
}

function BlockDegradedBanner({ message }: { message?: string | null }) {
  return (
    <div className="rounded-lg border border-amber-300 bg-amber-50 px-3 py-2 text-xs text-amber-900 flex items-start gap-2">
      <AlertTriangle className="h-4 w-4 shrink-0 text-amber-600 mt-0.5" />
      <div className="min-w-0">
        <p className="font-semibold">Dữ liệu tạm thời bị suy giảm (Degraded)</p>
        <p className="text-amber-800 break-words">{message || "Service phụ thuộc tạm thời không phản hồi."}</p>
      </div>
    </div>
  );
}

function BlockEmptyState({ message }: { message: string }) {
  return (
    <div className="flex flex-col items-center justify-center rounded-lg border border-dashed border-border py-6 px-3 text-center text-xs text-muted">
      <Inbox className="h-6 w-6 mb-1.5 opacity-60" />
      <span>{message}</span>
    </div>
  );
}

function KpiCardSkeleton() {
  return (
    <Card>
      <CardContent className="p-5 space-y-3">
        <div className="flex items-center justify-between">
          <Skeleton className="h-4 w-28" />
          <Skeleton className="h-8 w-8 rounded-lg" />
        </div>
        <Skeleton className="h-8 w-20" />
        <Skeleton className="h-4 w-full" />
        <Skeleton className="h-4 w-3/4" />
      </CardContent>
    </Card>
  );
}

export const AdminDashboardPage: React.FC = () => {
  const [range, setRange] = useState<DashboardTrendsRange>("week");

  const summaryQuery = useQuery<AdminDashboardSummary>({
    queryKey: ["admin-dashboard", "summary"],
    queryFn: () => adminDashboardApi.getSummary(),
    staleTime: 30 * 1000,
    retry: 1,
  });

  const trendsQuery = useQuery<AdminDashboardTrends>({
    queryKey: ["admin-dashboard", "trends", range],
    queryFn: () => adminDashboardApi.getTrends(range),
    staleTime: 30 * 1000,
    retry: 1,
  });

  const alertsQuery = useQuery<AdminDashboardAlerts>({
    queryKey: ["admin-dashboard", "alerts"],
    queryFn: () => adminDashboardApi.getAlerts(),
    staleTime: 30 * 1000,
    retry: 1,
  });

  const handleRefreshAll = () => {
    void summaryQuery.refetch();
    void trendsQuery.refetch();
    void alertsQuery.refetch();
  };

  const isAnyFetching = summaryQuery.isFetching || trendsQuery.isFetching || alertsQuery.isFetching;
  const summary = summaryQuery.data;
  const trends = trendsQuery.data;
  const alerts = alertsQuery.data;

  const hasTrendActivity = Boolean(
    trends && (trends.totalApplications > 0 || trends.points.some((p) => p.applications > 0))
  );

  return (
    <div className="w-full space-y-4">
      {/* Header */}
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <LayoutDashboard className="h-5 w-5 text-primary" />
            Dashboard Tổng Quan Quản Trị
          </h1>
          <p className="mt-0.5 text-xs text-muted">
            Theo dõi KPI toàn nền tảng, xu hướng ứng tuyển &amp; tỷ lệ chuyển đổi, cùng cảnh báo vận hành.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {summary && (
            <Badge variant={summary.degraded ? "warning" : "outline"} size="sm">
              <Clock className="h-3 w-3 mr-1" />
              {summary.cached ? `Cache ${summary.cacheTtlSeconds}s` : "Dữ liệu mới"} • {formatTimestamp(summary.generatedAt)}
            </Badge>
          )}
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className={`h-4 w-4 ${isAnyFetching ? "animate-spin" : ""}`} />}
            onClick={handleRefreshAll}
            disabled={isAnyFetching}
          >
            Làm mới
          </Button>
        </div>
      </div>

      {/* Section 1: KPI Cards */}
      <section aria-label="KPI toàn nền tảng" className="space-y-3">
        {summaryQuery.isLoading ? (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
            {[...Array(5)].map((_, idx) => (
              <KpiCardSkeleton key={idx} />
            ))}
          </div>
        ) : summaryQuery.isError || !summary ? (
          <Card className="border-rose-200 bg-rose-50/40">
            <CardContent className="p-6 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
              <div className="flex items-start gap-3">
                <ShieldAlert className="h-6 w-6 text-rose-600 shrink-0 mt-0.5" />
                <div>
                  <h2 className="font-semibold text-foreground">Không thể tải khối KPI tổng quan</h2>
                  <p className="text-sm text-muted">
                    Lỗi kết nối tới API tổng hợp (/admin/dashboard/summary). Các khối biểu đồ và cảnh báo bên dưới vẫn hoạt động độc lập.
                  </p>
                </div>
              </div>
              <Button size="sm" variant="outline" onClick={() => void summaryQuery.refetch()}>
                Thử lại KPI
              </Button>
            </CardContent>
          </Card>
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
            {/* KPI 1: Users */}
            <Card className="flex flex-col">
              <CardHeader className="pb-2">
                <div className="flex items-center justify-between gap-2">
                  <CardTitle className="text-sm font-medium text-muted">Người dùng</CardTitle>
                  <div className="flex items-center gap-1.5">
                    {summary.users.degraded && <Badge variant="warning" size="sm">Degraded</Badge>}
                    <div className="rounded-lg bg-primary/10 p-2 text-primary">
                      <Users className="h-4 w-4" />
                    </div>
                  </div>
                </div>
              </CardHeader>
              <CardContent className="space-y-3 flex-1">
                {summary.users.degraded ? (
                  <BlockDegradedBanner message={summary.users.errorMessage} />
                ) : summary.users.total === 0 ? (
                  <BlockEmptyState message="Chưa có tài khoản người dùng" />
                ) : (
                  <>
                    <div className="flex items-baseline justify-between">
                      <span className="text-3xl font-bold text-foreground">{summary.users.total}</span>
                      <div className="flex gap-1.5 text-xs">
                        <Badge variant="verified" size="sm">Active: {summary.users.active}</Badge>
                        <Badge variant={summary.users.locked > 0 ? "danger" : "outline"} size="sm">
                          Khóa: {summary.users.locked}
                        </Badge>
                      </div>
                    </div>
                    <div className="flex flex-wrap gap-1.5 pt-1">
                      {Object.entries(summary.users.byRole).map(([role, count]) => (
                        <span
                          key={role}
                          className="inline-flex items-center rounded-md border border-border bg-slate-50 px-2 py-0.5 text-[11px] text-foreground"
                        >
                          {ROLE_LABELS[role] || role}: <strong className="ml-1">{count}</strong>
                        </span>
                      ))}
                    </div>
                  </>
                )}
              </CardContent>
            </Card>

            {/* KPI 2: Companies */}
            <Card className="flex flex-col">
              <CardHeader className="pb-2">
                <div className="flex items-center justify-between gap-2">
                  <CardTitle className="text-sm font-medium text-muted">Doanh nghiệp</CardTitle>
                  <div className="flex items-center gap-1.5">
                    {summary.companies.degraded && <Badge variant="warning" size="sm">Degraded</Badge>}
                    <div className="rounded-lg bg-blue-500/10 p-2 text-blue-600">
                      <Building2 className="h-4 w-4" />
                    </div>
                  </div>
                </div>
              </CardHeader>
              <CardContent className="space-y-3 flex-1">
                {summary.companies.degraded ? (
                  <BlockDegradedBanner message={summary.companies.errorMessage} />
                ) : summary.companies.total === 0 ? (
                  <BlockEmptyState message="Chưa có doanh nghiệp nào" />
                ) : (
                  <>
                    <div className="text-3xl font-bold text-foreground">{summary.companies.total}</div>
                    <div className="grid grid-cols-2 gap-2 text-xs pt-1">
                      <div className="rounded-md bg-emerald-50 border border-emerald-200 px-2.5 py-1.5">
                        <span className="text-emerald-700 block">Hoạt động</span>
                        <span className="font-bold text-emerald-900 text-sm">{summary.companies.active}</span>
                      </div>
                      <div className="rounded-md bg-rose-50 border border-rose-200 px-2.5 py-1.5">
                        <span className="text-rose-700 block">Đã khóa</span>
                        <span className="font-bold text-rose-900 text-sm">{summary.companies.locked}</span>
                      </div>
                    </div>
                  </>
                )}
              </CardContent>
            </Card>

            {/* KPI 3: Jobs */}
            <Card className="flex flex-col">
              <CardHeader className="pb-2">
                <div className="flex items-center justify-between gap-2">
                  <CardTitle className="text-sm font-medium text-muted">Tin tuyển dụng</CardTitle>
                  <div className="flex items-center gap-1.5">
                    {summary.jobs.degraded && <Badge variant="warning" size="sm">Degraded</Badge>}
                    <div className="rounded-lg bg-amber-500/10 p-2 text-amber-600">
                      <Briefcase className="h-4 w-4" />
                    </div>
                  </div>
                </div>
              </CardHeader>
              <CardContent className="space-y-3 flex-1">
                {summary.jobs.degraded ? (
                  <BlockDegradedBanner message={summary.jobs.errorMessage} />
                ) : summary.jobs.total === 0 ? (
                  <BlockEmptyState message="Chưa có tin tuyển dụng nào" />
                ) : (
                  <>
                    <div className="text-3xl font-bold text-foreground">{summary.jobs.total}</div>
                    <div className="grid grid-cols-3 gap-1.5 text-center text-xs">
                      <div className="rounded-md bg-amber-50 border border-amber-200 px-1.5 py-1">
                        <span className="text-[10px] text-amber-700 block">PENDING</span>
                        <span className="font-bold text-amber-900">{summary.jobs.pending}</span>
                      </div>
                      <div className="rounded-md bg-emerald-50 border border-emerald-200 px-1.5 py-1">
                        <span className="text-[10px] text-emerald-700 block">APPROVED</span>
                        <span className="font-bold text-emerald-900">{summary.jobs.approved}</span>
                      </div>
                      <div className="rounded-md bg-slate-100 border border-slate-200 px-1.5 py-1">
                        <span className="text-[10px] text-slate-600 block">CLOSED</span>
                        <span className="font-bold text-slate-900">{summary.jobs.closed}</span>
                      </div>
                    </div>
                    <div className="text-[11px] text-muted flex flex-wrap gap-x-3 gap-y-0.5">
                      <span>Nháp: {summary.jobs.draft}</span>
                      <span>Từ chối: {summary.jobs.rejected}</span>
                      <span>Hết hạn: {summary.jobs.expired}</span>
                    </div>
                  </>
                )}
              </CardContent>
            </Card>

            {/* KPI 4: Recruitment (Applications, Interviews, Offers) */}
            <Card className="flex flex-col">
              <CardHeader className="pb-2">
                <div className="flex items-center justify-between gap-2">
                  <CardTitle className="text-sm font-medium text-muted">Ứng tuyển • PV • Offer</CardTitle>
                  <div className="flex items-center gap-1.5">
                    {summary.recruitment.degraded && <Badge variant="warning" size="sm">Degraded</Badge>}
                    <div className="rounded-lg bg-violet-500/10 p-2 text-violet-600">
                      <TrendingUp className="h-4 w-4" />
                    </div>
                  </div>
                </div>
              </CardHeader>
              <CardContent className="space-y-2.5 flex-1">
                {summary.recruitment.degraded ? (
                  <BlockDegradedBanner message={summary.recruitment.errorMessage} />
                ) : summary.recruitment.applicationsTotal === 0 &&
                  summary.recruitment.interviewsTotal === 0 &&
                  summary.recruitment.offersTotal === 0 ? (
                  <BlockEmptyState message="Chưa có dữ liệu tuyển dụng" />
                ) : (
                  <>
                    <div className="flex items-baseline justify-between">
                      <span className="text-3xl font-bold text-foreground">
                        {summary.recruitment.applicationsTotal}
                      </span>
                      <Badge variant="verified" size="sm">
                        Nhận việc: {summary.recruitment.hiredTotal}
                      </Badge>
                    </div>
                    <div className="space-y-1 text-xs">
                      <div className="flex justify-between">
                        <span className="text-muted">Phỏng vấn</span>
                        <span className="font-semibold text-foreground">
                          {summary.recruitment.interviewsTotal} (Lịch: {summary.recruitment.interviewsScheduled} • Xong:{" "}
                          {summary.recruitment.interviewsDone})
                        </span>
                      </div>
                      <div className="flex justify-between">
                        <span className="text-muted">Offer</span>
                        <span className="font-semibold text-foreground">
                          {summary.recruitment.offersTotal} (Gửi: {summary.recruitment.offersSent} • Nhận:{" "}
                          {summary.recruitment.offersAccepted})
                        </span>
                      </div>
                    </div>
                  </>
                )}
              </CardContent>
            </Card>

            {/* KPI 5: AI Health */}
            <Card className="flex flex-col">
              <CardHeader className="pb-2">
                <div className="flex items-center justify-between gap-2">
                  <CardTitle className="text-sm font-medium text-muted">AI Career Service</CardTitle>
                  <div className="flex items-center gap-1.5">
                    {summary.ai.degraded && <Badge variant="warning" size="sm">Degraded</Badge>}
                    <div className="rounded-lg bg-cyan-500/10 p-2 text-cyan-600">
                      <Sparkles className="h-4 w-4" />
                    </div>
                  </div>
                </div>
              </CardHeader>
              <CardContent className="space-y-2.5 flex-1">
                {summary.ai.degraded ? (
                  <BlockDegradedBanner message={summary.ai.errorMessage} />
                ) : summary.ai.totalRequests === 0 ? (
                  <div className="space-y-2">
                    <div className="flex items-center justify-between text-xs">
                      <span className="text-muted">Provider:</span>
                      <Badge variant="outline" size="sm">{summary.ai.activeProvider}</Badge>
                    </div>
                    <BlockEmptyState message="Chưa có lượt gọi AI trong 24h" />
                  </div>
                ) : (
                  <>
                    <div className="flex items-baseline justify-between">
                      <span className="text-3xl font-bold text-foreground">{summary.ai.totalRequests}</span>
                      <Badge variant={summary.ai.fallbackRatePercent >= 15 ? "danger" : "verified"} size="sm">
                        Fallback: {summary.ai.fallbackRatePercent}%
                      </Badge>
                    </div>
                    <div className="space-y-1 text-xs">
                      <div className="flex justify-between">
                        <span className="text-muted">Provider</span>
                        <span className="font-semibold uppercase">{summary.ai.activeProvider}</span>
                      </div>
                      <div className="flex justify-between">
                        <span className="text-muted">OK / Lỗi / Chặn</span>
                        <span className="font-semibold">
                          {summary.ai.okCount} / {summary.ai.errorCount} / {summary.ai.blockedCount}
                        </span>
                      </div>
                    </div>
                  </>
                )}
              </CardContent>
            </Card>
          </div>
        )}
      </section>

      {/* Section 2 & 3: Trends Chart + Alerts */}
      <div className="grid gap-6 lg:grid-cols-12">
        {/* Trends & Conversion Chart */}
        <Card className="lg:col-span-7 flex flex-col">
          <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <CardTitle className="flex items-center gap-2 text-lg">
                <Activity className="h-5 w-5 text-primary" />
                Xu hướng ứng tuyển &amp; Tỷ lệ chuyển đổi
              </CardTitle>
              <CardDescription>
                {trends
                  ? `Từ ${trends.fromDate} đến ${trends.toDate}`
                  : "Số lượt nộp đơn, phỏng vấn, offer, nhận việc và tỷ lệ chuyển đổi"}
              </CardDescription>
            </div>

            <div className="inline-flex rounded-lg border border-border bg-slate-50 p-1 self-start">
              <button
                type="button"
                onClick={() => setRange("week")}
                className={`rounded-md px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  range === "week"
                    ? "bg-primary text-white shadow-sm"
                    : "text-muted hover:text-foreground"
                }`}
              >
                Tuần (7 ngày)
              </button>
              <button
                type="button"
                onClick={() => setRange("month")}
                className={`rounded-md px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  range === "month"
                    ? "bg-primary text-white shadow-sm"
                    : "text-muted hover:text-foreground"
                }`}
              >
                Tháng (30 ngày)
              </button>
            </div>
          </CardHeader>

          <CardContent className="space-y-4 flex-1">
            {trendsQuery.isLoading ? (
              <div className="space-y-4">
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  {[...Array(4)].map((_, i) => (
                    <Skeleton key={i} className="h-16 w-full rounded-lg" />
                  ))}
                </div>
                <Skeleton className="h-72 w-full rounded-lg" />
              </div>
            ) : trendsQuery.isError || !trends ? (
              <div className="rounded-lg border border-rose-200 bg-rose-50/40 p-6 text-center space-y-3">
                <ShieldAlert className="h-8 w-8 text-rose-600 mx-auto" />
                <div>
                  <p className="font-semibold text-foreground">Không thể tải biểu đồ xu hướng</p>
                  <p className="text-xs text-muted mt-1">Vui lòng kiểm tra kết nối tới recruitment-service.</p>
                </div>
                <Button size="sm" variant="outline" onClick={() => void trendsQuery.refetch()}>
                  Thử lại
                </Button>
              </div>
            ) : trends.degraded ? (
              <BlockDegradedBanner message={trends.errorMessage} />
            ) : (
              <>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <div className="rounded-lg border border-border bg-slate-50/70 p-3">
                    <span className="text-xs text-muted block">Tổng đơn trong kỳ</span>
                    <span className="text-xl font-bold text-foreground">{trends.totalApplications}</span>
                  </div>
                  <div className="rounded-lg border border-border bg-slate-50/70 p-3">
                    <span className="text-xs text-muted block">Tỷ lệ vào PV</span>
                    <span className="text-xl font-bold text-blue-600">{trends.interviewConversionRate}%</span>
                  </div>
                  <div className="rounded-lg border border-border bg-slate-50/70 p-3">
                    <span className="text-xs text-muted block">Tỷ lệ nhận Offer</span>
                    <span className="text-xl font-bold text-amber-600">{trends.offerConversionRate}%</span>
                  </div>
                  <div className="rounded-lg border border-border bg-slate-50/70 p-3">
                    <span className="text-xs text-muted block">Tỷ lệ nhận việc</span>
                    <span className="text-xl font-bold text-emerald-600">{trends.hireConversionRate}%</span>
                  </div>
                </div>

                {!hasTrendActivity ? (
                  <BlockEmptyState message={`Chưa có đơn ứng tuyển phát sinh trong khoảng ${range === "week" ? "7 ngày" : "30 ngày"} qua.`} />
                ) : (
                  <div className="h-64 w-full min-w-0">
                    <ResponsiveContainer width="100%" height={256} minWidth={0}>
                      <ComposedChart data={trends.points} margin={{ top: 10, right: 12, left: -12, bottom: 0 }}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                        <XAxis dataKey="label" tick={{ fontSize: 11, fill: "#64748b" }} />
                        <YAxis yAxisId="left" allowDecimals={false} tick={{ fontSize: 11, fill: "#64748b" }} />
                        <YAxis
                          yAxisId="right"
                          orientation="right"
                          domain={[0, 100]}
                          unit="%"
                          tick={{ fontSize: 11, fill: "#10b981" }}
                        />
                        <Tooltip
                          formatter={(value, name) => {
                            if (name === "Tỷ lệ nhận việc (%)") {
                              return [`${value}%`, name];
                            }
                            return [value, name];
                          }}
                        />
                        <Legend wrapperStyle={{ fontSize: "12px" }} />
                        <Bar yAxisId="left" dataKey="applications" name="Đơn ứng tuyển" fill="#dc2626" radius={[4, 4, 0, 0]} />
                        <Bar yAxisId="left" dataKey="interviews" name="Vào phỏng vấn" fill="#3b82f6" radius={[4, 4, 0, 0]} />
                        <Bar yAxisId="left" dataKey="hired" name="Nhận việc" fill="#10b981" radius={[4, 4, 0, 0]} />
                        <Line
                          yAxisId="right"
                          type="monotone"
                          dataKey="conversionRate"
                          name="Tỷ lệ nhận việc (%)"
                          stroke="#059669"
                          strokeWidth={2}
                          dot={{ r: 3 }}
                        />
                      </ComposedChart>
                    </ResponsiveContainer>
                  </div>
                )}
              </>
            )}
          </CardContent>
        </Card>

        {/* Alerts Panel */}
        <Card className="lg:col-span-5 flex flex-col">
          <CardHeader>
            <div className="flex items-center justify-between gap-2">
              <CardTitle className="flex items-center gap-2 text-lg">
                <BellRing className="h-5 w-5 text-primary" />
                Cảnh báo cần xử lý
              </CardTitle>
              {alerts && (
                <Badge variant={alerts.items.length > 0 ? "warning" : "verified"} size="sm">
                  {alerts.items.length} cảnh báo
                </Badge>
              )}
            </div>
            <CardDescription>
              Tồn đọng duyệt tin/hồ sơ, AI fallback cao và tài khoản khóa theo ngưỡng cấu hình
            </CardDescription>
          </CardHeader>

          <CardContent className="space-y-4 flex-1">
            {alertsQuery.isLoading ? (
              <div className="space-y-3">
                {[...Array(3)].map((_, i) => (
                  <Skeleton key={i} className="h-24 w-full rounded-lg" />
                ))}
              </div>
            ) : alertsQuery.isError || !alerts ? (
              <div className="rounded-lg border border-rose-200 bg-rose-50/40 p-6 text-center space-y-3">
                <ShieldAlert className="h-8 w-8 text-rose-600 mx-auto" />
                <div>
                  <p className="font-semibold text-foreground">Không thể tải cảnh báo vận hành</p>
                  <p className="text-xs text-muted mt-1">Lỗi kết nối tới API /admin/dashboard/alerts.</p>
                </div>
                <Button size="sm" variant="outline" onClick={() => void alertsQuery.refetch()}>
                  Thử lại
                </Button>
              </div>
            ) : (
              <>
                {/* Source health status chips */}
                <div className="flex flex-wrap gap-1.5">
                  {Object.entries(alerts.sources).map(([key, health]) => (
                    <Badge
                      key={key}
                      variant={health.degraded ? "warning" : "verified"}
                      size="sm"
                      title={health.errorMessage || "Hoạt động bình thường"}
                    >
                      {SOURCE_LABELS[key] || key}: {health.degraded ? "Degraded" : "OK"}
                    </Badge>
                  ))}
                </div>

                {alerts.degraded && (
                  <BlockDegradedBanner
                    message={
                      Object.entries(alerts.sources)
                        .filter(([, h]) => h.degraded)
                        .map(([k, h]) => `${SOURCE_LABELS[k] || k}: ${h.errorMessage || "Lỗi"}`)
                        .join(" | ") || "Một số nguồn cảnh báo tạm thời không phản hồi."
                    }
                  />
                )}

                {alerts.items.length === 0 ? (
                  <div className="flex flex-col items-center justify-center rounded-lg border border-dashed border-emerald-300 bg-emerald-50/40 py-8 px-4 text-center">
                    <CheckCircle2 className="h-8 w-8 text-emerald-600 mb-2" />
                    <p className="text-sm font-semibold text-emerald-900">Hệ thống ổn định — Không có cảnh báo</p>
                    <p className="text-xs text-emerald-700 mt-1">
                      Không phát hiện tồn đọng vượt ngưỡng, AI fallback cao hay tài khoản khóa cần xử lý.
                    </p>
                  </div>
                ) : (
                  <div className="space-y-2.5 max-h-[360px] overflow-y-auto pr-1">
                    {alerts.items.map((item) => {
                      const meta = getSeverityMeta(item.severity);
                      return (
                        <div
                          key={item.id}
                          className="rounded-lg border border-border bg-surface p-3.5 space-y-2 hover:border-primary/40 transition-colors"
                        >
                          <div className="flex items-start justify-between gap-2">
                            <div className="space-y-0.5">
                              <div className="flex items-center gap-2 flex-wrap">
                                <Badge variant={meta.variant} size="sm">
                                  {meta.label}
                                </Badge>
                                <span className="text-xs text-muted">{item.sourceService}</span>
                              </div>
                              <h3 className="text-sm font-semibold text-foreground">{item.title}</h3>
                            </div>
                            <span className="text-lg font-bold text-foreground shrink-0">{item.count}</span>
                          </div>

                          <p className="text-xs text-muted">{item.description}</p>

                          <div className="flex items-center justify-between pt-1">
                            <span className="text-[11px] text-muted">
                              Ngưỡng config: {item.threshold}
                            </span>
                            <Link
                              to={item.actionUrl}
                              className="inline-flex items-center gap-1 text-xs font-semibold text-primary hover:underline"
                            >
                              {item.actionLabel}
                              <ArrowRight className="h-3.5 w-3.5" />
                            </Link>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}

                {/* Config threshold footer */}
                <div className="rounded-lg bg-slate-50 border border-border px-3 py-2 text-[11px] text-muted flex flex-wrap gap-x-3 gap-y-1">
                  <span>Tin chờ duyệt &gt; {alerts.thresholds.stalePendingJobsHours}h</span>
                  <span>• Đơn tồn đọng &gt; {alerts.thresholds.staleApplicationsHours}h</span>
                  <span>• AI fallback &ge; {alerts.thresholds.aiFallbackRateThresholdPercent}%</span>
                  <span>• Tài khoản khóa &ge; {alerts.thresholds.lockedAccountsThreshold}</span>
                </div>
              </>
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
};

export default AdminDashboardPage;

