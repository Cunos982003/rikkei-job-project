import { api } from "../client";
import type { ApiResponse } from "../types/api";

export interface PracticeQuestion {
  id: string;
  qOrder: number;
  question: string;
  type: "TECH" | "BEHAVIOR";
  answer?: string | null;
  score?: number | null;
  feedback?: string | null;
  suggestion?: string | null;
  startedAt?: string | null;
  deadlineAt?: string | null;
  timedOut?: boolean;
}

export interface InterviewPracticeItem {
  id: string;
  jobId: string;
  jobTitle: string;
  status: "IN_PROGRESS" | "DONE";
  overallScore?: number | null;
  summary?: string | null;
  createdAt: string;
  questions: PracticeQuestion[];
}

export interface CreatePracticePayload {
  jobId: string;
}

export interface SubmitAnswerPayload {
  answer: string;
  autoSubmitted?: boolean;
}

const AI_INTERVIEW_PRACTICE_BASE = `${import.meta.env.VITE_AI_CAREER_BASE_URL || "/ai-career"}/me/interview-practices`;

const PRACTICE_REQUEST_CONFIG = {
  baseURL: AI_INTERVIEW_PRACTICE_BASE,
  timeout: 45000,
  silentError: true,
} as const;

export const interviewPracticeApi = {
  getQuota: async (): Promise<ApiResponse<{ used: number; limit: number; remaining: number; resetAt: string }>> => {
    return api.get<{ used: number; limit: number; remaining: number; resetAt: string }>(
      "/quota",
      PRACTICE_REQUEST_CONFIG
    );
  },

  listPractices: async (): Promise<ApiResponse<InterviewPracticeItem[]>> => {
    return api.get<InterviewPracticeItem[]>("", PRACTICE_REQUEST_CONFIG);
  },

  getPractice: async (id: string): Promise<ApiResponse<InterviewPracticeItem>> => {
    return api.get<InterviewPracticeItem>(`/${id}`, PRACTICE_REQUEST_CONFIG);
  },

  createPractice: async (payload: CreatePracticePayload): Promise<ApiResponse<InterviewPracticeItem>> => {
    return api.post<InterviewPracticeItem>("", payload, PRACTICE_REQUEST_CONFIG);
  },

  startQuestion: async (practiceId: string, questionId: string): Promise<ApiResponse<PracticeQuestion>> => {
    return api.post<PracticeQuestion>(
      `/${practiceId}/questions/${questionId}/start`,
      undefined,
      PRACTICE_REQUEST_CONFIG
    );
  },

  submitAnswer: async (practiceId: string, questionId: string, payload: SubmitAnswerPayload): Promise<ApiResponse<PracticeQuestion>> => {
    return api.post<PracticeQuestion>(
      `/${practiceId}/questions/${questionId}/answer`,
      payload,
      PRACTICE_REQUEST_CONFIG
    );
  },

  finishPractice: async (practiceId: string): Promise<ApiResponse<InterviewPracticeItem>> => {
    return api.post<InterviewPracticeItem>(`/${practiceId}/finish`, undefined, PRACTICE_REQUEST_CONFIG);
  },

  deletePractice: async (practiceId: string): Promise<ApiResponse<void>> => {
    return api.delete<void>(`/${practiceId}`, PRACTICE_REQUEST_CONFIG);
  },
};
