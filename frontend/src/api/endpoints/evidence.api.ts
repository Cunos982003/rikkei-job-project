import { api } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type EvidenceReportStatus = "OPEN" | "RESOLVED" | "REJECTED";
export type EvidenceReportTargetType = "SKILL_EVIDENCE" | "INTERNSHIP";
export type ViolationReportStatus = "OPEN" | "RESOLVED" | "DISMISSED";
export type ViolationTargetType = "JOB_POSTING" | "COMPANY" | "USER";

export interface EvidenceReportItem {
  id: string;
  evidenceId: string;
  userId: string;
  reporterId?: string | null;
  targetType?: EvidenceReportTargetType | string | null;
  targetLabel?: string | null;
  reason: string;
  status: EvidenceReportStatus;
  resolutionNote?: string | null;
  handledBy?: string | null;
  createdAt: string;
  resolvedAt?: string | null;
}

export interface ViolationReportItem {
  id: string;
  targetType: ViolationTargetType;
  targetId: string;
  targetLabel?: string | null;
  reporterId?: string | null;
  category: string;
  reason: string;
  status: ViolationReportStatus;
  resolutionNote?: string | null;
  handledBy?: string | null;
  createdAt: string;
  resolvedAt?: string | null;
}

const EVIDENCE_BASE = "/api/services/evidence";

export const evidenceApi = {
  getEvidenceReports: async (params: {
    status?: string;
    userId?: string;
    page?: number;
    size?: number;
  } = {}): Promise<ApiResponse<PaginatedData<EvidenceReportItem>>> => {
    const clean: Record<string, string | number> = {};
    if (params.status && params.status !== "ALL") clean.status = params.status;
    if (params.userId?.trim()) clean.userId = params.userId.trim();
    if (typeof params.page === "number") clean.page = params.page;
    if (typeof params.size === "number") clean.size = params.size;
    return api.get<PaginatedData<EvidenceReportItem>>("/reports", {
      baseURL: EVIDENCE_BASE,
      params: clean,
    });
  },

  getMyEvidenceReports: async (params: {
    page?: number;
    size?: number;
  } = {}): Promise<ApiResponse<PaginatedData<EvidenceReportItem>>> => {
    const clean: Record<string, number> = {};
    if (typeof params.page === "number") clean.page = params.page;
    if (typeof params.size === "number") clean.size = params.size;
    return api.get<PaginatedData<EvidenceReportItem>>("/reports/me", {
      baseURL: EVIDENCE_BASE,
      params: clean,
    });
  },

  createEvidenceReport: async (payload: {
    evidenceId: string;
    userId?: string;
    targetType?: EvidenceReportTargetType;
    targetLabel?: string;
    reason: string;
  }): Promise<ApiResponse<EvidenceReportItem>> => {
    return api.post<EvidenceReportItem>("/reports", payload, {
      baseURL: EVIDENCE_BASE,
    });
  },

  resolveEvidenceReport: async (
    id: string,
    reason: string,
    options?: {
      updatedScore?: number;
      updatedTitle?: string;
      verified?: boolean;
      resyncInternship?: boolean;
    }
  ): Promise<ApiResponse<EvidenceReportItem>> => {
    return api.post<EvidenceReportItem>(
      `/reports/${id}/resolve`,
      { reason, ...options },
      { baseURL: EVIDENCE_BASE }
    );
  },

  rejectEvidenceReport: async (id: string, reason: string): Promise<ApiResponse<EvidenceReportItem>> => {
    return api.post<EvidenceReportItem>(
      `/reports/${id}/reject`,
      { reason },
      { baseURL: EVIDENCE_BASE }
    );
  },

  getViolationReports: async (params: {
    status?: string;
    targetType?: string;
    page?: number;
    size?: number;
  } = {}): Promise<ApiResponse<PaginatedData<ViolationReportItem>>> => {
    const clean: Record<string, string | number> = {};
    if (params.status && params.status !== "ALL") clean.status = params.status;
    if (params.targetType && params.targetType !== "ALL") clean.targetType = params.targetType;
    if (typeof params.page === "number") clean.page = params.page;
    if (typeof params.size === "number") clean.size = params.size;
    return api.get<PaginatedData<ViolationReportItem>>("/violations", {
      baseURL: EVIDENCE_BASE,
      params: clean,
    });
  },

  createViolationReport: async (payload: {
    targetType: ViolationTargetType;
    targetId: string;
    targetLabel?: string;
    category: string;
    reason: string;
  }): Promise<ApiResponse<ViolationReportItem>> => {
    return api.post<ViolationReportItem>("/violations", payload, {
      baseURL: EVIDENCE_BASE,
    });
  },

  resolveViolationReport: async (
    id: string,
    reason: string,
    closeTarget = false
  ): Promise<ApiResponse<ViolationReportItem>> => {
    return api.post<ViolationReportItem>(
      `/violations/${id}/resolve`,
      { reason, closeTarget },
      { baseURL: EVIDENCE_BASE }
    );
  },

  dismissViolationReport: async (id: string, reason: string): Promise<ApiResponse<ViolationReportItem>> => {
    return api.post<ViolationReportItem>(
      `/violations/${id}/dismiss`,
      { reason },
      { baseURL: EVIDENCE_BASE }
    );
  },
};
