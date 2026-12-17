import api from "../client";
import type { ApiResponse } from "../types/api";
import type { InternshipDemand, CompanyIntern, PlacementHistoryItem } from "../types/internship";

export interface InternshipBatch {
  recordId?: string | null;
  id?: string;
  batchId: string;
  batchCode?: string;
  name: string;
  startDate?: string | null;
  endDate?: string | null;
  durationWeeks?: number | null;
  status?: "OPEN" | "IN_PROGRESS" | "CLOSED" | string;
  description?: string | null;
  createdAt?: string | null;
}

export interface CreateInternshipBatchRequest {
  batchCode: string;
  name: string;
  startDate: string;
  endDate: string;
  status?: "OPEN" | "IN_PROGRESS" | "CLOSED";
  description?: string;
}

export interface UpdateInternshipBatchRequest {
  name: string;
  startDate: string;
  endDate: string;
  status?: "OPEN" | "IN_PROGRESS" | "CLOSED";
  description?: string;
}

export interface InternTaskItem {
  id: string;
  title: string;
  score: number | null;
  acceptedAt: string | null;
}

export interface WeeklyTaskCountItem {
  week: string;
  weekIndex: number;
  count: number;
}

export interface CompanyInternDetail {
  placementId: string;
  userId: string;
  jobId: string;
  internName: string;
  candidateEmail?: string | null;
  batchId: string;
  batchName: string;
  topicName?: string | null;
  mentorEmail?: string | null;
  acceptedTasksCount: number;
  averageScore?: number | null;
  finalScore?: number | null;
  status: string;
  mentorComment?: string | null;
  tasks: InternTaskItem[];
  weeklyTasks: WeeklyTaskCountItem[];
  placedAt: string;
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
   * Lấy chi tiết tiến độ thực tập sinh thuộc công ty của HR (TT-03)
   */
  getCompanyInternDetail(userId: string): Promise<ApiResponse<CompanyInternDetail>> {
    return api.get<CompanyInternDetail>(`/companies/me/interns/${userId}`);
  },

  /**
   * Lấy danh sách đợt thực tập IOC hiện có từ lms-pm
   */
  getInternshipBatches(): Promise<ApiResponse<InternshipBatch[]>> {
    return api.get<InternshipBatch[]>("/staff/internship-batches");
  },

  createInternshipBatch(data: CreateInternshipBatchRequest): Promise<ApiResponse<InternshipBatch>> {
    return api.post<InternshipBatch>("/staff/internship-batches", data);
  },

  updateInternshipBatch(id: string, data: UpdateInternshipBatchRequest): Promise<ApiResponse<InternshipBatch>> {
    return api.put<InternshipBatch>(`/staff/internship-batches/${id}`, data);
  },

  updateInternshipBatchStatus(id: string, status: "OPEN" | "IN_PROGRESS" | "CLOSED"): Promise<ApiResponse<InternshipBatch>> {
    return api.patch<InternshipBatch>(`/staff/internship-batches/${id}/status`, { status });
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
