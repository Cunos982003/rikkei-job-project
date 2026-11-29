import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/common/Card";
import { Button } from "@/components/common/Button";
import { Input } from "@/components/common/Input";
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
import { Download, Filter, Eye, FileText, UserCheck, Gift, Briefcase } from "lucide-react";
import { reportApi, type RecruitmentReportParams } from "@/api/endpoints/report.api";

const COLORS = ["#ef4444", "#f97316", "#eab308", "#22c55e", "#3b82f6"];

export default function RecruitmentReportPage() {
    const [filters, setFilters] = useState<RecruitmentReportParams>({
        from: new Date(Date.now() - 30 * 24 * 60 * 60 * 1000).toISOString().split("T")[0],
        to: new Date().toISOString().split("T")[0],
    });

    const { data, isLoading, isError } = useQuery({
        queryKey: ["recruitment-report", filters],
        queryFn: () => reportApi.getRecruitmentReport(filters).then(res => res.data),
    });

    const handleExport = async () => {
        try {
            const blob = await reportApi.exportRecruitmentReport(filters);
            const url = window.URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = `Bao_cao_tuyen_dung_${filters.from}_${filters.to}.xlsx`;
            a.click();
            window.URL.revokeObjectURL(url);
        } catch (error) {
            alert("Lỗi khi xuất file Excel");
        }
    };

    if (isLoading) return <div className="p-8 text-center">Đang tải báo cáo...</div>;
    if (isError || !data) return <div className="p-8 text-center text-red-500">Không có dữ liệu báo cáo</div>;

    return (
        <div className="container mx-auto py-8 px-4 max-w-7xl space-y-6">
            {/* Header & Bộ lọc */}
            <div className="flex flex-col md:flex-row justify-between items-start md:items-center gap-4 bg-white p-6 rounded-xl shadow-sm border">
                <div>
                    <h1 className="text-2xl font-bold text-gray-900">Báo cáo tuyển dụng</h1>
                    <p className="text-sm text-gray-500 mt-1">Thống kê hiệu quả tuyển dụng theo thời gian</p>
                </div>
                <div className="flex flex-wrap items-end gap-3">
                    <Input
                        type="date"
                        label="Từ ngày"
                        value={filters.from}
                        onChange={(e) => setFilters({ ...filters, from: e.target.value })}
                    />
                    <Input
                        type="date"
                        label="Đến ngày"
                        value={filters.to}
                        onChange={(e) => setFilters({ ...filters, to: e.target.value })}
                    />
                    <Button variant="outline" leftIcon={<Filter className="w-4 h-4" />} onClick={() => {}}>
                        Lọc
                    </Button>
                    <Button variant="primary" leftIcon={<Download className="w-4 h-4" />} onClick={handleExport}>
                        Xuất Excel
                    </Button>
                </div>
            </div>

            {/* Thẻ số tổng */}
            <div className="grid grid-cols-2 md:grid-cols-5 gap-4">
                <StatCard title="Lượt xem JD" value={data.totals.views} icon={<Eye className="text-blue-500" />} />
                <StatCard title="Ứng tuyển" value={data.totals.applications} icon={<FileText className="text-yellow-500" />} />
                <StatCard title="Phỏng vấn" value={data.totals.interviews} icon={<UserCheck className="text-orange-500" />} />
                <StatCard title="Offer" value={data.totals.offers} icon={<Gift className="text-purple-500" />} />
                <StatCard title="Nhận việc" value={data.totals.hires} icon={<Briefcase className="text-green-500" />} />
            </div>

            {/* Biểu đồ Phễu và Biểu đồ theo ngày */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                <Card>
                    <CardHeader><CardTitle>Phễu chuyển đổi</CardTitle></CardHeader>
                    <CardContent className="h-80">
                        <ResponsiveContainer width="100%" height="100%">
                            <FunnelChart>
                                <RechartsTooltip />
                                <Funnel dataKey="count" data={data.funnel} isAnimationActive>
                                    <LabelList position="right" fill="#000" stroke="none" dataKey="step" />
                                    {data.funnel.map((_entry, index) => (
                                        <Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />
                                    ))}
                                </Funnel>
                            </FunnelChart>
                        </ResponsiveContainer>
                    </CardContent>
                </Card>

                <Card>
                    <CardHeader><CardTitle>Xu hướng theo ngày</CardTitle></CardHeader>
                    <CardContent className="h-80">
                        <ResponsiveContainer width="100%" height="100%">
                            <BarChart data={data.byDay}>
                                <CartesianGrid strokeDasharray="3 3" />
                                <XAxis dataKey="date" />
                                <YAxis />
                                <RechartsTooltip />
                                <Legend />
                                <Bar dataKey="applications" name="Ứng tuyển" fill="#eab308" />
                                <Bar dataKey="hires" name="Nhận việc" fill="#22c55e" />
                            </BarChart>
                        </ResponsiveContainer>
                    </CardContent>
                </Card>
            </div>

            {/* Bảng theo JD */}
            <Card>
                <CardHeader><CardTitle>Thống kê theo JD</CardTitle></CardHeader>
                <CardContent className="p-0">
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
                            <tr key={job.jobId} className="border-b last:border-0 hover:bg-gray-50">
                                <td className="p-4 font-medium">{job.jobTitle}</td>
                                <td className="p-4 text-center">{job.views}</td>
                                <td className="p-4 text-center">{job.applications}</td>
                                <td className="p-4 text-center">{job.interviews}</td>
                                <td className="p-4 text-center">{job.offers}</td>
                                <td className="p-4 text-center">{job.hires}</td>
                            </tr>
                        ))}
                        </tbody>
                    </table>
                </CardContent>
            </Card>
        </div>
    );
}

function StatCard({ title, value, icon }: { title: string; value: number; icon: React.ReactNode }) {
    return (
        <Card>
            <CardContent className="p-4 flex items-center justify-between">
                <div>
                    <p className="text-sm text-gray-500">{title}</p>
                    <p className="text-2xl font-bold text-gray-900">{value}</p>
                </div>
                <div className="p-2 bg-gray-50 rounded-lg">{icon}</div>
            </CardContent>
        </Card>
    );
}