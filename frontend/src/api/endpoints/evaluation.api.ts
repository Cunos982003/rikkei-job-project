import { api } from "../client";

export interface EvaluationTemplateResponse {
    id: string;
    name: string;
    description?: string | null;
    position: string | null;
    context: 'INTERNSHIP' | 'INTERVIEW';
    batchId?: string | null;
    batchName?: string | null;
    active?: boolean;
    criteria: {
        id: string;
        skillId: string;
        skillCode?: string;
        skillName?: string;
        category?: string | null;
        description: string | null;
        weight: number;
        minScore?: number | null;
        required?: boolean | null;
    }[];
}

export interface EvaluationScoreRequest {
    criterionId: string;
    score: number;
    comment?: string;
}

export interface JdSkillScoreRequest {
    jobSkillRef: string;
    skillId?: string | null;
    skillCode?: string | null;
    skillName: string;
    required?: boolean;
    minScore?: number;
    weight?: number;
    score: number;
    comment?: string;
}

export interface CreateEvaluationRequest {
    templateId?: string | null;
    userId: string;
    context: 'INTERNSHIP' | 'INTERVIEW';
    batchId?: string;
    interviewRoundId?: string;
    overallComment?: string;
    scores?: EvaluationScoreRequest[];
    periodLabel?: string;
    allowDuplicate?: boolean;
    evaluationMode?: 'TEMPLATE' | 'JD_SKILL';
    jobId?: string;
    jdSkillScores?: JdSkillScoreRequest[];
}

export interface UpdateEvaluationRequest {
    templateId?: string;
    overallComment?: string;
    scores?: EvaluationScoreRequest[];
    periodLabel?: string;
    jdSkillScores?: JdSkillScoreRequest[];
}

export interface JdSkillScoreResponse {
    id: string;
    jobSkillRef: string;
    skillId?: string | null;
    skillCode?: string | null;
    skillName: string;
    required: boolean;
    minScore: number;
    weight?: number | null;
    score: number;
    comment?: string | null;
}

export interface SkillCatalogOption {
    id: string;
    code: string;
    name: string;
    group: string;
}

export interface EvaluationDetailResponse {
    id: string;
    templateId: string | null;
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
    evaluationMode?: 'TEMPLATE' | 'JD_SKILL';
    jobId?: string | null;
    jobTitle?: string | null;
    companyName?: string | null;
    jobVisibility?: string | null;
    jdSkillScores?: JdSkillScoreResponse[];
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

export interface AssignedCandidateItemDto {
    userId: string;
    fullName: string;
    email?: string | null;
    classCode?: string | null;
    batchIds: string[];
    jdCount: number;
    iocBatchCount: number;
    pendingEvalCount: number;
    submittedEvalCount: number;
}

export interface MentorAssignedBatchOptionDto {
    batchId: string;
    batchName: string;
    jdCount: number;
    candidateCount: number;
}

export interface MentorAssignedJdOptionDto {
    jobId: string;
    jobTitle: string;
    position?: string | null;
    companyId?: string | null;
    companyName: string;
    visibility: 'PUBLIC' | 'PRIVATE' | string;
    iocBatchId?: string | null;
    iocBatchName?: string | null;
    assignedToCurrentMentor: boolean;
    jdSkillCount: number;
    candidateCount: number;
    pendingEvalCount: number;
    submittedEvalCount: number;
}

export interface MentorAssignedJdsResponse {
    batches: MentorAssignedBatchOptionDto[];
    jds: MentorAssignedJdOptionDto[];
}

export interface JdAssignedCandidateItemDto {
    userId: string;
    fullName: string;
    email?: string | null;
    classCode?: string | null;
    batchIds: string[];
    acceptedTasksCount: number;
    finalScore?: number | null;
    latestEvaluationId?: string | null;
    latestEvaluationStatus: 'PENDING' | 'DRAFT' | 'SUBMITTED' | string;
    submittedCount: number;
    latestAverageScore?: number | null;
}

export interface CandidateJobEvaluationOptionDto {
    jobId: string;
    jobTitle: string;
    position?: string | null;
    companyId?: string | null;
    companyName: string;
    visibility: 'PUBLIC' | 'PRIVATE' | string;
    assignedMentorId?: string | null;
    assignedToCurrentMentor: boolean;
    iocBatchId?: string | null;
    iocBatchName?: string | null;
    groupName?: string | null;
    topicName?: string | null;
    acceptedTasksCount: number;
    finalScore?: number | null;
    jdSkillCount: number;
    latestEvaluationId?: string | null;
    latestEvaluationStatus: 'PENDING' | 'DRAFT' | 'SUBMITTED' | string;
    submittedCount: number;
    latestAverageScore?: number | null;
}

export interface JdEvaluationContextResponse {
    job: {
        jobId: string;
        title: string;
        position?: string | null;
        companyId?: string | null;
        companyName: string;
        visibility: string;
        iocBatchId?: string | null;
        iocBatchName?: string | null;
        assignedMentorId?: string | null;
        assignedMentorName?: string | null;
    };
    candidate: {
        userId: string;
        fullName: string;
        email?: string | null;
        classCode?: string | null;
    };
    iocSummary?: {
        batchId: string;
        batchName?: string | null;
        groupName?: string | null;
        topicName?: string | null;
        startDate?: string | null;
        endDate?: string | null;
        finalScore?: number | null;
        taskCount: number;
        avgTaskScore?: number | null;
        tasks: {
            taskId?: string | null;
            title: string;
            acceptedScore?: number | null;
            acceptedAt?: string | null;
            batchName?: string | null;
        }[];
    } | null;
    jdSkills: {
        jobSkillRef: string;
        catalogSkillId?: string | null;
        skillCode?: string | null;
        skillName: string;
        required: boolean;
        minScore: number;
        mappedToCatalog: boolean;
        candidateCurrentScore?: number | null;
        candidateCurrentLevel?: string | null;
    }[];
    existingDraft?: EvaluationDetailResponse | null;
    submittedEvaluations: EvaluationDetailResponse[];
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
    internshipStatus?: 'ACTIVE' | 'COMPLETED' | 'CLOSED' | string | null;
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
    getTemplates: async (
        position?: string,
        context?: string,
        batchId?: string,
        includeGlobal?: boolean
    ) => {
        const res = await api.get<EvaluationTemplateResponse[]>('/evaluation-templates', {
            params: {
                position: position || undefined,
                context: context || undefined,
                batchId: batchId || undefined,
                includeGlobal: includeGlobal !== undefined ? includeGlobal : undefined,
            }
        });
        return res.data ?? [];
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

    getAssignedJds: async (batchId?: string, keyword?: string) => {
        const res = await api.get<MentorAssignedJdsResponse>('/mentor/assigned-jds', {
            params: { batchId: batchId || undefined, keyword: keyword || undefined }
        });
        return res.data ?? { batches: [], jds: [] };
    },

    getAssignedCandidatesForJd: async (jobId: string, batchId?: string, keyword?: string) => {
        const res = await api.get<JdAssignedCandidateItemDto[]>(`/mentor/assigned-jds/${jobId}/candidates`, {
            params: { batchId: batchId || undefined, keyword: keyword || undefined }
        });
        return res.data ?? [];
    },

    getAssignedCandidates: async (keyword?: string, batchId?: string) => {
        const res = await api.get<AssignedCandidateItemDto[]>('/mentor/assigned-candidates', {
            params: { keyword: keyword || undefined, batchId: batchId || undefined }
        });
        return res.data ?? [];
    },

    getCandidateJds: async (userId: string) => {
        const res = await api.get<CandidateJobEvaluationOptionDto[]>(`/mentor/assigned-candidates/${userId}/jds`);
        return res.data ?? [];
    },

    getJdEvaluationContext: async (jobId: string, userId: string, batchId?: string) => {
        const res = await api.get<JdEvaluationContextResponse>(`/mentor/jds/${jobId}/evaluation-context`, {
            params: { userId, batchId: batchId || undefined }
        });
        return res.data;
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
