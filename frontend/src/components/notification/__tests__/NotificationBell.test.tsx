import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, render, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NotificationBell } from "../NotificationBell";
import { notificationApi } from "@/api/endpoints/notification.api";
import { useAuthStore } from "@/store/useAuthStore";
import * as clientModule from "@/api/client";

function createOpenSseStream() {
  let controllerRef: ReadableStreamDefaultController<Uint8Array> | null = null;
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      controllerRef = controller;
      controller.enqueue(new TextEncoder().encode('event: connected\ndata: {"status":"ok"}\n\n'));
    },
  });
  return {
    stream,
    close: () => controllerRef?.close(),
  };
}

describe("NotificationBell SSE lifecycle", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    clientModule.setLoggingOutSession(false);
    clientModule.setAccessToken("initial-jwt");
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "initial-jwt",
      user: {
        id: "hr-1",
        email: "hr1@rikkei.vn",
        fullName: "HR One",
        role: "HR",
        mustChangePassword: false,
      },
    });
    vi.spyOn(notificationApi, "getUnreadCount").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { unreadCount: 0 },
    });
    vi.spyOn(notificationApi, "pingPresence").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: { online: true },
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    clientModule.clearAuthSession();
    clientModule.setLoggingOutSession(false);
    queryClient.clear();
  });

  it("defers AbortController.abort during logout so server markOffline can close SSE cleanly", async () => {
    let capturedSignal: AbortSignal | undefined;
    const { stream, close } = createOpenSseStream();

    vi.stubGlobal(
      "fetch",
      vi.fn((_input: RequestInfo | URL, init?: RequestInit) => {
        capturedSignal = init?.signal as AbortSignal | undefined;
        return Promise.resolve(
          new Response(stream, {
            status: 200,
            headers: { "Content-Type": "text/event-stream" },
          })
        );
      })
    );

    render(
      <QueryClientProvider client={queryClient}>
        <NotificationBell />
      </QueryClientProvider>
    );

    await waitFor(() => expect(capturedSignal).toBeDefined());
    expect(capturedSignal?.aborted).toBe(false);

    vi.useFakeTimers();
    act(() => {
      clientModule.setLoggingOutSession(true);
      useAuthStore.setState({ isAuthenticated: false, accessToken: null, user: null });
    });

    // Không abort đồng bộ tại 0ms khi đang đăng xuất
    expect(capturedSignal?.aborted).toBe(false);

    // Khi backend emitter.complete() đóng stream, fallback timer bị hủy và signal không bao giờ abort
    close();
    await act(async () => {
      await Promise.resolve();
      await Promise.resolve();
    });
    act(() => {
      vi.advanceTimersByTime(2000);
    });
    expect(capturedSignal?.aborted).toBe(false);
  });

  it("aborts SSE immediately on non-logout unmount", async () => {
    let capturedSignal: AbortSignal | undefined;
    const { stream } = createOpenSseStream();

    vi.stubGlobal(
      "fetch",
      vi.fn((_input: RequestInfo | URL, init?: RequestInit) => {
        capturedSignal = init?.signal as AbortSignal | undefined;
        return Promise.resolve(
          new Response(stream, {
            status: 200,
            headers: { "Content-Type": "text/event-stream" },
          })
        );
      })
    );

    const { unmount } = render(
      <QueryClientProvider client={queryClient}>
        <NotificationBell />
      </QueryClientProvider>
    );

    await waitFor(() => expect(capturedSignal).toBeDefined());
    expect(capturedSignal?.aborted).toBe(false);

    unmount();
    expect(capturedSignal?.aborted).toBe(true);
  });

  it("reconnects only once after 401 token refresh without scheduling duplicate fallback timer", async () => {
    const { stream } = createOpenSseStream();
    const fetchSpy = vi
      .fn()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(
        new Response(stream, {
          status: 200,
          headers: { "Content-Type": "text/event-stream" },
        })
      );
    vi.stubGlobal("fetch", fetchSpy);

    const refreshSpy = vi
      .spyOn(clientModule, "refreshAccessToken")
      .mockImplementation(async () => {
        clientModule.setAccessToken("refreshed-jwt");
        return "refreshed-jwt";
      });

    const { unmount } = render(
      <QueryClientProvider client={queryClient}>
        <NotificationBell />
      </QueryClientProvider>
    );

    await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(2));
    expect(refreshSpy).toHaveBeenCalledTimes(1);

    vi.useFakeTimers();
    act(() => {
      vi.advanceTimersByTime(5000);
    });
    expect(fetchSpy).toHaveBeenCalledTimes(2);
    unmount();
  });

  it("pauses SSE reconnect while tab is hidden and resumes when visible", async () => {
    const { stream } = createOpenSseStream();
    const fetchSpy = vi
      .fn()
      .mockResolvedValueOnce(new Response(null, { status: 503 }))
      .mockResolvedValueOnce(
        new Response(stream, {
          status: 200,
          headers: { "Content-Type": "text/event-stream" },
        })
      );
    vi.stubGlobal("fetch", fetchSpy);
    const hiddenSpy = vi.spyOn(document, "hidden", "get").mockReturnValue(true);
    const randomSpy = vi.spyOn(Math, "random").mockReturnValue(0);

    const { unmount } = render(
      <QueryClientProvider client={queryClient}>
        <NotificationBell />
      </QueryClientProvider>
    );

    await waitFor(() => expect(fetchSpy).toHaveBeenCalledTimes(1));

    vi.useFakeTimers();
    act(() => {
      vi.advanceTimersByTime(10000);
    });
    // Tab đang ẩn nên chưa reconnect ngay
    expect(fetchSpy).toHaveBeenCalledTimes(1);

    hiddenSpy.mockReturnValue(false);
    act(() => {
      document.dispatchEvent(new Event("visibilitychange"));
      vi.advanceTimersByTime(2000);
    });
    expect(fetchSpy).toHaveBeenCalledTimes(2);

    randomSpy.mockRestore();
    hiddenSpy.mockRestore();
    unmount();
  });

  it("invalidates only interview-related queries and debounces SSE notification bursts", async () => {
    let controllerRef: ReadableStreamDefaultController<Uint8Array> | null = null;
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controllerRef = controller;
        controller.enqueue(new TextEncoder().encode('event: connected\ndata: {"status":"ok"}\n\n'));
      },
    });
    vi.stubGlobal(
      "fetch",
      vi.fn(() =>
        Promise.resolve(
          new Response(stream, {
            status: 200,
            headers: { "Content-Type": "text/event-stream" },
          })
        )
      )
    );
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");

    const { unmount } = render(
      <QueryClientProvider client={queryClient}>
        <NotificationBell />
      </QueryClientProvider>
    );

    await waitFor(() => expect(controllerRef).not.toBeNull());
    invalidateSpy.mockClear();

    const payload = JSON.stringify({
      type: "INTERVIEW_SCHEDULED",
      metadata: JSON.stringify({ kind: "INTERVIEW_SLOT_CONFIRMED" }),
    });
    act(() => {
      controllerRef?.enqueue(new TextEncoder().encode(`event: notification\ndata: ${payload}\n\n`));
      controllerRef?.enqueue(new TextEncoder().encode(`event: notification\ndata: ${payload}\n\n`));
    });

    await waitFor(() => {
      const keys = invalidateSpy.mock.calls.map((c) => JSON.stringify(c[0]?.queryKey));
      expect(keys).toContain(JSON.stringify(["companyInterviews"]));
      expect(keys).not.toContain(JSON.stringify(["staff", "profile-reviews"]));
      expect(keys).not.toContain(JSON.stringify(["mentor-evidence-reports"]));
    });

    invalidateSpy.mockClear();
    const jobClosedPayload = JSON.stringify({
      type: "APPLICATION_STATUS_CHANGED",
      metadata: JSON.stringify({ kind: "JOB_CLOSED" }),
    });
    act(() => {
      controllerRef?.enqueue(new TextEncoder().encode(`event: notification\ndata: ${jobClosedPayload}\n\n`));
    });

    await waitFor(() => {
      const keys = invalidateSpy.mock.calls.map((c) => JSON.stringify(c[0]?.queryKey));
      expect(keys).toContain(JSON.stringify(["candidate", "offers"]));
      expect(keys).toContain(JSON.stringify(["candidate", "interviews"]));
      expect(keys).toContain(JSON.stringify(["candidate", "recruitments"]));
      expect(keys).not.toContain(JSON.stringify(["mentor-evidence-reports"]));
    });

    unmount();
  });
});
