import { useEffect, useRef } from "react";
import { useLocation } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  notificationApi,
  type UnreadCountResponse,
} from "../api/endpoints/notification.api";
import type { ApiResponse } from "../api/types/api";
import { notificationKeys } from "../api/queryKeys";
import { useAuthStore } from "../store/useAuthStore";

const IGNORED_EXACT_PATHS = new Set([
  "/",
  "/login",
  "/reset-password",
  "/unauthorized",
  "/notifications",
  "/profile",
]);

function isTrackableNotificationRoute(pathname: string): boolean {
  const normalized = pathname.trim().toLowerCase().replace(/\/+$/, "") || "/";
  if (IGNORED_EXACT_PATHS.has(normalized)) {
    return false;
  }
  return !normalized.startsWith("/notifications/");
}

/**
 * Tự động đánh dấu đã đọc các thông báo chưa đọc trỏ tới trang/mục hiện tại
 * khi người dùng truy cập trực tiếp (không cần bấm vào thông báo trong dropdown).
 */
export function useAutoReadNotificationsByRoute() {
  const { pathname, search } = useLocation();
  const queryClient = useQueryClient();
  const { isAuthenticated, user } = useAuthStore();
  const canTrack = isAuthenticated && !user?.mustChangePassword;

  // Tận dụng chung cache notificationKeys.unreadCount() với NotificationBell (không phát sinh polling thừa)
  const { data: unreadRes } = useQuery({
    queryKey: notificationKeys.unreadCount(),
    queryFn: () =>
      notificationApi.getUnreadCount().catch(() => ({
        success: true,
        statusCode: 200,
        message: "",
        data: { unreadCount: 0 },
        timestamp: "",
      })),
    staleTime: 5 * 1000,
    enabled: canTrack,
    retry: false,
  });

  const unreadCount = unreadRes?.data?.unreadCount;
  const lastSyncedKeyRef = useRef<string | null>(null);
  const lastUserIdRef = useRef<string | null>(null);

  useEffect(() => {
    const currentUserId = user?.id ?? null;
    if (lastUserIdRef.current !== currentUserId) {
      lastUserIdRef.current = currentUserId;
      lastSyncedKeyRef.current = null;
    }
  }, [user?.id]);

  useEffect(() => {
    if (!canTrack || !isTrackableNotificationRoute(pathname)) {
      return;
    }
    if (typeof unreadCount !== "number") {
      return;
    }

    const routeKey = `${pathname}${search}`;
    if (lastSyncedKeyRef.current === routeKey) {
      return;
    }

    // Ghi nhận đã đồng bộ route hiện tại để không gọi lặp hoặc nuốt mất thông báo mới vừa tới qua SSE khi đang đứng yên
    lastSyncedKeyRef.current = routeKey;

    if (unreadCount <= 0) {
      return;
    }

    let cancelled = false;
    void notificationApi
      .markAsReadByContext(pathname, search)
      .then((res) => {
        if (cancelled) {
          if (lastSyncedKeyRef.current === routeKey) {
            lastSyncedKeyRef.current = null;
          }
          return;
        }
        const updatedCount = res?.data?.updatedCount ?? 0;
        if (updatedCount > 0) {
          const nextUnread = Math.max(0, res.data.unreadCount ?? unreadCount - updatedCount);
          queryClient.setQueryData<ApiResponse<UnreadCountResponse>>(
            notificationKeys.unreadCount(),
            (prev) =>
              prev
                ? { ...prev, data: { unreadCount: nextUnread } }
                : {
                    success: true,
                    statusCode: 200,
                    message: "",
                    data: { unreadCount: nextUnread },
                    timestamp: new Date().toISOString(),
                  }
          );
          void queryClient.invalidateQueries({ queryKey: notificationKeys.all() });
        }
      })
      .catch(() => {
        // Cho phép thử lại ở lần chuyển route / cập nhật tiếp theo nếu lỗi mạng tạm thời
        if (lastSyncedKeyRef.current === routeKey) {
          lastSyncedKeyRef.current = null;
        }
      });

    return () => {
      cancelled = true;
    };
  }, [canTrack, pathname, search, unreadCount, queryClient]);
}
