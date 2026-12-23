import { useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ArrowLeft, CheckCircle2, MessageSquare, BarChart3, Award, RefreshCw, AlertCircle } from "lucide-react";
import { InternHeaderBanner } from "@/components/hr/InternHeaderBanner";
import { internshipsApi } from "@/api/endpoints/internships.api";
import { useSmartBack } from "@/hooks/useSmartBack";
import {
    ResponsiveContainer,
    BarChart,
    Bar,
    XAxis,
    YAxis,
    CartesianGrid,
    Tooltip as RechartsTooltip,
} from "recharts";

function formatDate(value?: string | null): string {
    if (!value) return "Chưa cập nhật";
    const parsed = new Date(value);
    if (Number.isNaN(parsed.getTime())) return value;
    return parsed.toLocaleDateString("vi-VN");
}

export default function HrInternDetailPage() {
    const { userId } = useParams<{ userId: string }>();
    const handleBack = useSmartBack("/hr/interns");

    const { data, isLoading, isError, error, refetch } = useQuery({
        queryKey: ["company", "intern", userId],
        queryFn: () => internshipsApi.getCompanyInternDetail(userId!),
        enabled: Boolean(userId),
        retry: false,
    });

    const detail = data?.data;
    const statusCode = (error as { response?: { status?: number } } | null)?.response?.status;

    if (isLoading) {
        return (
            <div className="container mx-auto py-8 px-4 max-w-5xl space-y-6">
                <Skeleton className="h-6 w-40" />
                <Skeleton className="h-32 w-full rounded-xl" />
                <Skeleton className="h-64 w-full rounded-xl" />
                <Skeleton className="h-48 w-full rounded-xl" />
            </div>
        );
    }

    if (statusCode === 404 || (!isError && !detail)) {
        return (
            <div className="container mx-auto py-20 text-center">
                <h1 className="text-6xl font-bold text-red-600 mb-4">404</h1>
                <h2 className="text-2xl font-semibold text-foreground mb-2">Không tìm thấy thực tập sinh</h2>
                <p className="text-muted mb-8">
                    Thực tập sinh này không tồn tại hoặc không thuộc doanh nghiệp của bạn.
                </p>
                <button
                    type="button"
                    onClick={handleBack}
                    className="bg-red-600 text-white px-6 py-2 rounded-lg hover:bg-red-700 transition"
                >
                    Quay lại danh sách
                </button>
            </div>
        );
    }

    if (isError || !detail) {
        return (
            <div className="container mx-auto py-16 px-4 max-w-xl text-center space-y-4">
                <AlertCircle className="w-10 h-10 text-red-500 mx-auto" />
                <p className="text-sm font-medium text-foreground">
                    Không thể tải thông tin chi tiết thực tập sinh.
                </p>
                <div className="flex items-center justify-center gap-2">
                    <button
                        type="button"
                        onClick={handleBack}
                        className="border border-border px-4 py-2 rounded-lg text-sm hover:bg-slate-50"
                    >
                        Quay lại
                    </button>
                    <button
                        type="button"
                        onClick={() => void refetch()}
                        className="inline-flex items-center gap-2 bg-red-600 text-white px-4 py-2 rounded-lg text-sm hover:bg-red-700"
                    >
                        <RefreshCw className="w-4 h-4" /> Thử lại
                    </button>
                </div>
            </div>
        );
    }

    const chartData = detail.weeklyTasks ?? [];
    const tasks = detail.tasks ?? [];
    const averageScale = detail.averageScore != null && Number(detail.averageScore) > 10 ? 100 : 10;

    return (
        <div className="container mx-auto py-8 px-4 max-w-5xl space-y-6">
            <button
                type="button"
                onClick={handleBack}
                className="flex items-center gap-2 text-muted hover:text-red-600 transition-colors"
            >
                <ArrowLeft className="w-4 h-4" /> Quay lại danh sách
            </button>

            <InternHeaderBanner
                internName={detail.internName}
                batchName={detail.batchName || detail.batchId}
                mentorEmail={detail.mentorEmail || "Chưa phân công"}
                finalScore={detail.finalScore ?? null}
                status={detail.status}
            />

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                <Card className="shadow-sm">
                    <CardContent className="p-4 flex items-center justify-between">
                        <div>
                            <p className="text-xs font-medium text-muted">Task đã nghiệm thu</p>
                            <p className="text-2xl font-bold text-foreground mt-1">{detail.acceptedTasksCount}</p>
                        </div>
                        <CheckCircle2 className="w-6 h-6 text-blue-600" />
                    </CardContent>
                </Card>
                <Card className="shadow-sm">
                    <CardContent className="p-4 flex items-center justify-between">
                        <div>
                            <p className="text-xs font-medium text-muted">Điểm trung bình task</p>
                            <p className="text-2xl font-bold text-foreground mt-1">
                                {detail.averageScore != null ? `${detail.averageScore}/${averageScale}` : "—"}
                            </p>
                        </div>
                        <Award className="w-6 h-6 text-amber-500" />
                    </CardContent>
                </Card>
                <Card className="shadow-sm">
                    <CardContent className="p-4 flex items-center justify-between">
                        <div>
                            <p className="text-xs font-medium text-muted">Trạng thái kỳ thực tập</p>
                            <p className="text-lg font-bold text-foreground mt-1">
                                {detail.status || (detail.finalScore != null ? "Đã có điểm" : "Đang thực tập")}
                            </p>
                        </div>
                        <BarChart3 className="w-6 h-6 text-emerald-600" />
                    </CardContent>
                </Card>
            </div>

            <Card className="shadow-sm">
                <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                        <BarChart3 className="w-5 h-5 text-red-600" /> Số task nghiệm thu theo tuần
                    </CardTitle>
                </CardHeader>
                <CardContent className="h-64">
                    {chartData.length === 0 ? (
                        <div className="flex h-full items-center justify-center text-sm text-muted">
                            Chưa có task nào được nghiệm thu.
                        </div>
                    ) : (
                        <ResponsiveContainer width="100%" height="100%">
                            <BarChart data={chartData}>
                                <CartesianGrid strokeDasharray="3 3" />
                                <XAxis dataKey="week" />
                                <YAxis allowDecimals={false} />
                                <RechartsTooltip />
                                <Bar dataKey="count" name="Task nghiệm thu" fill="#dc2626" radius={[4, 4, 0, 0]} />
                            </BarChart>
                        </ResponsiveContainer>
                    )}
                </CardContent>
            </Card>

            <Card className="shadow-sm">
                <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                        <MessageSquare className="w-5 h-5 text-red-600" /> Nhận xét từ Mentor (DG-01)
                    </CardTitle>
                </CardHeader>
                <CardContent>
                    <p className="text-foreground italic bg-slate-50 p-4 rounded-lg border border-border">
                        {detail.mentorComment ? `"${detail.mentorComment}"` : "Chưa có nhận xét từ mentor."}
                    </p>
                </CardContent>
            </Card>

            <Card className="shadow-sm">
                <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                        <CheckCircle2 className="w-5 h-5 text-red-600" /> Danh sách Task nghiệm thu ({tasks.length})
                    </CardTitle>
                </CardHeader>
                <CardContent className="p-0 overflow-x-auto">
                    <table className="w-full min-w-[480px] text-sm text-left">
                        <thead className="bg-slate-50 border-b border-border text-xs uppercase text-muted">
                            <tr>
                                <th className="p-4 font-semibold">Tên Task</th>
                                <th className="p-4 font-semibold text-center">Điểm</th>
                                <th className="p-4 font-semibold">Ngày nghiệm thu</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-border">
                            {tasks.length === 0 ? (
                                <tr>
                                    <td colSpan={3} className="p-8 text-center text-muted">
                                        Chưa có task nghiệm thu nào.
                                    </td>
                                </tr>
                            ) : (
                                tasks.map((task) => {
                                    const taskScale = task.score != null && Number(task.score) > 10 ? 100 : 10;
                                    return (
                                        <tr key={task.id} className="hover:bg-slate-50/60 transition-colors">
                                            <td className="p-4 font-medium text-foreground">{task.title}</td>
                                            <td className="p-4 text-center text-blue-600 font-bold">
                                                {task.score != null ? `${task.score}/${taskScale}` : "—"}
                                            </td>
                                            <td className="p-4 text-muted">{formatDate(task.acceptedAt)}</td>
                                        </tr>
                                    );
                                })
                            )}
                        </tbody>
                    </table>
                </CardContent>
            </Card>
        </div>
    );
}
