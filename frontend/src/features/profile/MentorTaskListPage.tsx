import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Card, CardContent } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Loader2, RefreshCw } from 'lucide-react';
import { evaluationApi, type MentorEvaluationTaskItem } from '@/api/endpoints/evaluation.api';

function buildTaskLink(task: MentorEvaluationTaskItem): string {
    if (task.evaluationId) {
        return `/mentor/evaluations/${task.evaluationId}`;
    }
    const params = new URLSearchParams({
        context: task.context,
        userId: task.userId,
        candidateName: task.candidateName,
        label: task.batchOrRoundName,
    });
    if (task.templateId) params.set('templateId', task.templateId);
    if (task.batchId) params.set('batchId', task.batchId);
    if (task.interviewRoundId) params.set('interviewRoundId', task.interviewRoundId);
    return `/mentor/evaluations/create?${params.toString()}`;
}

function formatDeadline(value: string | null): string {
    if (!value) return '—';
    const d = new Date(value);
    if (Number.isNaN(d.getTime())) return value;
    return d.toLocaleDateString('vi-VN');
}

export default function MentorTaskListPage() {
    const [tab, setTab] = useState<'INTERNSHIP' | 'INTERVIEW'>('INTERNSHIP');
    const [selectedBatchId, setSelectedBatchId] = useState<string>('');

    const { data, isLoading, isError, refetch, isFetching } = useQuery({
        queryKey: ['mentor-evaluation-tasks', tab, tab === 'INTERNSHIP' ? selectedBatchId : ''],
        queryFn: () => evaluationApi.getMentorEvaluationTasks(tab, tab === 'INTERNSHIP' ? selectedBatchId : undefined),
    });

    const tasks = data?.items ?? [];
    const batches = data?.batches ?? [];
    const remainingCount = data?.remainingCount ?? tasks.filter((t) => t.status !== 'SUBMITTED').length;

    const renderStatus = (status: string) => {
        switch (status) {
            case 'PENDING':
                return (
                    <Badge variant="outline" className="text-red-600 border-red-200 bg-red-50">
                        Chưa làm
                    </Badge>
                );
            case 'DRAFT':
                return (
                    <Badge variant="outline" className="text-yellow-700 border-yellow-200 bg-yellow-50">
                        Nháp
                    </Badge>
                );
            case 'SUBMITTED':
                return (
                    <Badge variant="outline" className="text-green-700 border-green-200 bg-green-50">
                        Đã gửi
                    </Badge>
                );
            default:
                return null;
        }
    };

    return (
        <div className="container mx-auto py-8 px-4 max-w-5xl space-y-6">
            <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                <div>
                    <h1 className="text-2xl font-bold">Phiếu đánh giá cần làm</h1>
                    <p className="text-muted-foreground text-sm mt-1">
                        Còn <strong className="text-red-600">{remainingCount}</strong> phiếu chưa gửi trong mục này
                        {data && ` (tổng ${data.totalCount} mục)`}.
                    </p>
                </div>

                {tab === 'INTERNSHIP' && (
                    <div className="flex items-center gap-2">
                        <label htmlFor="batch-filter" className="text-xs font-medium text-muted-foreground whitespace-nowrap">
                            Lọc theo đợt:
                        </label>
                        <select
                            id="batch-filter"
                            value={selectedBatchId}
                            onChange={(e) => setSelectedBatchId(e.target.value)}
                            className="rounded-lg border border-border bg-surface px-3 py-1.5 text-sm text-foreground outline-none focus:border-primary"
                        >
                            <option value="">Tất cả đợt thực tập</option>
                            {batches.map((b) => (
                                <option key={b.batchId} value={b.batchId}>
                                    {b.batchName}
                                </option>
                            ))}
                        </select>
                    </div>
                )}
            </div>

            {/* Tabs */}
            <div className="flex items-center justify-between border-b">
                <div className="flex gap-4 overflow-x-auto">
                    <button
                        type="button"
                        onClick={() => {
                            setTab('INTERNSHIP');
                        }}
                        className={`pb-2 px-2 text-sm font-medium border-b-2 transition-colors whitespace-nowrap ${
                            tab === 'INTERNSHIP'
                                ? 'border-primary text-primary'
                                : 'border-transparent text-gray-500 hover:text-gray-700'
                        }`}
                    >
                        Thực tập (IOC)
                    </button>
                    <button
                        type="button"
                        onClick={() => {
                            setTab('INTERVIEW');
                            setSelectedBatchId('');
                        }}
                        className={`pb-2 px-2 text-sm font-medium border-b-2 transition-colors whitespace-nowrap ${
                            tab === 'INTERVIEW'
                                ? 'border-primary text-primary'
                                : 'border-transparent text-gray-500 hover:text-gray-700'
                        }`}
                    >
                        Phỏng vấn
                    </button>
                </div>

                <button
                    type="button"
                    onClick={() => void refetch()}
                    disabled={isFetching}
                    className="inline-flex items-center gap-1.5 pb-2 text-xs text-muted-foreground hover:text-foreground disabled:opacity-50"
                >
                    <RefreshCw className={`h-3.5 w-3.5 ${isFetching ? 'animate-spin' : ''}`} />
                    Làm mới
                </button>
            </div>

            {/* Bảng danh sách */}
            <Card>
                <CardContent className="p-0 overflow-x-auto">
                    {isLoading ? (
                        <div className="flex items-center justify-center py-12 text-sm text-muted-foreground gap-2">
                            <Loader2 className="h-5 w-5 animate-spin text-primary" />
                            Đang tải danh sách cần đánh giá...
                        </div>
                    ) : isError ? (
                        <div className="p-8 text-center space-y-3">
                            <p className="text-sm text-red-600">Không thể tải danh sách phiếu đánh giá.</p>
                            <button
                                type="button"
                                onClick={() => void refetch()}
                                className="px-3 py-1.5 text-xs font-medium rounded-lg border border-border hover:bg-muted"
                            >
                                Thử lại
                            </button>
                        </div>
                    ) : (
                        <table className="w-full min-w-[640px] text-sm text-left">
                            <thead className="bg-muted/40 border-b">
                                <tr>
                                    <th className="p-4 font-medium">Tên ứng viên</th>
                                    <th className="p-4 font-medium">
                                        {tab === 'INTERNSHIP' ? 'Đợt thực tập' : 'Vòng phỏng vấn'}
                                    </th>
                                    <th className="p-4 font-medium">Hạn chót</th>
                                    <th className="p-4 font-medium">Trạng thái</th>
                                    <th className="p-4 font-medium text-right">Hành động</th>
                                </tr>
                            </thead>
                            <tbody>
                                {tasks.length === 0 && (
                                    <tr>
                                        <td colSpan={5} className="p-8 text-center text-muted-foreground">
                                            Không có ứng viên hoặc vòng phỏng vấn nào được phân công cho bạn trong mục này.
                                        </td>
                                    </tr>
                                )}
                                {tasks.map((task) => (
                                    <tr key={task.taskKey} className="border-b last:border-0 hover:bg-muted/20">
                                        <td className="p-4">
                                            <div className="font-medium text-foreground">{task.candidateName}</div>
                                            {task.topicOrPosition && (
                                                <div className="text-xs text-muted-foreground truncate max-w-[260px]">
                                                    {task.topicOrPosition}
                                                </div>
                                            )}
                                        </td>
                                        <td className="p-4 text-muted-foreground">{task.batchOrRoundName}</td>
                                        <td className="p-4 text-muted-foreground">{formatDeadline(task.deadline)}</td>
                                        <td className="p-4">{renderStatus(task.status)}</td>
                                        <td className="p-4 text-right">
                                            <Link
                                                to={buildTaskLink(task)}
                                                className="text-primary font-medium hover:underline whitespace-nowrap"
                                            >
                                                {task.status === 'PENDING'
                                                    ? 'Nhập phiếu'
                                                    : task.status === 'DRAFT'
                                                        ? 'Tiếp tục nhập'
                                                        : 'Xem phiếu đã gửi'}
                                            </Link>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    )}
                </CardContent>
            </Card>
        </div>
    );
}
