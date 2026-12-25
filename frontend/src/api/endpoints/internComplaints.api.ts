import { api } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type ViolationType = "POLICY_VIOLATION" | "SERIOUS_VIOLATION" | "ETHICS_VIOLATION";

export type ComplaintStatus =
  | "PENDING_STAFF_REVIEW"
  | "REJECTED_BY_STAFF"
  | "ASSIGNED_TO_MENTOR"
  | "PENDING_STAFF_APPROVAL"
  | "REVISION_REQUIRED"
  | "EXECUTION_FAILED"
  | "EXECUTED"
  | "CANCELLED";

export type ProposedAction = "REMOVE_ONLY" | "REMOVE_AND_REPLACE" | "KEEP_INTERN";

export interface InternComplaintHistoryItem {
  id: string;
  roundNo: number;
  eventType: string;
  actorId?: string | null;
  actorRole: string;
  actorName?: string | null;
  fromStatus?: string | null;
  toStatus: string;
  proposedAction?: ProposedAction | null;
  replacementUserId?: string | null;
  replacementUserName?: string | null;
  reason?: string | null;
  suggestion?: string | null;
  createdAt: string;
}

export interface InternComplaintResponse {
  id: string;
  jobId: string;
  jobTitle: string;
  companyId: string;
  companyName: string;
  iocBatchId: string;
  iocBatchName?: string | null;
  hrUserId: string;
  hrName?: string | null;
  violatingUserId: string;
  violatingUserName?: string | null;
  violatingUserEmail?: string | null;
  mentorId: string;
  mentorName?: string | null;
  mentorEmail?: string | null;
  violationType: ViolationType;
  confirmedViolationType?: ViolationType | null;
  effectiveViolationType: ViolationType;
  title: string;
  description: string;
  evidenceNote?: string | null;
  status: ComplaintStatus;
  revisionRound: number;
  staffReviewerId?: string | null;
  staffReviewNote?: string | null;
  staffReviewedAt?: string | null;
  proposedAction?: ProposedAction | null;
  mentorResolutionNote?: string | null;
  replacementUserId?: string | null;
  replacementUserName?: string | null;
  replacementUserEmail?: string | null;
  mentorRespondedAt?: string | null;
  staffApproverId?: string | null;
  staffRejectionReason?: string | null;
  staffSuggestion?: string | null;
  staffApprovalNote?: string | null;
  executedAt?: string | null;
  executionError?: string | null;
  createdAt: string;
  updatedAt: string;
  histories: InternComplaintHistoryItem[];
}

export interface CreateInternComplaintRequest {
  jobId: string;
  violatingUserId: string;
  violationType: ViolationType;
  title: string;
  description: string;
  evidenceNote?: string;
}

export interface StaffStep1ReviewRequest {
  decision: "APPROVE_TO_MENTOR" | "REJECT";
  confirmedViolationType?: ViolationType;
  note?: string;
}

export interface MentorResolutionRequest {
  proposedAction: ProposedAction;
  resolutionNote: string;
  replacementUserId?: string;
}

export interface StaffStep2DecisionRequest {
  decision: "APPROVE_AND_EXECUTE" | "REJECT_FOR_REVISION";
  confirmedViolationType?: ViolationType;
  rejectionReason?: string;
  suggestion?: string;
  approvalNote?: string;
}

export const VIOLATION_META: Record<
  ViolationType,
  { label: string; badgeClass: string; consequence: string }
> = {
  POLICY_VIOLATION: {
    label: "Vi phạm nội quy",
    badgeClass: "bg-amber-50 text-amber-800 border-amber-200",
    consequence: "Gỡ khỏi JD hiện tại, ẩn dự án IOC; học viên vẫn giữ quyền tham gia JD/đợt nội bộ khác.",
  },
  SERIOUS_VIOLATION: {
    label: "Vi phạm nghiêm trọng",
    badgeClass: "bg-orange-50 text-orange-800 border-orange-200",
    consequence: "Gỡ khỏi JD hiện tại và đình chỉ quyền thực tập nội bộ trong đợt IOC hiện tại.",
  },
  ETHICS_VIOLATION: {
    label: "Vi phạm đạo đức nghề nghiệp",
    badgeClass: "bg-rose-50 text-rose-800 border-rose-200",
    consequence: "Gỡ khỏi JD hiện tại và thu hồi quyền tham gia thực tập nội bộ trên toàn hệ thống.",
  },
};

export const COMPLAINT_STATUS_META: Record<
  ComplaintStatus,
  { label: string; badgeClass: string }
> = {
  PENDING_STAFF_REVIEW: {
    label: "Chờ Staff duyệt đơn",
    badgeClass: "bg-amber-50 text-amber-800 border-amber-200",
  },
  REJECTED_BY_STAFF: {
    label: "Staff đã từ chối",
    badgeClass: "bg-slate-100 text-slate-600 border-slate-200",
  },
  ASSIGNED_TO_MENTOR: {
    label: "Chờ Mentor xử lý",
    badgeClass: "bg-blue-50 text-blue-700 border-blue-200",
  },
  PENDING_STAFF_APPROVAL: {
    label: "Chờ Staff duyệt phương án",
    badgeClass: "bg-indigo-50 text-indigo-700 border-indigo-200",
  },
  REVISION_REQUIRED: {
    label: "Yêu cầu Mentor sửa phương án",
    badgeClass: "bg-orange-50 text-orange-800 border-orange-200",
  },
  EXECUTION_FAILED: {
    label: "Lỗi thực thi (Cần thử lại)",
    badgeClass: "bg-rose-50 text-rose-700 border-rose-200",
  },
  EXECUTED: {
    label: "Đã phê duyệt & Thực thi",
    badgeClass: "bg-emerald-50 text-emerald-700 border-emerald-200",
  },
  CANCELLED: {
    label: "Đã hủy",
    badgeClass: "bg-slate-100 text-slate-500 border-slate-200",
  },
};

export const PROPOSED_ACTION_META: Record<ProposedAction, { label: string; description: string }> = {
  REMOVE_ONLY: {
    label: "Loại bỏ học viên vi phạm",
    description: "Gỡ học viên vi phạm khỏi JD và đợt thực tập này, không bổ sung người thay thế.",
  },
  REMOVE_AND_REPLACE: {
    label: "Loại bỏ & Thêm học viên thay thế",
    description: "Gỡ học viên vi phạm và đồng thời ghi danh 1 học viên mới đủ điều kiện thay thế.",
  },
  KEEP_INTERN: {
    label: "Giữ lại học viên & Giải trình",
    description: "Không loại bỏ học viên; gửi báo cáo giải trình, nhắc nhở/kỷ luật nội bộ lên Staff duyệt.",
  },
};

export function calcInclusiveWeeks(startDate?: string | null, endDate?: string | null): number | null {
  if (!startDate || !endDate) return null;
  const start = new Date(`${startDate.slice(0, 10)}T00:00:00Z`);
  const end = new Date(`${endDate.slice(0, 10)}T00:00:00Z`);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime()) || end < start) return null;
  const inclusiveDays = Math.floor((end.getTime() - start.getTime()) / (24 * 60 * 60 * 1000)) + 1;
  return Math.max(1, Math.ceil(inclusiveDays / 7));
}

export const internComplaintsApi = {
  createHrComplaint(body: CreateInternComplaintRequest): Promise<ApiResponse<InternComplaintResponse>> {
    return api.post<InternComplaintResponse>("/hr/intern-complaints", body);
  },

  listHrComplaints(params?: {
    status?: string;
    jobId?: string;
    page?: number;
    size?: number;
  }): Promise<ApiResponse<PaginatedData<InternComplaintResponse>>> {
    return api.get<PaginatedData<InternComplaintResponse>>("/hr/intern-complaints", {
      params: {
        status: params?.status && params.status !== "ALL" ? params.status : undefined,
        jobId: params?.jobId || undefined,
        page: params?.page,
        size: params?.size,
      },
    });
  },

  listStaffComplaints(params?: {
    status?: string;
    companyId?: string;
    jobId?: string;
    page?: number;
    size?: number;
  }): Promise<ApiResponse<PaginatedData<InternComplaintResponse>>> {
    return api.get<PaginatedData<InternComplaintResponse>>("/staff/intern-complaints", {
      params: {
        status: params?.status && params.status !== "ALL" ? params.status : undefined,
        companyId: params?.companyId || undefined,
        jobId: params?.jobId || undefined,
        page: params?.page,
        size: params?.size,
      },
    });
  },

  staffReviewStep1(id: string, body: StaffStep1ReviewRequest): Promise<ApiResponse<InternComplaintResponse>> {
    return api.post<InternComplaintResponse>(`/staff/intern-complaints/${id}/review`, body);
  },

  staffResolutionDecision(id: string, body: StaffStep2DecisionRequest): Promise<ApiResponse<InternComplaintResponse>> {
    return api.post<InternComplaintResponse>(`/staff/intern-complaints/${id}/resolution-decision`, body);
  },

  retryExecution(id: string): Promise<ApiResponse<InternComplaintResponse>> {
    return api.post<InternComplaintResponse>(`/staff/intern-complaints/${id}/retry-execution`);
  },

  listMentorComplaints(
    status?: string,
    page?: number,
    size?: number
  ): Promise<ApiResponse<PaginatedData<InternComplaintResponse>>> {
    return api.get<PaginatedData<InternComplaintResponse>>("/mentor/intern-complaints", {
      params: {
        status: status && status !== "ALL" ? status : undefined,
        page,
        size,
      },
    });
  },

  mentorProposeResolution(id: string, body: MentorResolutionRequest): Promise<ApiResponse<InternComplaintResponse>> {
    return api.post<InternComplaintResponse>(`/mentor/intern-complaints/${id}/propose-resolution`, body);
  },

  cancelComplaint(id: string, reason?: string): Promise<ApiResponse<InternComplaintResponse>> {
    return api.post<InternComplaintResponse>(`/intern-complaints/${id}/cancel`, { reason });
  },

  getDetail(id: string): Promise<ApiResponse<InternComplaintResponse>> {
    return api.get<InternComplaintResponse>(`/intern-complaints/${id}`);
  },

  listActiveRestrictions(): Promise<ApiResponse<DisciplinaryRestrictionItem[]>> {
    return api.get<DisciplinaryRestrictionItem[]>("/staff/intern-restrictions");
  },

  liftRestriction(id: string): Promise<ApiResponse<DisciplinaryRestrictionItem>> {
    return api.post<DisciplinaryRestrictionItem>(`/staff/intern-restrictions/${id}/lift`);
  },
};

export interface DisciplinaryRestrictionItem {
  id: string;
  userId: string;
  sourceComplaintId?: string | null;
  restrictionType: "GLOBAL_INTERNAL_REVOKED" | "BATCH_SUSPENDED" | string;
  scopeBatchId?: string | null;
  reason?: string | null;
  active: boolean;
  createdAt?: string | null;
  liftedAt?: string | null;
}
