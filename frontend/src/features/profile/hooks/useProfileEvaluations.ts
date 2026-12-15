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
          .map((ev) => ({
            id: ev.id,
            templateName: ev.templateName || 'Khung đánh giá năng lực',
            mentorName: ev.mentorName || `Mentor (${ev.mentorId.slice(0, 8)})`,
            context: ev.context,
            submittedAt: ev.submittedAt || ev.createdAt,
            overallComment: ev.overallComment || '',
            scores: (ev.scores || []).map((s) => ({
              criterionId: s.criterionId,
              skillName: s.skillName || `Kỹ năng ${s.skillId}`,
              description: s.description || '',
              weight: typeof s.weight === 'number' ? s.weight : 1.0,
              score: s.score,
              comment: s.comment || '',
            })),
          }));
    },
    enabled: !!userId,
  });
}
