import { api } from "../client";

export interface SystemAnnouncement {
  id: string;
  title: string;
  content: string;
  targetRoles: string;
  createdBy: string;
  createdAt: string;
  recipientCount: number;
  status: "DRAFT" | "SENDING" | "SENT" | "FAILED";
  sentAt?: string;
  completedAt?: string;
  errorMessage?: string;
}

export interface CreateSystemAnnouncementRequest {
  title: string;
  content: string;
  targetRoles?: string;
}

export interface PreviewRecipientsResponse {
  totalRecipients: number;
  byRole: Record<string, number>;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  empty: boolean;
}

export const adminAnnouncementsApi = {
  createAnnouncement: async (request: CreateSystemAnnouncementRequest): Promise<SystemAnnouncement> => {
    const res = await api.post<SystemAnnouncement>("/admin/announcements", request);
    return res.data;
  },

  getAllAnnouncements: async (page = 0, size = 20): Promise<PageResponse<SystemAnnouncement>> => {
    const res = await api.get<PageResponse<SystemAnnouncement>>("/admin/announcements", {
      params: { page, size },
    });
    return res.data;
  },

  getMyAnnouncements: async (page = 0, size = 20): Promise<PageResponse<SystemAnnouncement>> => {
    const res = await api.get<PageResponse<SystemAnnouncement>>("/admin/announcements/my", {
      params: { page, size },
    });
    return res.data;
  },

  getAnnouncementById: async (id: string): Promise<SystemAnnouncement> => {
    const res = await api.get<SystemAnnouncement>(`/admin/announcements/${id}`);
    return res.data;
  },

  previewRecipientsByRoles: async (roles = ""): Promise<PreviewRecipientsResponse> => {
    const res = await api.get<PreviewRecipientsResponse>("/admin/announcements/preview-recipients", {
      params: { roles },
    });
    return res.data;
  },

  previewRecipients: async (id: string): Promise<PreviewRecipientsResponse> => {
    const res = await api.get<PreviewRecipientsResponse>(`/admin/announcements/${id}/preview-recipients`);
    return res.data;
  },

  sendAnnouncement: async (id: string): Promise<SystemAnnouncement> => {
    const res = await api.post<SystemAnnouncement>(`/admin/announcements/${id}/send`);
    return res.data;
  },
};