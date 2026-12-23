import { api } from "../client";
import type { ApiResponse, PaginatedData } from "../types/api";

export type NotificationType =
  | "APPLICATION_SUBMITTED"
  | "APPLICATION_STATUS_CHANGED"
  | "INTERVIEW_INVITATION"
  | "INTERVIEW_SCHEDULED"
  | "INTERVIEW_REMINDER"
  | "OFFER_RECEIVED"
  | "OFFER_STATUS_CHANGED"
  | "PROFILE_SUBMITTED"
  | "PROFILE_REVIEWED"
  | "LMS_SYNC"
  | "JOB_SUBMITTED"
  | "JOB_REVIEWED"
  | "JOB_INVITATION"
  | "INTERNAL_PROPOSAL"
  | "INTERN_COMPLAINT"
  | "EVIDENCE_REPORT"
  | "VIOLATION_REPORT"
  | "BADGE_UPDATED"
  | "INTERNSHIP_PLACEMENT"
  | "ACCOUNT_SECURITY"
  | "LEARNING_MILESTONE"
  | "AI_ALERT"
  | "CONTACT_REQUEST_SUBMITTED"
  | "CONTACT_REQUEST_RESOLVED"
  | "MENTOR_EVALUATION_SUBMITTED"
  | "SYSTEM_ANNOUNCEMENT"
  | string;

export interface NotificationItem {
  id: string;
  userId: string;
  recipientRole?: string;
  type: NotificationType;
  title: string;
  body: string;
  actionUrl?: string;
  metadata?: string;
  readAt?: string | null;
  isRead: boolean;
  createdAt: string;
}

export interface UnreadCountResponse {
  unreadCount: number;
}

export interface MarkAllReadResponse {
  updatedCount: number;
}

export interface MarkReadByContextResponse {
  updatedCount: number;
  unreadCount: number;
}

export interface NotificationQueryParams {
  unreadOnly?: boolean;
  page?: number;
  size?: number;
}

export const notificationApi = {
  /**
   * Lấy danh sách thông báo in-app của người dùng hiện tại
   */
  getMyNotifications(params?: NotificationQueryParams): Promise<ApiResponse<PaginatedData<NotificationItem>>> {
    return api.get<PaginatedData<NotificationItem>>("/notifications/me", {
      params,
      silentError: true,
    });
  },

  /**
   * Lấy số lượng thông báo chưa đọc cho biểu tượng cái chuông (Header/Navbar)
   */
  getUnreadCount(): Promise<ApiResponse<UnreadCountResponse>> {
    return api.get<UnreadCountResponse>("/notifications/unread-count", {
      silentError: true,
    });
  },

  pingPresence(): Promise<ApiResponse<{ online: boolean }>> {
    return api.post<{ online: boolean }>("/notifications/presence/ping", undefined, {
      silentError: true,
      skipAuthRefresh: true,
    });
  },

  markOffline(explicitToken?: string | null): Promise<ApiResponse<{ online: boolean }>> {
    return api.post<{ online: boolean }>("/notifications/presence/offline", undefined, {
      silentError: true,
      skipAuthRefresh: true,
      headers: explicitToken ? { Authorization: `Bearer ${explicitToken}` } : undefined,
    });
  },

  /**
   * Đánh dấu 1 thông báo cụ thể là đã đọc
   */
  markAsRead(id: string): Promise<ApiResponse<NotificationItem>> {
    return api.put<NotificationItem>(`/notifications/${id}/read`);
  },

  /**
   * Đánh dấu tất cả thông báo hiện có là đã đọc
   */
  markAllAsRead(): Promise<ApiResponse<MarkAllReadResponse>> {
    return api.put<MarkAllReadResponse>("/notifications/read-all");
  },

  /**
   * Tự động đánh dấu đã đọc các thông báo chưa đọc tương ứng với đường dẫn/mục người dùng vừa truy cập
   */
  markAsReadByContext(path: string, search?: string): Promise<ApiResponse<MarkReadByContextResponse>> {
    return api.put<MarkReadByContextResponse>(
      "/notifications/read-by-context",
      { path, search: search || "" },
      { silentError: true }
    );
  },

  /**
   * Xóa một thông báo khỏi danh sách
   */
  deleteNotification(id: string): Promise<ApiResponse<void>> {
    return api.delete<void>(`/notifications/${id}`);
  },
};
