import React, { useState, useRef, useEffect, useCallback } from "react";
import { Bell } from "lucide-react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { notificationApi } from "../../api/endpoints/notification.api";
import { getAccessToken, getLoggingOutSession, refreshAccessToken } from "../../api/client";
import { candidateKeys, jobCandidateKeys, notificationKeys } from "../../api/queryKeys";
import { useAuthStore } from "../../store/useAuthStore";
import { NotificationDropdown } from "./NotificationDropdown";
import { cn } from "../../utils/cn";

interface NotificationBellProps {
  className?: string;
}

export const NotificationBell: React.FC<NotificationBellProps> = ({ className }) => {
  const [isOpen, setIsOpen] = useState(false);
  const [sseConnected, setSseConnected] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);
  const prevUnreadCountRef = useRef<number | null>(null);
  const queryClient = useQueryClient();
  const { isAuthenticated, user } = useAuthStore();
  const canLoadNotifications = isAuthenticated && !user?.mustChangePassword;

  const invalidateAllNotificationQueries = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: notificationKeys.all() });
    void queryClient.invalidateQueries({ queryKey: candidateKeys.all });
    void queryClient.invalidateQueries({ queryKey: jobCandidateKeys.all });
    void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
    void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
    void queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
    void queryClient.invalidateQueries({ queryKey: ["me", "interviews"] });
    void queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
    void queryClient.invalidateQueries({ queryKey: ["candidateRecruitments"] });
    void queryClient.invalidateQueries({ queryKey: ["candidateOffers"] });
    void queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
    void queryClient.invalidateQueries({ queryKey: ["hr", "intern-complaints"] });
    void queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
    void queryClient.invalidateQueries({ queryKey: ["company", "interns"] });
    void queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
    void queryClient.invalidateQueries({ queryKey: ["staff", "profile-reviews"] });
    void queryClient.invalidateQueries({ queryKey: ["staff", "contact-requests"] });
    void queryClient.invalidateQueries({ queryKey: ["candidate", "contact-requests"] });
    void queryClient.invalidateQueries({ queryKey: ["staff", "intern-complaints"] });
    void queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor-internal-proposals"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor", "intern-complaints"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor-evidence-reports"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor-students"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor-student-evaluations"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor-assigned-candidates"] });
    void queryClient.invalidateQueries({ queryKey: ["mentor-candidate-jds"] });
    void queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail"] });
    void queryClient.invalidateQueries({ queryKey: ["internal-proposal-by-job"] });
    void queryClient.invalidateQueries({ queryKey: ["interview-practices"] });
  }, [queryClient]);

  const invalidateNotificationRelatedQueries = useCallback(
    (payload?: { type?: string; metadata?: string | Record<string, unknown> }) => {
      void queryClient.invalidateQueries({ queryKey: notificationKeys.all() });
      const rawType = (payload?.type || "").toUpperCase();
      let kind = "";
      if (payload?.metadata) {
        if (typeof payload.metadata === "string") {
          try {
            const parsed = JSON.parse(payload.metadata) as { kind?: string };
            kind = (parsed?.kind || "").toUpperCase();
          } catch {
            // ignore malformed metadata JSON
          }
        } else if (typeof payload.metadata === "object" && "kind" in payload.metadata) {
          kind = String(payload.metadata.kind || "").toUpperCase();
        }
      }
      const token = `${rawType}:${kind}`;

      if (!rawType && !kind) {
        invalidateAllNotificationQueries();
        return;
      }

      if (token.includes("INTERVIEW")) {
        void queryClient.invalidateQueries({ queryKey: candidateKeys.interviews.all() });
        void queryClient.invalidateQueries({ queryKey: ["me", "interviews"] });
        void queryClient.invalidateQueries({ queryKey: ["companyInterviews"] });
        void queryClient.invalidateQueries({ queryKey: ["companyInterviewHistory"] });
        void queryClient.invalidateQueries({ queryKey: ["companyInterviewInvitations"] });
        void queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
        void queryClient.invalidateQueries({ queryKey: ["recruitment"] });
        void queryClient.invalidateQueries({ queryKey: ["recruitment-rounds"] });
        void queryClient.invalidateQueries({ queryKey: ["interview-practices"] });
        return;
      }

      if (token.includes("OFFER")) {
        void queryClient.invalidateQueries({ queryKey: candidateKeys.offers.all() });
        void queryClient.invalidateQueries({ queryKey: ["candidateOffers"] });
        void queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
        void queryClient.invalidateQueries({ queryKey: ["candidateRecruitments"] });
        void queryClient.invalidateQueries({ queryKey: candidateKeys.profile.all() });
        void queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
        void queryClient.invalidateQueries({ queryKey: ["recruitment"] });
        return;
      }

      if (token.includes("APPLICATION")) {
        void queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
        void queryClient.invalidateQueries({ queryKey: ["candidateRecruitments"] });
        void queryClient.invalidateQueries({ queryKey: ["hrApplications"] });
        void queryClient.invalidateQueries({ queryKey: ["recruitment"] });
        void queryClient.invalidateQueries({ queryKey: jobCandidateKeys.all });
        return;
      }

      if (token.includes("CONTACT_REQUEST")) {
        void queryClient.invalidateQueries({ queryKey: ["candidate", "contact-requests"] });
        void queryClient.invalidateQueries({ queryKey: ["staff", "contact-requests"] });
        void queryClient.invalidateQueries({ queryKey: candidateKeys.profile.all() });
        return;
      }

      if (token.includes("INTERNSHIP") || token.includes("PLACEMENT") || token.includes("COMPLAINT")) {
        void queryClient.invalidateQueries({ queryKey: ["company", "interns"] });
        void queryClient.invalidateQueries({ queryKey: ["hr", "intern-complaints"] });
        void queryClient.invalidateQueries({ queryKey: ["staff", "intern-complaints"] });
        void queryClient.invalidateQueries({ queryKey: ["mentor", "intern-complaints"] });
        void queryClient.invalidateQueries({ queryKey: ["mentor-students"] });
        void queryClient.invalidateQueries({ queryKey: ["mentor-student-evaluations"] });
        void queryClient.invalidateQueries({ queryKey: candidateKeys.profile.all() });
        return;
      }

      if (token.includes("PROPOSAL")) {
        void queryClient.invalidateQueries({ queryKey: ["hr-internal-proposals"] });
        void queryClient.invalidateQueries({ queryKey: ["staff-internal-proposals"] });
        void queryClient.invalidateQueries({ queryKey: ["mentor-internal-proposals"] });
        void queryClient.invalidateQueries({ queryKey: ["internal-proposal-detail"] });
        void queryClient.invalidateQueries({ queryKey: ["internal-proposal-by-job"] });
        return;
      }

      if (token.includes("JOB") || token.includes("INVITATION")) {
        void queryClient.invalidateQueries({ queryKey: candidateKeys.jobs.all() });
        void queryClient.invalidateQueries({ queryKey: ["hr", "jobs"] });
        void queryClient.invalidateQueries({ queryKey: ["staff", "jobs"] });
        void queryClient.invalidateQueries({ queryKey: jobCandidateKeys.all });
        return;
      }

      invalidateAllNotificationQueries();
    },
    [queryClient, invalidateAllNotificationQueries]
  );

  // Kết nối SSE realtime; fallback polling khi SSE chưa sẵn sàng hoặc mất kết nối
  useEffect(() => {
    if (!canLoadNotifications) {
      return;
    }

    let cancelled = false;
    let stopReconnect = false;
    let sseRetried401 = false;
    let reconnectTimer: number | null = null;
    let fallbackAbortTimer: number | null = null;
    let invalidateDebounceTimer: number | null = null;
    const pendingPayloads: Array<{ type?: string; metadata?: string | Record<string, unknown> }> = [];
    let visibilityReconnectHandler: (() => void) | null = null;
    let activeController: AbortController | null = null;
    let retryDelayMs = 2000;

    const scheduleInvalidation = (payload?: { type?: string; metadata?: string | Record<string, unknown> }) => {
      pendingPayloads.push(payload ?? {});
      if (invalidateDebounceTimer !== null) {
        return;
      }
      invalidateDebounceTimer = window.setTimeout(() => {
        invalidateDebounceTimer = null;
        const batch = pendingPayloads.splice(0, pendingPayloads.length);
        const seen = new Set<string>();
        for (const item of batch) {
          const key = `${item.type ?? ""}|${typeof item.metadata === "string" ? item.metadata : ""}`;
          if (seen.has(key)) continue;
          seen.add(key);
          invalidateNotificationRelatedQueries(item);
        }
      }, 250);
    };

    const apiBase = (import.meta.env.VITE_API_BASE_URL || "/api/v1").replace(/\/$/, "");
    const streamUrl = `${apiBase}/notifications/stream`;

    const clearVisibilityHandler = () => {
      if (visibilityReconnectHandler) {
        document.removeEventListener("visibilitychange", visibilityReconnectHandler);
        visibilityReconnectHandler = null;
      }
    };

    const connectSse = async () => {
      if (cancelled || stopReconnect) return;
      clearVisibilityHandler();
      const token = getAccessToken();
      if (!token) {
        return;
      }

      const controller = new AbortController();
      activeController = controller;
      let reconnectingImmediately = false;

      try {
        const response = await fetch(streamUrl, {
          method: "GET",
          credentials: "include",
          headers: {
            Accept: "text/event-stream",
            Authorization: `Bearer ${token}`,
          },
          signal: controller.signal,
        });

        if (response.status === 401 && !sseRetried401) {
          sseRetried401 = true;
          const refreshed = await refreshAccessToken();
          if (refreshed && !cancelled && !stopReconnect) {
            reconnectingImmediately = true;
            void connectSse();
            return;
          }
        }

        if (response.status === 401 || response.status === 403) {
          stopReconnect = true;
          setSseConnected(false);
          return;
        }

        if (!response.ok || !response.body) {
          throw new Error(`SSE status ${response.status}`);
        }

        setSseConnected(true);
        sseRetried401 = false;
        retryDelayMs = 2000;

        const reader = response.body.getReader();
        const decoder = new TextDecoder();
        let buffer = "";

        while (!cancelled) {
          const { done, value } = await reader.read();
          if (done) break;

          buffer += decoder.decode(value, { stream: true });
          const frames = buffer.split(/\r?\n\r?\n/);
          buffer = frames.pop() ?? "";

          for (const frame of frames) {
            if (!frame.trim() || frame.startsWith(":")) continue;
            let eventName = "message";
            const dataLines: string[] = [];
            for (const line of frame.split(/\r?\n/)) {
              if (line.startsWith("event:")) {
                eventName = line.slice(6).trim();
              } else if (line.startsWith("data:")) {
                dataLines.push(line.slice(5).trim());
              }
            }
            if (eventName === "notification") {
              let parsedPayload: { type?: string; metadata?: string | Record<string, unknown> } | undefined;
              const rawData = dataLines.join("\n");
              if (rawData) {
                try {
                  parsedPayload = JSON.parse(rawData) as {
                    type?: string;
                    metadata?: string | Record<string, unknown>;
                  };
                } catch {
                  parsedPayload = undefined;
                }
              }
              scheduleInvalidation(parsedPayload);
            }
          }
        }
      } catch {
        // Bỏ qua nếu đã unmount/hủy kết nối chủ động
      } finally {
        if (activeController === controller) {
          activeController = null;
        }
        if (fallbackAbortTimer !== null) {
          window.clearTimeout(fallbackAbortTimer);
          fallbackAbortTimer = null;
        }
        if (!cancelled && !stopReconnect && !reconnectingImmediately) {
          setSseConnected(false);
          const scheduleConnect = () => {
            const jitterMs = Math.floor(Math.random() * 1000);
            const delay = retryDelayMs + jitterMs;
            reconnectTimer = window.setTimeout(() => {
              retryDelayMs = Math.min(30000, retryDelayMs * 2);
              void connectSse();
            }, delay);
          };
          if (typeof document !== "undefined" && document.hidden) {
            clearVisibilityHandler();
            visibilityReconnectHandler = () => {
              if (!document.hidden && !cancelled && !stopReconnect) {
                clearVisibilityHandler();
                scheduleConnect();
              }
            };
            document.addEventListener("visibilitychange", visibilityReconnectHandler);
          } else {
            scheduleConnect();
          }
        }
      }
    };

    void connectSse();
    void notificationApi.pingPresence().catch(() => {});
    const presenceInterval = window.setInterval(() => {
      if (!cancelled && getAccessToken()) {
        void notificationApi.pingPresence().catch(() => {});
      }
    }, 30_000);

    return () => {
      cancelled = true;
      stopReconnect = true;
      setSseConnected(false);
      clearVisibilityHandler();
      window.clearInterval(presenceInterval);
      if (reconnectTimer !== null) {
        window.clearTimeout(reconnectTimer);
      }
      if (invalidateDebounceTimer !== null) {
        window.clearTimeout(invalidateDebounceTimer);
      }
      if (activeController) {
        if (getLoggingOutSession()) {
          // Khi đăng xuất, POST /notifications/presence/offline đóng SseEmitter phía backend (200 EOF);
          // chỉ force-abort làm fallback nếu luồng chưa tự đóng sau 1500ms để tránh request đỏ bị cancel.
          const controllerToAbort = activeController;
          fallbackAbortTimer = window.setTimeout(() => {
            fallbackAbortTimer = null;
            controllerToAbort.abort();
          }, 1500);
        } else {
          activeController.abort();
        }
      }
    };
  }, [canLoadNotifications, invalidateNotificationRelatedQueries]);

  const isSseActive = canLoadNotifications && sseConnected;

  // Kiểm tra thông báo mới định kỳ làm fallback (60s khi SSE đang kết nối, 15s khi fallback)
  const { data: unreadRes } = useQuery({
    queryKey: notificationKeys.unreadCount(),
    queryFn: () =>
      notificationApi
        .getUnreadCount()
        .catch(() => ({
          success: true,
          statusCode: 200,
          message: "",
          data: { unreadCount: 0 },
          timestamp: "",
        })),
    refetchInterval: isSseActive ? 60 * 1000 : 15 * 1000,
    refetchIntervalInBackground: false,
    staleTime: 5 * 1000,
    enabled: canLoadNotifications,
    retry: false,
  });

  const unreadCount = unreadRes?.data?.unreadCount ?? 0;

  useEffect(() => {
    if (!canLoadNotifications) {
      prevUnreadCountRef.current = null;
      return;
    }
    if (prevUnreadCountRef.current !== null && unreadCount > prevUnreadCountRef.current) {
      invalidateNotificationRelatedQueries();
    }
    prevUnreadCountRef.current = unreadCount;
  }, [canLoadNotifications, unreadCount, invalidateNotificationRelatedQueries]);

  // Đóng dropdown khi click ra ngoài
  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (
        containerRef.current &&
        !containerRef.current.contains(e.target as Node)
      ) {
        setIsOpen(false);
      }
    };

    if (isOpen) {
      document.addEventListener("mousedown", handleClickOutside);
    }
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
    };
  }, [isOpen]);

  return (
    <div className={cn("relative", className)} ref={containerRef}>
      <button
        type="button"
        onClick={() => setIsOpen((prev) => !prev)}
        aria-label="Thông báo hệ thống"
        aria-expanded={isOpen}
        className={cn(
          "relative p-2 text-muted hover:text-foreground hover:bg-slate-100 rounded-lg transition-colors cursor-pointer",
          isOpen && "bg-slate-100 text-foreground"
        )}
      >
        <Bell className="h-5 w-5" />
        {/* Chỉ hiển thị chấm đỏ khi có thông báo chưa đọc (unreadCount > 0) */}
        {unreadCount > 0 && (
          <span className="absolute top-1.5 right-1.5 w-2 h-2 rounded-full bg-primary" />
        )}
      </button>

      {/* Popover menu hiển thị danh sách thông báo */}
      {isOpen && (
        <NotificationDropdown
          onClose={() => setIsOpen(false)}
          unreadCount={unreadCount}
        />
      )}
    </div>
  );
};
