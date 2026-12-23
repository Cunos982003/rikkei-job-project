import { api } from "../client";
import type { PaginatedData } from "../types/api";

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

export type AnnouncementPageRaw =
  | PaginatedData<SystemAnnouncement>
  | {
      content?: SystemAnnouncement[];
      items?: SystemAnnouncement[];
      page?: number;
      size?: number;
      totalElements?: number;
      totalPages?: number;
      first?: boolean;
      last?: boolean;
    };

function normalizeAnnouncementsPage(
  raw: AnnouncementPageRaw | undefined,
  fallbackPage: number,
  fallbackSize: number
): PaginatedData<SystemAnnouncement> {
  if (!raw) {
    return {
      items: [],
      pagination: {
        page: fallbackPage,
        size: fallbackSize,
        totalElements: 0,
        totalPages: 0,
        isFirst: true,
        isLast: true,
        hasNext: false,
        hasPrevious: false,
      },
    };
  }
  if ("pagination" in raw && raw.pagination) {
    return {
      items: raw.items ?? [],
      pagination: raw.pagination,
    };
  }
  const legacy = raw as Exclude<AnnouncementPageRaw, PaginatedData<SystemAnnouncement>>;
  const items = legacy.items ?? legacy.content ?? [];
  const totalElements = legacy.totalElements ?? items.length;
  const totalPages = legacy.totalPages ?? (totalElements > 0 ? 1 : 0);
  const page = legacy.page ?? fallbackPage;
  const size = legacy.size ?? fallbackSize;
  return {
    items,
    pagination: {
      page,
      size,
      totalElements,
      totalPages,
      isFirst: legacy.first ?? page <= 0,
      isLast: legacy.last ?? page >= Math.max(totalPages - 1, 0),
      hasNext: page < totalPages - 1,
      hasPrevious: page > 0,
    },
  };
}

export const adminAnnouncementsApi = {
  createAnnouncement: async (request: CreateSystemAnnouncementRequest): Promise<SystemAnnouncement> => {
    const res = await api.post<SystemAnnouncement>("/admin/announcements", request);
    return res.data;
  },

  getAllAnnouncements: async (page = 0, size = 20): Promise<PaginatedData<SystemAnnouncement>> => {
    const res = await api.get<AnnouncementPageRaw>("/admin/announcements", {
      params: { page, size },
    });
    return normalizeAnnouncementsPage(res.data, page, size);
  },

  getMyAnnouncements: async (page = 0, size = 20): Promise<PaginatedData<SystemAnnouncement>> => {
    const res = await api.get<AnnouncementPageRaw>("/admin/announcements/my", {
      params: { page, size },
    });
    return normalizeAnnouncementsPage(res.data, page, size);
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

  retryAnnouncement: async (id: string): Promise<SystemAnnouncement> => {
    const res = await api.post<SystemAnnouncement>(`/admin/announcements/${id}/retry`);
    return res.data;
  },
};