import { api } from "../client";
import type { ApiResponse } from "../types/api";

export type AdminUserRole = "CANDIDATE" | "HR" | "MENTOR" | "STAFF" | "ADMIN";
export type AdminUserStatus = "ACTIVE" | "LOCKED";

export interface AdminUserItem {
  id: string;
  email: string;
  fullName: string;
  role: AdminUserRole;
  status: AdminUserStatus;
  companyId: string | null;
  lmsUserId: string | null;
  mustChangePassword: boolean;
  lockedReason: string | null;
  lockedAt: string | null;
  lastLoginAt: string | null;
  createdAt: string;
  updatedAt: string;
  temporaryPassword?: string | null;
  emailSent?: boolean;
}

export interface PaginationInfo {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  isFirst: boolean;
  isLast: boolean;
  hasNext: boolean;
  hasPrevious: boolean;
}

export interface AdminUserPage {
  items: AdminUserItem[];
  pagination: PaginationInfo;
  // Optional fallback fields for backward compatibility with raw Spring Page payloads
  content?: AdminUserItem[];
  totalElements?: number;
  totalPages?: number;
  number?: number;
  size?: number;
}

export interface AdminUserSummary {
  totalUsers: number;
  activeUsers: number;
  lockedUsers: number;
  byRole: Record<string, number>;
}

export interface LoginHistoryItem {
  id: string;
  email: string;
  ipAddress: string | null;
  userAgent: string | null;
  status: string;
  failureReason: string | null;
  createdAt: string;
}

export const adminUsersApi = {
  getSummary: (): Promise<ApiResponse<AdminUserSummary>> => {
    return api.get<AdminUserSummary>("/admin/users/summary");
  },

  listUsers: (params: {
    role?: AdminUserRole | "";
    status?: AdminUserStatus | "";
    q?: string;
    page?: number;
    size?: number;
  }): Promise<ApiResponse<AdminUserPage>> => {
    const query: Record<string, string | number> = {
      page: params.page ?? 0,
      size: params.size ?? 20,
    };
    if (params.role) query.role = params.role;
    if (params.status) query.status = params.status;
    if (params.q && params.q.trim()) query.q = params.q.trim();
    return api.get<AdminUserPage>("/admin/users", { params: query });
  },

  getLoginHistory: (id: string): Promise<ApiResponse<LoginHistoryItem[]>> => {
    return api.get<LoginHistoryItem[]>(`/admin/users/${id}/login-history`);
  },

  createInternalUser: (payload: {
    email: string;
    fullName: string;
    role: "STAFF" | "MENTOR" | "ADMIN";
  }): Promise<ApiResponse<AdminUserItem>> => {
    return api.post<AdminUserItem>("/admin/users", payload, { silentError: true });
  },

  lockUser: (id: string, reason: string): Promise<ApiResponse<AdminUserItem>> => {
    return api.patch<AdminUserItem>(`/admin/users/${id}/lock`, { reason }, { silentError: true });
  },

  unlockUser: (id: string): Promise<ApiResponse<AdminUserItem>> => {
    return api.patch<AdminUserItem>(`/admin/users/${id}/unlock`, undefined, { silentError: true });
  },

  resetPassword: (id: string): Promise<ApiResponse<AdminUserItem>> => {
    return api.post<AdminUserItem>(`/admin/users/${id}/reset-password`, undefined, { silentError: true });
  },

  changeRole: (
    id: string,
    role: AdminUserRole,
    reason?: string
  ): Promise<ApiResponse<AdminUserItem>> => {
    return api.patch<AdminUserItem>(`/admin/users/${id}/role`, { role, reason }, { silentError: true });
  },
};
