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
    Plus,
    Trash2,
    X,
} from 'lucide-react';
import {
    evaluationApi,
    type EvaluationDetailResponse,
    type MentorEvaluationTaskItem,
    type UpdateEvaluationRequest,
} from '../../api/endpoints/evaluation.api';
import { candidateKeys } from '../../api/queryKeys';
import {
    EVALUATION_CATEGORY_ORDER,
    FIVE_SCALE_LABELS,
    FIVE_SCALE_LEVELS,
    computeWeightedAverage,
    fiveScaleToScore,
    groupCriteriaByCategory,
    scoreToFiveLevel,
    scoreToFiveScale,
} from './utils/evaluationUtils';
import { toast } from 'sonner';

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export default function MentorEvaluationFormPage() {
    const { id: routeId } = useParams();
    const [searchParams] = useSearchParams();
    const navigate = useNavigate();
    const queryClient = useQueryClient();

    const isExistingId = Boolean(routeId && routeId !== 'create' && UUID_REGEX.test(routeId));
    const isCreateNewMode = !isExistingId && searchParams.get('mode') === 'new';

    const queryContext = (searchParams.get('context')?.toUpperCase() === 'INTERVIEW' ? 'INTERVIEW' : 'INTERNSHIP') as 'INTERNSHIP' | 'INTERVIEW';
    const queryUserId = searchParams.get('userId') || '';
    const queryTemplateId = searchParams.get('templateId') || '';
    const queryBatchId = searchParams.get('batchId') || '';
    const queryInterviewRoundId = searchParams.get('interviewRoundId') || '';
    const queryCandidateName = searchParams.get('candidateName') || '';
    const queryLabel = searchParams.get('label') || '';
    const queryPeriodLabel = searchParams.get('periodLabel') || '';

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
    const hydratedEvalIdRef = useRef<string | null>(null);

    // Template & criterion creation state (Mentor can create/extend templates inline)
    const [showCreateTemplate, setShowCreateTemplate] = useState(false);
    const [newTemplateName, setNewTemplateName] = useState('');
    const [newTemplatePosition, setNewTemplatePosition] = useState('');
    const [newTemplateDescription, setNewTemplateDescription] = useState('');

    const [showAddCriterion, setShowAddCriterion] = useState(false);
    const [criterionSkillId, setCriterionSkillId] = useState('');
    const [criterionCustomName, setCriterionCustomName] = useState('');
    const [criterionCategory, setCriterionCategory] = useState<string>(EVALUATION_CATEGORY_ORDER[2]);
    const [criterionWeight, setCriterionWeight] = useState<string>('20');
    const [criterionDescription, setCriterionDescription] = useState('');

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

    // Redirect immediately to existing evaluation UUID if the chosen task already has a DRAFT/SUBMITTED record (only in default fill-pending flow, not in Hướng B mode=new)
    useEffect(() => {
        if (!isExistingId && !isCreateNewMode && selectedTask?.evaluationId) {
            navigate(`/mentor/evaluations/${selectedTask.evaluationId}`, { replace: true });
        }
    }, [isExistingId, isCreateNewMode, selectedTask, navigate]);

    // 3. Load templates for active context
    const { data: templates = [], isLoading: templatesLoading } = useQuery({
        queryKey: ['evaluation-templates', activeContext],
        queryFn: () => evaluationApi.getTemplates(undefined, activeContext),
    });

    const { data: skillCatalog = [] } = useQuery({
        queryKey: ['skill-catalog'],
        queryFn: () => evaluationApi.getSkillCatalog(),
        enabled: !isSubmitted,
    });

    const activeTemplate = useMemo(() => {
        const targetId = selectedTemplateId || existingEvaluation?.templateId || selectedTask?.templateId || queryTemplateId;
        if (targetId) {
            const matched = templates.find((t) => t.id === targetId);
            if (matched) return matched;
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
    }, [selectedTemplateId, existingEvaluation, selectedTask, queryTemplateId, templates, activeContext, queryLabel]);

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
        setSelectedTemplateId(existingEvaluation.templateId);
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
            toast.error('Lỗi khi lưu nháp: ' + (err?.response?.data?.message || err?.message || 'Vui lòng thử lại'));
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
            toast.error('Không thể gửi phiếu: ' + (err?.response?.data?.message || err?.message || 'Vui lòng kiểm tra đủ điểm tất cả tiêu chí'));
        },
    });

    const createTemplateMutation = useMutation({
        mutationFn: () =>
            evaluationApi.createEvaluationTemplate({
                name: newTemplateName.trim(),
                description: newTemplateDescription.trim() || undefined,
                position: newTemplatePosition.trim() || undefined,
                context: activeContext,
            }),
        onSuccess: async (created) => {
            await queryClient.invalidateQueries({ queryKey: ['evaluation-templates'] });
            setSelectedTemplateId(created.id);
            setScores({});
            setComments({});
            setNewTemplateName('');
            setNewTemplatePosition('');
            setNewTemplateDescription('');
            setShowCreateTemplate(false);
            setShowAddCriterion(true);
            if (isExistingId && routeId && !isSubmitted) {
                saveDraftMutation.mutate({
                    templateId: created.id,
                    periodLabel: periodLabel.trim() || undefined,
                    overallComment,
                    scores: [],
                });
            } else {
                setIsDirty(true);
            }
            toast.success(`Đã tạo mẫu "${created.name}". Hãy thêm tiêu chí chấm điểm bên dưới.`);
        },
        onError: (error: unknown) => {
            const err = error as { response?: { data?: { message?: string } }; message?: string };
            toast.error(err?.response?.data?.message || err?.message || 'Không thể tạo mẫu khung đánh giá');
        },
    });

    const addCriterionMutation = useMutation({
        mutationFn: () => {
            if (!activeTemplate?.id) {
                throw new Error('Chưa chọn mẫu khung đánh giá');
            }
            const weightNum = Number(criterionWeight);
            return evaluationApi.addTemplateCriterion(activeTemplate.id, {
                skillId: criterionSkillId || undefined,
                skillName: criterionSkillId ? undefined : criterionCustomName.trim(),
                category: criterionCategory,
                description: criterionDescription.trim() || undefined,
                weight: Number.isFinite(weightNum) && weightNum > 0 ? Math.min(100, weightNum) : 20,
                minScore: 0,
                required: true,
            });
        },
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: ['evaluation-templates'] });
            await queryClient.invalidateQueries({ queryKey: ['skill-catalog'] });
            if (isExistingId && routeId) {
                await queryClient.invalidateQueries({ queryKey: ['evaluation-detail', routeId] });
            }
            setCriterionSkillId('');
            setCriterionCustomName('');
            setCriterionDescription('');
            toast.success('Đã thêm tiêu chí vào mẫu đánh giá');
        },
        onError: (error: unknown) => {
            const err = error as { response?: { data?: { message?: string } }; message?: string };
            toast.error(err?.response?.data?.message || err?.message || 'Không thể thêm tiêu chí');
        },
    });

    const deleteCriterionMutation = useMutation({
        mutationFn: (criterionId: string) => {
            if (!activeTemplate?.id) {
                throw new Error('Chưa chọn mẫu khung đánh giá');
            }
            return evaluationApi.deleteTemplateCriterion(activeTemplate.id, criterionId);
        },
        onSuccess: async (_, criterionId) => {
            await queryClient.invalidateQueries({ queryKey: ['evaluation-templates'] });
            setScores((prev) => {
                const next = { ...prev };
                delete next[criterionId];
                return next;
            });
            setComments((prev) => {
                const next = { ...prev };
                delete next[criterionId];
                return next;
            });
            toast.success('Đã xóa tiêu chí khỏi mẫu');
        },
        onError: (error: unknown) => {
            const err = error as { response?: { data?: { message?: string } }; message?: string };
            toast.error(err?.response?.data?.message || err?.message || 'Không thể xóa tiêu chí');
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

    // Auto-save every 30s
    useEffect(() => {
        if (isSubmitted) return;
        const interval = setInterval(handleSaveDraft, 30000);
        return () => clearInterval(interval);
    }, [handleSaveDraft, isSubmitted]);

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
            if (!window.confirm('Bạn còn thay đổi chưa lưu. Bạn có chắc muốn rời khỏi trang này?')) {
                e.preventDefault();
                e.stopPropagation();
            }
        };
        document.addEventListener('click', handleDocClick, true);
        return () => document.removeEventListener('click', handleDocClick, true);
    }, [isDirty, isSubmitted]);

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

    const handleLeave = () => {
        if (isDirty && !isSubmitted) {
            if (!window.confirm('Bạn còn thay đổi chưa lưu. Bạn có chắc muốn rời khỏi trang này?')) {
                return;
            }
        }
        navigate('/mentor/evaluations');
    };

    const handleSubmit = async () => {
        if (isSubmitted) return;
        const criteriaList = activeTemplate?.criteria ?? [];
        const missing = criteriaList.filter((c) => scores[c.id] === undefined);
        if (missing.length > 0) {
            toast.error(
                `Vui lòng chấm điểm đầy đủ ${missing.length} tiêu chí còn thiếu: ${missing
                    .map((m) => m.skillName || m.description || m.id)
                    .join(', ')}`
            );
            return;
        }
        if (!window.confirm('Gửi xong không sửa được. Bạn có chắc chắn muốn gửi phiếu đánh giá này?')) {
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
                <Button variant="outline" onClick={() => navigate('/mentor/evaluations')}>
                    Quay lại danh sách
                </Button>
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
        <div className="container mx-auto py-8 px-4 max-w-3xl space-y-6">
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
                            onChange={(e) => {
                                if (isDirty && !window.confirm('Bạn còn thay đổi chưa lưu. Chuyển ứng viên sẽ bỏ thay đổi hiện tại?')) {
                                    return;
                                }
                                const nextKey = e.target.value;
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

                    {/* Chọn / Quản lý khung đánh giá (khi còn DRAFT hoặc tạo mới) */}
                    <div className="bg-surface p-4 rounded-xl border border-border space-y-3">
                        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                            <div className="min-w-0">
                                <p className="text-sm font-semibold text-foreground">Mẫu khung đánh giá</p>
                                <p className="text-xs text-muted truncate">
                                    {activeTemplate?.description || 'Khung tiêu chí kỹ năng theo vị trí / bối cảnh'}
                                </p>
                            </div>
                            <div className="flex flex-wrap items-center gap-2 shrink-0">
                                <select
                                    value={activeTemplate?.id || ''}
                                    disabled={isSubmitted || templates.length === 0}
                                    onChange={(e) => {
                                        const nextId = e.target.value;
                                        if (!nextId || nextId === activeTemplate?.id) return;
                                        if (
                                            Object.keys(scores).length > 0 &&
                                            !window.confirm('Đổi mẫu khung đánh giá sẽ làm mới điểm của các tiêu chí đã nhập trên bản nháp này. Tiếp tục?')
                                        ) {
                                            return;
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
                                    className="max-w-full sm:max-w-[320px] rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground disabled:opacity-60"
                                >
                                    {templates.length === 0 ? (
                                        <option value="">Chưa có mẫu khung đánh giá</option>
                                    ) : (
                                        templates.map((tpl) => (
                                            <option key={tpl.id} value={tpl.id}>
                                                {tpl.name} ({tpl.context}) — {tpl.criteria.length} tiêu chí
                                            </option>
                                        ))
                                    )}
                                </select>
                                {!isSubmitted && (
                                    <>
                                        {activeTemplate && (
                                            <Button
                                                type="button"
                                                size="sm"
                                                variant={showAddCriterion ? 'primary' : 'outline'}
                                                onClick={() => {
                                                    setShowAddCriterion((v) => !v);
                                                    setShowCreateTemplate(false);
                                                }}
                                            >
                                                <Plus className="w-3.5 h-3.5 mr-1" />
                                                Thêm tiêu chí
                                            </Button>
                                        )}
                                        <Button
                                            type="button"
                                            size="sm"
                                            variant={showCreateTemplate ? 'primary' : 'outline'}
                                            onClick={() => {
                                                setShowCreateTemplate((v) => !v);
                                                setShowAddCriterion(false);
                                            }}
                                        >
                                            <Plus className="w-3.5 h-3.5 mr-1" />
                                            Tạo mẫu mới
                                        </Button>
                                    </>
                                )}
                            </div>
                        </div>

                        {!isSubmitted && showCreateTemplate && (
                            <div className="pt-3 border-t border-border space-y-3">
                                <div className="flex items-center justify-between">
                                    <p className="text-xs font-semibold text-foreground">Tạo mẫu khung đánh giá mới ({activeContext})</p>
                                    <button
                                        type="button"
                                        onClick={() => setShowCreateTemplate(false)}
                                        className="text-xs text-muted hover:text-foreground p-1"
                                        aria-label="Đóng tạo mẫu mới"
                                    >
                                        <X className="w-4 h-4" />
                                    </button>
                                </div>
                                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                                    <input
                                        type="text"
                                        maxLength={200}
                                        placeholder="Tên mẫu phiếu (VD: Đánh giá Soft Skill IOC)"
                                        value={newTemplateName}
                                        onChange={(e) => setNewTemplateName(e.target.value)}
                                        className="rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                    />
                                    <input
                                        type="text"
                                        maxLength={120}
                                        placeholder="Vị trí áp dụng (tuỳ chọn, VD: Backend / Mobile)"
                                        value={newTemplatePosition}
                                        onChange={(e) => setNewTemplatePosition(e.target.value)}
                                        className="rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                    />
                                </div>
                                <input
                                    type="text"
                                    placeholder="Mô tả ngắn về mẫu khung đánh giá (tuỳ chọn)"
                                    value={newTemplateDescription}
                                    onChange={(e) => setNewTemplateDescription(e.target.value)}
                                    className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                />
                                <div className="flex justify-end gap-2">
                                    <Button type="button" size="sm" variant="outline" onClick={() => setShowCreateTemplate(false)}>
                                        Hủy
                                    </Button>
                                    <Button
                                        type="button"
                                        size="sm"
                                        variant="primary"
                                        disabled={!newTemplateName.trim() || createTemplateMutation.isPending}
                                        onClick={() => createTemplateMutation.mutate()}
                                    >
                                        {createTemplateMutation.isPending ? 'Đang tạo...' : 'Tạo mẫu & chọn'}
                                    </Button>
                                </div>
                            </div>
                        )}

                        {!isSubmitted && showAddCriterion && activeTemplate && (
                            <div className="pt-3 border-t border-border space-y-3">
                                <div className="flex items-center justify-between">
                                    <p className="text-xs font-semibold text-foreground">
                                        Thêm tiêu chí vào mẫu: <span className="text-primary">{activeTemplate.name}</span>
                                    </p>
                                    <button
                                        type="button"
                                        onClick={() => setShowAddCriterion(false)}
                                        className="text-xs text-muted hover:text-foreground p-1"
                                        aria-label="Đóng thêm tiêu chí"
                                    >
                                        <X className="w-4 h-4" />
                                    </button>
                                </div>

                                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                                    <div className="space-y-1">
                                        <label htmlFor="criterion-skill-select" className="text-[11px] font-medium text-muted block">
                                            Kỹ năng / Tiêu chí
                                        </label>
                                        <select
                                            id="criterion-skill-select"
                                            value={criterionSkillId}
                                            onChange={(e) => setCriterionSkillId(e.target.value)}
                                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                        >
                                            <option value="">+ Nhập tên tiêu chí mới...</option>
                                            {skillCatalog.map((sk) => (
                                                <option key={sk.id} value={sk.id}>
                                                    {sk.name} ({sk.group})
                                                </option>
                                            ))}
                                        </select>
                                    </div>

                                    <div className="space-y-1">
                                        <label htmlFor="criterion-category-select" className="text-[11px] font-medium text-muted block">
                                            Nhóm tiêu chí
                                        </label>
                                        <select
                                            id="criterion-category-select"
                                            value={criterionCategory}
                                            onChange={(e) => setCriterionCategory(e.target.value)}
                                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                        >
                                            {EVALUATION_CATEGORY_ORDER.map((cat) => (
                                                <option key={cat} value={cat}>
                                                    {cat}
                                                </option>
                                            ))}
                                        </select>
                                    </div>
                                </div>

                                {!criterionSkillId && (
                                    <input
                                        type="text"
                                        maxLength={100}
                                        placeholder="Nhập tên tiêu chí mới (VD: Giao tiếp, Tư duy phản biện, Thuyết trình...)"
                                        value={criterionCustomName}
                                        onChange={(e) => setCriterionCustomName(e.target.value)}
                                        className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                    />
                                )}

                                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                                    <div className="sm:col-span-2">
                                        <input
                                            type="text"
                                            placeholder="Mô tả chi tiết tiêu chí (tuỳ chọn)"
                                            value={criterionDescription}
                                            onChange={(e) => setCriterionDescription(e.target.value)}
                                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                        />
                                    </div>
                                    <div className="flex items-center gap-2">
                                        <input
                                            type="number"
                                            min={1}
                                            max={100}
                                            aria-label="Trọng số (%)"
                                            placeholder="Trọng số"
                                            value={criterionWeight}
                                            onChange={(e) => setCriterionWeight(e.target.value)}
                                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground outline-none focus:border-primary"
                                        />
                                        <span className="text-xs text-muted shrink-0">%</span>
                                    </div>
                                </div>

                                <div className="flex justify-end gap-2">
                                    <Button type="button" size="sm" variant="outline" onClick={() => setShowAddCriterion(false)}>
                                        Đóng
                                    </Button>
                                    <Button
                                        type="button"
                                        size="sm"
                                        variant="primary"
                                        disabled={
                                            (!criterionSkillId && !criterionCustomName.trim()) ||
                                            addCriterionMutation.isPending
                                        }
                                        onClick={() => addCriterionMutation.mutate()}
                                    >
                                        {addCriterionMutation.isPending ? 'Đang thêm...' : 'Lưu tiêu chí'}
                                    </Button>
                                </div>
                            </div>
                        )}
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
                            <CardContent className="py-8 text-center space-y-3">
                                <p className="text-sm text-muted">
                                    {activeTemplate
                                        ? `Mẫu đánh giá "${activeTemplate.name}" chưa có tiêu chí nào.`
                                        : 'Chưa có mẫu khung đánh giá nào phù hợp.'}
                                </p>
                                {!isSubmitted && (
                                    <div className="flex flex-wrap items-center justify-center gap-2">
                                        {activeTemplate && (
                                            <Button
                                                type="button"
                                                size="sm"
                                                variant="primary"
                                                onClick={() => {
                                                    setShowAddCriterion(true);
                                                    setShowCreateTemplate(false);
                                                }}
                                            >
                                                <Plus className="w-3.5 h-3.5 mr-1" />
                                                Thêm tiêu chí vào mẫu này
                                            </Button>
                                        )}
                                        <Button
                                            type="button"
                                            size="sm"
                                            variant="outline"
                                            onClick={() => {
                                                setShowCreateTemplate(true);
                                                setShowAddCriterion(false);
                                            }}
                                        >
                                            <Plus className="w-3.5 h-3.5 mr-1" />
                                            Tạo mẫu mới
                                        </Button>
                                    </div>
                                )}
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

                                                        {!isSubmitted && (
                                                            <button
                                                                type="button"
                                                                title="Xóa tiêu chí khỏi mẫu"
                                                                disabled={deleteCriterionMutation.isPending}
                                                                onClick={() => {
                                                                    if (window.confirm(`Xóa tiêu chí "${criterion.skillName || 'này'}" khỏi mẫu đánh giá?`)) {
                                                                        deleteCriterionMutation.mutate(criterion.id);
                                                                    }
                                                                }}
                                                                className="p-1.5 rounded-md text-muted hover:text-rose-600 hover:bg-rose-50 transition-colors disabled:opacity-50"
                                                                aria-label={`Xóa tiêu chí ${criterion.skillName || 'kỹ năng'}`}
                                                            >
                                                                <Trash2 className="w-4 h-4" />
                                                            </button>
                                                        )}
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
                                    disabled={!isDirty || saveDraftMutation.isPending}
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
                                    disabled={submitMutation.isPending || saveDraftMutation.isPending}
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
