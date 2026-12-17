import { api } from "../client";

// ============================================================================
// TYPES
// ============================================================================

// Admin-specific evidence type (may differ from candidate-facing SkillEvidenceItem)
export interface AdminSkillEvidence {
  id: string;
  source: string;
  sourceRef?: string;
  title: string;
  score: number;
  recordedAt: string;
  verified: boolean;
  userId?: string;
  skillId?: string;
}

export interface AdminSkill {
  id: string;
  code: string;
  name: string;
  group: string;
  active: boolean;
}

export interface SkillCreateRequest {
  code: string;
  name: string;
  group: string;
}

export interface SkillUpdateRequest {
  code: string;
  name: string;
  group: string;
}

export interface ScoreWeight {
  id: string;
  source: string;
  weight: number;
  updatedAt: string;
  updatedBy: string | null;
}

export interface WeightUpdateRequest {
  source: string;
  weight: number;
}

export interface BulkWeightUpdateRequest {
  weights: WeightUpdateRequest[];
}

export interface EvaluationTemplate {
  id: string;
  name: string;
  description: string | null;
  position?: string | null;
  context?: "INTERNSHIP" | "INTERVIEW";
  batchId?: string | null;
  batchName?: string | null;
  active?: boolean;
  createdAt: string;
  updatedAt: string;
  createdBy: string | null;
  criteria?: EvaluationCriteria[];
}

export interface EvaluationCriteria {
  id: string;
  templateId: string;
  skillId: string;
  skillCode: string;
  skillName: string;
  category?: string | null;
  description?: string | null;
  weight: number;
  minScore: number;
  required: boolean;
  createdAt: string;
}

export interface TemplateUpsertRequest {
  name: string;
  description?: string;
  position?: string;
  context?: "INTERNSHIP" | "INTERVIEW";
  batchId?: string | null;
  batchName?: string | null;
  active?: boolean;
}

export interface CloneTemplateToBatchRequest {
  batchId: string;
  batchName?: string;
  name?: string;
}

export interface CriteriaCreateRequest {
  skillId: string;
  category?: string;
  description?: string;
  weight: number;
  minScore: number;
  required?: boolean;
}

export interface CriteriaUpdateRequest {
  category?: string;
  description?: string;
  weight: number;
  minScore: number;
  required?: boolean;
}

export interface ChangeLog {
  id: string;
  entity: string;
  entityId: string;
  entityName?: string;
  field: string;
  oldValue: string | null;
  newValue: string | null;
  reason: string;
  adminId: string;
  adminName?: string;
  adminEmail?: string;
  adminRole?: string;
  createdAt: string;
}

export interface PaginationMeta {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  isFirst?: boolean;
  isLast?: boolean;
  hasNext?: boolean;
  hasPrevious?: boolean;
}

export interface ChangeLogsResponse {
  items: ChangeLog[];
  pagination?: PaginationMeta;
  total?: number;
  page?: number;
  size?: number;
}

export interface ProfileUpdateRequest {
  reason: string;
  fullName?: string;
  dob?: string;
  gender?: string;
  phone?: string;
  email?: string;
  address?: string;
  headline?: string;
  summary?: string;
}

export interface EvidenceUpdateRequest {
  reason: string;
  score?: number;
  title?: string;
  verified?: boolean;
}

// ============================================================================
// API FUNCTIONS
// ============================================================================

function unwrapApiData<T>(response: unknown, fallback: T): T {
  if (response && typeof response === "object" && "data" in response) {
    const inner = (response as { data?: T | null }).data;
    return inner ?? fallback;
  }
  if (response !== undefined && response !== null) {
    return response as T;
  }
  return fallback;
}

function unwrapArray<T>(response: unknown): T[] {
  const data = unwrapApiData<unknown>(response, []);
  return Array.isArray(data) ? (data as T[]) : [];
}

function unwrapPage<T>(response: unknown, page = 1, size = 20): {
  items: T[];
  pagination?: PaginationMeta;
  total?: number;
  page?: number;
  size?: number;
} {
  const data = unwrapApiData<{
    items?: T[];
    pagination?: PaginationMeta;
    total?: number;
    page?: number;
    size?: number;
  }>(response, { items: [], total: 0, page, size });
  return {
    items: Array.isArray(data?.items) ? data.items : [],
    pagination: data?.pagination,
    total: data?.total,
    page: data?.page,
    size: data?.size,
  };
}

// Skills
export const adminSkillApi = {
  getAll: async (includeInactive = false): Promise<AdminSkill[]> => {
    const response = await api.get<AdminSkill[]>("/admin/skills", {
      params: { includeInactive },
    });
    return unwrapArray<AdminSkill>(response);
  },

  create: async (data: SkillCreateRequest): Promise<AdminSkill> => {
    const response = await api.post<AdminSkill>("/admin/skills", data);
    return unwrapApiData(response, {} as AdminSkill);
  },

  update: async (id: string, data: SkillUpdateRequest): Promise<AdminSkill> => {
    const response = await api.put<AdminSkill>(`/admin/skills/${id}`, data);
    return unwrapApiData(response, {} as AdminSkill);
  },

  deactivate: async (id: string): Promise<void> => {
    await api.delete(`/admin/skills/${id}`);
  },
};

// Score Weights
export const adminScoreWeightApi = {
  getAll: async (): Promise<ScoreWeight[]> => {
    const response = await api.get<ScoreWeight[]>("/admin/score-weights");
    return unwrapArray<ScoreWeight>(response);
  },

  updateAll: async (data: BulkWeightUpdateRequest): Promise<ScoreWeight[]> => {
    const response = await api.put<ScoreWeight[]>("/admin/score-weights", data);
    return unwrapArray<ScoreWeight>(response);
  },

  initialize: async (): Promise<void> => {
    await api.post("/admin/score-weights/initialize");
  },
};

// Evaluation Templates (ADMIN toàn quyền & STAFF vận hành đào tạo)
function createEvaluationTemplateApi(basePath: string) {
  return {
    getAll: async (params?: { batchId?: string; globalOnly?: boolean }): Promise<EvaluationTemplate[]> => {
      const response = await api.get<EvaluationTemplate[]>(basePath, {
        params: {
          batchId: params?.batchId || undefined,
          globalOnly: params?.globalOnly ? true : undefined,
        },
      });
      return unwrapArray<EvaluationTemplate>(response);
    },

    getById: async (id: string): Promise<EvaluationTemplate> => {
      const response = await api.get<EvaluationTemplate>(`${basePath}/${id}`);
      return unwrapApiData(response, {} as EvaluationTemplate);
    },

    create: async (data: TemplateUpsertRequest): Promise<EvaluationTemplate> => {
      const response = await api.post<EvaluationTemplate>(basePath, data, {
        silentError: true,
      });
      return unwrapApiData(response, {} as EvaluationTemplate);
    },

    update: async (id: string, data: TemplateUpsertRequest): Promise<EvaluationTemplate> => {
      const response = await api.put<EvaluationTemplate>(`${basePath}/${id}`, data, {
        silentError: true,
      });
      return unwrapApiData(response, {} as EvaluationTemplate);
    },

    toggleActive: async (id: string, active: boolean): Promise<EvaluationTemplate> => {
      const response = await api.patch<EvaluationTemplate>(
        `${basePath}/${id}/active`,
        { active },
        { silentError: true }
      );
      return unwrapApiData(response, {} as EvaluationTemplate);
    },

    delete: async (id: string): Promise<void> => {
      await api.delete(`${basePath}/${id}`, { silentError: true });
    },

    cloneToBatch: async (
      id: string,
      data: CloneTemplateToBatchRequest
    ): Promise<EvaluationTemplate> => {
      const response = await api.post<EvaluationTemplate>(
        `${basePath}/${id}/clone-to-batch`,
        data,
        { silentError: true }
      );
      return unwrapApiData(response, {} as EvaluationTemplate);
    },

    addCriteria: async (templateId: string, data: CriteriaCreateRequest): Promise<EvaluationCriteria> => {
      const response = await api.post<EvaluationCriteria>(
        `${basePath}/${templateId}/criteria`,
        data,
        { silentError: true }
      );
      return unwrapApiData(response, {} as EvaluationCriteria);
    },

    updateCriteria: async (
      templateId: string,
      criteriaId: string,
      data: CriteriaUpdateRequest
    ): Promise<EvaluationCriteria> => {
      const response = await api.put<EvaluationCriteria>(
        `${basePath}/${templateId}/criteria/${criteriaId}`,
        data,
        { silentError: true }
      );
      return unwrapApiData(response, {} as EvaluationCriteria);
    },

    deleteCriteria: async (templateId: string, criteriaId: string): Promise<void> => {
      await api.delete(`${basePath}/${templateId}/criteria/${criteriaId}`, {
        silentError: true,
      });
    },
  };
}

export const adminEvaluationTemplateApi = createEvaluationTemplateApi("/admin/evaluation-templates");
export const staffEvaluationTemplateApi = createEvaluationTemplateApi("/staff/evaluation-templates");

// Change Logs
export const adminChangeLogApi = {
  getAll: async (params: {
    entity?: string;
    entityId?: string;
    adminId?: string;
    adminName?: string;
    adminNameFilter?: string;
    from?: string;
    to?: string;
    page?: number;
    size?: number;
  }): Promise<ChangeLogsResponse> => {
    const response = await api.get<ChangeLogsResponse>("/admin/change-logs", { params });
    return unwrapPage<ChangeLog>(response, params.page ?? 1, params.size ?? 20);
  },
};

// Profile & Evidence Admin Updates
export const adminProfileEvidenceApi = {
  updateProfile: async (userId: string, data: ProfileUpdateRequest): Promise<any> => {
    const response = await api.put<any>(`/admin/profiles/${userId}`, data);
    return unwrapApiData(response, null);
  },

  updateEvidence: async (evidenceId: string, data: EvidenceUpdateRequest): Promise<AdminSkillEvidence> => {
    const response = await api.put<AdminSkillEvidence>(`/admin/evidences/${evidenceId}`, data);
    return unwrapApiData(response, {} as AdminSkillEvidence);
  },
};