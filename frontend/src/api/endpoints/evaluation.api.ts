import { api } from "../client";

export interface EvaluationTemplateResponse {
    id: string;
    name: string;
    description?: string | null;
    position: string | null;
    context: 'INTERNSHIP' | 'INTERVIEW';
    active?: boolean;
    criteria: {
        id: string;
        skillId: string;
        skillCode?: string;
        skillName?: string;
        description: string | null;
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
    templateName: string | null;
    userId: string;
    mentorId: string;
    mentorName: string | null;
    context: 'INTERNSHIP' | 'INTERVIEW';
    batchId?: string | null;
    interviewRoundId?: string | null;
    status: 'DRAFT' | 'SUBMITTED';
    overallComment: string | null;
    submittedAt: string | null;
    createdAt: string;
    scores: {
        criterionId: string;
        skillId: string;
        skillCode?: string | null;
        skillName?: string | null;
        description?: string | null;
        weight?: number | null;
        score: number;
        comment: string | null;
    }[];
}

export const evaluationApi = {
    // API lấy danh sách khung tiêu chí (dùng cho Mentor nhập phiếu DG-04)
    getTemplates: async (position?: string, context?: string) => {
        const res = await api.get<EvaluationTemplateResponse[]>('/evaluation-templates', { params: { position, context } });
        return res.data ?? [];
    },

    // API tạo phiếu mới (Nháp)
    createEvaluation: async (data: CreateEvaluationRequest) => {
        const res = await api.post<EvaluationDetailResponse>('/evaluations', data);
        return res.data;
    },

    // API cập nhật phiếu (chỉ khi DRAFT)
    updateEvaluation: async (id: string, data: UpdateEvaluationRequest) => {
        const res = await api.put<EvaluationDetailResponse>(`/evaluations/${id}`, data);
        return res.data;
    },

    // API gửi phiếu
    submitEvaluation: async (id: string) => {
        const res = await api.post<EvaluationDetailResponse>(`/evaluations/${id}/submit`);
        return res.data;
    },

    // API lấy danh sách phiếu đánh giá của ứng viên (hiển thị trong hồ sơ)
    getProfileEvaluations: async (userId: string) => {
        const res = await api.get<EvaluationDetailResponse[]>(`/profiles/${userId}/evaluations`);
        return res.data ?? [];
    }
};
