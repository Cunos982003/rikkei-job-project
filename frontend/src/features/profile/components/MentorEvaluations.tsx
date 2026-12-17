import { useState } from 'react';
import { useProfileEvaluations } from '@/features/profile/hooks/useProfileEvaluations';
import type { MentorEvaluation } from '@/api/types/evaluation';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Skeleton } from '@/components/ui/skeleton';
import { EmptyState } from '@/components/feedback/EmptyState';
import { ListErrorState } from '@/components/feedback/ListErrorState';
import { EvaluationDetailDialog } from '../EvaluationDetailDialog';
import { FIVE_SCALE_LABELS, scoreToFiveLevel, scoreToFiveScale } from '../utils/evaluationUtils';
import { ChevronRight, Calendar, UserCircle2, Star } from 'lucide-react';

const CONTEXT_LABEL: Record<string, string> = { INTERNSHIP: 'Thực tập', INTERVIEW: 'Phỏng vấn' };
function formatDate(iso: string): string { return new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium' }).format(new Date(iso)); }

export function MentorEvaluationsBlock({ userId }: { userId: string | undefined }) {
    const { data, isLoading, isError, refetch, isFetching } = useProfileEvaluations(userId);
    const [selected, setSelected] = useState<MentorEvaluation | null>(null);

    return (
        <>
            <Card className="shadow-sm border-gray-200 overflow-hidden">
                <CardHeader className="p-6 bg-gradient-to-r from-red-700 to-red-600 relative overflow-hidden">
                    <div className="absolute -right-10 -top-10 w-40 h-40 bg-white/10 rounded-full blur-2xl pointer-events-none"></div>
                    <CardTitle className="relative z-10 text-xl flex items-center gap-3 text-white font-bold tracking-wide">
                        <UserCircle2 className="w-6 h-6 text-white" /> Đánh giá từ Mentor
                    </CardTitle>
                </CardHeader>
                <CardContent className="p-4 space-y-3 bg-gray-50/50">
                    {isLoading && <div className="space-y-3"><Skeleton className="h-20 w-full rounded-xl" /><Skeleton className="h-20 w-full rounded-xl" /></div>}
                    {isError && (
                        <ListErrorState
                            title="Không tải được đánh giá từ Mentor"
                            message="Vui lòng kiểm tra kết nối máy chủ rồi thử lại."
                            onRetry={() => void refetch()}
                            isRetrying={isFetching}
                            className="bg-white"
                        />
                    )}
                    {!isError && data && data.length === 0 && (
                        <EmptyState
                            icon={<UserCircle2 className="w-6 h-6" />}
                            title="Chưa có đánh giá nào"
                            description="Đánh giá của Mentor qua quá trình thực tập hoặc phỏng vấn sẽ hiển thị tại đây."
                        />
                    )}

                    {data?.map((e) => {
                        const avgScore = e.averageScore ?? null;
                        const avgFive = avgScore != null ? scoreToFiveScale(avgScore) : null;
                        const levelLabel = avgScore != null ? FIVE_SCALE_LABELS[scoreToFiveLevel(avgScore)] : null;
                        return (
                        <button key={e.id} type="button" onClick={() => setSelected(e)}
                                className="group flex w-full flex-col sm:flex-row sm:items-center justify-between gap-4 rounded-xl border border-gray-200 bg-white p-4 text-left transition-all duration-200 hover:border-red-300 hover:shadow-md hover:bg-red-50/20">
                            <div className="space-y-1.5 flex-1 min-w-0">
                                <div className="flex flex-wrap items-center gap-2">
                                    <span className="font-semibold text-gray-900 text-base truncate" title={e.jobTitle || e.templateName}>
                                        {e.evaluationMode === 'JD_SKILL' && e.jobTitle ? e.jobTitle : e.templateName}
                                    </span>
                                    {e.evaluationMode === 'JD_SKILL' && (
                                        <Badge variant="outline" className="bg-indigo-50 text-indigo-700 border-indigo-200 font-medium shrink-0">
                                            {e.jobVisibility === 'PRIVATE' ? 'JD Nội bộ' : 'Kỹ năng JD'}
                                        </Badge>
                                    )}
                                    <Badge variant="outline" className="bg-red-50 text-red-700 border-red-200 font-medium shrink-0">{CONTEXT_LABEL[e.context] ?? e.context}</Badge>
                                    {e.periodLabel && (
                                        <Badge variant="secondary" className="font-medium shrink-0">{e.periodLabel}</Badge>
                                    )}
                                </div>
                                <div className="flex flex-wrap items-center gap-3 text-sm text-gray-500">
                                    <span><span className="font-medium text-gray-700">Mentor:</span> {e.mentorName}</span>
                                    {e.companyName && <span className="text-xs text-gray-500">• {e.companyName}</span>}
                                    {e.batchId && <span className="text-xs text-gray-400">Đợt: {e.batchId}</span>}
                                    {avgScore != null && avgFive != null && (
                                        <span className="inline-flex items-center gap-1 rounded-md bg-amber-50 border border-amber-200 px-2 py-0.5 text-xs font-semibold text-amber-800">
                                            <Star className="w-3 h-3 fill-amber-500 text-amber-500" />
                                            {avgFive.toFixed(2)}/5 ({avgScore}/100{levelLabel ? ` • ${levelLabel}` : ''})
                                        </span>
                                    )}
                                </div>
                            </div>
                            <div className="flex sm:flex-col items-center sm:items-end justify-between sm:justify-center gap-2 w-full sm:w-auto mt-2 sm:mt-0 pt-2 sm:pt-0 border-t sm:border-0 border-gray-100 shrink-0">
                                <span className="flex items-center gap-1.5 text-xs font-medium text-gray-500 bg-gray-100 px-2.5 py-1 rounded-md"><Calendar className="w-3.5 h-3.5" />{formatDate(e.submittedAt)}</span>
                                <span className="text-sm font-medium text-red-600 flex items-center gap-1 group-hover:underline opacity-80 group-hover:opacity-100 transition-opacity">Xem chi tiết <ChevronRight className="w-4 h-4" /></span>
                            </div>
                        </button>
                        );
                    })}
                </CardContent>
            </Card>
            <EvaluationDetailDialog evaluation={selected} onClose={() => setSelected(null)} />
        </>
    );
}