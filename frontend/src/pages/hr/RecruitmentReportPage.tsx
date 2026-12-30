import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import {
    Tooltip as RechartsTooltip,
    BarChart,
    Bar,
    XAxis,
    YAxis,
    CartesianGrid,
    Legend,
    ResponsiveContainer,
} from "recharts";
import {
    Download,
    Eye,
    FileText,
    UserCheck,
    Gift,
    Briefcase,
    Loader2,
    AlertCircle,
    RefreshCw,
    ArrowUpDown,
    ArrowUp,
    ArrowDown,
    Search,
    ChevronLeft,
    ChevronRight,
} from "lucide-react";
import {
    reportApi,
    type CompanyStat,
    type JobStat,
    type RecruitmentReport,
    type RecruitmentReportParams,
} from "../../api/endpoints/report.api";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import { shouldToastInCatch } from "@/utils/jobSafety";

const PAGE_SIZE = 10;
type SortDir = "asc" | "desc";
type JobSortKey = "jobTitle" | "companyName" | "views" | "applications" | "interviews" | "offers" | "hires";
type CompanySortKey = "companyName" | "views" | "applications" | "interviews" | "offers" | "hires";

function compareValues(a: string | number | undefined, b: string | number | undefined, dir: SortDir): number {
    const factor = dir === "asc" ? 1 : -1;
    if (typeof a === "number" || typeof b === "number") {
        return (Number(a ?? 0) - Number(b ?? 0)) * factor;
    }
    return String(a ?? "").localeCompare(String(b ?? ""), "vi") * factor;
}

const FUNNEL_META = [
    { label: "1. Lượt xem JD", color: "#3b82f6", hint: "Tổng lượt xem tin" },
    { label: "2. Ứng tuyển", color: "#eab308", hint: "so với Lượt xem" },
    { label: "3. Phỏng vấn", color: "#f97316", hint: "so với Ứng tuyển" },
    { label: "4. Đề nghị (Offer)", color: "#8b5cf6", hint: "so với Phỏng vấn" },
    { label: "5. Nhận việc", color: "#22c55e", hint: "so với Offer" },
];

const EMPTY_REPORT: RecruitmentReport = {
    totals: { views: 0, applications: 0, interviews: 0, offers: 0, hires: 0 },
    funnel: [
        { step: "Xem JD", count: 0, rate: 0 },
        { step: "Ứng tuyển", count: 0, rate: 0 },
        { step: "Phỏng vấn", count: 0, rate: 0 },
        { step: "Offer", count: 0, rate: 0 },
        { step: "Nhận việc", count: 0, rate: 0 },
    ],
    byJob: [],
    byCompany: [],
    byDay: [],
    availableCompanies: [],
    availableJobs: [],
    availableCourses: [],
    warnings: [],
};

function toLocalDateString(date: Date): string {
    const pad = (n: number) => String(n).padStart(2, "0");
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export default function RecruitmentReportPage() {
    const user = useAuthStore((s) => s.user);
    const role = normalizeRole(user?.role);
    const isStaffOrAdmin = role === "STAFF" || role === "ADMIN";

    const [filters, setFilters] = useState<RecruitmentReportParams>(() => ({
        from: toLocalDateString(new Date(Date.now() - 30 * 24 * 60 * 60 * 1000)),
        to: toLocalDateString(new Date()),
        companyId: "",
        jobId: "",
        courseName: "",
    }));
    const [dateError, setDateError] = useState("");
    const [isExporting, setIsExporting] = useState(false);

    const [jobSearch, setJobSearch] = useState("");
    const [jobSort, setJobSort] = useState<{ key: JobSortKey; dir: SortDir }>({ key: "applications", dir: "desc" });
    const [jobPage, setJobPage] = useState(1);

    const [companySearch, setCompanySearch] = useState("");
    const [companySort, setCompanySort] = useState<{ key: CompanySortKey; dir: SortDir }>({
        key: "applications",
        dir: "desc",
    });
    const [companyPage, setCompanyPage] = useState(1);

    const isInvalidRange = Boolean(filters.from && filters.to && filters.from > filters.to);

    const { data = EMPTY_REPORT, isLoading, isError, isFetching, refetch } = useQuery({
        queryKey: ["recruitment-report", filters],
        queryFn: () => reportApi.getRecruitmentReport(filters).then((res) => res.data ?? EMPTY_REPORT),
        enabled: !isInvalidRange,
    });

    const handleFilterClick = () => {
        if (isInvalidRange) {
            setDateError("Ngày bắt đầu không được lớn hơn ngày kết thúc.");
            return;
        }
        setDateError("");
        void refetch();
    };

    const handleExport = async () => {
        if (isInvalidRange) {
            setDateError("Ngày bắt đầu không được lớn hơn ngày kết thúc.");
            return;
        }
        try {
            setIsExporting(true);
            const blob = await reportApi.exportRecruitmentReport(filters);
            const url = window.URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = `Bao_cao_tuyen_dung_${filters.from}_${filters.to}.xlsx`;
            a.click();
            window.URL.revokeObjectURL(url);
            toast.success("Xuất báo cáo tuyển dụng thành công!");
        } catch (_catchErr) {
            if (shouldToastInCatch(_catchErr)) {
              toast.error("Không thể xuất file Excel. Vui lòng thử lại sau.");
            }
        } finally {
            setIsExporting(false);
        }
    };

    const filteredJobs = useMemo(() => {
        const q = jobSearch.trim().toLowerCase();
        const list = (data.byJob ?? []).filter((job: JobStat) => {
            if (!q) return true;
            return (
                job.jobTitle.toLowerCase().includes(q) ||
                (job.companyName ?? "").toLowerCase().includes(q)
            );
        });
        return [...list].sort((a, b) => compareValues(a[jobSort.key], b[jobSort.key], jobSort.dir));
    }, [data.byJob, jobSearch, jobSort]);

    const filteredCompanies = useMemo(() => {
        const q = companySearch.trim().toLowerCase();
        const list = (data.byCompany ?? []).filter((company: CompanyStat) => {
            if (!q) return true;
            return company.companyName.toLowerCase().includes(q);
        });
        return [...list].sort((a, b) => compareValues(a[companySort.key], b[companySort.key], companySort.dir));
    }, [data.byCompany, companySearch, companySort]);

    if (isLoading) {
        return (
            <Card>
                <CardContent className="flex flex-col items-center justify-center py-16 text-sm text-muted gap-3">
                    <Loader2 className="h-7 w-7 animate-spin text-primary" />
                    <span>Đang tải báo cáo tuyển dụng...</span>
                </CardContent>
            </Card>
        );
    }

    const availableCompanies = data.availableCompanies ?? [];
    const availableJobs = data.availableJobs ?? [];
    const availableCourses = data.availableCourses ?? [];
    const maxFunnelCount = Math.max(...data.funnel.map((item) => item.count), 1);

    const totalJobPages = Math.max(1, Math.ceil(filteredJobs.length / PAGE_SIZE));
    const safeJobPage = Math.min(jobPage, totalJobPages);
    const pagedJobs = filteredJobs.slice((safeJobPage - 1) * PAGE_SIZE, safeJobPage * PAGE_SIZE);

    const totalCompanyPages = Math.max(1, Math.ceil(filteredCompanies.length / PAGE_SIZE));
    const safeCompanyPage = Math.min(companyPage, totalCompanyPages);
    const pagedCompanies = filteredCompanies.slice((safeCompanyPage - 1) * PAGE_SIZE, safeCompanyPage * PAGE_SIZE);

    const toggleJobSort = (key: JobSortKey) => {
        setJobSort((prev) => ({ key, dir: prev.key === key && prev.dir === "desc" ? "asc" : "desc" }));
        setJobPage(1);
    };

    const toggleCompanySort = (key: CompanySortKey) => {
        setCompanySort((prev) => ({ key, dir: prev.key === key && prev.dir === "desc" ? "asc" : "desc" }));
        setCompanyPage(1);
    };

    return (
        <div className="w-full space-y-4">
            <div className="flex flex-col md:flex-row justify-between items-start md:items-center gap-3 border-b border-border pb-3">
                <div>
                    <h1 className="text-xl font-bold text-foreground">Báo cáo tuyển dụng</h1>
                    <p className="mt-0.5 text-xs text-muted">
                        Thống kê hiệu quả tuyển dụng từ lượt xem, ứng tuyển, phỏng vấn, offer đến nhận việc
                    </p>
                </div>
                <div className="flex items-center gap-2">
                    <Button
                        variant="outline"
                        leftIcon={<RefreshCw className="w-4 h-4" />}
                        isLoading={isFetching}
                        onClick={handleFilterClick}
                    >
                        Làm mới
                    </Button>
                    <Button
                        variant="primary"
                        leftIcon={<Download className="w-4 h-4" />}
                        isLoading={isExporting}
                        onClick={() => void handleExport()}
                    >
                        Xuất Excel
                    </Button>
                </div>
            </div>

            <Card>
                <CardContent className="p-4">
                    <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3">
                        <div>
                            <label className="text-xs font-semibold text-muted mb-1 block">Từ ngày</label>
                            <Input
                                type="date"
                                value={filters.from ?? ""}
                                onChange={(e) => {
                                    setFilters({ ...filters, from: e.target.value });
                                    if (dateError) setDateError("");
                                }}
                            />
                        </div>
                        <div>
                            <label className="text-xs font-semibold text-muted mb-1 block">Đến ngày</label>
                            <Input
                                type="date"
                                value={filters.to ?? ""}
                                onChange={(e) => {
                                    setFilters({ ...filters, to: e.target.value });
                                    if (dateError) setDateError("");
                                }}
                            />
                        </div>

                        {isStaffOrAdmin && (
                            <div>
                                <label className="text-xs font-semibold text-muted mb-1 block">Doanh nghiệp</label>
                                <select
                                    aria-label="Lọc theo doanh nghiệp"
                                    value={filters.companyId ?? ""}
                                    onChange={(e) => setFilters({ ...filters, companyId: e.target.value, jobId: "" })}
                                    className="h-10 w-full rounded-lg border border-border bg-surface px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30 focus:border-primary"
                                >
                                    <option value="">Tất cả doanh nghiệp</option>
                                    {availableCompanies.map((c) => (
                                        <option key={c.id} value={c.id}>
                                            {c.label}
                                        </option>
                                    ))}
                                </select>
                            </div>
                        )}

                        <div>
                            <label className="text-xs font-semibold text-muted mb-1 block">Tin tuyển dụng (JD)</label>
                            <select
                                aria-label="Lọc theo JD"
                                value={filters.jobId ?? ""}
                                onChange={(e) => setFilters({ ...filters, jobId: e.target.value })}
                                className="h-10 w-full rounded-lg border border-border bg-surface px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30 focus:border-primary"
                            >
                                <option value="">Tất cả JD</option>
                                {availableJobs.map((j) => (
                                    <option key={j.id} value={j.id}>
                                        {j.label}
                                    </option>
                                ))}
                            </select>
                        </div>

                        {isStaffOrAdmin && (
                            <div>
                                <label className="text-xs font-semibold text-muted mb-1 block">Khoá học ứng viên</label>
                                <select
                                    aria-label="Lọc theo khoá học"
                                    value={filters.courseName ?? ""}
                                    onChange={(e) => setFilters({ ...filters, courseName: e.target.value })}
                                    className="h-10 w-full rounded-lg border border-border bg-surface px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30 focus:border-primary"
                                >
                                    <option value="">Tất cả khoá học</option>
                                    {availableCourses.map((course) => (
                                        <option key={course} value={course}>
                                            {course}
                                        </option>
                                    ))}
                                </select>
                            </div>
                        )}
                    </div>
                </CardContent>
            </Card>

            {(dateError || isInvalidRange) && (
                <p className="text-xs font-medium text-danger" role="alert">
                    {dateError || "Ngày bắt đầu không được lớn hơn ngày kết thúc."}
                </p>
            )}

            {isError && (
                <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-danger flex items-center justify-between">
                    <div className="flex items-center gap-2">
                        <AlertCircle className="h-5 w-5" />
                        <span>Không thể tải dữ liệu báo cáo từ hệ thống.</span>
                    </div>
                    <Button
                        variant="outline"
                        size="sm"
                        leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
                        onClick={() => void refetch()}
                    >
                        Thử lại
                    </Button>
                </div>
            )}

            {(data.warnings ?? []).length > 0 && (
                <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-800 space-y-1">
                    {(data.warnings ?? []).map((warning) => (
                        <div key={warning} className="flex items-center gap-2">
                            <AlertCircle className="h-4 w-4 shrink-0" />
                            <span>{warning}</span>
                        </div>
                    ))}
                </div>
            )}

            <div className="grid grid-cols-2 md:grid-cols-5 gap-4">
                <StatCard title="Lượt xem JD" value={data.totals.views} icon={<Eye className="text-blue-500" />} />
                <StatCard title="Ứng tuyển" value={data.totals.applications} icon={<FileText className="text-yellow-500" />} />
                <StatCard title="Phỏng vấn" value={data.totals.interviews} icon={<UserCheck className="text-orange-500" />} />
                <StatCard title="Offer" value={data.totals.offers} icon={<Gift className="text-purple-500" />} />
                <StatCard title="Nhận việc" value={data.totals.hires} icon={<Briefcase className="text-green-500" />} />
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                <Card>
                    <CardHeader>
                        <CardTitle>Phễu chuyển đổi</CardTitle>
                    </CardHeader>
                    <CardContent className="space-y-4">
                        <div className="space-y-3">
                            {data.funnel.map((item, index) => {
                                const meta = FUNNEL_META[index] ?? {
                                    label: `${index + 1}. ${item.step}`,
                                    color: "#3b82f6",
                                    hint: "tỷ lệ chuyển đổi",
                                };
                                const widthPercent = item.count > 0 ? Math.max((item.count / maxFunnelCount) * 100, 4) : 0;
                                const isCourseBase = Boolean(filters.courseName) && index === 1 && data.totals.views === 0 && item.count > 0;
                                return (
                                    <div key={item.step} className="space-y-1.5">
                                        <div className="flex items-center justify-between text-xs gap-2">
                                            <div className="flex items-center gap-2 font-medium text-foreground">
                                                <span
                                                    className="inline-block h-2.5 w-2.5 rounded-full shrink-0"
                                                    style={{ backgroundColor: meta.color }}
                                                />
                                                <span>{meta.label}</span>
                                            </div>
                                            <div className="flex items-center gap-2 shrink-0">
                                                <span className="font-bold text-sm text-foreground">
                                                    {item.count.toLocaleString()}
                                                </span>
                                                <span className="rounded-md bg-slate-50 border border-border/60 px-1.5 py-0.5 text-[11px] text-muted">
                                                    {index === 0
                                                        ? (item.count > 0 ? "100% mốc" : "0%")
                                                        : isCourseBase
                                                            ? "100% (mốc theo khoá)"
                                                            : `${item.rate}% ${meta.hint}`}
                                                </span>
                                            </div>
                                        </div>
                                        <div className="h-6 w-full rounded-md bg-slate-50 border border-border/60 overflow-hidden flex items-center px-1">
                                            {widthPercent > 0 && (
                                                <div
                                                    className="h-4 rounded transition-all duration-300"
                                                    style={{
                                                        width: `${widthPercent}%`,
                                                        backgroundColor: meta.color,
                                                    }}
                                                />
                                            )}
                                        </div>
                                    </div>
                                );
                            })}
                        </div>
                        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 pt-3 border-t border-border text-center text-xs">
                            {data.funnel.map((item, index) => {
                                const meta = FUNNEL_META[index];
                                return (
                                    <div key={item.step} className="rounded-lg bg-slate-50 border border-border/60 p-2">
                                        <div className="font-medium text-muted flex items-center justify-center gap-1.5">
                                            <span
                                                className="inline-block h-2 w-2 rounded-full shrink-0"
                                                style={{ backgroundColor: meta?.color ?? "#3b82f6" }}
                                            />
                                            <span>{item.step}</span>
                                        </div>
                                        <div className="font-bold text-foreground mt-0.5">{item.count.toLocaleString()}</div>
                                        <div className="text-muted">{item.rate}%</div>
                                    </div>
                                );
                            })}
                        </div>
                        {Boolean(filters.courseName) && (
                            <p className="text-xs text-muted">
                                Lưu ý: Lượt xem JD không gắn theo khoá học nên bước Ứng tuyển được tính làm mốc 100% khi lọc theo khoá.
                            </p>
                        )}
                    </CardContent>
                </Card>

                <Card>
                    <CardHeader>
                        <CardTitle>Xu hướng theo ngày</CardTitle>
                    </CardHeader>
                    <CardContent className="h-80">
                        {data.byDay.length === 0 ? (
                            <div className="flex h-full items-center justify-center text-sm text-muted">
                                Không có dữ liệu phát sinh trong khoảng thời gian đã chọn.
                            </div>
                        ) : (
                            <ResponsiveContainer width="100%" height="100%">
                                <BarChart data={data.byDay}>
                                    <CartesianGrid strokeDasharray="3 3" />
                                    <XAxis dataKey="date" />
                                    <YAxis allowDecimals={false} />
                                    <RechartsTooltip />
                                    <Legend />
                                    <Bar dataKey="views" name="Lượt xem" fill="#3b82f6" radius={[4, 4, 0, 0]} />
                                    <Bar dataKey="applications" name="Ứng tuyển" fill="#eab308" radius={[4, 4, 0, 0]} />
                                    <Bar dataKey="interviews" name="Phỏng vấn" fill="#f97316" radius={[4, 4, 0, 0]} />
                                    <Bar dataKey="offers" name="Offer" fill="#8b5cf6" radius={[4, 4, 0, 0]} />
                                    <Bar dataKey="hires" name="Nhận việc" fill="#22c55e" radius={[4, 4, 0, 0]} />
                                </BarChart>
                            </ResponsiveContainer>
                        )}
                    </CardContent>
                </Card>
            </div>

            <Card>
                <CardHeader className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                    <CardTitle>
                        Thống kê theo JD
                        <span className="ml-2 text-xs font-normal text-muted">({filteredJobs.length})</span>
                    </CardTitle>
                    <div className="relative w-full sm:w-64">
                        <Search className="w-4 h-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                        <Input
                            value={jobSearch}
                            onChange={(e) => {
                                setJobSearch(e.target.value);
                                setJobPage(1);
                            }}
                            placeholder="Tìm nhanh theo JD, công ty..."
                            className="pl-9 h-9 text-sm"
                        />
                    </div>
                </CardHeader>
                <CardContent className="p-0">
                    <div className="overflow-x-auto">
                        <table className="w-full text-sm text-left">
                            <thead className="border-b border-border bg-slate-50 text-xs font-semibold uppercase text-muted">
                                <tr>
                                    <SortableHeader label="Tên JD" sortKey="jobTitle" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} className="px-5 py-3.5" />
                                    {isStaffOrAdmin && (
                                        <SortableHeader label="Doanh nghiệp" sortKey="companyName" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} />
                                    )}
                                    <SortableHeader label="Lượt xem" sortKey="views" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} align="center" />
                                    <SortableHeader label="Ứng tuyển" sortKey="applications" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} align="center" />
                                    <SortableHeader label="Phỏng vấn" sortKey="interviews" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} align="center" />
                                    <SortableHeader label="Offer" sortKey="offers" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} align="center" />
                                    <SortableHeader label="Nhận việc" sortKey="hires" activeKey={jobSort.key} dir={jobSort.dir} onSort={toggleJobSort} align="center" />
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-border">
                                {pagedJobs.length === 0 ? (
                                    <tr>
                                        <td
                                            colSpan={isStaffOrAdmin ? 7 : 6}
                                            className="p-8 text-center text-muted"
                                        >
                                            {jobSearch.trim()
                                                ? "Không tìm thấy JD phù hợp với từ khoá."
                                                : "Không có dữ liệu trong khoảng thời gian đã chọn."}
                                        </td>
                                    </tr>
                                ) : (
                                    pagedJobs.map((job) => (
                                        <tr
                                            key={job.jobId}
                                            className="hover:bg-slate-50/60 transition-colors"
                                        >
                                            <td className="px-5 py-4 font-semibold text-foreground">{job.jobTitle}</td>
                                            {isStaffOrAdmin && (
                                                <td className="px-4 py-4 text-muted">{job.companyName || "—"}</td>
                                            )}
                                            <td className="px-4 py-4 text-center font-semibold text-blue-600">{job.views}</td>
                                            <td className="px-4 py-4 text-center text-foreground">{job.applications}</td>
                                            <td className="px-4 py-4 text-center text-foreground">{job.interviews}</td>
                                            <td className="px-4 py-4 text-center text-foreground">{job.offers}</td>
                                            <td className="px-4 py-4 text-center font-semibold text-emerald-600">{job.hires}</td>
                                        </tr>
                                    ))
                                )}
                            </tbody>
                        </table>
                    </div>
                    <TablePagination
                        page={safeJobPage}
                        totalPages={totalJobPages}
                        totalItems={filteredJobs.length}
                        onPageChange={setJobPage}
                    />
                </CardContent>
            </Card>

            {isStaffOrAdmin && (
                <Card>
                    <CardHeader className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                        <CardTitle>
                            Thống kê theo doanh nghiệp
                            <span className="ml-2 text-xs font-normal text-muted">({filteredCompanies.length})</span>
                        </CardTitle>
                        <div className="relative w-full sm:w-64">
                            <Search className="w-4 h-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                            <Input
                                value={companySearch}
                                onChange={(e) => {
                                    setCompanySearch(e.target.value);
                                    setCompanyPage(1);
                                }}
                                placeholder="Tìm nhanh theo doanh nghiệp..."
                                className="pl-9 h-9 text-sm"
                            />
                        </div>
                    </CardHeader>
                    <CardContent className="p-0">
                        <div className="overflow-x-auto">
                            <table className="w-full text-sm text-left">
                                <thead className="border-b border-border bg-slate-50 text-xs font-semibold uppercase text-muted">
                                    <tr>
                                        <SortableHeader label="Doanh nghiệp" sortKey="companyName" activeKey={companySort.key} dir={companySort.dir} onSort={toggleCompanySort} className="px-5 py-3.5" />
                                        <SortableHeader label="Lượt xem" sortKey="views" activeKey={companySort.key} dir={companySort.dir} onSort={toggleCompanySort} align="center" />
                                        <SortableHeader label="Ứng tuyển" sortKey="applications" activeKey={companySort.key} dir={companySort.dir} onSort={toggleCompanySort} align="center" />
                                        <SortableHeader label="Phỏng vấn" sortKey="interviews" activeKey={companySort.key} dir={companySort.dir} onSort={toggleCompanySort} align="center" />
                                        <SortableHeader label="Offer" sortKey="offers" activeKey={companySort.key} dir={companySort.dir} onSort={toggleCompanySort} align="center" />
                                        <SortableHeader label="Nhận việc" sortKey="hires" activeKey={companySort.key} dir={companySort.dir} onSort={toggleCompanySort} align="center" />
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-border">
                                    {pagedCompanies.length === 0 ? (
                                        <tr>
                                            <td colSpan={6} className="p-8 text-center text-muted">
                                                {companySearch.trim()
                                                    ? "Không tìm thấy doanh nghiệp phù hợp với từ khoá."
                                                    : "Không có dữ liệu doanh nghiệp trong khoảng thời gian đã chọn."}
                                            </td>
                                        </tr>
                                    ) : (
                                        pagedCompanies.map((company) => (
                                            <tr
                                                key={company.companyId}
                                                className="hover:bg-slate-50/60 transition-colors"
                                            >
                                                <td className="px-5 py-4 font-semibold text-foreground">
                                                    {company.companyName}
                                                </td>
                                                <td className="px-4 py-4 text-center font-semibold text-blue-600">
                                                    {company.views}
                                                </td>
                                                <td className="px-4 py-4 text-center text-foreground">
                                                    {company.applications}
                                                </td>
                                                <td className="px-4 py-4 text-center text-foreground">
                                                    {company.interviews}
                                                </td>
                                                <td className="px-4 py-4 text-center text-foreground">
                                                    {company.offers}
                                                </td>
                                                <td className="px-4 py-4 text-center font-semibold text-emerald-600">
                                                    {company.hires}
                                                </td>
                                            </tr>
                                        ))
                                    )}
                                </tbody>
                            </table>
                        </div>
                        <TablePagination
                            page={safeCompanyPage}
                            totalPages={totalCompanyPages}
                            totalItems={filteredCompanies.length}
                            onPageChange={setCompanyPage}
                        />
                    </CardContent>
                </Card>
            )}
        </div>
    );
}

function SortableHeader<T extends string>({
    label,
    sortKey,
    activeKey,
    dir,
    onSort,
    align = "left",
    className = "px-4 py-3.5",
}: {
    label: string;
    sortKey: T;
    activeKey: T;
    dir: SortDir;
    onSort: (key: T) => void;
    align?: "left" | "center";
    className?: string;
}) {
    const isActive = activeKey === sortKey;
    const Icon = !isActive ? ArrowUpDown : dir === "asc" ? ArrowUp : ArrowDown;
    return (
        <th className={className}>
            <button
                type="button"
                onClick={() => onSort(sortKey)}
                className={`inline-flex items-center gap-1 font-semibold uppercase hover:text-foreground transition-colors ${
                    align === "center" ? "justify-center w-full" : ""
                } ${isActive ? "text-foreground" : ""}`}
            >
                <span>{label}</span>
                <Icon className="h-3.5 w-3.5 shrink-0" />
            </button>
        </th>
    );
}

function TablePagination({
    page,
    totalPages,
    totalItems,
    onPageChange,
}: {
    page: number;
    totalPages: number;
    totalItems: number;
    onPageChange: (next: number) => void;
}) {
    if (totalItems <= PAGE_SIZE) {
        return null;
    }
    const start = (page - 1) * PAGE_SIZE + 1;
    const end = Math.min(page * PAGE_SIZE, totalItems);
    return (
        <div className="flex flex-col sm:flex-row items-center justify-between gap-2 border-t border-border px-5 py-3 text-xs text-muted">
            <span>
                Hiển thị {start}–{end} / {totalItems} dòng
            </span>
            <div className="flex items-center gap-2">
                <Button
                    variant="outline"
                    size="sm"
                    disabled={page <= 1}
                    leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                    onClick={() => onPageChange(page - 1)}
                >
                    Trước
                </Button>
                <span className="font-medium text-foreground px-2">
                    Trang {page} / {totalPages}
                </span>
                <Button
                    variant="outline"
                    size="sm"
                    disabled={page >= totalPages}
                    rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                    onClick={() => onPageChange(page + 1)}
                >
                    Sau
                </Button>
            </div>
        </div>
    );
}

function StatCard({ title, value, icon }: { title: string; value: number; icon: React.ReactNode }) {
    return (
        <Card>
            <CardContent className="p-4 flex items-center justify-between">
                <div>
                    <p className="text-sm font-medium text-muted">{title}</p>
                    <p className="text-2xl font-bold text-foreground mt-1">{value.toLocaleString()}</p>
                </div>
                <div className="p-2.5 bg-slate-50 border border-border/60 rounded-lg">{icon}</div>
            </CardContent>
        </Card>
    );
}
