import { api } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type ProposalStatus = "PENDING" | "IN_DISCUSSION" | "ACCEPTED" | "REJECTED" | "CANCELLED";

export interface ProposalCandidateInput {
  userId: string;
  candidateEmail?: string;
  candidateName?: string;
  note?: string;
}

export interface CreateProposalRequest {
  companyId: string;
  title: string;
  position: string;
  iocBatchId: string;
  iocBatchName?: string;
  groupName?: string;
  topicName?: string;
  durationWeeks?: number;
  startDate?: string;
  endDate?: string;
  message?: string;
  candidates: ProposalCandidateInput[];
}

export interface ProposalCandidateDto {
  userId: string;
  candidateEmail?: string | null;
  candidateName?: string | null;
  note?: string | null;
}

export interface ProposalMessageDto {
  id: string;
  senderId: string;
  senderRole: string;
  senderName?: string | null;
  content: string;
  createdAt: string;
}

export interface ProposalParticipantDto {
  userId: string;
  name?: string | null;
  email?: string | null;
  role: string;
  online: boolean;
}

export interface ProposalSkillDraftDto {
  skillId: string;
  skillCode?: string | null;
  skillName?: string | null;
  required: boolean;
  minScore: number;
}

export interface ProposalJdDraftDto {
  title?: string | null;
  position?: string | null;
  level?: "INTERN" | "FRESHER" | "JUNIOR" | "MIDDLE" | "SENIOR" | null;
  quantity?: number | null;
  city?: string | null;
  address?: string | null;
  workMode?: "ONSITE" | "REMOTE" | "HYBRID" | null;
  salaryMin?: number | null;
  salaryMax?: number | null;
  description?: string | null;
  requirements?: string | null;
  benefits?: string | null;
  deadline?: string | null;
  skills?: ProposalSkillDraftDto[];
}

export interface ProposalResponse {
  id: string;
  mentorId?: string | null;
  mentorEmail?: string | null;
  mentorName?: string | null;
  companyId: string;
  companyName: string;
  title: string;
  position: string;
  iocBatchId?: string | null;
  iocBatchName?: string | null;
  groupName?: string | null;
  topicName?: string | null;
  durationWeeks?: number | null;
  startDate?: string | null;
  endDate?: string | null;
  message?: string | null;
  hrNote?: string | null;
  status: ProposalStatus;
  createdJobId?: string | null;
  createdJobStatus?: string | null;
  createdJobRejectedReason?: string | null;
  createdJobReviewedBy?: string | null;
  createdJobReviewedAt?: string | null;
  createdByRole?: "MENTOR" | "STAFF" | "HR" | string | null;
  createdByUserId?: string | null;
  createdByName?: string | null;
  targetHrId?: string | null;
  targetHrEmail?: string | null;
  targetHrName?: string | null;
  hrModified?: boolean;
  awaitingParty?: "STAFF" | "HR" | string | null;
  lastUpdatedByRole?: "HR" | "STAFF" | "MENTOR" | string | null;
  revisionCount?: number | null;
  evaluationTemplateId?: string | null;
  evaluationTemplateName?: string | null;
  jdDraft?: ProposalJdDraftDto | null;
  salaryMin?: number | null;
  salaryMax?: number | null;
  createdAt: string;
  updatedAt: string;
  candidates: ProposalCandidateDto[];
  messages: ProposalMessageDto[];
  participants?: ProposalParticipantDto[];
}

export interface CompanyHrOptionDto {
  id: string;
  email: string;
  fullName: string;
  status: string;
  locked: boolean;
}

export interface ProposalJdPayload {
  title: string;
  position: string;
  level: "INTERN" | "FRESHER" | "JUNIOR" | "MIDDLE" | "SENIOR";
  quantity: number;
  city?: string;
  address?: string;
  workMode: "ONSITE" | "REMOTE" | "HYBRID";
  salaryMin?: number;
  salaryMax?: number;
  description?: string;
  requirements?: string;
  benefits?: string;
  deadline: string;
  skills: Array<{ skillId: string; required: boolean; minScore: number }>;
}

export interface CreateHrPrivateJdProposalRequest extends ProposalJdPayload {
  message?: string;
}

export interface HrProposalReviewRequest extends ProposalJdPayload {
  comment?: string;
}

export interface StaffProposalReviewRequest {
  iocBatchId: string;
  iocBatchName?: string;
  durationWeeks?: number;
  assignedMentorId: string;
  evaluationTemplateId?: string;
  evaluationTemplateName?: string;
  enrolledCandidateIds: string[];
  jdDraft?: ProposalJdPayload;
  comment?: string;
}

export interface CreateStaffPrivateJdProposalRequest {
  companyId: string;
  targetHrId: string;
  title?: string;
  position?: string;
  level?: "INTERN" | "FRESHER" | "JUNIOR" | "MIDDLE" | "SENIOR";
  quantity?: number;
  city?: string;
  address?: string;
  workMode?: "ONSITE" | "REMOTE" | "HYBRID";
  salaryMin?: number;
  salaryMax?: number;
  description?: string;
  requirements?: string;
  benefits?: string;
  deadline?: string;
  iocBatchId: string;
  iocBatchName?: string;
  durationWeeks?: number;
  assignedMentorId: string;
  evaluationTemplateId?: string;
  evaluationTemplateName?: string;
  enrolledCandidateIds: string[];
  skills?: Array<{ skillId: string; required: boolean; minScore: number }>;
  message?: string;
}

export function isBilateralProposal(p: ProposalResponse): boolean {
  return (p.createdByRole === "HR" || p.createdByRole === "STAFF") && !p.createdJobId;
}

export function isProposalJdComplete(draft?: ProposalJdDraftDto | null): boolean {
  if (!draft) return false;
  return Boolean(
    draft.title?.trim() &&
      draft.position?.trim() &&
      draft.level &&
      draft.workMode &&
      draft.deadline &&
      (draft.skills ?? []).some((s) => s.required)
  );
}

export function isProposalSetupComplete(p: ProposalResponse): boolean {
  return Boolean(p.iocBatchId?.trim() && p.mentorId && (p.candidates?.length ?? 0) > 0);
}

export interface MentorLookupDto {
  id: string;
  email: string;
  fullName: string;
}

export interface CandidateLookupDto {
  userId: string;
  fullName?: string | null;
  email?: string | null;
  classCode?: string | null;
}

export interface ActiveCompanyOptionDto {
  id: string;
  name: string;
  city?: string | null;
  logoUrl?: string | null;
}

export interface IocBatchOptionDto {
  id: string;
  name: string;
  status?: string | null;
  startDate?: string | null;
  endDate?: string | null;
  durationWeeks?: number | null;
}

export interface CandidateEligibilityDto {
  userId: string;
  fullName?: string | null;
  email?: string | null;
  classCode?: string | null;
  eligible: boolean;
  alreadyActiveInBatch: boolean;
  batchSuspended: boolean;
  globalRevoked: boolean;
  ineligibleReason?: string | null;
  hasActiveInternship?: boolean;
  activeInternshipLabel?: string | null;
}

export const internalProposalsApi = {
  createProposal(body: CreateProposalRequest): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>("/mentor/internal-proposals", body);
  },

  listMentorProposals(status?: string, page = 0, size = 50): Promise<ApiResponse<PaginatedData<ProposalResponse>>> {
    return api.get<PaginatedData<ProposalResponse>>("/mentor/internal-proposals", {
      params: { status: status && status !== "ALL" ? status : undefined, page, size },
    });
  },

  listHrProposals(status?: string, page = 0, size = 50): Promise<ApiResponse<PaginatedData<ProposalResponse>>> {
    return api.get<PaginatedData<ProposalResponse>>("/hr/internal-proposals", {
      params: { status: status && status !== "ALL" ? status : undefined, page, size },
    });
  },

  getProposalDetail(id: string): Promise<ApiResponse<ProposalResponse>> {
    return api.get<ProposalResponse>(`/internal-proposals/${id}`);
  },

  postMessage(id: string, content: string): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>(`/internal-proposals/${id}/messages`, { content });
  },

  getProposalByJob(jobId: string): Promise<ApiResponse<ProposalResponse>> {
    return api.get<ProposalResponse>(`/internal-proposals/by-job/${jobId}`);
  },

  postMessageByJob(jobId: string, content: string): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>(`/internal-proposals/by-job/${jobId}/messages`, { content });
  },

  acceptStaffProposal(id: string): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>(`/hr/internal-proposals/${id}/accept`);
  },

  rejectProposal(id: string, reason: string): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>(`/hr/internal-proposals/${id}/reject`, { reason });
  },

  listMyDiscussions(status?: string): Promise<ApiResponse<ProposalResponse[]>> {
    return api.get<ProposalResponse[]>("/internal-proposals/discussions", {
      params: { status: status && status !== "ALL" ? status : undefined },
    });
  },

  listStaffProposals(status?: string, source?: string): Promise<ApiResponse<ProposalResponse[]>> {
    return api.get<ProposalResponse[]>("/staff/internal-proposals", {
      params: {
        status: status && status !== "ALL" ? status : undefined,
        source: source && source !== "ALL" ? source : undefined,
      },
    });
  },

  createHrPrivateJdProposal(
    body: CreateHrPrivateJdProposalRequest
  ): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>("/hr/internal-proposals/private-jd", body);
  },

  createStaffPrivateJdProposal(
    body: CreateStaffPrivateJdProposalRequest
  ): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>("/staff/internal-proposals/private-jd", body);
  },

  reviewProposalByStaff(
    id: string,
    body: StaffProposalReviewRequest
  ): Promise<ApiResponse<ProposalResponse>> {
    return api.put<ProposalResponse>(`/internal-proposals/${id}/staff-review`, body);
  },

  reviewProposalByHr(
    id: string,
    body: HrProposalReviewRequest
  ): Promise<ApiResponse<ProposalResponse>> {
    return api.put<ProposalResponse>(`/internal-proposals/${id}/hr-review`, body);
  },

  confirmProposal(id: string): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>(`/internal-proposals/${id}/confirm`);
  },

  rejectProposalByStaff(id: string, reason: string): Promise<ApiResponse<ProposalResponse>> {
    return api.post<ProposalResponse>(`/staff/internal-proposals/${id}/reject`, { reason });
  },

  listCompanyHrAccounts(companyId: string): Promise<ApiResponse<CompanyHrOptionDto[]>> {
    return api.get<CompanyHrOptionDto[]>(`/internal-proposals/companies/${companyId}/hr-accounts`);
  },

  listMentors(q?: string): Promise<ApiResponse<MentorLookupDto[]>> {
    return api.get<MentorLookupDto[]>("/hr/mentors", {
      params: { q: q || undefined },
    });
  },

  lookupCandidates(keyword?: string): Promise<ApiResponse<CandidateLookupDto[]>> {
    return api.get<CandidateLookupDto[]>("/internal-proposals/candidates/lookup", {
      params: { keyword: keyword || "" },
    });
  },

  listCandidateEligibility(params: {
    batchId?: string;
    jobId?: string;
    keyword?: string;
  }): Promise<ApiResponse<CandidateEligibilityDto[]>> {
    return api.get<CandidateEligibilityDto[]>("/internal-proposals/candidates/eligibility", {
      params: {
        batchId: params.batchId || undefined,
        jobId: params.jobId || undefined,
        keyword: params.keyword || "",
      },
    });
  },

  listActiveCompanies(): Promise<ApiResponse<ActiveCompanyOptionDto[]>> {
    return api.get<ActiveCompanyOptionDto[]>("/internal-proposals/companies/active");
  },

  listIocBatches(): Promise<ApiResponse<IocBatchOptionDto[]>> {
    return api.get<IocBatchOptionDto[]>("/internal-proposals/ioc-batches");
  },
};
