import type { MentorEvaluation } from '@/api/types/evaluation';
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription } from '@/components/ui/dialog';
import { Badge } from '@/components/ui/badge';
import { Progress } from '@/components/ui/progress';
import { Separator } from '@/components/ui/separator';
import { Calendar, CheckCircle2, MessageSquareQuote, Trophy } from 'lucide-react';
import {
    FIVE_SCALE_LABELS,
    computeWeightedAverage,
    groupCriteriaByCategory,
    scoreToFiveLevel,
    scoreToFiveScale,
} from './utils/evaluationUtils';

interface Props { evaluation: MentorEvaluation | null; onClose: () => void; }

export function EvaluationDetailDialog({ evaluation, onClose }: Props) {
    const isJdSkillMode = evaluation?.evaluationMode === 'JD_SKILL' && (evaluation.jdSkillScores?.length ?? 0) > 0;
    const avgScore = evaluation
        ? evaluation.averageScore ??
          computeWeightedAverage(
              isJdSkillMode
                  ? (evaluation.jdSkillScores ?? []).map((js) => ({ score: js.score, weight: js.weight ?? 1 }))
                  : evaluation.scores
          )
        : null;
    const avgFive = avgScore != null ? scoreToFiveScale(avgScore) : null;
    const levelLabel = avgScore != null ? FIVE_SCALE_LABELS[scoreToFiveLevel(avgScore)] : null;
    const groupedScores = evaluation && !isJdSkillMode ? groupCriteriaByCategory(evaluation.scores) : [];

    return (
        <Dialog open={!!evaluation} onOpenChange={(open) => !open && onClose()}>
            <DialogContent aria-describedby={undefined} className="max-h-[85vh] max-w-2xl overflow-y-auto p-0 gap-0">
                {evaluation && (
                    <>
                        <DialogHeader className="p-6 pb-4 border-b bg-gray-50/50">
                            <div className="flex flex-wrap items-center gap-2">
                                <DialogTitle className="text-xl font-bold text-gray-900">
                                    {isJdSkillMode && evaluation.jobTitle ? evaluation.jobTitle : evaluation.templateName}
                                </DialogTitle>
                                {isJdSkillMode && (
                                    <Badge variant="outline" className="bg-indigo-50 text-indigo-700 border-indigo-200">
                                        {evaluation.jobVisibility === 'PRIVATE' ? 'JD Nội bộ (Private)' : 'Kỹ năng JD'}
                                    </Badge>
                                )}
                                {evaluation.periodLabel && (
                                    <Badge variant="secondary">{evaluation.periodLabel}</Badge>
                                )}
                            </div>
                            <DialogDescription className="flex flex-wrap items-center gap-4 mt-2 text-sm text-gray-500">
                                <span className="flex items-center gap-1.5"><span className="font-medium text-gray-700">Mentor:</span>{evaluation.mentorName}</span>
                                {evaluation.companyName && <span className="font-medium text-gray-700">{evaluation.companyName}</span>}
                                <span className="flex items-center gap-1.5"><Calendar className="w-4 h-4" />{new Date(evaluation.submittedAt).toLocaleDateString('vi-VN')}</span>
                                {evaluation.batchId && <span className="text-xs text-gray-400">Đợt IOC: {evaluation.batchId}</span>}
                            </DialogDescription>
                        </DialogHeader>
                        <div className="p-6 space-y-6">
                            {avgScore != null && avgFive != null && (
                                <div className="flex items-center justify-between gap-4 rounded-xl border border-amber-200 bg-amber-50/60 px-4 py-3">
                                    <div className="flex items-center gap-2.5">
                                        <Trophy className="w-5 h-5 text-amber-600 shrink-0" />
                                        <div>
                                            <p className="text-sm font-semibold text-gray-900">Điểm trung bình phiếu đánh giá</p>
                                            <p className="text-xs text-gray-500">
                                                Tính theo trọng số tiêu chí • Xếp mức: <strong className="text-amber-800">{levelLabel}</strong>
                                            </p>
                                        </div>
                                    </div>
                                    <div className="text-right shrink-0">
                                        <p className="text-xl font-bold text-emerald-700">{avgFive.toFixed(2)} / 5</p>
                                        <p className="text-xs text-gray-500">{avgScore} / 100 điểm</p>
                                    </div>
                                </div>
                            )}

                            <div className="space-y-6">
                                {isJdSkillMode && evaluation.jdSkillScores ? (
                                    <div className="space-y-4">
                                        <div className="flex items-center justify-between border-b border-gray-100 pb-1.5">
                                            <h4 className="text-xs font-bold uppercase tracking-wider text-gray-500">
                                                Đánh giá theo kỹ năng yêu cầu của JD
                                            </h4>
                                            <span className="text-xs text-gray-400">{evaluation.jdSkillScores.length} kỹ năng</span>
                                        </div>
                                        {evaluation.jdSkillScores.map((js) => {
                                            const itemLevel = FIVE_SCALE_LABELS[scoreToFiveLevel(js.score)];
                                            const itemFive = scoreToFiveScale(js.score);
                                            const passedMin = js.score >= (js.minScore ?? 0);
                                            return (
                                                <div key={js.id || js.jobSkillRef} className="space-y-2.5">
                                                    <div className="flex items-center justify-between gap-4">
                                                        <div>
                                                            <div className="flex flex-wrap items-center gap-2">
                                                                <span className="font-semibold text-gray-900">{js.skillName}</span>
                                                                <Badge variant="outline" className={js.required ? 'bg-red-50 text-red-700 border-red-200 text-[11px]' : 'bg-gray-50 text-gray-600 text-[11px]'}>
                                                                    {js.required ? 'Bắt buộc' : 'Ưu tiên'}
                                                                </Badge>
                                                                <span className={`text-xs font-medium ${passedMin ? 'text-emerald-700' : 'text-amber-700'}`}>
                                                                    Mục tiêu JD: &ge; {js.minScore}/100 ({passedMin ? 'Đạt' : 'Cần cải thiện'})
                                                                </span>
                                                            </div>
                                                        </div>
                                                        <div className="text-right shrink-0">
                                                            <div className="flex items-baseline justify-end gap-1">
                                                                <span className="text-xl font-bold text-red-600">{itemFive.toFixed(1)}</span>
                                                                <span className="text-xs text-gray-400">/5</span>
                                                            </div>
                                                            <p className="text-[11px] text-gray-500">{js.score}/100 ({itemLevel})</p>
                                                        </div>
                                                    </div>
                                                    <Progress value={js.score} className={`h-2.5 ${js.score >= 80 ? 'bg-green-100 [&>div]:bg-green-500' : js.score >= 60 ? 'bg-blue-100 [&>div]:bg-blue-500' : js.score >= 40 ? 'bg-yellow-100 [&>div]:bg-yellow-500' : 'bg-red-100 [&>div]:bg-red-500'}`} />
                                                    {js.comment && (
                                                        <div className="bg-gray-50 rounded-lg p-3 text-sm text-gray-700 border border-gray-100 mt-2 flex items-start gap-2">
                                                            <MessageSquareQuote className="w-4 h-4 text-gray-400 shrink-0 mt-0.5" /><p className="whitespace-pre-wrap leading-relaxed">{js.comment}</p>
                                                        </div>
                                                    )}
                                                </div>
                                            );
                                        })}
                                    </div>
                                ) : groupedScores.map((group) => (
                                    <div key={group.category} className="space-y-4">
                                        <div className="flex items-center justify-between border-b border-gray-100 pb-1.5">
                                            <h4 className="text-xs font-bold uppercase tracking-wider text-gray-500">
                                                {group.category}
                                            </h4>
                                            <span className="text-xs text-gray-400">{group.items.length} tiêu chí</span>
                                        </div>
                                        {group.items.map((s) => {
                                            const itemLevel = FIVE_SCALE_LABELS[scoreToFiveLevel(s.score)];
                                            const itemFive = scoreToFiveScale(s.score);
                                            return (
                                                <div key={s.criterionId} className="space-y-2.5">
                                                    <div className="flex items-center justify-between gap-4">
                                                        <div>
                                                            <div className="flex items-center gap-2">
                                                                <span className="font-semibold text-gray-900">{s.skillName}</span>
                                                                {s.weight > 0 && (
                                                                    <span className="text-xs text-gray-400">({s.weight}%)</span>
                                                                )}
                                                            </div>
                                                            <p className="text-xs text-gray-500 mt-0.5">{s.description}</p>
                                                        </div>
                                                        <div className="text-right shrink-0">
                                                            <div className="flex items-baseline justify-end gap-1">
                                                                <span className="text-xl font-bold text-red-600">{itemFive.toFixed(1)}</span>
                                                                <span className="text-xs text-gray-400">/5</span>
                                                            </div>
                                                            <p className="text-[11px] text-gray-500">{s.score}/100 ({itemLevel})</p>
                                                        </div>
                                                    </div>
                                                    <Progress value={s.score} className={`h-2.5 ${s.score >= 80 ? 'bg-green-100 [&>div]:bg-green-500' : s.score >= 60 ? 'bg-blue-100 [&>div]:bg-blue-500' : s.score >= 40 ? 'bg-yellow-100 [&>div]:bg-yellow-500' : 'bg-red-100 [&>div]:bg-red-500'}`} />
                                                    {s.comment && (
                                                        <div className="bg-gray-50 rounded-lg p-3 text-sm text-gray-700 border border-gray-100 mt-2 flex items-start gap-2">
                                                            <MessageSquareQuote className="w-4 h-4 text-gray-400 shrink-0 mt-0.5" /><p className="whitespace-pre-wrap leading-relaxed">{s.comment}</p>
                                                        </div>
                                                    )}
                                                </div>
                                            );
                                        })}
                                    </div>
                                ))}
                            </div>
                            {evaluation.overallComment && (
                                <>
                                    <Separator />
                                    <div className="bg-red-50/50 border border-red-100 rounded-xl p-4">
                                        <h4 className="flex items-center gap-2 text-sm font-bold text-red-900 mb-2"><CheckCircle2 className="w-4 h-4 text-red-600" /> Nhận xét chung từ Mentor</h4>
                                        <p className="text-sm text-gray-700 whitespace-pre-wrap leading-relaxed">{evaluation.overallComment}</p>
                                    </div>
                                </>
                            )}
                        </div>
                    </>
                )}
            </DialogContent>
        </Dialog>
    );
}