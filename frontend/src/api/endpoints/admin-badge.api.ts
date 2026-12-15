import { api } from "../client";
import type { ApiResponse } from "../types/api";

export interface BadgeCandidate {
  userId: string;
  fullName: string | null;
  email: string | null;
  classCode: string | null;
}

export interface BadgeRule {
  id: string;
  code: string;
  skillName: string | null;
  minScore: number | null;
  needInternshipTask: boolean;
}

export interface BadgeHistory {
  id: string;
  userId: string;
  badgeRuleId: string;
  badgeCode: string;
  skillName: string | null;
  grantedType: string;
  grantedAt: string;
  revokedAt: string | null;
  grantReason: string | null;
  revokeReason: string | null;
  grantAdminId?: string | null;
  revokeAdminId?: string | null;
  active: boolean;
}

export interface BadgeActionResult {
  id: string;
  userId: string;
  badgeRuleId: string;
  action: string;
  actionAt: string;
}

export interface GrantBadgePayload {
  userId: string;
  badgeRuleId: string;
  reason: string;
}

export interface ScoreAdjustmentItem {
  id: string;
  userId: string;
  skillId: string;
  skillCode: string | null;
  skillName: string | null;
  oldScore: number | null;
  newScore: number;
  reason: string;
  adminId: string;
  createdAt: string;
  removedAt: string | null;
  active: boolean;
  currentOverallScore?: number | null;
  currentOverallLevel?: string | null;
}

export interface AdjustSkillScorePayload {
  score: number;
  reason: string;
}

export const adminBadgeApi = {
  getRules(): Promise<ApiResponse<BadgeRule[]>> {
    return api.get<BadgeRule[]>("/admin/badges/rules", { silentError: true });
  },

  searchCandidates(keyword: string): Promise<ApiResponse<BadgeCandidate[]>> {
    const q = keyword.trim();
    return api.get<BadgeCandidate[]>("/admin/badges/candidates", {
      params: q ? { q } : undefined,
      silentError: true,
    });
  },

  getHistory(userId: string): Promise<ApiResponse<BadgeHistory[]>> {
    return api.get<BadgeHistory[]>(
      `/admin/badges/candidates/${encodeURIComponent(userId)}/history`,
      { silentError: true }
    );
  },

  grantBadge(data: GrantBadgePayload): Promise<ApiResponse<BadgeActionResult>> {
    return api.post<BadgeActionResult>("/admin/badges/grant", data, {
      silentError: true,
    });
  },

  revokeBadge(
    profileBadgeId: string,
    reason: string
  ): Promise<ApiResponse<BadgeActionResult>> {
    return api.post<BadgeActionResult>(
      `/admin/badges/${encodeURIComponent(profileBadgeId)}/revoke`,
      { reason },
      { silentError: true }
    );
  },

  adjustSkillScore(
    userId: string,
    skillId: string,
    data: AdjustSkillScorePayload
  ): Promise<ApiResponse<ScoreAdjustmentItem>> {
    return api.put<ScoreAdjustmentItem>(
      `/admin/users/${encodeURIComponent(userId)}/skills/${encodeURIComponent(skillId)}/score`,
      data,
      { silentError: true }
    );
  },

  removeSkillScoreAdjustment(
    userId: string,
    skillId: string,
    reason: string
  ): Promise<ApiResponse<ScoreAdjustmentItem>> {
    return api.delete<ScoreAdjustmentItem>(
      `/admin/users/${encodeURIComponent(userId)}/skills/${encodeURIComponent(skillId)}/score`,
      {
        params: { reason },
        silentError: true,
      }
    );
  },

  getSkillAdjustments(userId: string): Promise<ApiResponse<ScoreAdjustmentItem[]>> {
    return api.get<ScoreAdjustmentItem[]>(
      `/admin/users/${encodeURIComponent(userId)}/skills/adjustments`,
      { silentError: true }
    );
  },
};
