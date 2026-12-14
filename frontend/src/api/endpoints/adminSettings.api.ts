import { api } from "../client";
import type { ApiResponse } from "../types/api";

export interface SystemSettingItem {
  key: string;
  value: Record<string, unknown>;
  category: string;
  description: string | null;
  updatedBy: string | null;
  updatedAt: string;
}

export const adminSettingsApi = {
  listSettings: (): Promise<ApiResponse<SystemSettingItem[]>> => {
    return api.get<SystemSettingItem[]>("/admin/settings");
  },

  updateSetting: (
    key: string,
    value: Record<string, unknown>,
    reason?: string
  ): Promise<ApiResponse<SystemSettingItem>> => {
    return api.put<SystemSettingItem>(`/admin/settings/${encodeURIComponent(key)}`, {
      value,
      reason,
    });
  },
};
