import { useQuery } from '@tanstack/react-query';
import type { MentorEvaluation } from '@/api/types/evaluation';
import { evaluationApi } from '@/api/endpoints/evaluation.api';

export function useProfileEvaluations(userId: string | undefined) {
  return useQuery({
    queryKey: ['profile-evaluations', userId],
    queryFn: async (): Promise<MentorEvaluation[]> => {
      if (!userId) return [];

      // Gọi API thật từ Backend
      const data = await evaluationApi.getProfileEvaluations(userId);

      // Map dữ liệu từ Backend (EvaluationDetailResponse) sang kiểu dữ liệu của UI (MentorEvaluation)
      return data
          .filter((ev) => ev.status === 'SUBMITTED') // Chỉ lấy phiếu đã gửi
          .map((ev) => ({
            id: ev.id,
            templateName: "Khung đánh giá năng lực", // Backend có thể chưa trả về templateName, cần bổ sung ở BE nếu muốn
            mentorName: `Mentor ID: ${ev.mentorId}`, // Tương tự, cần BE trả về mentorName
            context: ev.context,
            submittedAt: ev.submittedAt || ev.createdAt,
            overallComment: ev.overallComment || "",
            scores: ev.scores.map((s) => ({
              criterionId: s.criterionId,
              skillName: `Kỹ năng ${s.skillId}`, // Cần BE trả về skillName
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