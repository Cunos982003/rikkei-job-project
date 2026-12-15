import { api } from "../client";

export interface EmailTemplate {
  code: string;
  subject: string;
  body: string;
  variables: string[];
  defaultSubject: string;
  defaultBody: string;
  updatedBy: string | null;
  updatedAt: string | null;
  isCustomized: boolean;
}

export interface UpdateEmailTemplateRequest {
  subject: string;
  body: string;
}

export interface PreviewEmailTemplateRequest {
  variables: Record<string, string>;
}

export interface PreviewEmailTemplateResponse {
  subject: string;
  body: string;
  error: string | null;
}

export const adminEmailTemplatesApi = {
  getAllTemplates: async (): Promise<EmailTemplate[]> => {
    const res = await api.get<EmailTemplate[]>("/admin/email-templates");
    return res.data;
  },

  getTemplate: async (code: string): Promise<EmailTemplate> => {
    const res = await api.get<EmailTemplate>(`/admin/email-templates/${code}`);
    return res.data;
  },

  updateTemplate: async (code: string, request: UpdateEmailTemplateRequest): Promise<EmailTemplate> => {
    const res = await api.put<EmailTemplate>(`/admin/email-templates/${code}`, request);
    return res.data;
  },

  previewTemplate: async (code: string, request: PreviewEmailTemplateRequest): Promise<PreviewEmailTemplateResponse> => {
    const res = await api.post<PreviewEmailTemplateResponse>(`/admin/email-templates/${code}/preview`, request);
    return res.data;
  },

  resetTemplate: async (code: string): Promise<EmailTemplate> => {
    const res = await api.post<EmailTemplate>(`/admin/email-templates/${code}/reset`);
    return res.data;
  },
};