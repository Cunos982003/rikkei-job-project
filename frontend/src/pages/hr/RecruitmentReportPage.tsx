import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
// SỬA LẠI ĐƯỜNG DẪN IMPORT: Chuyển từ ui/ sang common/
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import {
    FunnelChart,
    Funnel,
    LabelList,
    Tooltip as RechartsTooltip,
    BarChart,
    Bar,
    XAxis,
    YAxis,
    CartesianGrid,
    Legend,
    ResponsiveContainer,
    Cell,
} from "recharts";
import { Download, Filter, Eye, FileText, UserCheck, Gift, Briefcase, Loader2 } from "lucide-react";
// SỬA LẠI ĐƯỜNG DẪN IMPORT API
import { reportApi, type RecruitmentReportParams } from "../../api/endpoints/report.api";

const COLORS = ["#ef4444", "#f97316", "#eab308", "#22c55e", "#3b82f6"];

// Dữ liệu giả lập (Phòng trường hợp Backend chưa trả về dữ liệu)
const MOCK_DATA = {
    totals: { views: 1250, applications: 320, interviews: 85, offers: 25, hires: 15 },
    funnel: [
        { step: "Xem JD", count: 1250, rate: 100 },
        { step: "Ứng tuyển", count: 320, rate: 25.6 },
        { step: "Phỏng vấn", count: 85, rate: 26.5 },
        { step: "Offer", count: 25, rate: 29.4 },
        { step: "Nhận việc", count: 15, rate: 60 },
    ],
    byDay: [
        { date: "01/11", applications: 20, hires: 2 },
        { date: "05/11", applications: 35, hires: 5 },
        { date: "10/11", applications: 40, hires: 3 },
        { date: "15/11", applications: 25, hires: 4 },
        { date: "20/11", applications: 50, hires: 1 },
    ],
    byJob: [
        { jobId: "1", jobTitle: "Thực tập sinh Java Backend", views: 500, applications: 150, interviews: 40, offers: 10, hires: 8 },
        { jobId: "2", jobTitle: "Frontend ReactJS", views: 450, applications: 120, interviews: 30, offers: 12, hires: 5 },
        { jobId: "3", jobTitle: "DevOps Engineer", views: 300, applications: 50, interviews: 15, offers: 3, hires: 2 },
    ],
    byCompany: [],
};

function toLocalDateString(date: Date): string {
    const pad = (n: number) => String(n).padStart(2, "0");
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export default function RecruitmentReportPage() {
    const [filters, setFilters] = useState<RecruitmentReportParams>(() => ({
        from: toLocalDateString(new Date(Date.now() - 30 * 24 * 60 * 60 * 1000)),
        to: toLocalDateString(new Date()),
    }));
    const [dateError, setDateError] = useState("");
    const [isExporting, setIsExporting] = useState(false);

    const isInvalidRange = Boolean(filters.from && filters.to && filters.from > filters.to);

    // FIX LỖI: Đã dùng isLoading trong giao diện bên dưới
    const { data = MOCK_DATA, isLoading, isError, isFetching, refetch } = useQuery({
        queryKey: ["recruitment-report", filters],
        queryFn: () => reportApi.getRecruitmentReport(filters).then((res) => res.data),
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
        } catch {
            toast.error("Không thể xuất file Excel. Vui lòng thử lại sau.");
        } finally {
            setIsExporting(false);
        }
    };

    // Hiển thị Loading
    if (isLoading) {
        return (
            <div className="flex items-center justify-center min-h-[400px]">
                <Loader2 className="h-8 w-8 animate-spin text-red-600" />
            </div>
        );
    }

    return (
        <div className="container mx-auto py-8 px-4 max-w-7xl space-y-6">
            {/* Header & Bộ lọc */}
            <div className="flex flex-col md:flex-row justify-between items-start md:items-center gap-4 bg-white p-6 rounded-xl shadow-sm border">
                <div>
                    <h1 className="text-2xl font-bold text-gray-900">Báo cáo tuyển dụng</h1>
                    <p className="text-sm text-gray-500 mt-1">Thống kê hiệu quả tuyển dụng theo thời gian</p>
                </div>
                <div className="flex flex-wrap items-end gap-3">
                    <div className="w-full sm:w-auto">
                        <label className="text-xs font-medium text-gray-500 mb-1 block">Từ ngày</label>
                        <Input
                            type="date"
                            value={filters.from}
                            onChange={(e) => {
                                setFilters({ ...filters, from: e.target.value });
                                if (dateError) setDateError("");
                            }}
                        />
                    </div>
                    <div className="w-full sm:w-auto">
                        <label className="text-xs font-medium text-gray-500 mb-1 block">Đến ngày</label>
                        <Input
                            type="date"
                            value={filters.to}
                            onChange={(e) => {
                                setFilters({ ...filters, to: e.target.value });
                                if (dateError) setDateError("");
                            }}
                        />
                    </div>
                    <Button variant="outline" className="gap-2" isLoading={isFetching} onClick={handleFilterClick}>
                        <Filter className="w-4 h-4" /> Lọc
                    </Button>
                    <Button className="bg-red-600 hover:bg-red-700 text-white gap-2" isLoading={isExporting} onClick={() => void handleExport()}>
                        <Download className="w-4 h-4" /> Xuất Excel
                    </Button>
                </div>
            </div>
            {(dateError || isInvalidRange) && (
                <p className="text-xs font-medium text-danger" role="alert">
                    {dateError || "Ngày bắt đầu không được lớn hơn ngày kết thúc."}
                </p>
            )}

            {isError && (
                <div className="bg-yellow-50 text-yellow-800 p-4 rounded-lg text-sm border border-yellow-200">
                    Lưu ý: Đang hiển thị dữ liệu mẫu do chưa kết nối được với Backend.
                </div>
            )}

            {/* Thẻ số tổng */}
            <div className="grid grid-cols-2 md:grid-cols-5 gap-4">
                <StatCard title="Lượt xem JD" value={data.totals.views} icon={<Eye className="text-blue-500" />} />
                <StatCard title="Ứng tuyển" value={data.totals.applications} icon={<FileText className="text-yellow-500" />} />
                <StatCard title="Phỏng vấn" value={data.totals.interviews} icon={<UserCheck className="text-orange-500" />} />
                <StatCard title="Offer" value={data.totals.offers} icon={<Gift className="text-purple-500" />} />
                <StatCard title="Nhận việc" value={data.totals.hires} icon={<Briefcase className="text-green-500" />} />
            </div>

            {/* Biểu đồ */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                {/* Phễu */}
                <Card>
                    <CardHeader>
                        <CardTitle>Phễu chuyển đổi</CardTitle>
                    </CardHeader>
                    <CardContent className="h-80">
                        <ResponsiveContainer width="100%" height="100%">
                            <FunnelChart>
                                <RechartsTooltip />
                                <Funnel dataKey="count" data={data.funnel} isAnimationActive>
                                    <LabelList position="right" fill="#000" stroke="none" dataKey="step" />
                                    {/* FIX LỖI: Đổi (entry, index) thành (_, index) vì entry không được dùng */}
                                    {data.funnel.map((_, index) => (
                                        <Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />
                                    ))}
                                </Funnel>
                            </FunnelChart>
                        </ResponsiveContainer>
                    </CardContent>
                </Card>

                {/* Theo ngày */}
                <Card>
                    <CardHeader>
                        <CardTitle>Xu hướng theo ngày</CardTitle>
                    </CardHeader>
                    <CardContent className="h-80">
                        <ResponsiveContainer width="100%" height="100%">
                            <BarChart data={data.byDay}>
                                <CartesianGrid strokeDasharray="3 3" />
                                <XAxis dataKey="date" />
                                <YAxis />
                                <RechartsTooltip />
                                <Legend />
                                <Bar dataKey="applications" name="Ứng tuyển" fill="#eab308" radius={[4, 4, 0, 0]} />
                                <Bar dataKey="hires" name="Nhận việc" fill="#22c55e" radius={[4, 4, 0, 0]} />
                            </BarChart>
                        </ResponsiveContainer>
                    </CardContent>
                </Card>
            </div>

            {/* Bảng theo JD */}
            <Card>
                <CardHeader>
                    <CardTitle>Thống kê theo JD</CardTitle>
                </CardHeader>
                <CardContent className="p-0">
                    <div className="overflow-x-auto">
                        <table className="w-full text-sm text-left">
                            <thead className="bg-gray-50 border-b">
                            <tr>
                                <th className="p-4 font-medium">Tên JD</th>
                                <th className="p-4 font-medium text-center">Lượt xem</th>
                                <th className="p-4 font-medium text-center">Ứng tuyển</th>
                                <th className="p-4 font-medium text-center">Phỏng vấn</th>
                                <th className="p-4 font-medium text-center">Offer</th>
                                <th className="p-4 font-medium text-center">Nhận việc</th>
                            </tr>
                            </thead>
                            <tbody>
                            {data.byJob.map((job) => (
                                <tr key={job.jobId} className="border-b last:border-0 hover:bg-gray-50 transition-colors">
                                    <td className="p-4 font-medium text-gray-900">{job.jobTitle}</td>
                                    <td className="p-4 text-center font-semibold text-blue-600">{job.views}</td>
                                    <td className="p-4 text-center">{job.applications}</td>
                                    <td className="p-4 text-center">{job.interviews}</td>
                                    <td className="p-4 text-center">{job.offers}</td>
                                    <td className="p-4 text-center font-semibold text-green-600">{job.hires}</td>
                                </tr>
                            ))}
                            </tbody>
                        </table>
                    </div>
                </CardContent>
            </Card>
        </div>
    );
}

function StatCard({ title, value, icon }: { title: string; value: number; icon: React.ReactNode }) {
    return (
        <Card className="shadow-sm">
            <CardContent className="p-4 flex items-center justify-between">
                <div>
                    <p className="text-sm font-medium text-gray-500">{title}</p>
                    <p className="text-2xl font-bold text-gray-900 mt-1">{value.toLocaleString()}</p>
                </div>
                <div className="p-2 bg-gray-50 rounded-lg">{icon}</div>
            </CardContent>
        </Card>
    );
}