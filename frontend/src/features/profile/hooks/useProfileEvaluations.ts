import { useQuery } from '@tanstack/react-query';
import type { MentorEvaluation } from '@/api/types/evaluation';
import { evaluationApi } from '@/api/endpoints/evaluation.api';

export function useProfileEvaluations(userId: string | undefined) {
    return useQuery({
        queryKey: ['profile-evaluations', userId],
        queryFn: async (): Promise<MentorEvaluation[]> => {
            if (!userId) return [];

            // SỬA LỖI TẠI ĐÂY: Đổi getMyEvaluations thành getProfileEvaluations
            const data = await evaluationApi.getProfileEvaluations(userId);

            return data
                .filter((ev: any) => ev.status === 'SUBMITTED')
                .map((ev: any) => ({
                    id: ev.id,
                    templateName: ev.templateName || "Khung đánh giá năng lực",
                    mentorName: ev.mentorName || `Mentor ID: ${ev.mentorId}`,
                    context: ev.context,
                    submittedAt: ev.submittedAt || ev.createdAt,
                    overallComment: ev.overallComment || "",
                    scores: ev.scores.map((s: any) => ({
                        criterionId: s.criterionId,
                        skillName: s.skillName || "Kỹ năng",
                        description: "",
                        weight: 1.0,
                        score: s.score,
                        comment: s.comment || "",
                    })),
                }));
        },
        enabled: !!userId,
    });
}