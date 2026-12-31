import { api, fetchWithAuthRetry, handleUnauthorizedSession } from "../client";
import type { ApiResponse } from "../types/api";
import type {
  InterviewRoundResult,
  InterviewRoundSummary,
  RecruitmentStatus,
} from "./recruitment.api";

export type InterviewSlotStatus = "OPEN" | "PICKED" | "CANCELLED" | "EXPIRED";
export type InterviewScheduleStatus = "SCHEDULED" | "DONE" | "CANCELLED";
export type InterviewRecordingStatus = "NONE" | "RECORDING" | "PROCESSING" | "READY" | "FAILED";
export type InterviewInvitationStatus =
  | "PENDING_CANDIDATE"
  | "EXPIRED"
  | "SCHEDULED"
  | "DONE"
  | "CANCELLED";

export interface InterviewSlotInput {
  startAt: string;
  endAt: string;
}

export interface InterviewSlotItem {
  id: string;
  roundId: string;
  startAt: string;
  endAt: string;
  status: InterviewSlotStatus;
}

export interface InterviewScheduleItem {
  id: string;
  roundId: string;
  slotId: string;
  startAt: string;
  endAt: string;
  meetUrl: string;
  reminded24hAt: string | null;
  reminded1hAt: string | null;
  status: InterviewScheduleStatus;
}

export interface CandidateInterviewItem {
  roundId: string;
  recruitmentId: string;
  jobId: string;
  companyId: string | null;
  roundNo: number;
  roundName: string;
  interviewerEmail: string | null;
  result: InterviewRoundResult;
  score: number | null;
  note: string | null;
  applicationStatus?: RecruitmentStatus;
  slotsResponseDeadline: string | null;
  interviewExpiredCount: number;
  slots: InterviewSlotItem[];
  schedule: InterviewScheduleItem | null;
  jobStatus?: string | null;
}

export interface CompanyInterviewItem {
  scheduleId: string;
  roundId: string;
  recruitmentId: string;
  jobId: string;
  candidateId: string;
  candidateEmail: string | null;
  roundNo: number;
  roundName: string;
  interviewerEmail: string | null;
  startAt: string;
  endAt: string;
  meetUrl: string;
  status: InterviewScheduleStatus;
  reminded24hAt: string | null;
  reminded1hAt: string | null;
  roundResult?: InterviewRoundResult;
  roundScore?: number | null;
  roundNote?: string | null;
  roundScoreEditCount?: number;
  maxRoundScoreEdits?: number;
  roundScoreLocked?: boolean;
  recruitmentStatus?: string | null;
  recordingStatus?: InterviewRecordingStatus;
  recordingDurationSeconds?: number | null;
  recordingSizeBytes?: number | null;
  recordedAt?: string | null;
  jobStatus?: string | null;
}

export interface InterviewRecordingResult {
  scheduleId: string;
  recordingStatus: InterviewRecordingStatus;
  recordingDurationSeconds: number | null;
  recordingSizeBytes: number | null;
  recordedAt: string | null;
  uploadedSegmentsCount: number | null;
}

export interface InterviewRecordingVersion {
  id: string;
  scheduleId: string;
  versionNo: number;
  durationSeconds: number | null;
  sizeBytes: number | null;
  recordedAt: string | null;
}

export interface CompanyInterviewInvitationItem {
  roundId: string;
  recruitmentId: string;
  jobId: string;
  candidateId: string;
  candidateEmail: string | null;
  applicationStatus: RecruitmentStatus;
  roundNo: number;
  roundName: string;
  interviewerEmail: string | null;
  invitationStatus: InterviewInvitationStatus;
  sentAt: string | null;
  slotsResponseDeadline: string | null;
  interviewExpiredCount: number;
  totalSlotsCount: number;
  openSlotsCount: number;
  slots: InterviewSlotItem[];
  schedule: InterviewScheduleItem | null;
  jobStatus?: string | null;
}

export interface RescheduleResponse {
  roundId: string;
  cancelledSchedulesCount: number;
  cancelledSlotsCount: number;
  slots: InterviewSlotItem[];
}

export interface IceServerConfig {
  urls: string[];
  username?: string | null;
  credential?: string | null;
}

export interface InterviewRoomAccess {
  scheduleId: string;
  roundId: string;
  recruitmentId: string;
  roundNo: number;
  roundName: string;
  candidateEmail: string | null;
  interviewerEmail: string | null;
  startAt: string;
  endAt: string;
  status: InterviewScheduleStatus;
  roleInRoom: "HOST" | "PARTICIPANT";
  displayName: string;
  meetUrl: string;
  wsPath: string;
  roomToken: string;
  iceServers: IceServerConfig[];
}

export interface QuickSchedulePayload {
  applicationId: string;
  roundId?: string;
  roundName?: string;
  interviewerEmail?: string;
  slots: InterviewSlotInput[];
  responseDeadline?: string;
}

export interface QuickScheduleResult {
  applicationId: string;
  applicationStatus: RecruitmentStatus;
  round: InterviewRoundSummary;
  slots: InterviewSlotItem[];
}

export const interviewsApi = {
  quickSchedule: (
    payload: QuickSchedulePayload
  ): Promise<ApiResponse<QuickScheduleResult>> => {
    return api.post<QuickScheduleResult>("/interviews/quick-schedule", payload);
  },

  proposeSlots: (
    roundId: string,
    slots: InterviewSlotInput[],
    responseDeadline?: string
  ): Promise<ApiResponse<InterviewSlotItem[]>> => {
    return api.post<InterviewSlotItem[]>(`/rounds/${roundId}/slots`, slots, {
      params: responseDeadline ? { responseDeadline } : undefined,
    });
  },

  listRoundSlots: (roundId: string): Promise<ApiResponse<InterviewSlotItem[]>> => {
    return api.get<InterviewSlotItem[]>(`/rounds/${roundId}/slots`);
  },

  reschedule: (
    roundId: string,
    slots: InterviewSlotInput[],
    responseDeadline?: string
  ): Promise<ApiResponse<RescheduleResponse>> => {
    return api.post<RescheduleResponse>(`/rounds/${roundId}/reschedule`, slots, {
      params: responseDeadline ? { responseDeadline } : undefined,
    });
  },

  listMyInterviews: (): Promise<ApiResponse<CandidateInterviewItem[]>> => {
    return api.get<CandidateInterviewItem[]>("/me/interviews");
  },

  pickSlot: (
    roundId: string,
    slotId: string
  ): Promise<ApiResponse<InterviewScheduleItem>> => {
    return api.post<InterviewScheduleItem>(`/me/interviews/${roundId}/pick`, { slotId });
  },

  listCompanyInterviews: (
    from: string,
    to: string
  ): Promise<ApiResponse<CompanyInterviewItem[]>> => {
    return api.get<CompanyInterviewItem[]>("/companies/me/interviews", {
      params: { from, to },
    });
  },

  listCompanyInvitations: (params?: {
    status?: InterviewInvitationStatus;
    q?: string;
  }): Promise<ApiResponse<CompanyInterviewInvitationItem[]>> => {
    return api.get<CompanyInterviewInvitationItem[]>("/companies/me/interview-invitations", {
      params,
    });
  },

  getRoomAccess: (scheduleId: string): Promise<ApiResponse<InterviewRoomAccess>> => {
    return api.get<InterviewRoomAccess>(`/interviews/${scheduleId}/room-access`);
  },

  completeInterview: (scheduleId: string): Promise<ApiResponse<InterviewScheduleItem>> => {
    return api.post<InterviewScheduleItem>(`/interviews/${scheduleId}/complete`);
  },

  listCompanyInterviewHistory: (params?: {
    result?: InterviewRoundResult;
    q?: string;
  }): Promise<ApiResponse<CompanyInterviewItem[]>> => {
    return api.get<CompanyInterviewItem[]>("/companies/me/interview-history", {
      params,
    });
  },

  getRecordingStatus: (
    scheduleId: string
  ): Promise<ApiResponse<InterviewRecordingResult>> => {
    return api.get<InterviewRecordingResult>(
      `/interviews/${scheduleId}/recordings/status`
    );
  },

  listRecordings: (
    scheduleId: string
  ): Promise<ApiResponse<InterviewRecordingVersion[]>> => {
    return api.get<InterviewRecordingVersion[]>(
      `/interviews/${scheduleId}/recordings`
    );
  },

  getRecordingStreamToken: (
    scheduleId: string
  ): Promise<ApiResponse<{ streamToken: string; expiresInSeconds: number }>> => {
    return api.get<{ streamToken: string; expiresInSeconds: number }>(
      `/interviews/${scheduleId}/recordings/stream-token`
    );
  },

  buildRecordingStreamUrl: (
    scheduleId: string,
    streamToken: string,
    options?: { download?: boolean; recordingId?: string }
  ): string => {
    const baseUrl = import.meta.env.VITE_API_BASE_URL || "/api/v1";
    const params = new URLSearchParams({ streamToken });
    if (options?.download) params.set("download", "true");
    if (options?.recordingId) params.set("recordingId", options.recordingId);
    return `${baseUrl}/interviews/${scheduleId}/recording?${params.toString()}`;
  },

  uploadRecordingSegment: (
    scheduleId: string,
    segmentIndex: number,
    blob: Blob
  ): Promise<ApiResponse<InterviewRecordingResult>> => {
    const formData = new FormData();
    formData.append("segmentIndex", String(segmentIndex));
    formData.append("file", blob, `segment-${segmentIndex}.webm`);
    return api.post<InterviewRecordingResult>(
      `/interviews/${scheduleId}/recordings/segments`,
      formData,
      {
        headers: { "Content-Type": "multipart/form-data" },
        timeout: 120000,
      }
    );
  },

  finalizeRecording: (
    scheduleId: string,
    durationSeconds?: number
  ): Promise<ApiResponse<InterviewRecordingResult>> => {
    return api.post<InterviewRecordingResult>(
      `/interviews/${scheduleId}/recordings/finalize`,
      null,
      {
        params:
          durationSeconds !== undefined ? { durationSeconds } : undefined,
        timeout: 180000,
      }
    );
  },

  fetchRecordingBlob: async (
    scheduleId: string,
    download = false,
    recordingId?: string
  ): Promise<{ blob: Blob; filename: string }> => {
    const baseUrl = import.meta.env.VITE_API_BASE_URL || "/api/v1";
    const params = new URLSearchParams();
    if (download) params.set("download", "true");
    if (recordingId) params.set("recordingId", recordingId);
    const qs = params.toString();
    const url = `${baseUrl}/interviews/${scheduleId}/recording${qs ? `?${qs}` : ""}`;
    const response = await fetchWithAuthRetry(url);
    if (response.status === 401) {
      handleUnauthorizedSession();
      throw new Error("Phiên đăng nhập đã hết hạn hoặc bạn chưa được xác thực");
    }
    if (!response.ok) {
      throw new Error("Không thể tải video buổi phỏng vấn");
    }
    const contentType = response.headers.get("Content-Type") || "video/mp4";
    const ext = contentType.includes("webm") ? "webm" : "mp4";
    const blob = await response.blob();
    return { blob, filename: `rikkei-meet-${scheduleId}.${ext}` };
  },

  confirmAttendance: (
    token: string,
    action: "CONFIRM" | "DECLINE"
  ): Promise<
    ApiResponse<{
      scheduleId: string;
      confirmationStatus: "NOT_REQUIRED" | "PENDING" | "CONFIRMED" | "DECLINED" | "EXPIRED";
      roundName: string;
      jobTitle: string;
      startAt: string;
      endAt: string;
      meetUrl?: string | null;
      message: string;
    }>
  > => {
    return api.post("/interviews/confirmation", { token, action });
  },
};
