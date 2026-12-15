import { useQuery } from '@tanstack/react-query';
import type { MentorEvaluation } from '@/api/types/evaluation';
import { evaluationApi } from '@/api/endpoints/evaluation.api';

export function useProfileEvaluations(userId: string | undefined) {
  return useQuery({
    queryKey: ['profile-evaluations', userId],
    queryFn: async (): Promise<MentorEvaluation[]> => {
      if (!userId) return [];

      const data = await evaluationApi.getProfileEvaluations(userId);

      return data
          .filter((ev) => ev.status === 'SUBMITTED')
          .map((ev) => {
            const mappedScores = (ev.scores || []).map((s) => ({
              criterionId: s.criterionId,
              skillName: s.skillName || `Kỹ năng ${s.skillId}`,
              category: s.category ?? null,
              description: s.description || '',
              weight: typeof s.weight === 'number' ? s.weight : 1.0,
              score: s.score,
              comment: s.comment || '',
            }));
            let computedAvg = ev.averageScore ?? null;
            if (computedAvg == null && mappedScores.length > 0) {
              const weightTotal = mappedScores.reduce((acc, s) => acc + (s.weight > 0 ? s.weight : 0), 0);
              const raw = weightTotal > 0
                ? mappedScores.reduce((acc, s) => acc + s.score * (s.weight > 0 ? s.weight : 0), 0) / weightTotal
                : mappedScores.reduce((acc, s) => acc + s.score, 0) / mappedScores.length;
              computedAvg = Math.round(raw * 100) / 100;
            }
            return {
              id: ev.id,
              templateName: ev.templateName || 'Khung đánh giá năng lực',
              mentorName: ev.mentorName || `Mentor (${ev.mentorId.slice(0, 8)})`,
              context: ev.context,
              batchId: ev.batchId ?? null,
              periodLabel: ev.periodLabel ?? null,
              averageScore: computedAvg,
              interviewRoundId: ev.interviewRoundId ?? null,
              submittedAt: ev.submittedAt || ev.createdAt,
              overallComment: ev.overallComment || '',
              scores: mappedScores,
            };
          });
    },
    enabled: !!userId,
  });
}
