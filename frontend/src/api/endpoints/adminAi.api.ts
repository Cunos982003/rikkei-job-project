import axios from "axios";
import { getAccessToken, getCurrentUserId, getCurrentUserRole, handleUnauthorizedSession } from "../client";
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

const AI_CAREER_BASE = import.meta.env.VITE_AI_CAREER_BASE_URL || "/ai-career";

const adminAiAxios = axios.create({
  baseURL: `${AI_CAREER_BASE}/admin`,
  timeout: 30000,
  headers: {
    "Content-Type": "application/json",
  },
});

adminAiAxios.interceptors.request.use((config) => {
  const token = getAccessToken();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  const userId = getCurrentUserId();
  if (userId) {
    config.headers["X-User-Id"] = userId;
  }
  const userRole = getCurrentUserRole();
  if (userRole) {
    config.headers["X-User-Role"] = userRole;
  }
  return config;
});

adminAiAxios.interceptors.response.use(
  (response) => response.data,
  (error) => {
    if (error?.response?.status === 401) {
      handleUnauthorizedSession();
    }
    return Promise.reject(error);
  }
);

export const adminAiApi = {
  getConfig: async (): Promise<ApiResponse<AiConfigDto>> => {
    return adminAiAxios.get("/ai-config");
  },

  updateConfig: async (payload: UpdateAiConfigPayload): Promise<ApiResponse<AiConfigDto>> => {
    return adminAiAxios.put("/ai-config", payload);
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
    return adminAiAxios.get("/ai-logs", { params: cleanParams });
  },

  getUsageSummary: async (from?: string, to?: string): Promise<ApiResponse<AiUsageSummaryDto>> => {
    const cleanParams: Record<string, string> = {};
    if (from) cleanParams.from = from;
    if (to) cleanParams.to = to;
    return adminAiAxios.get("/ai-usage/summary", { params: cleanParams });
  },
};
