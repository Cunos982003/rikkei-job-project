import { axiosInstance as api } from "../client";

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

export interface ChangeLogsResponse {
  items: ChangeLog[];
  total: number;
  page: number;
  size: number;
}

export interface DataReport {
  id: string;
  userId: string;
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
  total: number;
  page: number;
  size: number;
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

// Skills
export const adminSkillApi = {
  getAll: async (includeInactive = false): Promise<AdminSkill[]> => {
    const response = await api.get("/admin/skills", {
      params: { includeInactive },
    });
    return response.data.data;
  },

  create: async (data: SkillCreateRequest): Promise<AdminSkill> => {
    const response = await api.post("/admin/skills", data);
    return response.data.data;
  },

  update: async (id: string, data: SkillUpdateRequest): Promise<AdminSkill> => {
    const response = await api.put(`/admin/skills/${id}`, data);
    return response.data.data;
  },

  deactivate: async (id: string): Promise<void> => {
    await api.delete(`/admin/skills/${id}`);
  },
};

// Score Weights
export const adminScoreWeightApi = {
  getAll: async (): Promise<ScoreWeight[]> => {
    const response = await api.get("/admin/score-weights");
    return response.data.data;
  },

  updateAll: async (data: BulkWeightUpdateRequest): Promise<ScoreWeight[]> => {
    const response = await api.put("/admin/score-weights", data);
    return response.data.data;
  },

  initialize: async (): Promise<void> => {
    await api.post("/admin/score-weights/initialize");
  },
};

// Evaluation Templates
export const adminEvaluationTemplateApi = {
  getAll: async (): Promise<EvaluationTemplate[]> => {
    const response = await api.get("/admin/evaluation-templates");
    return response.data.data;
  },

  getById: async (id: string): Promise<EvaluationTemplate> => {
    const response = await api.get(`/admin/evaluation-templates/${id}`);
    return response.data.data;
  },

  create: async (data: { name: string; description?: string }): Promise<EvaluationTemplate> => {
    const response = await api.post("/admin/evaluation-templates", data);
    return response.data.data;
  },

  update: async (id: string, data: { name: string; description?: string }): Promise<EvaluationTemplate> => {
    const response = await api.put(`/admin/evaluation-templates/${id}`, data);
    return response.data.data;
  },

  delete: async (id: string): Promise<void> => {
    await api.delete(`/admin/evaluation-templates/${id}`);
  },

  addCriteria: async (templateId: string, data: CriteriaCreateRequest): Promise<EvaluationCriteria> => {
    const response = await api.post(`/admin/evaluation-templates/${templateId}/criteria`, data);
    return response.data.data;
  },

  updateCriteria: async (
    templateId: string,
    criteriaId: string,
    data: CriteriaUpdateRequest
  ): Promise<EvaluationCriteria> => {
    const response = await api.put(
      `/admin/evaluation-templates/${templateId}/criteria/${criteriaId}`,
      data
    );
    return response.data.data;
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
    from?: string;
    to?: string;
    page?: number;
    size?: number;
  }): Promise<ChangeLogsResponse> => {
    const response = await api.get("/admin/change-logs", { params });
    return response.data.data;
  },
};

// Data Reports
export const adminDataReportApi = {
  getAll: async (params: {
    status?: string;
    page?: number;
    size?: number;
  }): Promise<DataReportsResponse> => {
    const response = await api.get("/admin/data-reports", { params });
    return response.data.data;
  },

  getByUser: async (userId: string): Promise<DataReport[]> => {
    const response = await api.get(`/admin/data-reports/user/${userId}`);
    return response.data.data;
  },

  updateStatus: async (reportId: string, data: DataReportUpdateRequest): Promise<DataReport> => {
    const response = await api.put(`/admin/data-reports/${reportId}`, data);
    return response.data.data;
  },
};

// Candidate Data Reports
export const candidateDataReportApi = {
  getMine: async (): Promise<DataReport[]> => {
    const response = await api.get("/me/data-reports");
    return response.data.data;
  },

  create: async (data: DataReportCreateRequest): Promise<DataReport> => {
    const response = await api.post("/me/data-reports", data);
    return response.data.data;
  },
};

// Profile & Evidence Admin Updates
export const adminProfileEvidenceApi = {
  updateProfile: async (userId: string, data: ProfileUpdateRequest): Promise<any> => {
    const response = await api.put(`/admin/profiles/${userId}`, data);
    return response.data.data;
  },

  updateEvidence: async (evidenceId: string, data: EvidenceUpdateRequest): Promise<AdminSkillEvidence> => {
    const response = await api.put(`/admin/evidences/${evidenceId}`, data);
    return response.data.data;
  },
};