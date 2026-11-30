import api from "../client";
import type { ApiResponse } from "../types/api";

export interface MatchSkillItem {
  skill: string;
  skillCode: string;
  required: boolean;
  minScore: number;
  candidateScore: number;
  gap: number;
}

export interface MatchResult {
  jobId: string;
  userId: string;
  score: number;
  belowMinimum: boolean;
  met: MatchSkillItem[];
  missing: MatchSkillItem[];
  computedAt: string;
  stale: boolean;
}

export interface MatchedCandidateCard {
  userId: string;
  fullName: string;
  headline: string;
  avatarUrl?: string;
  program?: string;
  overallScore: number;
  matchScore: number;
  belowMinimum: boolean;
  metSkills: MatchSkillItem[];
  missingSkills: MatchSkillItem[];
  candidateSkills: Array<{
    skillId: string;
    skillName: string;
    skillCode: string;
    verifiedScore: number;
    level: string;
  }>;
}

export interface SearchCandidatesParams {
  page?: number;
  size?: number;
  keyword?: string;
}

export interface CandidateSearchPageResult {
  items: MatchedCandidateCard[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export const matchApi = {
  getMyMatch(jobId: string): Promise<ApiResponse<MatchResult>> {
    return api.get<MatchResult>(`/jobs/${jobId}/match/me`, { silentError: true });
  },

  getCandidateMatch(jobId: string, userId: string): Promise<ApiResponse<MatchResult>> {
    return api.get<MatchResult>(`/jobs/${jobId}/match/${userId}`, { silentError: true });
  },

  searchCandidatesByJob(
    jobId: string,
    params?: SearchCandidatesParams,
    signal?: AbortSignal
  ): Promise<ApiResponse<CandidateSearchPageResult>> {
    return api.get<CandidateSearchPageResult>(`/jobs/${jobId}/candidates`, {
      params,
      signal,
    });
  },
};
