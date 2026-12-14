import { api } from "../client";

export type AIDraftSection = "SUMMARY" | "PROJECT";
export type AIDraftStatus = "DRAFT" | "ACCEPTED" | "DISCARDED";

export interface AIDraftRequest {
  section: AIDraftSection;
  projectId?: string | null;
  jobId?: string | null;
}

export interface AIDraftResponse {
  id: string;
  cvId: string;
  section: AIDraftSection;
  projectId?: string | null;
  targetJobId?: string | null;
  output: string;
  warnings: string[];
  status: AIDraftStatus;
  createdAt: string;
}

const AI_CAREER_BASE = import.meta.env.VITE_AI_CAREER_BASE_URL || "/ai-career";

export async function createAIDraft(cvId: string, payload: AIDraftRequest): Promise<AIDraftResponse> {
  const res = await api.post<AIDraftResponse>(`/cvs/${cvId}/ai-write`, payload, {
    baseURL: AI_CAREER_BASE,
    timeout: 30000,
    silentError: true,
  });
  return res.data;
}

export async function acceptAIDraft(draftId: string): Promise<AIDraftResponse> {
  const res = await api.post<AIDraftResponse>(
    `/ai-drafts/${draftId}/accept`,
    {},
    {
      baseURL: AI_CAREER_BASE,
      timeout: 15000,
      silentError: true,
    }
  );
  return res.data;
}

export async function discardAIDraft(draftId: string): Promise<AIDraftResponse> {
  const res = await api.post<AIDraftResponse>(
    `/ai-drafts/${draftId}/discard`,
    {},
    {
      baseURL: AI_CAREER_BASE,
      timeout: 15000,
      silentError: true,
    }
  );
  return res.data;
}

export async function getAIDraftHistory(cvId: string): Promise<AIDraftResponse[]> {
  const res = await api.get<AIDraftResponse[]>(`/cvs/${cvId}/ai-drafts`, {
    baseURL: AI_CAREER_BASE,
    timeout: 15000,
    silentError: true,
  });
  return Array.isArray(res.data) ? res.data : [];
}
