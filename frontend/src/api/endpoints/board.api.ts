import { api } from "../client";
import type { ApiResponse } from "../types/api";
import type { RecruitmentStatus } from "./recruitment.api";

// Re-export RecruitmentStatus for other modules
export type { RecruitmentStatus };

/**
 * Recruitment Kanban Board Types (UT-04)
 * Backend: BoardDto.BoardCardDto, BoardDto.BoardColumnDto, BoardDto.BoardResponseDto
 */

// 6 columns in fixed order per spec
export const BOARD_COLUMNS: RecruitmentStatus[] = [
  "SUBMITTED",
  "SCREENING",
  "INTERVIEW",
  "OFFER",
  "HIRED",
  "REJECTED",
];

export const BOARD_COLUMN_LABELS: Record<RecruitmentStatus, string> = {
  SUBMITTED: "Đã gửi",
  SCREENING: "Sàng lọc",
  INTERVIEW: "Phỏng vấn",
  OFFER: "Offer",
  HIRED: "Nhận việc",
  REJECTED: "Không đạt",
  WITHDRAWN: "Đã rút",
};

export const BOARD_COLUMN_COLORS: Record<RecruitmentStatus, string> = {
  SUBMITTED: "bg-blue-50 border-blue-200",
  SCREENING: "bg-yellow-50 border-yellow-200",
  INTERVIEW: "bg-purple-50 border-purple-200",
  OFFER: "bg-orange-50 border-orange-200",
  HIRED: "bg-green-50 border-green-200",
  REJECTED: "bg-red-50 border-red-200",
  WITHDRAWN: "bg-gray-50 border-gray-200",
};

export interface BoardCard {
  applicationId: string;
  candidateName: string;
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