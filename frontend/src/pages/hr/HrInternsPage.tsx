import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Users, ChevronRight, Clock, CheckCircle2, AlertCircle, RefreshCw } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { internshipsApi } from "@/api/endpoints/internships.api";

export default function HrInternsPage() {
    const navigate = useNavigate();

    const { data, isLoading, isError, refetch, isFetching } = useQuery({
        queryKey: ["company", "interns"],
        queryFn: () => internshipsApi.getCompanyInterns(),
        staleTime: 30_000,
    });

    const interns = data?.data ?? [];

    return (
        <div className="container mx-auto py-8 px-4 max-w-6xl space-y-6">
            <div className="flex items-center justify-between mb-6">
                <div className="flex items-center gap-2">
                    <Users className="w-6 h-6 text-red-600" />
                    <h1 className="text-2xl font-bold text-gray-800">Thực tập sinh của tôi</h1>
                </div>
                <button
                    type="button"
                    onClick={() => refetch()}
                    disabled={isFetching}
                    className="inline-flex items-center gap-2 rounded-lg border border-border bg-white px-3 py-1.5 text-sm font-medium text-foreground hover:bg-slate-50 disabled:opacity-50"
                >
                    <RefreshCw className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`} />
                    Làm mới
                </button>
            </div>

            {isLoading ? (
                <div className="space-y-3">
                    <Skeleton className="h-16 w-full rounded-xl" />
                    <Skeleton className="h-16 w-full rounded-xl" />
                </div>
            ) : isError ? (
                <div className="text-center p-10 bg-white rounded-xl border border-red-200 space-y-3">
                    <AlertCircle className="w-10 h-10 text-red-500 mx-auto" />
                    <p className="text-sm font-medium text-gray-900">Không thể tải danh sách thực tập sinh</p>
                    <button
                        type="button"
                        onClick={() => refetch()}
                        className="px-4 py-1.5 text-xs bg-red-600 text-white rounded-lg hover:bg-red-700"
                    >
                        Thử lại
                    </button>
                </div>
            ) : interns.length === 0 ? (
                <div className="text-center p-10 bg-white rounded-xl border border-dashed border-gray-300">
                    <Users className="w-12 h-12 text-gray-400 mx-auto mb-3" />
                    <h3 className="text-lg font-medium text-gray-900">Chưa có thực tập sinh nào</h3>
                    <p className="text-gray-500 mt-1">Doanh nghiệp chưa có ứng viên nào được ghép vào đợt thực tập IOC.</p>
                </div>
            ) : (
                <Card className="border-slate-200 overflow-hidden">
                    <CardHeader className="bg-slate-50 border-b border-slate-200 py-3 px-4">
                        <CardTitle className="text-sm font-semibold text-slate-700">
                            Danh sách thực tập sinh ({interns.length})
                        </CardTitle>
                    </CardHeader>
                    <CardContent className="p-0">
                        <div className="overflow-x-auto">
                            <table className="w-full text-sm text-left">
                                <thead className="bg-slate-50/70 border-b border-slate-200 text-xs uppercase text-slate-500">
                                    <tr>
                                        <th className="py-3 px-4">Thực tập sinh</th>
                                        <th className="py-3 px-4">Đợt thực tập</th>
                                        <th className="py-3 px-4">Mentor</th>
                                        <th className="py-3 px-4 text-center">Task nghiệm thu</th>
                                        <th className="py-3 px-4 text-center">Điểm tạm</th>
                                        <th className="py-3 px-4">Trạng thái</th>
                                        <th className="py-3 px-4 text-right">Chi tiết</th>
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-slate-200">
                                    {interns.map((intern) => {
                                        const name = intern.internName || intern.candidateName || "Thực tập sinh";
                                        const score = intern.finalScore ?? intern.currentScore;
                                        const scale = score != null && Number(score) > 10 ? 100 : 10;
                                        const isDone = intern.status === "Đã có điểm" || intern.status === "COMPLETED";

                                        return (
                                            <tr
                                                key={intern.placementId || intern.userId}
                                                onClick={() => navigate(`/hr/interns/${intern.userId}`)}
                                                className="hover:bg-slate-50 cursor-pointer transition-colors"
                                            >
                                                <td className="py-3 px-4">
                                                    <div className="font-semibold text-slate-800">{name}</div>
                                                    {intern.candidateEmail && (
                                                        <div className="text-xs text-slate-500">{intern.candidateEmail}</div>
                                                    )}
                                                </td>
                                                <td className="py-3 px-4">
                                                    <div className="font-medium text-slate-700">{intern.batchName}</div>
                                                    {intern.batchId && (
                                                        <div className="text-xs text-slate-400 font-mono">{intern.batchId}</div>
                                                    )}
                                                </td>
                                                <td className="py-3 px-4 text-slate-600">
                                                    {intern.mentorEmail || "Chưa phân công"}
                                                </td>
                                                <td className="py-3 px-4 text-center font-semibold text-blue-600">
                                                    {intern.acceptedTasksCount ?? 0}
                                                </td>
                                                <td className="py-3 px-4 text-center font-semibold text-slate-800">
                                                    {score != null ? `${Number(score)}/${scale}` : "—"}
                                                </td>
                                                <td className="py-3 px-4">
                                                    <Badge
                                                        variant="outline"
                                                        className={isDone
                                                            ? "bg-green-50 text-green-700 border-green-200 gap-1"
                                                            : "bg-yellow-50 text-yellow-700 border-yellow-200 gap-1"}
                                                    >
                                                        {isDone ? <CheckCircle2 className="w-3 h-3" /> : <Clock className="w-3 h-3" />}
                                                        {intern.status || "Đang thực tập"}
                                                    </Badge>
                                                </td>
                                                <td className="py-3 px-4 text-right">
                                                    <ChevronRight className="w-4 h-4 text-slate-400 inline" />
                                                </td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>
                    </CardContent>
                </Card>
            )}
        </div>
    );
}
