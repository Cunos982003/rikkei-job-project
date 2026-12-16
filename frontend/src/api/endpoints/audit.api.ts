import { api, getAccessToken } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type AuditActorType = "USER" | "PARTNER" | "SYSTEM" | "STAFF" | "ADMIN";

export interface AuditLogItem {
  id: string;
  actorType: AuditActorType | string;
  actorId?: string | null;
  actorName?: string | null;
  actorEmail?: string | null;
  action: string;
  targetType: string;
  targetId?: string | null;
  sourceService?: string | null;
  traceId?: string | null;
  detail?: Record<string, unknown> | null;
  createdAt: string;
}

export interface AuditLogSummary {
  totalLogs: number;
  last24Hours: number;
  adminAndStaffActions: number;
  systemActions: number;
}

export interface AuditLogsQuery {
  actorType?: string;
  actorId?: string;
  action?: string;
  targetType?: string;
  targetId?: string;
  traceId?: string;
  keyword?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

const AUDIT_BASE = "/api/services/audit";
const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function buildCleanParams(query: AuditLogsQuery): Record<string, string | number> {
  const params: Record<string, string | number> = {};
  if (query.actorType) params.actorType = query.actorType;
  if (query.actorId?.trim() && UUID_REGEX.test(query.actorId.trim())) params.actorId = query.actorId.trim();
  if (query.action?.trim()) params.action = query.action.trim();
  if (query.targetType?.trim()) params.targetType = query.targetType.trim();
  if (query.targetId?.trim() && UUID_REGEX.test(query.targetId.trim())) params.targetId = query.targetId.trim();
  if (query.traceId?.trim()) params.traceId = query.traceId.trim();
  if (query.keyword?.trim()) params.keyword = query.keyword.trim();
  if (query.from) params.from = new Date(query.from).toISOString();
  if (query.to) params.to = new Date(query.to).toISOString();
  if (typeof query.page === "number") params.page = query.page;
  if (typeof query.size === "number") params.size = query.size;
  return params;
}

export const auditApi = {
  getSummary: async (): Promise<ApiResponse<AuditLogSummary>> => {
    return api.get<AuditLogSummary>("/logs/summary", {
      baseURL: AUDIT_BASE,
    });
  },

  getLogs: async (query: AuditLogsQuery = {}): Promise<ApiResponse<PaginatedData<AuditLogItem>>> => {
    return api.get<PaginatedData<AuditLogItem>>("/logs", {
      baseURL: AUDIT_BASE,
      params: buildCleanParams(query),
    });
  },

  exportLogs: async (format: "csv" | "json", query: AuditLogsQuery = {}): Promise<Blob> => {
    const token = getAccessToken();
    const res = await api.get<Blob>("/logs/export", {
      baseURL: AUDIT_BASE,
      params: { ...buildCleanParams(query), format },
      responseType: "blob",
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    });
    return res.data;
  },
};
