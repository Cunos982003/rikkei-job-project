import { useQuery } from '@tanstack/react-query';
import type { MentorEvaluation } from '@/api/types/evaluation';
import { evaluationApi, type EvaluationDetailResponse } from '@/api/endpoints/evaluation.api';

function computeAvgFromItems(items: ReadonlyArray<{ score: number; weight?: number | null }>): number | null {
  if (items.length === 0) return null;
  const weightTotal = items.reduce((acc, s) => acc + (typeof s.weight === 'number' && s.weight > 0 ? s.weight : 0), 0);
  const raw = weightTotal > 0
    ? items.reduce((acc, s) => acc + s.score * (typeof s.weight === 'number' && s.weight > 0 ? s.weight : 0), 0) / weightTotal
    : items.reduce((acc, s) => acc + s.score, 0) / items.length;
  return Math.round(raw * 100) / 100;
}

export function mapEvaluationDetailToMentorEvaluation(ev: EvaluationDetailResponse): MentorEvaluation {
  const mappedScores = (ev.scores || []).map((s) => ({
    criterionId: s.criterionId,
    skillName: s.skillName || `Kỹ năng ${s.skillId}`,
    category: s.category ?? null,
    description: s.description || '',
    weight: typeof s.weight === 'number' ? s.weight : 1.0,
    score: s.score,
    comment: s.comment || '',
  }));

  const mappedJdSkillScores = (ev.jdSkillScores || []).map((js) => ({
    id: js.id,
    jobSkillRef: js.jobSkillRef,
    skillId: js.skillId ?? null,
    skillCode: js.skillCode ?? null,
    skillName: js.skillName,
    required: js.required,
    minScore: js.minScore,
    weight: js.weight ?? null,
    score: js.score,
    comment: js.comment ?? null,
  }));

  const isJdSkill = ev.evaluationMode === 'JD_SKILL' || mappedJdSkillScores.length > 0;
  const computedAvg =
    ev.averageScore ??
    (isJdSkill ? computeAvgFromItems(mappedJdSkillScores) : computeAvgFromItems(mappedScores)) ??
    computeAvgFromItems(mappedScores);

  return {
    id: ev.id,
    templateName: ev.templateName || (isJdSkill && ev.jobTitle ? ev.jobTitle : 'Khung đánh giá năng lực'),
    mentorName: ev.mentorName || `Mentor (${ev.mentorId.slice(0, 8)})`,
    context: ev.context,
    batchId: ev.batchId ?? null,
    periodLabel: ev.periodLabel ?? null,
    averageScore: computedAvg,
    interviewRoundId: ev.interviewRoundId ?? null,
    submittedAt: ev.submittedAt || ev.createdAt,
    overallComment: ev.overallComment || '',
    evaluationMode: ev.evaluationMode ?? (mappedJdSkillScores.length > 0 ? 'JD_SKILL' : 'TEMPLATE'),
    jobId: ev.jobId ?? null,
    jobTitle: ev.jobTitle ?? null,
    companyName: ev.companyName ?? null,
    jobVisibility: ev.jobVisibility ?? null,
    jdSkillScores: mappedJdSkillScores,
    scores: mappedScores,
  };
}

export function useProfileEvaluations(userId: string | undefined) {
  return useQuery({
    queryKey: ['profile-evaluations', userId],
    queryFn: async (): Promise<MentorEvaluation[]> => {
      if (!userId) return [];

      const data = await evaluationApi.getProfileEvaluations(userId);

      return data
        .filter((ev) => ev.status === 'SUBMITTED')
        .map(mapEvaluationDetailToMentorEvaluation);
    },
    enabled: !!userId,
  });
}
