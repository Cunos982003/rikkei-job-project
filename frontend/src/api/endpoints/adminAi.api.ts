import { api } from "../client";
import type { ApiResponse } from "../types/api";

export type AiProviderType = "mock" | "openai" | "gemini" | "claude";
export type AiFeatureType = "RECOMMEND" | "CV" | "PRACTICE" | "CHAT";
export type AiLogStatusType = "OK" | "ERROR" | "BLOCKED";

export interface AiConfigDto {
  id: string;
  provider: AiProviderType | string;
  model: string;
  temperature: number;
  maxTokens: number;
  dailyLimitPerUser: number;
  enabled: boolean;
  practiceQuestionSeconds?: number;
  practiceDailyLimit?: number;
  draftDailyLimit?: number;
  draftMaxPerCv?: number;
  logRetentionDays?: number;
  updatedBy?: string | null;
  updatedAt: string;
}

export interface UpdateAiConfigPayload {
  provider: AiProviderType;
  model: string;
  temperature: number;
  maxTokens: number;
  dailyLimitPerUser: number;
  enabled: boolean;
  practiceQuestionSeconds: number;
  practiceDailyLimit: number;
  draftDailyLimit: number;
  draftMaxPerCv: number;
  logRetentionDays: number;
}

export interface AiLogDto {
  id: string;
  userId?: string | null;
  feature: AiFeatureType;
  provider: string;
  model: string;
  promptMasked: string;
  response?: string | null;
  tokensIn: number;
  tokensOut: number;
  latencyMs: number;
  status: AiLogStatusType;
  createdAt: string;
}

export interface AiLogPageDto {
  items: AiLogDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface DailyUsageItemDto {
  date: string;
  count: number;
  tokensIn: number;
  tokensOut: number;
}

export interface FeatureUsageItemDto {
  feature: AiFeatureType;
  count: number;
  tokensIn: number;
  tokensOut: number;
}

export interface AiUsageSummaryDto {
  totalRequests: number;
  okCount: number;
  errorCount: number;
  blockedCount: number;
  totalTokensIn: number;
  totalTokensOut: number;
  byDate: DailyUsageItemDto[];
  byFeature: FeatureUsageItemDto[];
}

export interface AiLogFilterParams {
  feature?: AiFeatureType | "";
  userId?: string;
  status?: AiLogStatusType | "";
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

const AI_CAREER_ADMIN_BASE = `${import.meta.env.VITE_AI_CAREER_BASE_URL || "/ai-career"}/admin`;

export const adminAiApi = {
  getConfig: async (): Promise<ApiResponse<AiConfigDto>> => {
    return api.get<AiConfigDto>("/ai-config", {
      baseURL: AI_CAREER_ADMIN_BASE,
      silentError: true,
    });
  },

  updateConfig: async (payload: UpdateAiConfigPayload): Promise<ApiResponse<AiConfigDto>> => {
    return api.put<AiConfigDto>("/ai-config", payload, {
      baseURL: AI_CAREER_ADMIN_BASE,
      silentError: true,
    });
  },

  getLogs: async (params: AiLogFilterParams): Promise<ApiResponse<AiLogPageDto>> => {
    const cleanParams: Record<string, string | number> = {};
    if (params.feature) cleanParams.feature = params.feature;
    if (params.userId && params.userId.trim()) cleanParams.userId = params.userId.trim();
    if (params.status) cleanParams.status = params.status;
    if (params.from) cleanParams.from = params.from;
    if (params.to) cleanParams.to = params.to;
    cleanParams.page = params.page ?? 0;
    cleanParams.size = params.size ?? 20;
    return api.get<AiLogPageDto>("/ai-logs", {
      baseURL: AI_CAREER_ADMIN_BASE,
      params: cleanParams,
      silentError: true,
    });
  },

  getUsageSummary: async (from?: string, to?: string): Promise<ApiResponse<AiUsageSummaryDto>> => {
    const cleanParams: Record<string, string> = {};
    if (from) cleanParams.from = from;
    if (to) cleanParams.to = to;
    return api.get<AiUsageSummaryDto>("/ai-usage/summary", {
      baseURL: AI_CAREER_ADMIN_BASE,
      params: cleanParams,
      silentError: true,
    });
  },
};
