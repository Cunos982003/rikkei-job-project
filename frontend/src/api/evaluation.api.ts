import { api } from './client';

export const evaluationApi = {
    // Gửi phiếu đánh giá
    submitEvaluation: async (evaluationId: string) => {
        const res = await api.post(`/api/v1/evaluations/${evaluationId}/submit`);
        return res.data;
    },

    // Lấy phiếu đánh giá của ứng viên
    getMyEvaluations: async (userId: string) => {
        const res = await api.get(`/api/v1/profiles/${userId}/evaluations`);
        return res.data.data;
    },
};