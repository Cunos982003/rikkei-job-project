import axios from "axios";
import { getAccessToken, getCurrentUserId, handleUnauthorizedSession } from "../client";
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

const AI_CAREER_BASE = import.meta.env.VITE_AI_CAREER_BASE_URL || "/ai-career";

const interviewAxios = axios.create({
  baseURL: `${AI_CAREER_BASE}/me/interview-practices`,
  timeout: 45000,
  headers: {
    "Content-Type": "application/json",
  },
});

interviewAxios.interceptors.request.use((config) => {
  const token = getAccessToken();
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  const userId = getCurrentUserId();
  if (userId) {
    config.headers["X-User-Id"] = userId;
  }
  return config;
});

interviewAxios.interceptors.response.use(
  (response) => response.data,
  (error) => {
    if (error?.response?.status === 401) {
      handleUnauthorizedSession();
    }
    return Promise.reject(error);
  }
);

export const interviewPracticeApi = {
  getQuota: async (): Promise<ApiResponse<{ used: number; limit: number; remaining: number; resetAt: string }>> => {
    return interviewAxios.get("/quota");
  },

  listPractices: async (): Promise<ApiResponse<InterviewPracticeItem[]>> => {
    return interviewAxios.get("");
  },

  getPractice: async (id: string): Promise<ApiResponse<InterviewPracticeItem>> => {
    return interviewAxios.get(`/${id}`);
  },

  createPractice: async (payload: CreatePracticePayload): Promise<ApiResponse<InterviewPracticeItem>> => {
    return interviewAxios.post("", payload);
  },

  startQuestion: async (practiceId: string, questionId: string): Promise<ApiResponse<PracticeQuestion>> => {
    return interviewAxios.post(`/${practiceId}/questions/${questionId}/start`);
  },

  submitAnswer: async (practiceId: string, questionId: string, payload: SubmitAnswerPayload): Promise<ApiResponse<PracticeQuestion>> => {
    return interviewAxios.post(`/${practiceId}/questions/${questionId}/answer`, payload);
  },

  finishPractice: async (practiceId: string): Promise<ApiResponse<InterviewPracticeItem>> => {
    return interviewAxios.post(`/${practiceId}/finish`);
  },

  deletePractice: async (practiceId: string): Promise<ApiResponse<void>> => {
    return interviewAxios.delete(`/${practiceId}`);
  },
};
