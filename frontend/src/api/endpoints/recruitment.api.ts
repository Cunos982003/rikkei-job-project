import { api } from "../client";
import type { ApiResponse } from "../types/api";
import type { InterviewScheduleItem, InterviewSlotItem } from "./interviews.api";
import type { EmploymentRecordItem, OfferItem } from "./offers.api";

export type RecruitmentStatus =
  | "SUBMITTED"
  | "SCREENING"
  | "INTERVIEW"
  | "OFFER"
  | "HIRED"
  | "REJECTED"
  | "WITHDRAWN";

// ===== CANDIDATE: Ứng tuyển =====

export interface ApplyRequest {
  cvId: string;
  coverLetter?: string;
}

export interface WithdrawRequest {
  reason?: string;
}

export interface CandidateRecruitmentSummary {
  id: string;
  jobId: string;
  jobTitle?: string;
  companyName?: string;
  cvId: string | null;
  cvSnapshotUrl: string | null;
  coverLetter: string | null;
  status: RecruitmentStatus;
  createdAt: string;
  updatedAt: string;
  jobStatus?: string | null;
}

export interface CandidateRecruitmentDetails extends Partial<CandidateRecruitmentSummary> {
  recruitment?: CandidateRecruitmentSummary;
  history: RecruitmentHistoryItem[];
}

export type InterviewRoundResult = "PENDING" | "PASS" | "FAIL";

export interface InterviewRoundScoreEditItem {
  id: string;
  previousResult: InterviewRoundResult;
  previousScore: number | null;
  previousNote: string | null;
  newResult: InterviewRoundResult;
  newScore: number | null;
  newNote: string | null;
  editReason: string;
  editedByEmail: string | null;
  createdAt: string;
}

export interface InterviewRoundSummary {
  id: string;
  roundNo: number;
  name: string;
  interviewerEmail: string | null;
  scheduledAt: string | null;
  result: InterviewRoundResult;
  score: number | null;
  note: string | null;
  slots?: InterviewSlotItem[];
  schedule?: InterviewScheduleItem | null;
  scoreEditCount?: number;
  maxScoreEdits?: number;
  scoreLocked?: boolean;
  scoreEditHistory?: InterviewRoundScoreEditItem[];
}

export interface RecruitmentHistoryItem {
  id: string;
  fromStatus: RecruitmentStatus;
  toStatus: RecruitmentStatus;
  actorId: string;
  note: string | null;
  createdAt: string;
}

export interface RecruitmentSummary {
  id: string;
  jobId: string;
  cvId: string | null;
  cvSnapshotUrl: string | null;
  coverLetter: string | null;
  status: RecruitmentStatus;
  createdAt: string;
  updatedAt: string;
  jobStatus?: string | null;
}

export interface RecruitmentReviewDetails {
  recruitment: RecruitmentSummary;
  candidateId: string;
  candidateEmail: string;
  coverLetter: string | null;
  cvSnapshotUrl: string | null;
  score: number | null;
  rounds: InterviewRoundSummary[];
  history: RecruitmentHistoryItem[];
  offer?: OfferItem | null;
  employmentRecord?: EmploymentRecordItem | null;
  jobStatus?: string | null;
}

export interface RecruitmentStaffSummary {
  id: string;
  jobId: string;
  candidateId: string;
  candidateEmail: string;
  status: RecruitmentStatus;
  createdAt: string;
  updatedAt: string;
  jobStatus?: string | null;
}

export interface SpringPage<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
  first: boolean;
  last: boolean;
  empty: boolean;
}

export interface TransitionRequest {
  toStatus: RecruitmentStatus;
  note?: string;
}

export interface CreateInterviewRoundRequest {
  name: string;
  interviewerEmail?: string;
  scheduledAt?: string;
}

export interface UpdateInterviewRoundRequest {
  result: InterviewRoundResult;
  score?: number | null;
  note?: string;
  scheduledAt?: string;
  editReason?: string;
}

export interface StaffRecruitmentFilterParams {
  companyId?: string;
  jobId?: string;
  status?: RecruitmentStatus;
  page?: number;
}

export const recruitmentApi = {
  // =============================================
  // CANDIDATE endpoints
  // =============================================

  /**
   * Nộp đơn ứng tuyển vào một JD (gọi tới recruitment-service :8086 qua Gateway)
   */
  applyJob: (jobId: string, data: ApplyRequest): Promise<ApiResponse<CandidateRecruitmentSummary>> => {
    return api.post<CandidateRecruitmentSummary>(`/jobs/${jobId}/recruit`, data);
  },

  /**
   * Danh sách đơn ứng tuyển của ứng viên hiện tại
   */
  getMyRecruitments: (status?: RecruitmentStatus): Promise<ApiResponse<CandidateRecruitmentSummary[]>> => {
    return api.get<CandidateRecruitmentSummary[]>("/me/recruitments", { params: status ? { status } : {} });
  },

  /**
   * Chi tiết đơn ứng tuyển của ứng viên hiện tại (kèm lịch sử)
   */
  getMyRecruitmentDetail: (id: string): Promise<ApiResponse<CandidateRecruitmentDetails>> => {
    return api.get<CandidateRecruitmentDetails>(`/me/recruitments/${id}`);
  },

  /**
   * Rút đơn ứng tuyển (chỉ trước OFFER)
   */
  withdrawRecruitment: (id: string, data: WithdrawRequest): Promise<ApiResponse<CandidateRecruitmentSummary>> => {
    return api.post<CandidateRecruitmentSummary>(`/me/recruitments/${id}/withdraw`, data);
  },

  // =============================================
  // HR / STAFF endpoints
  // =============================================

  /**
   * Lấy chi tiết đơn ứng tuyển cho HR hoặc STAFF
   */
  getReviewDetails: (id: string): Promise<ApiResponse<RecruitmentReviewDetails>> => {
    return api.get<RecruitmentReviewDetails>(`/recruitments/${id}`);
  },

  /**
   * Chuyển trạng thái đơn ứng tuyển (chỉ HR)
   */
  transitionStatus: (id: string, data: TransitionRequest): Promise<ApiResponse<RecruitmentSummary>> => {
    return api.post<RecruitmentSummary>(`/recruitments/${id}/transition`, data);
  },

  /**
   * Lấy danh sách vòng phỏng vấn nhẹ (không gọi AI match score)
   */
  listRounds: (id: string): Promise<ApiResponse<InterviewRoundSummary[]>> => {
    return api.get<InterviewRoundSummary[]>(`/applications/${id}/rounds`);
  },

  /**
   * Tạo vòng phỏng vấn mới (chỉ HR khi đang INTERVIEW)
   */
  createRound: (id: string, data: CreateInterviewRoundRequest): Promise<ApiResponse<InterviewRoundSummary>> => {
    return api.post<InterviewRoundSummary>(`/recruitments/${id}/rounds`, data);
  },

  /**
   * Cập nhật kết quả vòng phỏng vấn (chỉ HR)
   */
  updateRound: (
    id: string,
    roundId: string,
    data: UpdateInterviewRoundRequest
  ): Promise<ApiResponse<InterviewRoundSummary>> => {
    return api.put<InterviewRoundSummary>(`/recruitments/${id}/rounds/${roundId}`, data);
  },

  /**
   * Xóa vòng phỏng vấn (chỉ HR)
   */
  deleteRound: (id: string, roundId: string): Promise<ApiResponse<void>> => {
    return api.delete<void>(`/recruitments/${id}/rounds/${roundId}`);
  },

  /**
   * Danh sách đơn ứng tuyển dành cho HR của doanh nghiệp
   */
  listForHr: (params?: {
    jobId?: string;
    status?: RecruitmentStatus;
    statuses?: RecruitmentStatus[];
    page?: number;
    size?: number;
  }): Promise<ApiResponse<SpringPage<RecruitmentStaffSummary>>> => {
    const queryParams = params
      ? {
          jobId: params.jobId,
          status: params.status,
          statuses: params.statuses?.length ? params.statuses.join(",") : undefined,
          page: params.page,
          size: params.size,
        }
      : undefined;
    return api.get<SpringPage<RecruitmentStaffSummary>>("/hr/applications", {
      params: queryParams,
    });
  },

  /**
   * Danh sách đơn ứng tuyển dành cho STAFF
   */
  listForStaff: (params: StaffRecruitmentFilterParams): Promise<ApiResponse<SpringPage<RecruitmentStaffSummary>>> => {
    return api.get<SpringPage<RecruitmentStaffSummary>>("/staff/recruitments", { params });
  },

  /**
   * Tải dữ liệu PDF CV snapshot kèm xác thực
   */
  getCvSnapshotBlob: async (id: string): Promise<Blob> => {
    const res = await api.get<Blob>(`/recruitments/${id}/cv-snapshot`, {
      responseType: "blob",
      silentError: true,
    });
    const blob = res.data;
    if (!(blob instanceof Blob) || blob.size === 0) {
      throw new Error("Empty CV snapshot");
    }
    return blob.type ? blob : new Blob([blob], { type: "application/pdf" });
  },

  /**
   * Mở CV snapshot kèm Bearer JWT qua Blob URL trong tab mới
   */
  openCvSnapshot: async (id: string): Promise<void> => {
    const popup = window.open("", "_blank");
    if (popup) {
      popup.opener = null;
    }
    try {
      const blob = await recruitmentApi.getCvSnapshotBlob(id);
      const url = URL.createObjectURL(blob);
      if (popup) {
        popup.location.href = url;
      } else {
        const a = document.createElement("a");
        a.href = url;
        a.target = "_blank";
        a.rel = "noopener noreferrer";
        a.click();
      }
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch (err) {
      if (popup) popup.close();
      throw err;
    }
  },

  /**
   * Danh sách toàn bộ ứng viên đã từng ứng tuyển / tham gia một JD (cho HR)
   */
  listJobApplicants: (
    jobId: string,
    params?: {
      keyword?: string;
      workPhase?: ApplicantWorkPhase;
      status?: RecruitmentStatus | "";
      page?: number;
      size?: number;
    }
  ): Promise<ApiResponse<HrJobApplicantsPage>> => {
    return api.get<HrJobApplicantsPage>(`/hr/jobs/${jobId}/applicants`, {
      params: {
        keyword: params?.keyword?.trim() || undefined,
        workPhase: params?.workPhase || "ALL",
        status: params?.status || undefined,
        page: params?.page ?? 0,
        size: params?.size ?? 15,
      },
    });
  },
};

export type ApplicantWorkPhase =
  | "ALL"
  | "WORKING"
  | "COMPLETED"
  | "PASSED"
  | "IN_PROGRESS"
  | "FAILED";

export interface HrJobApplicantItem {
  applicationId: string;
  jobId: string;
  candidateId: string;
  candidateName: string;
  candidateEmail?: string | null;
  recruitmentStatus: RecruitmentStatus;
  workPhase: Exclude<ApplicantWorkPhase, "ALL">;
  source?: string | null;
  batchId?: string | null;
  placementStatus?: string | null;
  onboardStartDate?: string | null;
  confirmedAt?: string | null;
  nextInterviewAt?: string | null;
  appliedAt?: string | null;
  updatedAt?: string | null;
}

export interface HrJobApplicantsPage {
  items: HrJobApplicantItem[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  counts: {
    all: number;
    working: number;
    completed: number;
    passed: number;
    inProgress: number;
    failed: number;
  };
}
