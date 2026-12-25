import { api } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type JobStatus = "DRAFT" | "PENDING" | "APPROVED" | "REJECTED" | "CLOSED" | "EXPIRED";
export type JobLevel = "INTERN" | "FRESHER" | "JUNIOR" | "MIDDLE" | "SENIOR";
export type JobType = "FULLTIME" | "PARTTIME" | "INTERNSHIP";
export type WorkMode = "ONSITE" | "REMOTE" | "HYBRID";
export type JobVisibility = "PUBLIC" | "PRIVATE";

export interface EnrolledCandidateItem {
  userId: string;
  candidateEmail?: string | null;
  candidateName?: string | null;
  batchId?: string | null;
  enrolledAt?: string | null;
}

export interface EnrolledInternSkillItem {
  name: string;
  score?: number | null;
  level?: string | null;
  verified?: boolean | null;
}

export interface EnrolledInternDetailItem {
  userId: string;
  fullName?: string | null;
  email?: string | null;
  classCode?: string | null;
  headline?: string | null;
  avatarUrl?: string | null;
  overallScore?: number | null;
  status: "ACTIVE" | "REMOVED" | string;
  enrolledAt?: string | null;
  removedAt?: string | null;
  removalReason?: string | null;
  skills: EnrolledInternSkillItem[];
}

export interface EnrolledInternsResponse {
  jobId: string;
  jobTitle: string;
  visibility: JobVisibility;
  status: JobStatus;
  iocBatchId?: string | null;
  iocBatchName?: string | null;
  batchStartDate?: string | null;
  batchEndDate?: string | null;
  durationWeeks?: number | null;
  mentorId?: string | null;
  mentorName?: string | null;
  mentorEmail?: string | null;
  interns: EnrolledInternDetailItem[];
}

export interface JobSkillResponse {
  skillId: string;
  skillCode?: string;
  skillName: string;
  required: boolean;
  minScore: number;
}

export interface JobResponse {
  id: string;
  companyId?: string;
  companyName?: string;
  title: string;
  position: string;
  level: JobLevel;
  type: JobType;
  quantity: number;
  city?: string;
  address?: string;
  workMode: WorkMode;
  salaryMin?: number;
  salaryMax?: number;
  description?: string;
  requirements?: string;
  benefits?: string;
  deadline: string; // yyyy-MM-dd
  expiresAt?: string;
  status: JobStatus;
  rejectedReason?: string | null;
  reviewedBy?: string | null;
  reviewedAt?: string | null;
  skills: JobSkillResponse[];
  jobSkills?: JobSkillResponse[];
  requiredSkills?: string[];
  hrEmails?: string[];
  createdBy?: string;
  createdAt?: string;
  updatedAt: string;
  preferredBatch?: string | null;
  durationWeeks?: number | null;
  visibility?: JobVisibility;
  assignedMentorId?: string | null;
  assignedMentorEmail?: string | null;
  assignedMentorName?: string | null;
  iocBatchId?: string | null;
  iocBatchName?: string | null;
  proposalId?: string | null;
  evaluationTemplateId?: string | null;
  evaluationTemplateName?: string | null;
  iocSyncStatus?: string | null;
  iocSyncError?: string | null;
  enrolledCandidates?: EnrolledCandidateItem[];
}

export interface JobListItem {
  id: string;
  title: string;
  position: string;
  level: JobLevel;
  type: JobType;
  quantity: number;
  city?: string;
  deadline: string;
  status: JobStatus;
  rejectedReason?: string | null;
  requiredSkillCount: number;
  updatedAt: string;
  visibility?: JobVisibility;
  assignedMentorId?: string | null;
  assignedMentorName?: string | null;
  assignedMentorEmail?: string | null;
  iocBatchId?: string | null;
  iocBatchName?: string | null;
  enrolledCandidateCount?: number;
  iocSyncStatus?: string | null;
}

export interface CreateJobDto {
  title: string;
  position: string;
  level: JobLevel;
  type: JobType;
  quantity: number;
  city?: string;
  address?: string;
  workMode: WorkMode;
  salaryMin?: number;
  salaryMax?: number;
  description?: string;
  requirements?: string;
  benefits?: string;
  deadline: string;
  preferredBatch?: string;
  durationWeeks?: number;
  visibility?: JobVisibility;
  assignedMentorId?: string;
  assignedMentorEmail?: string;
  assignedMentorName?: string;
  iocBatchId?: string;
  iocBatchName?: string;
  proposalId?: string;
  evaluationTemplateId?: string;
  evaluationTemplateName?: string;
  enrolledCandidateIds?: string[];
  skills?: JobSkillItemDto[];
  activateImmediately?: boolean;
}

export interface UpdateJobDto extends CreateJobDto {
  skills?: JobSkillItemDto[];
}

export interface JobSkillItemDto {
  skillId: string;
  required: boolean;
  minScore: number;
}

export interface JobFilterParams {
  status?: string;
  visibility?: string;
  level?: string;
  type?: string;
  q?: string;
  sort?: string;
  page?: number;
  size?: number;
}

export const hrJobsApi = {
  createJob(body: CreateJobDto): Promise<ApiResponse<JobResponse>> {
    return api.post<JobResponse>("/jobs", body);
  },

  updateJob(id: string, body: UpdateJobDto): Promise<ApiResponse<JobResponse>> {
    return api.put<JobResponse>(`/jobs/${id}`, body);
  },

  replaceJobSkills(id: string, items: JobSkillItemDto[]): Promise<ApiResponse<JobResponse>> {
    return api.put<JobResponse>(`/jobs/${id}/skills`, items);
  },

  submitJob(id: string): Promise<ApiResponse<JobResponse>> {
    return api.post<JobResponse>(`/jobs/${id}/submit`);
  },

  closeJob(id: string): Promise<ApiResponse<JobResponse>> {
    return api.post<JobResponse>(`/jobs/${id}/close`);
  },

  getJob(id: string): Promise<ApiResponse<JobResponse>> {
    return api.get<JobResponse>(`/jobs/${id}`);
  },

  getMyJobs(params?: JobFilterParams): Promise<ApiResponse<PaginatedData<JobListItem>>> {
    return api.get<PaginatedData<JobListItem>>("/companies/me/jobs", { params });
  },

  updateEnrolledCandidates(id: string, candidateIds: string[]): Promise<ApiResponse<JobResponse>> {
    return api.put<JobResponse>(`/jobs/${id}/enrolled-candidates`, { candidateIds });
  },

  resyncPrivateJobIoc(id: string): Promise<ApiResponse<JobResponse>> {
    return api.post<JobResponse>(`/jobs/${id}/resync-ioc`);
  },

  getEnrolledInterns(id: string): Promise<ApiResponse<EnrolledInternsResponse>> {
    return api.get<EnrolledInternsResponse>(`/jobs/${id}/enrolled-interns`);
  },
};

