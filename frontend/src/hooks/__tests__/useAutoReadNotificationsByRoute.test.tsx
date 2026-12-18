import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, waitFor } from "@testing-library/react";
import { MemoryRouter, useNavigate } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useAutoReadNotificationsByRoute } from "../useAutoReadNotificationsByRoute";
import { notificationApi } from "@/api/endpoints/notification.api";
import { notificationKeys } from "@/api/queryKeys";
import { useAuthStore } from "@/store/useAuthStore";

function TestHarness({ onReady }: { onReady?: (navigate: ReturnType<typeof useNavigate>) => void }) {
  useAutoReadNotificationsByRoute();
  const navigate = useNavigate();
  if (onReady) {
    onReady(navigate);
  }
  return <div>harness</div>;
}

describe("useAutoReadNotificationsByRoute", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "jwt-token",
      user: {
        id: "staff-1",
        email: "staff1@rikkei.vn",
        fullName: "Staff One",
        role: "STAFF",
        mustChangePassword: false,
      },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    queryClient.clear();
  });

  it("auto-marks matching unread notifications and updates unreadCount cache on direct page visit", async () => {
    const jobPath = "/staff/jobs/3cf818f3-9890-48df-b257-645fa18d1327";
    queryClient.setQueryData(notificationKeys.unreadCount(), {
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { unreadCount: 3 },
    });

    const markSpy = vi.spyOn(notificationApi, "markAsReadByContext").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { updatedCount: 2, unreadCount: 1 },
    });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={[jobPath]}>
          <TestHarness />
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(markSpy).toHaveBeenCalledTimes(1);
      expect(markSpy).toHaveBeenCalledWith(jobPath, "");
    });

    await waitFor(() => {
      const cached = queryClient.getQueryData<{ data: { unreadCount: number } }>(
        notificationKeys.unreadCount()
      );
      expect(cached?.data?.unreadCount).toBe(1);
    });
  });

  it("skips API call when unreadCount is 0 or route is /notifications or mustChangePassword is true", async () => {
    const markSpy = vi.spyOn(notificationApi, "markAsReadByContext").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { updatedCount: 0, unreadCount: 0 },
    });

    // Case 1: unreadCount = 0
    queryClient.setQueryData(notificationKeys.unreadCount(), {
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { unreadCount: 0 },
    });

    const first = render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/staff/jobs"]}>
          <TestHarness />
        </MemoryRouter>
      </QueryClientProvider>
    );
    first.unmount();

    // Case 2: ignored route /notifications (case-insensitive) with unreadCount = 5
    queryClient.setQueryData(notificationKeys.unreadCount(), {
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { unreadCount: 5 },
    });

    const second = render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/Notifications/"]}>
          <TestHarness />
        </MemoryRouter>
      </QueryClientProvider>
    );
    second.unmount();

    // Case 3: mustChangePassword = true
    useAuthStore.setState({
      user: {
        id: "hr-1",
        email: "hr1@rikkei.vn",
        fullName: "HR One",
        role: "HR",
        mustChangePassword: true,
      },
    });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/hr/internal-proposals"]}>
          <TestHarness />
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(markSpy).not.toHaveBeenCalled();
  });

  it("retries markAsReadByContext after a transient network rejection", async () => {
    const jobPath = "/staff/jobs/3cf818f3-9890-48df-b257-645fa18d1327";
    queryClient.setQueryData(notificationKeys.unreadCount(), {
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { unreadCount: 2 },
    });

    const markSpy = vi
      .spyOn(notificationApi, "markAsReadByContext")
      .mockRejectedValueOnce(new Error("Network error"))
      .mockResolvedValueOnce({
        success: true,
        statusCode: 200,
        message: "OK",
        timestamp: new Date().toISOString(),
        data: { updatedCount: 1, unreadCount: 1 },
      });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={[jobPath]}>
          <TestHarness />
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(markSpy).toHaveBeenCalledTimes(1);
    });

    // Simulate subsequent unreadCount update (e.g. refetch/SSE) triggering retry for same route
    queryClient.setQueryData(notificationKeys.unreadCount(), {
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { unreadCount: 3 },
    });

    await waitFor(() => {
      expect(markSpy).toHaveBeenCalledTimes(2);
    });
  });
});
