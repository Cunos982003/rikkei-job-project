import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useParams, useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Card, CardContent, CardHeader, CardTitle } from '../../components/common/Card';
import { Button } from '../../components/common/Button';
import { Badge } from '../../components/common/Badge';
import {
    UserCircle,
    ChevronDown,
    Loader2,
    Save,
    Lock,
    CheckCircle2,
    ArrowLeft,
    Award,
    Sparkles,
    Briefcase,
    FileText,
} from 'lucide-react';
import { MentorJdEvaluationFlow } from './components/MentorJdEvaluationFlow';
import {
    evaluationApi,
    type EvaluationDetailResponse,
    type EvaluationTemplateResponse,
    type MentorEvaluationTaskItem,
    type UpdateEvaluationRequest,
} from '../../api/endpoints/evaluation.api';
import { candidateKeys } from '../../api/queryKeys';
import {
    FIVE_SCALE_LABELS,
    FIVE_SCALE_LEVELS,
    computeWeightedAverage,
    fiveScaleToScore,
    groupCriteriaByCategory,
    scoreToFiveLevel,
    scoreToFiveScale,
} from './utils/evaluationUtils';
import { toast } from 'sonner';
import { confirmAction } from '@/store/useConfirmStore';
import { useSmartBack } from '../../hooks/useSmartBack';
import { shouldToastInCatch } from "@/utils/jobSafety";

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export default function MentorEvaluationFormPage() {
    const { id: routeId } = useParams();
    const [searchParams] = useSearchParams();
    const navigate = useNavigate();
    const goBack = useSmartBack('/mentor/evaluations');
    const queryClient = useQueryClient();

    const isExistingId = Boolean(routeId && routeId !== 'create' && UUID_REGEX.test(routeId));
    const isCreateNewMode = !isExistingId && searchParams.get('mode') === 'new';

    const queryContext = (searchParams.get('context')?.toUpperCase() === 'INTERVIEW' ? 'INTERVIEW' : 'INTERNSHIP') as 'INTERNSHIP' | 'INTERVIEW';
    const queryUserId = searchParams.get('userId') || '';
    const queryJobId = searchParams.get('jobId') || '';
    const queryTemplateId = searchParams.get('templateId') || '';
    const queryBatchId = searchParams.get('batchId') || '';
    const queryInterviewRoundId = searchParams.get('interviewRoundId') || '';
    const queryCandidateName = searchParams.get('candidateName') || '';
    const queryLabel = searchParams.get('label') || '';
    const queryPeriodLabel = searchParams.get('periodLabel') || '';
    const queryEvalMode = searchParams.get('evalMode')?.toUpperCase();

    const [formMode, setFormMode] = useState<'JD_SKILL' | 'TEMPLATE'>(() => {
        if (queryEvalMode === 'TEMPLATE' || queryContext === 'INTERVIEW' || Boolean(queryInterviewRoundId)) {
            return 'TEMPLATE';
        }
        return 'JD_SKILL';
    });

    const [selectedTaskKey, setSelectedTaskKey] = useState<string>('');
    const [selectedTemplateId, setSelectedTemplateId] = useState<string>(queryTemplateId);
    const [periodLabel, setPeriodLabel] = useState<string>(
        queryPeriodLabel || (isCreateNewMode ? 'Đánh giá định kỳ' : '')
    );
    const [scores, setScores] = useState<Record<string, number>>({});
    const [comments, setComments] = useState<Record<string, string>>({});
    const [overallComment, setOverallComment] = useState('');
    const [lastSavedTime, setLastSavedTime] = useState<string | null>(null);
    const [isDirty, setIsDirty] = useState(false);
    const [jdFlowDirty, setJdFlowDirty] = useState(false);
    const hydratedEvalIdRef = useRef<string | null>(null);

    // 1. Load existing evaluation when editing/viewing by UUID
    const {
        data: existingEvaluation,
        isLoading: evalLoading,
        isError: evalError,
    } = useQuery({
        queryKey: ['evaluation-detail', routeId],
        queryFn: () => evaluationApi.getEvaluationById(routeId!),
        enabled: isExistingId,
    });

    // 2. Load mentor's assigned tasks when creating from /mentor/evaluations/create
    const { data: tasksResponse, isLoading: tasksLoading } = useQuery({
        queryKey: ['mentor-evaluation-tasks', 'ALL'],
        queryFn: () => evaluationApi.getMentorEvaluationTasks(),
        enabled: !isExistingId,
    });

    const availableTasks = useMemo(() => {
        const items = tasksResponse?.items ?? [];
        if (isCreateNewMode) {
            return items;
        }
        return items.filter((t) => t.status !== 'SUBMITTED');
    }, [tasksResponse, isCreateNewMode]);

    // Determine active task context & candidate
    const selectedTask: MentorEvaluationTaskItem | undefined = useMemo(() => {
        if (isExistingId) return undefined;
        if (selectedTaskKey) {
            return (tasksResponse?.items ?? []).find((t) => t.taskKey === selectedTaskKey);
        }
        if (queryUserId) {
            return (tasksResponse?.items ?? []).find(
                (t) =>
                    t.userId === queryUserId &&
                    t.context === queryContext &&
                    (queryContext === 'INTERNSHIP'
                        ? !queryBatchId || t.batchId === queryBatchId
                        : !queryInterviewRoundId || t.interviewRoundId === queryInterviewRoundId)
            );
        }
        return availableTasks[0];
    }, [isExistingId, selectedTaskKey, tasksResponse, queryUserId, queryContext, queryBatchId, queryInterviewRoundId, availableTasks]);

    const activeUserId = existingEvaluation?.userId || selectedTask?.userId || queryUserId;
    const activeContext = (existingEvaluation?.context || selectedTask?.context || queryContext) as 'INTERNSHIP' | 'INTERVIEW';
    const activeBatchId = existingEvaluation?.batchId ?? selectedTask?.batchId ?? (queryBatchId || undefined);
    const activeInterviewRoundId =
        existingEvaluation?.interviewRoundId ?? selectedTask?.interviewRoundId ?? (queryInterviewRoundId || undefined);
    const isSubmitted = existingEvaluation?.status === 'SUBMITTED';

    // Chỉ tự chuyển hướng sang phiếu nháp cũ khi đang ở chế độ TEMPLATE mặc định (không đá khỏi luồng 3 bước JD_SKILL)
    useEffect(() => {
        if (!isExistingId && !isCreateNewMode && formMode === 'TEMPLATE' && selectedTask?.evaluationId) {
            navigate(`/mentor/evaluations/${selectedTask.evaluationId}`, { replace: true });
        }
    }, [isExistingId, isCreateNewMode, formMode, selectedTask, navigate]);

    // 3. Load active templates (with criteria) for active context
    const { data: templates = [], isLoading: templatesLoading } = useQuery({
        queryKey: ['evaluation-templates', activeContext],
        queryFn: () => evaluationApi.getTemplates(undefined, activeContext),
    });

    const activeTemplate = useMemo<EvaluationTemplateResponse | undefined>(() => {
        const targetId = selectedTemplateId || existingEvaluation?.templateId || selectedTask?.templateId || queryTemplateId;
        if (targetId) {
            const matched = templates.find((t) => t.id === targetId);
            if (matched) return matched;
        }
        // Preserve historical template snapshot for already-submitted evaluations even if template was later deactivated
        if (isSubmitted && existingEvaluation && existingEvaluation.scores?.length > 0) {
            return {
                id: existingEvaluation.templateId || '',
                name: existingEvaluation.templateName || 'Mẫu đánh giá đã lưu',
                description: null,
                position: null,
                context: existingEvaluation.context,
                active: false,
                criteria: existingEvaluation.scores.map((s) => ({
                    id: s.criterionId,
                    skillId: s.skillId,
                    skillCode: s.skillCode ?? undefined,
                    skillName: s.skillName ?? undefined,
                    category: s.category ?? null,
                    description: s.description ?? null,
                    weight: s.weight ?? 0,
                })),
            };
        }
        const populated = templates.filter((t) => t.criteria.length > 0);
        const candidates = populated.length > 0 ? populated : templates;
        if (candidates.length > 1 && activeContext === 'INTERNSHIP') {
            const hint = `${selectedTask?.topicOrPosition || ''} ${queryLabel}`.toLowerCase();
            if (/frontend|mobile|react|flutter|ui|ux|ios|android/.test(hint)) {
                const feMatch = candidates.find((t) => /frontend|mobile/i.test(t.name));
                if (feMatch) return feMatch;
            } else if (/java|spring|backend/.test(hint)) {
                const javaMatch = candidates.find((t) => /java/i.test(t.name));
                if (javaMatch) return javaMatch;
            }
            const specMatch = candidates.find((t) => /4 nhóm năng lực|ioc/i.test(t.name));
            if (specMatch) return specMatch;
        }
        return candidates[0] ?? templates[0];
    }, [selectedTemplateId, existingEvaluation, isSubmitted, selectedTask, queryTemplateId, templates, activeContext, queryLabel]);

    // 4. Load live candidate summary (skills & accepted internship tasks)
    const { data: candidateSummary, isLoading: summaryLoading } = useQuery({
        queryKey: ['mentor-candidate-summary', activeUserId, activeBatchId || ''],
        queryFn: () => evaluationApi.getCandidateEvaluationSummary(activeUserId, activeBatchId),
        enabled: Boolean(activeUserId),
    });

    // Hydrate form state from existing DRAFT/SUBMITTED evaluation (survives F5 reload!)
    useEffect(() => {
        if (!existingEvaluation || hydratedEvalIdRef.current === existingEvaluation.id) {
            return;
        }
        hydratedEvalIdRef.current = existingEvaluation.id;
        setSelectedTemplateId(existingEvaluation.templateId || '');
        setPeriodLabel(existingEvaluation.periodLabel || '');
        setOverallComment(existingEvaluation.overallComment || '');
        const nextScores: Record<string, number> = {};
        const nextComments: Record<string, string> = {};
        for (const s of existingEvaluation.scores || []) {
            nextScores[s.criterionId] = s.score;
            if (s.comment) {
                nextComments[s.criterionId] = s.comment;
            }
        }
        setScores(nextScores);
        setComments(nextComments);
        setIsDirty(false);
    }, [existingEvaluation]);

    const formatClock = () => {
        const now = new Date();
        return `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}`;
    };

    const buildScoreInputs = useCallback(() => {
        const criteriaList = activeTemplate?.criteria ?? [];
        const ids = new Set<string>([
            ...Object.keys(scores),
            ...criteriaList.map((c) => c.id),
        ]);
        const result: UpdateEvaluationRequest['scores'] = [];
        ids.forEach((criterionId) => {
            if (scores[criterionId] !== undefined) {
                result.push({
                    criterionId,
                    score: scores[criterionId],
                    comment: comments[criterionId] || '',
                });
            }
        });
        return result;
    }, [activeTemplate, scores, comments]);

    const saveDraftMutation = useMutation({
        mutationFn: async (payload: UpdateEvaluationRequest): Promise<EvaluationDetailResponse> => {
            if (isExistingId && routeId) {
                return evaluationApi.updateEvaluation(routeId, payload);
            }
            if (!activeTemplate?.id || !activeUserId) {
                throw new Error('Vui lòng chọn ứng viên và mẫu đánh giá');
            }
            return evaluationApi.createEvaluation({
                templateId: activeTemplate.id,
                userId: activeUserId,
                context: activeContext,
                batchId: activeBatchId,
                interviewRoundId: activeInterviewRoundId,
                periodLabel: payload.periodLabel ?? (periodLabel.trim() || undefined),
                allowDuplicate: isCreateNewMode,
                overallComment: payload.overallComment,
                scores: payload.scores,
            });
        },
        onSuccess: (saved) => {
            setLastSavedTime(formatClock());
            setIsDirty(false);
            queryClient.setQueryData(['evaluation-detail', saved.id], saved);
            queryClient.invalidateQueries({ queryKey: ['mentor-evaluation-tasks'] });
            queryClient.invalidateQueries({ queryKey: ['mentor-students'] });
            queryClient.invalidateQueries({ queryKey: ['mentor-student-evaluations'] });
            if (!isExistingId && saved.id) {
                hydratedEvalIdRef.current = saved.id;
                navigate(`/mentor/evaluations/${saved.id}`, { replace: true });
            }
        },
        onError: (error: unknown) => {
            const err = error as { response?: { data?: { message?: string } }; message?: string };
            if (shouldToastInCatch(error)) {
              toast.error('Lỗi khi lưu nháp: ' + (err?.response?.data?.message || err?.message || 'Vui lòng thử lại'));
            }
        },
    });

    const submitMutation = useMutation({
        mutationFn: (targetId: string) => evaluationApi.submitEvaluation(targetId),
        onSuccess: (submitted) => {
            setIsDirty(false);
            queryClient.setQueryData(['evaluation-detail', submitted.id], submitted);
            queryClient.invalidateQueries({ queryKey: ['mentor-evaluation-tasks'] });
            queryClient.invalidateQueries({ queryKey: ['mentor-students'] });
            queryClient.invalidateQueries({ queryKey: ['mentor-student-evaluations'] });
            queryClient.invalidateQueries({ queryKey: ['mentor-candidate-summary'] });
            queryClient.invalidateQueries({ queryKey: ['profile-evaluations'] });
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.evaluations(submitted.userId) });
            queryClient.invalidateQueries({ queryKey: candidateKeys.skills.byUser(submitted.userId) });
            queryClient.invalidateQueries({ queryKey: ['mySkills'] });
            queryClient.invalidateQueries({ queryKey: ['myCompetency'] });
            toast.success('Đã gửi phiếu đánh giá thành công!');
            navigate('/mentor/evaluations');
        },
        onError: (error: unknown) => {
            const err = error as { response?: { data?: { message?: string } }; message?: string };
            if (shouldToastInCatch(error)) {
              toast.error('Không thể gửi phiếu: ' + (err?.response?.data?.message || err?.message || 'Vui lòng kiểm tra đủ điểm tất cả tiêu chí'));
            }
        },
    });

    const handleSaveDraft = useCallback(() => {
        if (!isDirty || isSubmitted || saveDraftMutation.isPending || !activeUserId || !activeTemplate?.id) {
            return;
        }
        saveDraftMutation.mutate({
            templateId: activeTemplate.id,
            periodLabel: periodLabel.trim() || undefined,
            overallComment,
            scores: buildScoreInputs(),
        });
    }, [isDirty, isSubmitted, saveDraftMutation, activeUserId, activeTemplate, periodLabel, overallComment, buildScoreInputs]);

    const handleSaveDraftRef = useRef(handleSaveDraft);
    useEffect(() => {
        handleSaveDraftRef.current = handleSaveDraft;
    }, [handleSaveDraft]);

    // Auto-save every 30s (stable interval, not reset on keystrokes)
    useEffect(() => {
        if (isSubmitted) return;
        const interval = setInterval(() => {
            handleSaveDraftRef.current();
        }, 30000);
        return () => clearInterval(interval);
    }, [isSubmitted]);

    // Warn on browser reload/close when dirty
    useEffect(() => {
        const handleBeforeUnload = (e: BeforeUnloadEvent) => {
            if (isDirty && !isSubmitted) {
                e.preventDefault();
                e.returnValue = '';
            }
        };
        window.addEventListener('beforeunload', handleBeforeUnload);
        return () => window.removeEventListener('beforeunload', handleBeforeUnload);
    }, [isDirty, isSubmitted]);

    // Warn on in-app <a href> navigation clicks when dirty (BrowserRouter safe)
    useEffect(() => {
        if (!isDirty || isSubmitted) return;
        const handleDocClick = (e: MouseEvent) => {
            const target = (e.target as HTMLElement | null)?.closest('a');
            if (!target) return;
            const href = target.getAttribute('href');
            if (!href || href.startsWith('#')) return;
            e.preventDefault();
            e.stopPropagation();
            void confirmAction({
                title: 'Rời khỏi trang đánh giá',
                message: 'Bạn còn thay đổi chưa lưu. Bạn có chắc muốn rời khỏi trang này?',
                confirmLabel: 'Rời trang',
                variant: 'danger',
            }).then((ok) => {
                if (ok) {
                    setIsDirty(false);
                    if (href.startsWith('/')) {
                        navigate(href);
                    } else {
                        window.location.href = href;
                    }
                }
            });
        };
        document.addEventListener('click', handleDocClick, true);
        return () => document.removeEventListener('click', handleDocClick, true);
    }, [isDirty, isSubmitted, navigate]);

    const updateScore = (criterionId: string, val: number) => {
        if (isSubmitted) return;
        setScores((prev) => ({ ...prev, [criterionId]: val }));
        setIsDirty(true);
    };

    const updateComment = (criterionId: string, val: string) => {
        if (isSubmitted) return;
        setComments((prev) => ({ ...prev, [criterionId]: val }));
        setIsDirty(true);
    };

    const handleLeave = async () => {
        if (isDirty && !isSubmitted) {
            const ok = await confirmAction({
                title: 'Rời khỏi trang đánh giá',
                message: 'Bạn còn thay đổi chưa lưu. Bạn có chắc muốn rời khỏi trang này?',
                confirmLabel: 'Rời trang',
                variant: 'danger',
            });
            if (!ok) {
                return;
            }
        }
        goBack();
    };

    const handleSubmit = async () => {
        if (isSubmitted) return;
        const criteriaList = activeTemplate?.criteria ?? [];
        if (!activeTemplate || criteriaList.length === 0) {
            toast.error('Chưa có mẫu khung đánh giá sẵn sàng. Vui lòng liên hệ Staff hoặc Admin.');
            return;
        }
        const missing = criteriaList.filter((c) => scores[c.id] === undefined);
        if (missing.length > 0) {
            toast.error(
                `Vui lòng chấm điểm đầy đủ ${missing.length} tiêu chí còn thiếu: ${missing
                    .map((m) => m.skillName || m.description || m.id)
                    .join(', ')}`
            );
            return;
        }
        const ok = await confirmAction({
            title: 'Gửi phiếu đánh giá',
            message: 'Gửi xong không sửa được. Bạn có chắc chắn muốn gửi phiếu đánh giá này?',
            confirmLabel: 'Gửi phiếu đánh giá',
        });
        if (!ok) {
            return;
        }

        const payload: UpdateEvaluationRequest = {
            templateId: activeTemplate?.id,
            periodLabel: periodLabel.trim() || undefined,
            overallComment,
            scores: buildScoreInputs(),
        };

        try {
            const saved = await saveDraftMutation.mutateAsync(payload);
            const targetId = isExistingId && routeId ? routeId : saved.id;
            if (targetId) {
                submitMutation.mutate(targetId);
            }
        } catch {
            // Error toast handled in saveDraftMutation.onError
        }
    };

    const groupedCriteria = useMemo(
        () => groupCriteriaByCategory(activeTemplate?.criteria ?? []),
        [activeTemplate]
    );

    const liveAverage = useMemo(() => {
        const criteria = activeTemplate?.criteria ?? [];
        const scored = criteria.filter((c) => scores[c.id] !== undefined);
        const avg100 = computeWeightedAverage(
            criteria.map((c) => ({
                score: scores[c.id],
                weight: c.weight,
            }))
        );
        return {
            scoredCount: scored.length,
            totalCount: criteria.length,
            avg100,
            avgFive: avg100 !== null ? avg100 / 20 : null,
        };
    }, [activeTemplate, scores]);

    if (evalLoading || (!isExistingId && tasksLoading && !activeUserId)) {
        return (
            <div className="container mx-auto py-16 flex items-center justify-center gap-2 text-sm text-muted">
                <Loader2 className="h-5 w-5 animate-spin text-primary" />
                Đang tải phiếu đánh giá...
            </div>
        );
    }

    if (isExistingId && evalError) {
        return (
            <div className="container mx-auto py-16 max-w-xl text-center space-y-4">
                <p className="text-sm text-rose-600">Không tìm thấy phiếu đánh giá hoặc bạn không có quyền truy cập phiếu này.</p>
                <Button variant="outline" onClick={goBack}>
                    Quay lại danh sách
                </Button>
            </div>
        );
    }

    const isExistingJdSkill = isExistingId && existingEvaluation?.evaluationMode === 'JD_SKILL';
    const shouldRenderJdSkillFlow = isExistingJdSkill || (!isExistingId && formMode === 'JD_SKILL');

    if (shouldRenderJdSkillFlow) {
        return (
            <div className="w-full max-w-6xl mx-auto py-8 px-4 sm:px-6 space-y-6">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div>
                        <button
                            type="button"
                            onClick={async () => {
                                if (jdFlowDirty) {
                                    const ok = await confirmAction({
                                        title: 'Rời khỏi trang đánh giá',
                                        message: 'Bạn còn điểm đánh giá chưa lưu. Bạn có chắc muốn rời khỏi trang này?',
                                        confirmLabel: 'Rời trang',
                                        variant: 'danger',
                                    });
                                    if (!ok) return;
                                }
                                goBack();
                            }}
                            className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-primary mb-2 cursor-pointer"
                        >
                            <ArrowLeft className="w-3.5 h-3.5" /> Quay lại danh sách đánh giá
                        </button>
                        <h1 className="text-2xl font-bold text-slate-900">
                            {isExistingJdSkill ? 'Chi tiết phiếu đánh giá kỹ năng JD' : 'Đánh giá kỹ năng ứng viên theo JD (IOC)'}
                        </h1>
                        <p className="text-sm text-slate-500 mt-1">
                            Chọn đợt thực tập IOC &amp; JD &rarr; chọn ứng viên đang tham gia JD đó &rarr; chấm trực tiếp từng kỹ năng yêu cầu của JD.
                        </p>
                    </div>
                    {!isExistingId && (
                        <div className="inline-flex rounded-xl border border-slate-200 bg-slate-100 p-1 shrink-0">
                            <button
                                type="button"
                                onClick={() => setFormMode('JD_SKILL')}
                                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-white text-primary shadow-xs cursor-pointer"
                            >
                                <Briefcase className="w-3.5 h-3.5" /> Theo kỹ năng JD (IOC)
                            </button>
                            <button
                                type="button"
                                onClick={async () => {
                                    if (jdFlowDirty) {
                                        const ok = await confirmAction({
                                            title: 'Chuyển chế độ đánh giá',
                                            message: 'Bạn còn thay đổi chưa lưu ở luồng kỹ năng JD. Chuyển chế độ sẽ bỏ thay đổi chưa lưu?',
                                            confirmLabel: 'Chuyển chế độ',
                                            variant: 'danger',
                                        });
                                        if (!ok) return;
                                    }
                                    setFormMode('TEMPLATE');
                                }}
                                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold text-slate-600 hover:text-slate-900 cursor-pointer"
                            >
                                <FileText className="w-3.5 h-3.5" /> Theo mẫu / Phỏng vấn
                            </button>
                        </div>
                    )}
                </div>

                <MentorJdEvaluationFlow
                    initialUserId={queryUserId}
                    initialJobId={queryJobId}
                    initialBatchId={queryBatchId}
                    existingEvaluation={isExistingJdSkill ? existingEvaluation : null}
                    onDirtyChange={setJdFlowDirty}
                />
            </div>
        );
    }

    const displayCandidateName =
        candidateSummary?.fullName ||
        selectedTask?.candidateName ||
        queryCandidateName ||
        'Chưa chọn ứng viên';
    const displayContextLabel =
        selectedTask?.batchOrRoundName ||
        queryLabel ||
        (activeContext === 'INTERNSHIP' ? 'Thực tập IOC' : 'Phỏng vấn');

    return (
        <div className="w-full max-w-5xl mx-auto py-8 px-4 sm:px-6 space-y-6">
            {!isExistingId && (
                <div className="flex justify-end">
                    <div className="inline-flex rounded-xl border border-slate-200 bg-slate-100 p-1">
                        <button
                            type="button"
                            onClick={() => setFormMode('JD_SKILL')}
                            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold text-slate-600 hover:text-slate-900 cursor-pointer"
                        >
                            <Briefcase className="w-3.5 h-3.5" /> Theo kỹ năng JD (IOC)
                        </button>
                        <button
                            type="button"
                            onClick={() => setFormMode('TEMPLATE')}
                            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-white text-primary shadow-xs cursor-pointer"
                        >
                            <FileText className="w-3.5 h-3.5" /> Theo mẫu / Phỏng vấn
                        </button>
                    </div>
                </div>
            )}
            <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3">
                <div className="space-y-1">
                    <button
                        type="button"
                        onClick={handleLeave}
                        className="inline-flex items-center gap-1.5 text-xs text-muted hover:text-foreground mb-1"
                    >
                        <ArrowLeft className="h-3.5 w-3.5" />
                        Quay lại danh sách cần đánh giá
                    </button>
                    <div className="flex flex-wrap items-center gap-2">
                        <h1 className="text-2xl font-bold text-foreground">
                            {isSubmitted
                                ? 'Chi tiết phiếu đánh giá (Đã gửi)'
                                : isCreateNewMode
                                  ? 'Tạo phiếu đánh giá mới'
                                  : 'Nhập phiếu đánh giá'}
                        </h1>
                        {isCreateNewMode && (
                            <Badge variant="outline" size="sm" className="border-primary/40 text-primary bg-primary/5">
                                <Sparkles className="h-3 w-3 mr-1" />
                                Kỳ / Phiếu mới
                            </Badge>
                        )}
                    </div>
                    <p className="text-muted text-sm">
                        Ứng viên: <span className="font-semibold text-foreground">{displayCandidateName}</span>
                        {' • '}
                        <span>{displayContextLabel}</span>
                        {periodLabel.trim() ? ` • ${periodLabel.trim()}` : ''}
                    </p>
                </div>

                <div className="text-xs font-medium text-muted shrink-0">
                    {isSubmitted ? (
                        <Badge variant="verified">
                            <Lock className="h-3 w-3" />
                            Đã gửi — Không thể sửa
                        </Badge>
                    ) : saveDraftMutation.isPending ? (
                        'Đang lưu nháp...'
                    ) : lastSavedTime ? (
                        `Đã lưu lúc ${lastSavedTime}`
                    ) : isDirty ? (
                        'Có thay đổi chưa lưu'
                    ) : isExistingId ? (
                        'Đã đồng bộ bản nháp'
                    ) : (
                        'Chưa lưu'
                    )}
                </div>
            </div>

            {isSubmitted && (
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-4 flex items-center gap-3 text-sm text-emerald-900">
                    <CheckCircle2 className="h-5 w-5 text-emerald-600 shrink-0" />
                    <div>
                        Phiếu đánh giá này đã được gửi và tạo bằng chứng xác thực <strong>MENTOR</strong> cho ứng viên. Nội dung đã được khóa.
                    </div>
                </div>
            )}

            {/* Chọn ứng viên cần đánh giá khi mở /mentor/evaluations/create */}
            {!isExistingId && availableTasks.length > 0 && (
                <div className="bg-surface p-4 rounded-xl border border-border shadow-2xs flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
                    <div className="flex items-center gap-3">
                        <div className="bg-primary/10 p-2 rounded-lg">
                            <UserCircle className="w-5 h-5 text-primary" />
                        </div>
                        <div>
                            <label htmlFor="mentor-task-select" className="text-sm font-semibold text-foreground block">
                                Chọn ứng viên / vòng cần đánh giá
                            </label>
                            <p className="text-xs text-muted">Danh sách học viên IOC và vòng phỏng vấn được giao cho bạn</p>
                        </div>
                    </div>

                    <div className="relative w-full sm:w-80">
                        <select
                            id="mentor-task-select"
                            value={selectedTask?.taskKey || ''}
                            onChange={async (e) => {
                                const nextKey = e.target.value;
                                if (isDirty) {
                                    const ok = await confirmAction({
                                        title: 'Chuyển ứng viên',
                                        message: 'Bạn còn thay đổi chưa lưu. Chuyển ứng viên sẽ bỏ thay đổi hiện tại?',
                                        confirmLabel: 'Chuyển ứng viên',
                                        variant: 'danger',
                                    });
                                    if (!ok) return;
                                }
                                const next = availableTasks.find((t) => t.taskKey === nextKey);
                                setSelectedTaskKey(nextKey);
                                setSelectedTemplateId(next?.templateId || '');
                                setScores({});
                                setComments({});
                                setOverallComment('');
                                setIsDirty(false);
                            }}
                            className="w-full appearance-none bg-background border border-border text-foreground text-sm rounded-lg p-2.5 pr-8 font-medium cursor-pointer outline-none focus:border-primary"
                        >
                            {availableTasks.map((task) => (
                                <option key={task.taskKey} value={task.taskKey}>
                                    {task.candidateName} — {task.batchOrRoundName}
                                    {task.status === 'SUBMITTED' ? ' (Đã có phiếu trước đó)' : ''}
                                </option>
                            ))}
                        </select>
                        <ChevronDown className="w-4 h-4 text-muted pointer-events-none absolute right-2.5 top-3" />
                    </div>
                </div>
            )}

            {!isExistingId && !tasksLoading && !activeUserId && (
                <Card>
                    <CardContent className="py-10 text-center text-sm text-muted">
                        Hiện tại bạn chưa có ứng viên hoặc vòng phỏng vấn nào cần đánh giá.
                    </CardContent>
                </Card>
            )}

            {activeUserId && (
                <>
                    {/* Kỳ / Giai đoạn đánh giá */}
                    <div className="bg-surface p-4 rounded-xl border border-border space-y-2.5">
                        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                            <div>
                                <label htmlFor="evaluation-period-label" className="text-sm font-semibold text-foreground block">
                                    Kỳ / Giai đoạn đánh giá
                                </label>
                                <p className="text-xs text-muted">
                                    Phân biệt đánh giá giữa kỳ, cuối kỳ hoặc bổ sung trong cùng một đợt thực tập
                                </p>
                            </div>
                            <input
                                id="evaluation-period-label"
                                type="text"
                                maxLength={120}
                                disabled={isSubmitted}
                                placeholder="VD: Đánh giá giữa kỳ, Đánh giá cuối kỳ..."
                                value={periodLabel}
                                onChange={(e) => {
                                    setPeriodLabel(e.target.value);
                                    setIsDirty(true);
                                }}
                                onBlur={handleSaveDraft}
                                className="w-full sm:w-72 rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary disabled:opacity-60"
                            />
                        </div>
                        {!isSubmitted && (
                            <div className="flex flex-wrap gap-1.5">
                                {['Đánh giá giữa kỳ', 'Đánh giá cuối kỳ', 'Đánh giá định kỳ', 'Đánh giá bổ sung'].map((preset) => (
                                    <button
                                        key={preset}
                                        type="button"
                                        onClick={() => {
                                            setPeriodLabel(preset);
                                            setIsDirty(true);
                                        }}
                                        className={`text-xs px-2.5 py-1 rounded-full border transition-colors ${
                                            periodLabel.trim() === preset
                                                ? 'border-primary bg-primary/10 text-primary font-medium'
                                                : 'border-border bg-background text-muted hover:text-foreground'
                                        }`}
                                    >
                                        {preset}
                                    </button>
                                ))}
                            </div>
                        )}
                    </div>

                    {/* Chọn mẫu khung đánh giá (do Admin / Staff ban hành) */}
                    <div className="bg-surface p-4 rounded-xl border border-border">
                        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                            <div className="min-w-0">
                                <p className="text-sm font-semibold text-foreground">Mẫu khung đánh giá</p>
                                <p className="text-xs text-muted truncate">
                                    {activeTemplate?.description || 'Khung tiêu chí kỹ năng chuẩn do Admin / Staff ban hành'}
                                </p>
                            </div>
                            <div className="shrink-0">
                                <select
                                    aria-label="Chọn mẫu khung đánh giá"
                                    value={activeTemplate?.id || ''}
                                    disabled={isSubmitted || templates.length === 0}
                                    onChange={async (e) => {
                                        const nextId = e.target.value;
                                        if (!nextId || nextId === activeTemplate?.id) return;
                                        if (Object.keys(scores).length > 0) {
                                            const ok = await confirmAction({
                                                title: 'Đổi mẫu khung đánh giá',
                                                message: 'Đổi mẫu khung đánh giá sẽ làm mới điểm của các tiêu chí đã nhập trên bản nháp này. Tiếp tục?',
                                                confirmLabel: 'Tiếp tục',
                                                variant: 'danger',
                                            });
                                            if (!ok) return;
                                        }
                                        setSelectedTemplateId(nextId);
                                        setScores({});
                                        setComments({});
                                        if (isExistingId && routeId && !isSubmitted) {
                                            saveDraftMutation.mutate({
                                                templateId: nextId,
                                                periodLabel: periodLabel.trim() || undefined,
                                                overallComment,
                                                scores: [],
                                            });
                                        } else {
                                            setIsDirty(true);
                                        }
                                    }}
                                    className="max-w-full sm:max-w-[340px] rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground disabled:opacity-60"
                                >
                                    {templates.length === 0 ? (
                                        <option value={activeTemplate?.id || ''}>
                                            {activeTemplate?.name || 'Chưa có mẫu khung đánh giá sẵn sàng'}
                                        </option>
                                    ) : (
                                        <>
                                            {activeTemplate && !templates.some((t) => t.id === activeTemplate.id) && (
                                                <option value={activeTemplate.id}>
                                                    {activeTemplate.name} (Đã ngừng kích hoạt)
                                                </option>
                                            )}
                                            {templates.map((tpl) => (
                                                <option key={tpl.id} value={tpl.id}>
                                                    {tpl.name} ({tpl.context}) — {tpl.criteria.length} tiêu chí
                                                </option>
                                            ))}
                                        </>
                                    )}
                                </select>
                            </div>
                        </div>
                    </div>

                    {/* Tóm tắt ứng viên thật từ backend */}
                    <Card className="bg-slate-50/70 border-border">
                        <CardHeader className="py-3">
                            <CardTitle className="text-sm font-semibold text-foreground">
                                Tóm tắt thông tin ứng viên
                            </CardTitle>
                        </CardHeader>
                        <CardContent className="text-sm space-y-3 pb-4">
                            {summaryLoading ? (
                                <div className="text-xs text-muted flex items-center gap-2">
                                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                                    Đang tải kỹ năng và task thực tập...
                                </div>
                            ) : (
                                <>
                                    <div>
                                        <span className="font-medium text-foreground block">
                                            Kỹ năng hiện có (điểm tổng hợp đa nguồn):
                                        </span>
                                        <span className="text-[11px] text-muted block mb-1.5">
                                            Tính theo trọng số từ LMS, Khảo thí, Thực tập IOC và Đánh giá Mentor (không thay thế 100% các nguồn khác).
                                        </span>
                                        {candidateSummary?.skills && candidateSummary.skills.length > 0 ? (
                                            <div className="flex flex-wrap gap-1.5">
                                                {candidateSummary.skills.map((sk) => (
                                                    <Badge key={sk.skillId} variant="outline" size="sm">
                                                        {sk.skillName}
                                                        {sk.verifiedScore != null ? ` • ${sk.verifiedScore}/100` : ''}
                                                        {sk.level ? ` (${sk.level})` : ''}
                                                    </Badge>
                                                ))}
                                            </div>
                                        ) : (
                                            <span className="text-xs text-muted">Chưa có dữ liệu điểm kỹ năng</span>
                                        )}
                                    </div>

                                    <div>
                                        <span className="font-medium text-foreground block mb-1">
                                            Task thực tập đã nghiệm thu ({candidateSummary?.acceptedTasksCount ?? 0}/{candidateSummary?.totalTasksCount ?? 0}):
                                        </span>
                                        {candidateSummary?.internshipTasks && candidateSummary.internshipTasks.length > 0 ? (
                                            <ul className="list-disc list-inside text-xs text-muted space-y-0.5">
                                                {candidateSummary.internshipTasks.map((t, idx) => (
                                                    <li key={idx}>
                                                        {t.title} — <strong className="text-foreground">{t.acceptedScore}đ</strong>
                                                    </li>
                                                ))}
                                            </ul>
                                        ) : (
                                            <span className="text-xs text-muted">Không có task thực tập nghiệm thu</span>
                                        )}
                                    </div>
                                </>
                            )}
                        </CardContent>
                    </Card>

                    {/* Danh sách tiêu chí chấm điểm theo 4 nhóm năng lực */}
                    {templatesLoading ? (
                        <div className="py-8 text-center text-sm text-muted">Đang tải tiêu chí đánh giá...</div>
                    ) : !activeTemplate || activeTemplate.criteria.length === 0 ? (
                        <Card>
                            <CardContent className="py-8 text-center space-y-2">
                                <p className="text-sm font-medium text-foreground">
                                    Chưa có mẫu khung đánh giá sẵn sàng cho bối cảnh {activeContext === 'INTERNSHIP' ? 'Thực tập IOC' : 'Phỏng vấn'}.
                                </p>
                                <p className="text-xs text-muted">
                                    Vui lòng liên hệ Staff đào tạo hoặc Admin để kích hoạt và bổ sung tiêu chí cho mẫu đánh giá.
                                </p>
                            </CardContent>
                        </Card>
                    ) : (
                        <div className="space-y-6">
                            <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted px-1">
                                <span>Thang đánh giá nhanh (1–5) & điểm chi tiết (0–100):</span>
                                <span>1: Kém (20đ) • 2: Chưa đạt (40đ) • 3: Đạt (60đ) • 4: Tốt (80đ) • 5: Xuất sắc (100đ)</span>
                            </div>

                            {groupedCriteria.map((group) => (
                                <div key={group.category} className="space-y-3">
                                    <div className="flex items-center justify-between px-1">
                                        <h2 className="text-sm font-semibold text-foreground">{group.category}</h2>
                                        <span className="text-xs text-muted">{group.items.length} tiêu chí</span>
                                    </div>
                                    {group.items.map((criterion) => {
                                        const currentScore = scores[criterion.id];
                                        const fiveLevel = currentScore !== undefined ? scoreToFiveLevel(currentScore) : null;
                                        return (
                                            <div key={criterion.id} className="p-4 rounded-xl border border-border bg-surface space-y-3">
                                                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                                                    <div className="min-w-0">
                                                        <div className="flex flex-wrap items-center gap-2">
                                                            <span className="font-semibold text-base text-foreground">
                                                                {criterion.skillName || 'Kỹ năng'}
                                                            </span>
                                                            <span className="text-xs text-muted">Trọng số: {criterion.weight}%</span>
                                                            {fiveLevel !== null && (
                                                                <Badge variant="outline" size="sm">
                                                                    {scoreToFiveScale(currentScore)}/5 • {FIVE_SCALE_LABELS[fiveLevel]}
                                                                </Badge>
                                                            )}
                                                        </div>
                                                        {criterion.description && (
                                                            <p className="text-xs text-muted mt-0.5">{criterion.description}</p>
                                                        )}
                                                    </div>

                                                    <div className="flex flex-wrap items-center gap-2 shrink-0">
                                                        <div className="inline-flex items-center rounded-lg border border-border bg-background p-0.5">
                                                            {FIVE_SCALE_LEVELS.map((lvl) => {
                                                                const active = fiveLevel === lvl;
                                                                return (
                                                                    <button
                                                                        key={lvl}
                                                                        type="button"
                                                                        disabled={isSubmitted}
                                                                        title={`${lvl}/5 — ${FIVE_SCALE_LABELS[lvl]} (${fiveScaleToScore(lvl)}/100)`}
                                                                        onClick={() => updateScore(criterion.id, fiveScaleToScore(lvl))}
                                                                        className={`h-7 w-7 rounded-md text-xs font-semibold transition-colors disabled:opacity-60 ${
                                                                            active
                                                                                ? 'bg-primary text-white shadow-2xs'
                                                                                : 'text-muted hover:text-foreground hover:bg-surface'
                                                                        }`}
                                                                    >
                                                                        {lvl}
                                                                    </button>
                                                                );
                                                            })}
                                                        </div>

                                                        <div className="flex items-center gap-1.5">
                                                            <input
                                                                type="number"
                                                                min={0}
                                                                max={100}
                                                                disabled={isSubmitted}
                                                                aria-label={`Điểm ${criterion.skillName || 'kỹ năng'}`}
                                                                placeholder="0-100"
                                                                value={currentScore ?? ''}
                                                                onChange={(e) => {
                                                                    const raw = e.target.value;
                                                                    if (raw === '') return;
                                                                    const num = Math.max(0, Math.min(100, parseInt(raw, 10) || 0));
                                                                    updateScore(criterion.id, num);
                                                                }}
                                                                onBlur={handleSaveDraft}
                                                                className="w-20 rounded-md border border-border bg-background px-2.5 py-1 text-right text-sm font-bold text-primary outline-none focus:border-primary disabled:opacity-60"
                                                            />
                                                            <span className="text-xs font-medium text-muted">/100</span>
                                                        </div>
                                                    </div>
                                                </div>

                                                <input
                                                    type="range"
                                                    min="0"
                                                    max="100"
                                                    step="1"
                                                    disabled={isSubmitted}
                                                    value={currentScore ?? 0}
                                                    onChange={(e) => updateScore(criterion.id, parseInt(e.target.value, 10))}
                                                    onBlur={handleSaveDraft}
                                                    className="w-full accent-primary cursor-pointer disabled:opacity-60"
                                                />

                                                <input
                                                    type="text"
                                                    disabled={isSubmitted}
                                                    placeholder="Nhận xét cho tiêu chí này..."
                                                    className="w-full p-2 border border-border rounded-md text-sm bg-background text-foreground outline-none focus:border-primary disabled:opacity-60"
                                                    value={comments[criterion.id] ?? ''}
                                                    onChange={(e) => updateComment(criterion.id, e.target.value)}
                                                    onBlur={handleSaveDraft}
                                                />
                                            </div>
                                        );
                                    })}
                                </div>
                            ))}

                            {/* Live Weighted Average Score Summary */}
                            <div className="rounded-xl border border-primary/25 bg-primary/5 px-4 py-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                                <div className="flex items-center gap-2.5">
                                    <Award className="h-5 w-5 text-primary shrink-0" />
                                    <div>
                                        <p className="text-sm font-semibold text-foreground">Điểm trung bình phiếu đánh giá</p>
                                        <p className="text-xs text-muted">
                                            Đã chấm {liveAverage.scoredCount}/{liveAverage.totalCount} tiêu chí (tính theo trọng số)
                                        </p>
                                    </div>
                                </div>
                                {liveAverage.avg100 !== null && liveAverage.avgFive !== null ? (
                                    <div className="text-right">
                                        <span className="text-xl font-bold text-primary">
                                            {liveAverage.avgFive.toFixed(2)} / 5
                                        </span>
                                        <span className="text-xs text-muted ml-2">
                                            ({liveAverage.avg100}/100 • {FIVE_SCALE_LABELS[scoreToFiveLevel(liveAverage.avg100)]})
                                        </span>
                                    </div>
                                ) : (
                                    <span className="text-sm text-muted">Chưa có điểm</span>
                                )}
                            </div>
                        </div>
                    )}

                    {/* Nhận xét chung */}
                    <div className="space-y-2">
                        <label htmlFor="overall-comment" className="font-semibold text-base text-foreground block">
                            Nhận xét chung
                        </label>
                        <textarea
                            id="overall-comment"
                            disabled={isSubmitted}
                            className="w-full p-3 border border-border rounded-lg min-h-[100px] bg-background text-sm text-foreground outline-none focus:border-primary disabled:opacity-60"
                            placeholder="Đánh giá tổng quan về thái độ, tiềm năng của ứng viên..."
                            value={overallComment}
                            onChange={(e) => {
                                setOverallComment(e.target.value);
                                setIsDirty(true);
                            }}
                            onBlur={handleSaveDraft}
                        />
                    </div>

                    {/* Action buttons */}
                    <div className="flex justify-end gap-3 pt-4 border-t border-border">
                        <Button variant="outline" onClick={handleLeave}>
                            {isSubmitted ? 'Quay lại' : 'Hủy'}
                        </Button>
                        {!isSubmitted && (
                            <>
                                <Button
                                    variant="outline"
                                    onClick={handleSaveDraft}
                                    disabled={!isDirty || saveDraftMutation.isPending || !activeTemplate || activeTemplate.criteria.length === 0}
                                >
                                    {saveDraftMutation.isPending ? (
                                        <Loader2 className="w-4 h-4 mr-2 animate-spin" />
                                    ) : (
                                        <Save className="w-4 h-4 mr-2" />
                                    )}
                                    Lưu nháp
                                </Button>
                                <Button
                                    variant="primary"
                                    onClick={() => void handleSubmit()}
                                    disabled={
                                        submitMutation.isPending ||
                                        saveDraftMutation.isPending ||
                                        !activeTemplate ||
                                        activeTemplate.criteria.length === 0
                                    }
                                >
                                    {submitMutation.isPending ? 'Đang gửi...' : 'Gửi đánh giá'}
                                </Button>
                            </>
                        )}
                    </div>
                </>
            )}
        </div>
    );
}
