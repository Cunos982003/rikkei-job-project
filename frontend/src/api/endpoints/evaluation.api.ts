import { api } from "../client"; // Đảm bảo đường dẫn này trỏ đúng tới file cấu hình axios của bạn

export interface EvaluationTemplateResponse {
    id: string;
    name: string;
    position: string | null;
    context: 'INTERNSHIP' | 'INTERVIEW';
    criteria: {
        id: string;
        skillId: string;
        description: string;
        weight: number;
    }[];
}

export interface EvaluationScoreRequest {
    criterionId: string;
    score: number;
    comment?: string;
}

export interface CreateEvaluationRequest {
    templateId: string;
    userId: string;
    context: 'INTERNSHIP' | 'INTERVIEW';
    batchId?: string;
    interviewRoundId?: string;
    overallComment?: string;
    scores?: EvaluationScoreRequest[];
}

export interface UpdateEvaluationRequest {
    overallComment?: string;
    scores?: EvaluationScoreRequest[];
}

export interface EvaluationDetailResponse {
    id: string;
    templateId: string;
    userId: string;
    mentorId: string;
    context: 'INTERNSHIP' | 'INTERVIEW';
    status: 'DRAFT' | 'SUBMITTED';
    overallComment: string | null;
    submittedAt: string | null;
    createdAt: string;
    scores: {
        criterionId: string;
        skillId: string;
        score: number;
        comment: string | null;
    }[];
}

export const evaluationApi = {
    // API lấy danh sách khung tiêu chí (dùng cho Mentor nhập phiếu DG-04)
    getTemplates: async (position?: string, context?: string) => {
        const res = await api.get<{ data: EvaluationTemplateResponse[] }>('/api/v1/evaluation-templates', { params: { position, context } });
        return res.data.data;
    },

    // API tạo phiếu mới (Nháp)
    createEvaluation: async (data: CreateEvaluationRequest) => {
        const res = await api.post<{ data: EvaluationDetailResponse }>('/api/v1/evaluations', data);
        return res.data.data;
    },

    // API cập nhật phiếu (chỉ khi DRAFT)
    updateEvaluation: async (id: string, data: UpdateEvaluationRequest) => {
        const res = await api.put<{ data: EvaluationDetailResponse }>(`/api/v1/evaluations/${id}`, data);
        return res.data.data;
    },

    // API gửi phiếu
    submitEvaluation: async (id: string) => {
        await api.post(`/api/v1/evaluations/${id}/submit`);
    },

    // API lấy danh sách phiếu đánh giá của ứng viên (hiển thị trong hồ sơ)
    getProfileEvaluations: async (userId: string) => {
        const res = await api.get<{ data: EvaluationDetailResponse[] }>(`/api/v1/profiles/${userId}/evaluations`);
        return res.data.data;
    }
};