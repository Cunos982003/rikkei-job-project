import { api } from "../client"; // Đảm bảo đường dẫn này trỏ đúng tới file client.ts của bạn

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

// Interface cho ứng viên (Dùng cho dropdown của Mentor)
export interface MentorStudent {
    userId: string;
    fullName: string;
    email: string;
    batchName?: string;
}

export const evaluationApi = {
    // 1. BỔ SUNG: API lấy danh sách ứng viên cho Mentor (Dropdown)
    getMyStudents: async () => {
        // Đã bỏ /api/v1 vì client.ts đã có baseURL là /api/v1
        const res = await api.get<{ data: MentorStudent[] }>('/mentor/students');
        // Vì client.ts đã bóc tách Envelope (trả về { data: ... }),
        // nên res.data ở đây chính là mảng MentorStudent[]
        return res.data;
    },

    // 2. Lấy danh sách khung tiêu chí
    getTemplates: async (position?: string, context?: string) => {
        const res = await api.get<{ data: EvaluationTemplateResponse[] }>('/evaluation-templates', { params: { position, context } });
        return res.data.data; // Nếu Backend trả về { data: { data: [...] } } thì giữ nguyên dòng này. Nếu trả về { data: [...] } thì sửa thành return res.data;
    },

    // 3. Tạo phiếu mới (Nháp)
    createEvaluation: async (data: CreateEvaluationRequest) => {
        const res = await api.post<{ data: EvaluationDetailResponse }>('/evaluations', data);
        return res.data.data;
    },

    // 4. Cập nhật phiếu (chỉ khi DRAFT)
    updateEvaluation: async (id: string, data: UpdateEvaluationRequest) => {
        const res = await api.put<{ data: EvaluationDetailResponse }>(`/evaluations/${id}`, data);
        return res.data.data;
    },

    // 5. Gửi phiếu
    submitEvaluation: async (id: string) => {
        await api.post(`/evaluations/${id}/submit`);
    },

    // 6. Lấy danh sách phiếu đánh giá của ứng viên (hiển thị trong hồ sơ)
    getProfileEvaluations: async (userId: string) => {
        const res = await api.get<{ data: EvaluationDetailResponse[] }>(`/profiles/${userId}/evaluations`);
        return res.data.data;
    }
};