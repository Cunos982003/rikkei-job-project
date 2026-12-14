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
  weight: number;
  minScore: number;
  required: boolean;
  createdAt: string;
}

export interface CriteriaCreateRequest {
  skillId: string;
  weight: number;
  minScore: number;
  required?: boolean;
}

export interface CriteriaUpdateRequest {
  weight: number;
  minScore: number;
  required?: boolean;
}

export interface ChangeLog {
  id: string;
  entity: string;
  entityId: string;
  field: string;
  oldValue: string | null;
  newValue: string | null;
  reason: string;
  adminId: string;
  adminName?: string;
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

export interface DataReport {
  id: string;
  userId: string;
  candidateName?: string | null;
  candidateEmail?: string | null;
  evidenceId: string;
  evidenceTitle?: string;
  evidenceSource?: string;
  skillCode?: string;
  skillName?: string;
  skillGroup?: string;
  evidence?: AdminSkillEvidence;
  content: string;
  status: "OPEN" | "RESOLVED" | "REJECTED";
  resolution: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  createdAt: string;
}

export interface DataReportsResponse {
  items: DataReport[];
  pagination?: PaginationMeta;
  total?: number;
  page?: number;
  size?: number;
}

export interface DataReportCreateRequest {
  evidenceId: string;
  content: string;
}

export interface DataReportUpdateRequest {
  status: "OPEN" | "RESOLVED" | "REJECTED";
  resolution?: string;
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

// Evaluation Templates
export const adminEvaluationTemplateApi = {
  getAll: async (): Promise<EvaluationTemplate[]> => {
    const response = await api.get<EvaluationTemplate[]>("/admin/evaluation-templates");
    return unwrapArray<EvaluationTemplate>(response);
  },

  getById: async (id: string): Promise<EvaluationTemplate> => {
    const response = await api.get<EvaluationTemplate>(`/admin/evaluation-templates/${id}`);
    return unwrapApiData(response, {} as EvaluationTemplate);
  },

  create: async (data: { name: string; description?: string }): Promise<EvaluationTemplate> => {
    const response = await api.post<EvaluationTemplate>("/admin/evaluation-templates", data);
    return unwrapApiData(response, {} as EvaluationTemplate);
  },

  update: async (id: string, data: { name: string; description?: string }): Promise<EvaluationTemplate> => {
    const response = await api.put<EvaluationTemplate>(`/admin/evaluation-templates/${id}`, data);
    return unwrapApiData(response, {} as EvaluationTemplate);
  },

  delete: async (id: string): Promise<void> => {
    await api.delete(`/admin/evaluation-templates/${id}`);
  },

  addCriteria: async (templateId: string, data: CriteriaCreateRequest): Promise<EvaluationCriteria> => {
    const response = await api.post<EvaluationCriteria>(`/admin/evaluation-templates/${templateId}/criteria`, data);
    return unwrapApiData(response, {} as EvaluationCriteria);
  },

  updateCriteria: async (
    templateId: string,
    criteriaId: string,
    data: CriteriaUpdateRequest
  ): Promise<EvaluationCriteria> => {
    const response = await api.put<EvaluationCriteria>(
      `/admin/evaluation-templates/${templateId}/criteria/${criteriaId}`,
      data
    );
    return unwrapApiData(response, {} as EvaluationCriteria);
  },

  deleteCriteria: async (templateId: string, criteriaId: string): Promise<void> => {
    await api.delete(`/admin/evaluation-templates/${templateId}/criteria/${criteriaId}`);
  },
};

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

// Data Reports
export const adminDataReportApi = {
  getAll: async (params: {
    status?: string;
    page?: number;
    size?: number;
  }): Promise<DataReportsResponse> => {
    const response = await api.get<DataReportsResponse>("/admin/data-reports", { params });
    return unwrapPage<DataReport>(response, params.page ?? 1, params.size ?? 20);
  },

  getByUser: async (userId: string): Promise<DataReport[]> => {
    const response = await api.get<DataReport[]>(`/admin/data-reports/user/${userId}`);
    return unwrapArray<DataReport>(response);
  },

  updateStatus: async (reportId: string, data: DataReportUpdateRequest): Promise<DataReport> => {
    const response = await api.put<DataReport>(`/admin/data-reports/${reportId}`, data);
    return unwrapApiData(response, {} as DataReport);
  },
};

// Candidate Data Reports
export const candidateDataReportApi = {
  getMine: async (): Promise<DataReport[]> => {
    const response = await api.get<DataReport[]>("/me/data-reports");
    return unwrapArray<DataReport>(response);
  },

  create: async (data: DataReportCreateRequest): Promise<DataReport> => {
    const response = await api.post<DataReport>("/me/data-reports", data);
    return unwrapApiData(response, {} as DataReport);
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