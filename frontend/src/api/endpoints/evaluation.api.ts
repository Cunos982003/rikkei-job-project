import { api } from "../client";
import { candidatesApi } from "./candidates.api";

export interface EvaluationTemplateResponse {
    id: string;
    name: string;
    position: string | null;
    context: 'INTERNSHIP' | 'INTERVIEW';
    criteria: {
        id: string;
        name: string;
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
    templateId?: string; // Optional for INTERVIEW context
    userId: string;
    context: 'INTERNSHIP' | 'INTERVIEW';
    batchId?: string;
    interviewRoundId?: string;
    overallComment?: string;
    scores?: EvaluationScoreRequest[];
}

export interface CandidateWithBatchDto {
    userId: string;
    fullName: string;
    email?: string;
    program?: string;
    batchId?: string;
    batchName?: string;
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

export interface CandidateForEvaluation {
    id: string;
    fullName: string;
    email: string;
    program?: string;
    classCode?: string;
    batchName?: string;
    internshipTopic?: string;
}

export interface CreateEvaluationWithNotificationRequest extends CreateEvaluationRequest {
    sendNotification?: boolean;
}

export const evaluationApi = {
    // API lấy danh sách khung tiêu chí (dùng cho Mentor nhập phiếu DG-04)
    getTemplates: async (position?: string, context?: string) => {
        try {
            const res = await api.get<{ data: EvaluationTemplateResponse[] }>('/evaluation-templates', { params: { position, context } });
            // Response interceptor trả về envelope { success: true, data: [...] }
            // res.data là envelope, res.data.data là mảng template
            return res.data?.data ?? [];
        } catch (error) {
            console.error('getTemplates error:', error);
            return []; // Return empty array instead of throwing to prevent "Query data cannot be undefined"
        }
    },

    // API lấy danh sách ứng viên để mentor chọn (có thể lọc theo batch, context)
    getCandidatesForEvaluation: async () => {
        const res = await candidatesApi.getCandidates({ page: 0, size: 100 });
        return res.data.items;
    },

    // API lấy danh sách ứng viên để đánh giá (kèm batch info)
    getCandidatesForEvaluation: async () => {
        const res = await api.get<CandidateWithBatchDto[]>('/evaluations/candidates');
        return res.data ?? [];
    },

    // API lấy thông tin batch của ứng viên
    getCandidateBatchInfo: async (userId: string) => {
        const res = await api.get<CandidateWithBatchDto>(`/evaluations/candidates/${userId}/batch`);
        return res.data;
    },

    // API tạo phiếu mới (Nháp)
    createEvaluation: async (data: CreateEvaluationRequest) => {
        const res = await api.post<EvaluationDetailResponse>('/evaluations', data);
        return res.data;
    },

    // API tạo phiếu mới và gửi thông báo cho ứng viên
    createEvaluationAndNotify: async (data: CreateEvaluationRequest & { sendNotification?: boolean }) => {
        const res = await api.post<{ data: EvaluationDetailResponse }>('/evaluations', data);
        return res.data.data;
    },

    // API cập nhật phiếu (chỉ khi DRAFT)
    updateEvaluation: async (id: string, data: UpdateEvaluationRequest) => {
        const res = await api.put<EvaluationDetailResponse>(`/evaluations/${id}`, data);
        return res.data;
    },

    // API gửi phiếu
    submitEvaluation: async (id: string) => {
        await api.post(`/evaluations/${id}/submit`);
    },

    // API lấy danh sách phiếu đánh giá của ứng viên (hiển thị trong hồ sơ)
    getProfileEvaluations: async (userId: string) => {
        const res = await api.get<EvaluationDetailResponse[]>(`/profiles/${userId}/evaluations`);
        return res.data ?? [];
    }
};