import api from "../client";
import type { ApiResponse } from "../types/api";
import type { InternshipDemand, CompanyIntern, PlacementHistoryItem } from "../types/internship";

export interface InternshipBatch {
  batchId: string;
  name: string;
}

export interface AssignPlacementRequest {
  userId: string;
  jobId: string;
  batchId: string;
}

export interface AssignPlacementResponse {
  id: string;
  jobId: string;
  userId: string;
  applicationId: string;
  batchId: string;
  lmsUserId?: string;
  status: string;
  placedAt: string;
}

export const internshipsApi = {
  /**
   * Lấy danh sách thực tập sinh thuộc công ty của HR
   */
  getCompanyInterns(): Promise<ApiResponse<CompanyIntern[]>> {
    return api.get<CompanyIntern[]>("/companies/me/interns");
  },

  /**
   * Lấy danh sách đợt thực tập IOC hiện có từ lms-pm
   */
  getInternshipBatches(): Promise<ApiResponse<InternshipBatch[]>> {
    return api.get<InternshipBatch[]>("/staff/internship-batches");
  },

  /**
   * Lấy danh sách nhu cầu thực tập và ứng viên chờ ghép đợt (dành cho Cán bộ vận hành Staff)
   */
  getPlacementDemands(): Promise<ApiResponse<InternshipDemand[]>> {
    return api.get<InternshipDemand[]>("/staff/internship-demands");
  },

  /**
   * Ghép ứng viên trúng tuyển vào một đợt thực tập IOC cụ thể
   */
  assignPlacement(
    data: AssignPlacementRequest
  ): Promise<ApiResponse<AssignPlacementResponse>> {
    return api.post<AssignPlacementResponse>("/staff/internship-placements", data);
  },

  /**
   * Hủy ghép đợt thực tập
   */
  cancelPlacement(placementId: string): Promise<ApiResponse<AssignPlacementResponse>> {
    return api.post<AssignPlacementResponse>(`/staff/internship-placements/${placementId}/cancel`);
  },

  /**
   * Lịch sử phê duyệt / ghép đợt thực tập
   */
  getPlacementHistory(): Promise<ApiResponse<PlacementHistoryItem[]>> {
    return api.get<PlacementHistoryItem[]>("/staff/internship-placements/history");
  },
};
