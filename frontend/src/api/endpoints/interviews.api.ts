import { api } from "../client";
import type { ApiResponse } from "../types/api";
import type { InterviewRoundResult, RecruitmentStatus } from "./recruitment.api";

export type InterviewSlotStatus = "OPEN" | "PICKED" | "CANCELLED" | "EXPIRED";
export type InterviewScheduleStatus = "SCHEDULED" | "DONE" | "CANCELLED";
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

export const interviewsApi = {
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
};
