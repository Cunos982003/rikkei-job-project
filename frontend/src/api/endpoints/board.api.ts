import { api } from "../client";
import type { ApiResponse } from "../types/api";
import type { RecruitmentStatus } from "./recruitment.api";

// Re-export RecruitmentStatus for other modules
export type { RecruitmentStatus };

/**
 * Recruitment Kanban Board Types (UT-04)
 * Backend: BoardDto.BoardCardDto, BoardDto.BoardColumnDto, BoardDto.BoardResponseDto
 */

// 7 columns in fixed order per spec (matching backend RecruitmentStatus enum)
// NOTE: For full intermediate column support (CV Screening, HR Interview, Technical Interview, Final Interview),
// backend RecruitmentStatus enum needs to be updated with new statuses
export const BOARD_COLUMNS: RecruitmentStatus[] = [
  "SUBMITTED",
  "SCREENING",
  "INTERVIEW",
  "OFFER",
  "HIRED",
  "REJECTED",
  "WITHDRAWN",
];

export const BOARD_COLUMN_LABELS: Record<RecruitmentStatus, string> = {
  SUBMITTED: "Đã nộp",
  SCREENING: "Sàng lọc CV",  // CV Screening
  INTERVIEW: "Phỏng vấn",     // Could be split into HR/Technical/Final with backend support
  OFFER: "Đề xuất",
  HIRED: "Đã tuyển",
  REJECTED: "Không đạt",
  WITHDRAWN: "Đã rút",
};

export const BOARD_COLUMN_COLORS: Record<RecruitmentStatus, string> = {
  SUBMITTED: "bg-blue-50 border-blue-200",
  SCREENING: "bg-amber-50 border-amber-200",
  INTERVIEW: "bg-purple-50 border-purple-200",
  OFFER: "bg-emerald-50 border-emerald-200",
  HIRED: "bg-teal-50 border-teal-200",
  REJECTED: "bg-rose-50 border-rose-200",
  WITHDRAWN: "bg-slate-50 border-slate-200",
};

export interface BoardCard {
  applicationId: string;
  candidateName: string;
  candidateEmail: string;
  matchScore: number | null;
  appliedAt: string;
  nextInterviewAt: string | null;
  candidateId: string;
  cvId: string | null;
}

export interface BoardColumn {
  status: RecruitmentStatus;
  count: number;
  items: BoardCard[];
}

export interface BoardResponse {
  columns: BoardColumn[];
  jobId: string;
  jobTitle: string;
  jobStatus?: string | null;
}

export interface TransitionRequest {
  toStatus: RecruitmentStatus;
  reason?: string;
}

export interface BoardFilterParams {
  minMatchScore?: number;
  maxMatchScore?: number;
  search?: string;
}

// ===== Board API =====

export const boardApi = {
  /**
   * Lấy dữ liệu Kanban Board cho một job
   * GET /api/v1/jobs/{id}/board
   */
  getBoard(jobId: string): Promise<ApiResponse<BoardResponse>> {
    return api.get<BoardResponse>(`/jobs/${jobId}/board`, {
      silentError: true,
    });
  },

  /**
   * Chuyển trạng thái ứng tuyển (drag-and-drop)
   * POST /api/v1/recruitments/{id}/transition
   * Uses silentError: true to let the calling hook handle the error toast
   */
  transitionStatus(
    applicationId: string,
    data: TransitionRequest
  ): Promise<ApiResponse<{ id: string; status: RecruitmentStatus }>> {
    return api.post<{ id: string; status: RecruitmentStatus }>(
      `/recruitments/${applicationId}/transition`,
      data,
      { silentError: true }
    );
  },
};