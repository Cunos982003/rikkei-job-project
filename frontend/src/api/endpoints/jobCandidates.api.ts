import { api } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type InvitationStatus = "PENDING" | "APPLIED" | "DECLINED";

export type CandidateApplicationStatus =
  | "SUBMITTED"
  | "SCREENING"
  | "INTERVIEW"
  | "OFFER"
  | "HIRED"
  | "REJECTED"
  | "WITHDRAWN";

export interface VisibleApplicationStatusMeta {
  label: string;
  className: string;
}

const VISIBLE_APPLICATION_STATUS_MAP: Partial<
  Record<CandidateApplicationStatus, VisibleApplicationStatusMeta>
> = {
  SUBMITTED: {
    label: "Đã nộp đơn",
    className: "bg-sky-500/15 text-sky-600 dark:text-sky-400 border-sky-500/30",
  },
  SCREENING: {
    label: "Sàng lọc",
    className: "bg-indigo-500/15 text-indigo-600 dark:text-indigo-400 border-indigo-500/30",
  },
  INTERVIEW: {
    label: "Phỏng vấn",
    className: "bg-amber-500/15 text-amber-600 dark:text-amber-400 border-amber-500/30",
  },
  OFFER: {
    label: "Đã gửi Offer",
    className: "bg-purple-500/15 text-purple-600 dark:text-purple-400 border-purple-500/30",
  },
  HIRED: {
    label: "Đã tuyển",
    className: "bg-emerald-500/15 text-emerald-600 dark:text-emerald-400 border-emerald-500/30",
  },
};

export function getVisibleApplicationStatusMeta(
  status?: CandidateApplicationStatus | null
): VisibleApplicationStatusMeta | null {
  if (!status || status === "REJECTED" || status === "WITHDRAWN") {
    return null;
  }
  return VISIBLE_APPLICATION_STATUS_MAP[status] ?? null;
}

export interface MatchSkillItem {
  skill: string;
  skillCode: string;
  required: boolean;
  minScore: number;
  candidateScore: number;
  gap: number;
}

export interface JobCandidateItem {
  userId: string;
  fullName: string;
  avatarUrl: string | null;
  title: string | null;
  program: string | null;
  score: number;
  belowMinimum: boolean;
  met: MatchSkillItem[];
  missing: MatchSkillItem[];
  shortlisted: boolean;
  invitationStatus: InvitationStatus | null;
  applicationStatus?: CandidateApplicationStatus | null;
}

export interface ShortlistItem {
  userId: string;
  fullName: string;
  avatarUrl: string | null;
  title: string | null;
  program: string | null;
  score: number;
}

export interface JobInvitationItem {
  id: string;
  jobId: string;
  candidateUserId: string;
  status: InvitationStatus;
  message: string | null;
  createdAt: string;
  updatedAt: string;
  jobTitle: string | null;
  companyName: string | null;
  jobStatus?: string | null;
}

export interface JobSummaryItem {
  id: string;
  title: string;
  status: string;
  shortlistCount: number;
  invitationCount: number;
}

export interface ApplicationJobSummary {
  jobId: string;
  submitted: number;
  screening: number;
  interview: number;
  offer: number;
  hired: number;
  rejected: number;
}

export interface CandidateSearchParams {
  minScore?: number;
  skills?: string;
  keyword?: string;
  page?: number;
  size?: number;
}

export const jobCandidatesApi = {
  getJobSummaries(): Promise<ApiResponse<JobSummaryItem[]>> {
    return api.get<JobSummaryItem[]>("/companies/me/jobs/summary", { silentError: true });
  },

  getApplicationSummaries(): Promise<ApiResponse<ApplicationJobSummary[]>> {
    return api.get<ApplicationJobSummary[]>("/hr/applications/summary", { silentError: true });
  },

  searchCandidates(
    jobId: string,
    params: CandidateSearchParams,
    signal?: AbortSignal
  ): Promise<ApiResponse<PaginatedData<JobCandidateItem>>> {
    return api.get<PaginatedData<JobCandidateItem>>(`/jobs/${jobId}/candidates`, {
      params,
      signal,
      silentError: true,
    });
  },

  getShortlist(jobId: string): Promise<ApiResponse<ShortlistItem[]>> {
    return api.get<ShortlistItem[]>(`/jobs/${jobId}/shortlist`, { silentError: true });
  },

  addShortlist(jobId: string, userId: string): Promise<ApiResponse<null>> {
    return api.post<null>(`/jobs/${jobId}/shortlist/${userId}`);
  },

  removeShortlist(jobId: string, userId: string): Promise<ApiResponse<null>> {
    return api.delete<null>(`/jobs/${jobId}/shortlist/${userId}`);
  },

  getInvitations(jobId: string): Promise<ApiResponse<JobInvitationItem[]>> {
    return api.get<JobInvitationItem[]>(`/jobs/${jobId}/invitations`, { silentError: true });
  },

  inviteCandidate(jobId: string, userId: string, message?: string): Promise<ApiResponse<JobInvitationItem>> {
    return api.post<JobInvitationItem>(`/jobs/${jobId}/invitations/${userId}`, message?.trim() ? { message: message.trim() } : {});
  },

  getMyInvitations(): Promise<ApiResponse<JobInvitationItem[]>> {
    return api.get<JobInvitationItem[]>("/jobs/me/invitations", { silentError: true });
  },

  declineInvitation(invitationId: string): Promise<ApiResponse<JobInvitationItem>> {
    return api.post<JobInvitationItem>(`/jobs/me/invitations/${invitationId}/decline`);
  },
};

