import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Card, CardContent } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/common/Button';
import {
    Loader2,
    RefreshCw,
    Plus,
    AlertTriangle,
    Search,
    ArrowUpDown,
    ArrowUp,
    ArrowDown,
    RotateCcw,
} from 'lucide-react';
import { evaluationApi, type MentorEvaluationTaskItem } from '@/api/endpoints/evaluation.api';
import {
    getInternshipPeriodStatusMeta,
    scoreToFiveScale,
    sortMentorEvaluationTasks,
    type MentorTaskSortField,
    type SortDirection,
} from './utils/evaluationUtils';

type TaskStatusFilter = 'ALL' | 'PENDING' | 'DRAFT' | 'SUBMITTED' | 'OVERDUE';
type InternshipStatusFilter = 'ALL' | 'ACTIVE' | 'ENDED';
type HistoryContextFilter = 'ALL' | 'INTERNSHIP' | 'INTERVIEW';
type ScoreFilter = 'ALL' | 'SCORED' | 'UNSCORED';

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
    const navigate = useNavigate();
    const [tab, setTab] = useState<'INTERNSHIP' | 'INTERVIEW' | 'HISTORY'>('INTERNSHIP');
    const [selectedBatchId, setSelectedBatchId] = useState<string>('');
    const [statusFilter, setStatusFilter] = useState<TaskStatusFilter>('ALL');
    const [internshipFilter, setInternshipFilter] = useState<InternshipStatusFilter>('ALL');
    const [historyContextFilter, setHistoryContextFilter] = useState<HistoryContextFilter>('ALL');
    const [scoreFilter, setScoreFilter] = useState<ScoreFilter>('ALL');
    const [searchTerm, setSearchTerm] = useState('');
    const [sortField, setSortField] = useState<MentorTaskSortField | null>(null);
    const [sortDirection, setSortDirection] = useState<SortDirection>('asc');

    const apiContext = tab === 'HISTORY' ? undefined : tab;
    const { data, isLoading, isError, refetch, isFetching } = useQuery({
        queryKey: ['mentor-evaluation-tasks', tab, tab !== 'INTERVIEW' ? selectedBatchId : ''],
        queryFn: () =>
            evaluationApi.getMentorEvaluationTasks(
                apiContext,
                tab !== 'INTERVIEW' ? selectedBatchId : undefined
            ),
    });

    const rawTasks = useMemo(() => data?.items ?? [], [data?.items]);
    const batches = data?.batches ?? [];

    const visibleTasks = useMemo(() => {
        const kw = searchTerm.trim().toLowerCase();
        const filtered = rawTasks.filter((t) => {
            if (tab === 'HISTORY') {
                if (t.status !== 'SUBMITTED') return false;
                if (historyContextFilter !== 'ALL' && t.context !== historyContextFilter) return false;
            } else {
                if (statusFilter === 'PENDING' && t.status !== 'PENDING') return false;
                if (statusFilter === 'DRAFT' && t.status !== 'DRAFT') return false;
                if (statusFilter === 'SUBMITTED' && t.status !== 'SUBMITTED') return false;
                if (statusFilter === 'OVERDUE' && !t.overdue) return false;
            }

            if (tab !== 'INTERVIEW' && internshipFilter !== 'ALL') {
                if (t.context !== 'INTERNSHIP') return false;
                const periodMeta = getInternshipPeriodStatusMeta(t);
                if (internshipFilter === 'ACTIVE' && periodMeta.category !== 'ACTIVE') return false;
                if (internshipFilter === 'ENDED' && periodMeta.category !== 'ENDED') return false;
            }

            if (scoreFilter === 'SCORED' && t.averageScore == null) return false;
            if (scoreFilter === 'UNSCORED' && t.averageScore != null) return false;

            if (!kw) return true;
            return [
                t.candidateName,
                t.candidateEmail,
                t.batchOrRoundName,
                t.topicOrPosition,
                t.periodLabel,
                getInternshipPeriodStatusMeta(t).label,
            ]
                .filter(Boolean)
                .join(' ')
                .toLowerCase()
                .includes(kw);
        });

        return sortMentorEvaluationTasks(filtered, sortField, sortDirection);
    }, [
        rawTasks,
        tab,
        statusFilter,
        internshipFilter,
        historyContextFilter,
        scoreFilter,
        searchTerm,
        sortField,
        sortDirection,
    ]);

    const overdueCount = useMemo(() => rawTasks.filter((t) => Boolean(t.overdue)).length, [rawTasks]);
    const remainingCount = data?.remainingCount ?? rawTasks.filter((t) => t.status !== 'SUBMITTED').length;
    const baseTabCount = useMemo(
        () => (tab === 'HISTORY' ? rawTasks.filter((t) => t.status === 'SUBMITTED').length : rawTasks.length),
        [rawTasks, tab]
    );

    const hasActiveFilters =
        Boolean(selectedBatchId) ||
        (tab !== 'HISTORY' && statusFilter !== 'ALL') ||
        internshipFilter !== 'ALL' ||
        (tab === 'HISTORY' && historyContextFilter !== 'ALL') ||
        scoreFilter !== 'ALL' ||
        searchTerm.trim().length > 0 ||
        sortField !== null;

    const resetFilters = () => {
        setSelectedBatchId('');
        setStatusFilter(tab === 'HISTORY' ? 'SUBMITTED' : 'ALL');
        setInternshipFilter('ALL');
        setHistoryContextFilter('ALL');
        setScoreFilter('ALL');
        setSearchTerm('');
        setSortField(null);
        setSortDirection('asc');
    };

    const toggleSort = (field: MentorTaskSortField) => {
        if (sortField === field) {
            if (sortDirection === 'asc') {
                setSortDirection('desc');
            } else {
                setSortField(null);
                setSortDirection('asc');
            }
        } else {
            setSortField(field);
            setSortDirection('asc');
        }
    };

    const renderSortIcon = (field: MentorTaskSortField) => {
        if (sortField !== field) {
            return <ArrowUpDown className="h-3.5 w-3.5 text-muted/60" />;
        }
        return sortDirection === 'asc' ? (
            <ArrowUp className="h-3.5 w-3.5 text-primary" />
        ) : (
            <ArrowDown className="h-3.5 w-3.5 text-primary" />
        );
    };

    const getAriaSort = (field: MentorTaskSortField): 'ascending' | 'descending' | 'none' => {
        if (sortField !== field) return 'none';
        return sortDirection === 'asc' ? 'ascending' : 'descending';
    };

    const renderStatus = (task: MentorEvaluationTaskItem) => {
        return (
            <div className="flex items-center gap-1.5 whitespace-nowrap">
                {task.status === 'PENDING' && (
                    <Badge variant="outline" className="text-red-600 border-red-200 bg-red-50">
                        Chưa làm
                    </Badge>
                )}
                {task.status === 'DRAFT' && (
                    <Badge variant="outline" className="text-yellow-700 border-yellow-200 bg-yellow-50">
                        Nháp
                    </Badge>
                )}
                {task.status === 'SUBMITTED' && (
                    <Badge variant="outline" className="text-green-700 border-green-200 bg-green-50">
                        Đã gửi
                    </Badge>
                )}
                {task.overdue && (
                    <Badge variant="outline" className="text-rose-700 border-rose-300 bg-rose-50 gap-1">
                        <AlertTriangle className="h-3 w-3" />
                        Quá hạn
                    </Badge>
                )}
            </div>
        );
    };

    const renderInternshipPeriodStatus = (task: MentorEvaluationTaskItem) => {
        const meta = getInternshipPeriodStatusMeta(task);
        if (meta.category === 'NONE') {
            return <span className="text-muted">—</span>;
        }
        return (
            <Badge variant="outline" className={`${meta.badgeClassName} whitespace-nowrap`}>
                {meta.label}
            </Badge>
        );
    };

    return (
        <div className="w-full max-w-[1520px] mx-auto py-6 px-4 sm:px-6 space-y-5">
            <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3">
                <div>
                    <h1 className="text-2xl font-bold text-foreground">Phiếu đánh giá &amp; Lịch cần chấm</h1>
                    <p className="text-muted text-sm mt-1">
                        Còn <strong className="text-red-600">{remainingCount}</strong> phiếu chưa gửi
                        {overdueCount > 0 && (
                            <>
                                {' '}• <strong className="text-rose-600">{overdueCount} phiếu quá hạn</strong>
                            </>
                        )}
                        {data && ` (tổng ${data.totalCount} mục)`}.
                    </p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                    {tab !== 'INTERVIEW' && (
                        <select
                            id="batch-filter"
                            aria-label="Lọc theo đợt thực tập"
                            value={selectedBatchId}
                            onChange={(e) => setSelectedBatchId(e.target.value)}
                            className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                        >
                            <option value="">Tất cả đợt thực tập</option>
                            {batches.map((b) => (
                                <option key={b.batchId} value={b.batchId}>
                                    {b.batchName}
                                </option>
                            ))}
                        </select>
                    )}

                    <Button
                        variant="primary"
                        size="sm"
                        leftIcon={<Plus className="h-4 w-4" />}
                        onClick={() => navigate('/mentor/evaluations/create?mode=new')}
                    >
                        Tạo đánh giá mới
                    </Button>
                </div>
            </div>

            {/* Tabs + Search */}
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-border pb-2">
                <div className="flex gap-4 overflow-x-auto">
                    <button
                        type="button"
                        onClick={() => {
                            setTab('INTERNSHIP');
                            setStatusFilter('ALL');
                            setHistoryContextFilter('ALL');
                        }}
                        className={`pb-2 px-2 text-sm font-medium border-b-2 transition-colors whitespace-nowrap ${
                            tab === 'INTERNSHIP'
                                ? 'border-primary text-primary'
                                : 'border-transparent text-muted hover:text-foreground'
                        }`}
                    >
                        Thực tập (IOC)
                    </button>
                    <button
                        type="button"
                        onClick={() => {
                            setTab('INTERVIEW');
                            setSelectedBatchId('');
                            setStatusFilter('ALL');
                            setInternshipFilter('ALL');
                            setHistoryContextFilter('ALL');
                        }}
                        className={`pb-2 px-2 text-sm font-medium border-b-2 transition-colors whitespace-nowrap ${
                            tab === 'INTERVIEW'
                                ? 'border-primary text-primary'
                                : 'border-transparent text-muted hover:text-foreground'
                        }`}
                    >
                        Phỏng vấn
                    </button>
                    <button
                        type="button"
                        onClick={() => {
                            setTab('HISTORY');
                            setStatusFilter('SUBMITTED');
                        }}
                        className={`pb-2 px-2 text-sm font-medium border-b-2 transition-colors whitespace-nowrap ${
                            tab === 'HISTORY'
                                ? 'border-primary text-primary'
                                : 'border-transparent text-muted hover:text-foreground'
                        }`}
                    >
                        Lịch sử đã gửi
                    </button>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                    <div className="relative">
                        <Search className="h-3.5 w-3.5 text-muted absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                        <input
                            type="text"
                            value={searchTerm}
                            onChange={(e) => setSearchTerm(e.target.value)}
                            placeholder="Tìm ứng viên, email, đợt..."
                            className="w-56 sm:w-64 rounded-lg border border-border bg-surface pl-8 pr-3 py-1.5 text-xs text-foreground outline-none focus:border-primary"
                        />
                    </div>
                    <button
                        type="button"
                        onClick={() => void refetch()}
                        disabled={isFetching}
                        className="inline-flex items-center gap-1.5 px-2.5 py-1.5 text-xs text-muted hover:text-foreground disabled:opacity-50"
                    >
                        <RefreshCw className={`h-3.5 w-3.5 ${isFetching ? 'animate-spin' : ''}`} />
                        Làm mới
                    </button>
                </div>
            </div>

            {/* Thanh bộ lọc & sắp xếp nhanh */}
            <div className="flex flex-col xl:flex-row xl:items-center justify-between gap-3">
                <div className="flex flex-wrap items-center gap-2">
                    {tab !== 'HISTORY' && (
                        <>
                            {(
                                [
                                    { key: 'ALL', label: 'Tất cả phiếu' },
                                    { key: 'PENDING', label: 'Chưa làm' },
                                    { key: 'DRAFT', label: 'Nháp' },
                                    { key: 'SUBMITTED', label: 'Đã gửi' },
                                    { key: 'OVERDUE', label: `Quá hạn (${overdueCount})` },
                                ] as const
                            ).map((f) => (
                                <button
                                    key={f.key}
                                    type="button"
                                    onClick={() => setStatusFilter(f.key)}
                                    className={`rounded-full px-3 py-1 text-xs font-medium border transition-colors ${
                                        statusFilter === f.key
                                            ? 'bg-primary text-white border-primary'
                                            : 'bg-surface text-muted border-border hover:text-foreground'
                                    }`}
                                >
                                    {f.label}
                                </button>
                            ))}
                        </>
                    )}

                    {tab === 'HISTORY' && (
                        <select
                            aria-label="Lọc theo loại đánh giá"
                            value={historyContextFilter}
                            onChange={(e) => setHistoryContextFilter(e.target.value as HistoryContextFilter)}
                            className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
                        >
                            <option value="ALL">Tất cả loại phiếu</option>
                            <option value="INTERNSHIP">Thực tập (IOC)</option>
                            <option value="INTERVIEW">Phỏng vấn</option>
                        </select>
                    )}

                    {tab !== 'INTERVIEW' && (
                        <select
                            aria-label="Lọc theo trạng thái kỳ thực tập"
                            value={internshipFilter}
                            onChange={(e) => setInternshipFilter(e.target.value as InternshipStatusFilter)}
                            className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
                        >
                            <option value="ALL">Kỳ thực tập: Tất cả</option>
                            <option value="ACTIVE">Kỳ thực tập: Đang thực tập</option>
                            <option value="ENDED">Kỳ thực tập: Đã kết thúc</option>
                        </select>
                    )}

                    <select
                        aria-label="Lọc theo điểm trung bình"
                        value={scoreFilter}
                        onChange={(e) => setScoreFilter(e.target.value as ScoreFilter)}
                        className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
                    >
                        <option value="ALL">Điểm TB: Tất cả</option>
                        <option value="SCORED">Đã có điểm</option>
                        <option value="UNSCORED">Chưa có điểm</option>
                    </select>

                    {hasActiveFilters && (
                        <button
                            type="button"
                            onClick={resetFilters}
                            className="inline-flex items-center gap-1 rounded-lg border border-border px-2.5 py-1.5 text-xs font-medium text-muted hover:text-foreground hover:bg-surface"
                        >
                            <RotateCcw className="h-3 w-3" />
                            Xóa bộ lọc
                        </button>
                    )}
                </div>

                <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
                    <span>
                        Hiển thị <strong className="text-foreground">{visibleTasks.length}</strong> / {baseTabCount} mục
                    </span>
                    <select
                        aria-label="Sắp xếp danh sách"
                        value={sortField ? `${sortField}:${sortDirection}` : ''}
                        onChange={(e) => {
                            const val = e.target.value;
                            if (!val) {
                                setSortField(null);
                                setSortDirection('asc');
                                return;
                            }
                            const [field, dir] = val.split(':') as [MentorTaskSortField, SortDirection];
                            setSortField(field);
                            setSortDirection(dir);
                        }}
                        className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
                    >
                        <option value="">Sắp xếp: Mặc định</option>
                        <option value="candidateName:asc">Ứng viên (A → Z)</option>
                        <option value="candidateName:desc">Ứng viên (Z → A)</option>
                        <option value="batchOrRoundName:asc">Đợt / Vòng (A → Z)</option>
                        <option value="internshipStatus:asc">Kỳ thực tập (Đang thực tập trước)</option>
                        <option value="internshipStatus:desc">Kỳ thực tập (Đã kết thúc trước)</option>
                        <option value="deadline:asc">Hạn chót (Gần nhất trước)</option>
                        <option value="deadline:desc">Hạn chót (Xa nhất trước)</option>
                        <option value="status:asc">Trạng thái phiếu (Chưa làm → Đã gửi)</option>
                        <option value="status:desc">Trạng thái phiếu (Đã gửi → Chưa làm)</option>
                        <option value="averageScore:desc">Điểm TB (Cao → Thấp)</option>
                        <option value="averageScore:asc">Điểm TB (Thấp → Cao)</option>
                    </select>
                </div>
            </div>

            {/* Bảng danh sách */}
            <Card>
                <CardContent className="p-0 overflow-x-auto">
                    {isLoading ? (
                        <div className="flex items-center justify-center py-12 text-sm text-muted gap-2">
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
                        <table className="w-full min-w-[1040px] text-sm text-left">
                            <thead className="bg-surface/80 border-b border-border text-xs uppercase text-muted">
                                <tr>
                                    <th className="p-4 font-semibold whitespace-nowrap" aria-sort={getAriaSort('candidateName')}>
                                        <button
                                            type="button"
                                            onClick={() => toggleSort('candidateName')}
                                            className="inline-flex items-center gap-1.5 uppercase hover:text-foreground cursor-pointer"
                                        >
                                            <span>Ứng viên</span>
                                            {renderSortIcon('candidateName')}
                                        </button>
                                    </th>
                                    <th className="p-4 font-semibold whitespace-nowrap" aria-sort={getAriaSort('batchOrRoundName')}>
                                        <button
                                            type="button"
                                            onClick={() => toggleSort('batchOrRoundName')}
                                            className="inline-flex items-center gap-1.5 uppercase hover:text-foreground cursor-pointer"
                                        >
                                            <span>{tab === 'INTERVIEW' ? 'Vòng phỏng vấn' : 'Đợt / Kỳ đánh giá'}</span>
                                            {renderSortIcon('batchOrRoundName')}
                                        </button>
                                    </th>
                                    <th className="p-4 font-semibold whitespace-nowrap" aria-sort={getAriaSort('internshipStatus')}>
                                        <button
                                            type="button"
                                            onClick={() => toggleSort('internshipStatus')}
                                            className="inline-flex items-center gap-1.5 uppercase hover:text-foreground cursor-pointer"
                                        >
                                            <span>Kỳ thực tập</span>
                                            {renderSortIcon('internshipStatus')}
                                        </button>
                                    </th>
                                    <th className="p-4 font-semibold whitespace-nowrap" aria-sort={getAriaSort('deadline')}>
                                        <button
                                            type="button"
                                            onClick={() => toggleSort('deadline')}
                                            className="inline-flex items-center gap-1.5 uppercase hover:text-foreground cursor-pointer"
                                        >
                                            <span>Hạn chót</span>
                                            {renderSortIcon('deadline')}
                                        </button>
                                    </th>
                                    <th className="p-4 font-semibold whitespace-nowrap" aria-sort={getAriaSort('status')}>
                                        <button
                                            type="button"
                                            onClick={() => toggleSort('status')}
                                            className="inline-flex items-center gap-1.5 uppercase hover:text-foreground cursor-pointer"
                                        >
                                            <span>Trạng thái phiếu</span>
                                            {renderSortIcon('status')}
                                        </button>
                                    </th>
                                    <th className="p-4 font-semibold whitespace-nowrap" aria-sort={getAriaSort('averageScore')}>
                                        <button
                                            type="button"
                                            onClick={() => toggleSort('averageScore')}
                                            className="inline-flex items-center gap-1.5 uppercase hover:text-foreground cursor-pointer"
                                        >
                                            <span>Điểm TB</span>
                                            {renderSortIcon('averageScore')}
                                        </button>
                                    </th>
                                    <th className="p-4 font-semibold text-right whitespace-nowrap">Hành động</th>
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-border">
                                {visibleTasks.length === 0 && (
                                    <tr>
                                        <td colSpan={7} className="p-8 text-center text-muted">
                                            Không có phiếu đánh giá nào phù hợp trong mục này.
                                        </td>
                                    </tr>
                                )}
                                {visibleTasks.map((task) => {
                                    const avgFive =
                                        task.averageScore != null
                                            ? scoreToFiveScale(task.averageScore)
                                            : null;
                                    return (
                                        <tr key={task.taskKey} className="hover:bg-surface/50">
                                            <td className="p-4 min-w-[210px] max-w-[320px]">
                                                <div className="font-medium text-foreground truncate" title={task.candidateName}>
                                                    {task.candidateName}
                                                </div>
                                                {task.candidateEmail && (
                                                    <div className="text-xs text-muted truncate" title={task.candidateEmail}>
                                                        {task.candidateEmail}
                                                    </div>
                                                )}
                                                {task.topicOrPosition && (
                                                    <div className="text-xs text-muted truncate" title={task.topicOrPosition}>
                                                        {task.topicOrPosition}
                                                    </div>
                                                )}
                                            </td>
                                            <td className="p-4 min-w-[200px] max-w-[320px]">
                                                <div className="text-foreground truncate" title={task.batchOrRoundName}>
                                                    {task.batchOrRoundName}
                                                </div>
                                                {task.periodLabel && (
                                                    <div className="text-xs text-primary truncate">
                                                        {task.periodLabel}
                                                    </div>
                                                )}
                                            </td>
                                            <td className="p-4 whitespace-nowrap">{renderInternshipPeriodStatus(task)}</td>
                                            <td className="p-4 text-muted whitespace-nowrap">
                                                {formatDeadline(task.deadline)}
                                            </td>
                                            <td className="p-4">{renderStatus(task)}</td>
                                            <td className="p-4 whitespace-nowrap">
                                                {task.averageScore != null && avgFive != null ? (
                                                    <div>
                                                        <span className="font-semibold text-foreground">
                                                            {avgFive.toFixed(2)}/5
                                                        </span>
                                                        <span className="text-xs text-muted ml-1">
                                                            ({task.averageScore}/100)
                                                        </span>
                                                    </div>
                                                ) : (
                                                    <span className="text-muted">—</span>
                                                )}
                                            </td>
                                            <td className="p-4 text-right whitespace-nowrap">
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
                                    );
                                })}
                            </tbody>
                        </table>
                    )}
                </CardContent>
            </Card>
        </div>
    );
}
