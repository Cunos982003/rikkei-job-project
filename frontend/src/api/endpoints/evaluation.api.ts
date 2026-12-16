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
        category?: string | null;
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
    periodLabel?: string;
    allowDuplicate?: boolean;
}

export interface UpdateEvaluationRequest {
    templateId?: string;
    overallComment?: string;
    scores?: EvaluationScoreRequest[];
    periodLabel?: string;
}

export interface CreateEvaluationTemplateRequest {
    name: string;
    description?: string;
    position?: string;
    context?: 'INTERNSHIP' | 'INTERVIEW';
}

export interface AddTemplateCriterionRequest {
    skillId?: string;
    skillName?: string;
    category?: string;
    description?: string;
    weight?: number;
    minScore?: number;
    required?: boolean;
}

export interface SkillCatalogOption {
    id: string;
    code: string;
    name: string;
    group: string;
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
    periodLabel?: string | null;
    averageScore?: number | null;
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
        category?: string | null;
        description?: string | null;
        weight?: number | null;
        score: number;
        comment: string | null;
    }[];
}

export interface BatchOptionDto {
    batchId: string;
    batchName: string;
}

export interface MentorEvaluationTaskItem {
    taskKey: string;
    evaluationId: string | null;
    templateId: string | null;
    userId: string;
    candidateName: string;
    candidateEmail: string | null;
    context: 'INTERNSHIP' | 'INTERVIEW';
    batchId: string | null;
    batchOrRoundName: string;
    topicOrPosition: string | null;
    interviewRoundId: string | null;
    deadline: string | null;
    status: 'PENDING' | 'DRAFT' | 'SUBMITTED';
    periodLabel?: string | null;
    averageScore?: number | null;
    overdue?: boolean;
}

export interface MentorEvaluationTasksResponse {
    items: MentorEvaluationTaskItem[];
    batches: BatchOptionDto[];
    remainingCount: number;
    totalCount: number;
}

export interface CandidateEvaluationSummaryDto {
    userId: string;
    fullName: string;
    email: string | null;
    headline: string | null;
    skills: {
        skillId: string;
        skillName: string;
        verifiedScore: number | null;
        level: string;
    }[];
    internshipTasks: {
        title: string;
        acceptedScore: number | null;
        acceptedAt: string | null;
    }[];
    totalTasksCount: number;
    acceptedTasksCount: number;
}

export interface MentorStudentItemDto {
    internshipId: string;
    userId: string;
    fullName: string;
    email: string | null;
    batchId: string;
    batchName: string;
    groupName: string | null;
    topicName: string | null;
    totalTasks: number;
    acceptedTasks: number;
    progressPercent: number;
    evaluationId: string | null;
    evaluationStatus: 'PENDING' | 'DRAFT' | 'SUBMITTED';
    finalScore?: number | null;
    startDate?: string | null;
    endDate?: string | null;
    evaluationAverageScore?: number | null;
    evaluationSubmittedAt?: string | null;
    evaluationPeriodLabel?: string | null;
    evaluationCount?: number;
    submittedCount?: number;
    overdue?: boolean;
}

export const evaluationApi = {
    getTemplates: async (position?: string, context?: string) => {
        const res = await api.get<EvaluationTemplateResponse[]>('/evaluation-templates', {
            params: { position: position || undefined, context: context || undefined }
        });
        return res.data ?? [];
    },

    createEvaluationTemplate: async (data: CreateEvaluationTemplateRequest) => {
        const res = await api.post<EvaluationTemplateResponse>('/evaluation-templates', data, {
            silentError: true,
        });
        return res.data;
    },

    addTemplateCriterion: async (templateId: string, data: AddTemplateCriterionRequest) => {
        const res = await api.post<EvaluationTemplateResponse['criteria'][number]>(
            `/evaluation-templates/${templateId}/criteria`,
            data,
            { silentError: true }
        );
        return res.data;
    },

    deleteTemplateCriterion: async (templateId: string, criterionId: string) => {
        await api.delete(`/evaluation-templates/${templateId}/criteria/${criterionId}`, {
            silentError: true,
        });
    },

    getSkillCatalog: async () => {
        const res = await api.get<SkillCatalogOption[]>('/skills');
        return res.data ?? [];
    },

    getMentorEvaluationTasks: async (context?: 'INTERNSHIP' | 'INTERVIEW', batchId?: string) => {
        const res = await api.get<MentorEvaluationTasksResponse>('/mentor/evaluation-tasks', {
            params: {
                context: context || undefined,
                batchId: batchId || undefined,
            }
        });
        return res.data ?? { items: [], batches: [], remainingCount: 0, totalCount: 0 };
    },

    getMentorStudents: async () => {
        const res = await api.get<MentorStudentItemDto[]>('/mentor/students');
        return res.data ?? [];
    },

    getMentorStudentEvaluations: async (userId: string) => {
        const res = await api.get<EvaluationDetailResponse[]>(`/mentor/students/${userId}/evaluations`);
        return res.data ?? [];
    },

    getCandidateEvaluationSummary: async (userId: string, batchId?: string) => {
        const res = await api.get<CandidateEvaluationSummaryDto>(`/mentor/candidates/${userId}/summary`, {
            params: { batchId: batchId || undefined }
        });
        return res.data;
    },

    getEvaluationById: async (id: string) => {
        const res = await api.get<EvaluationDetailResponse>(`/evaluations/${id}`);
        return res.data;
    },

    createEvaluation: async (data: CreateEvaluationRequest) => {
        const res = await api.post<EvaluationDetailResponse>('/evaluations', data, {
            silentError: true,
        });
        return res.data;
    },

    updateEvaluation: async (id: string, data: UpdateEvaluationRequest) => {
        const res = await api.put<EvaluationDetailResponse>(`/evaluations/${id}`, data, {
            silentError: true,
        });
        return res.data;
    },

    submitEvaluation: async (id: string) => {
        const res = await api.post<EvaluationDetailResponse>(`/evaluations/${id}/submit`, undefined, {
            silentError: true,
        });
        return res.data;
    },

    getProfileEvaluations: async (userId: string) => {
        const res = await api.get<EvaluationDetailResponse[]>(`/profiles/${userId}/evaluations`);
        return res.data ?? [];
    }
};
