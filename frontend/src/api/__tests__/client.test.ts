import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  axiosInstance,
  buildDevIdentityHeaders,
  clearAuthSession,
  fetchWithAuthRetry,
  getAccessToken,
  getCurrentUserId,
  getCurrentUserRole,
  handleUnauthorizedSession,
  refreshAccessToken,
  registerTokenRefreshHandler,
  registerUnauthorizedHandler,
  resolveAssetUrl,
  setAccessToken,
  setCurrentUserId,
  setCurrentUserRole,
} from "@/api/client";

describe("api/client", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    localStorage.clear();
    sessionStorage.clear();
    registerTokenRefreshHandler(null);
    clearAuthSession();
  });

  afterEach(() => {
    vi.advanceTimersByTime(600);
    vi.useRealTimers();
    vi.unstubAllEnvs();
    registerTokenRefreshHandler(null);
    registerUnauthorizedHandler(() => {});
  });

  it("stores accessToken and user identity in memory only without writing to localStorage", () => {
    setAccessToken("jwt-memory-only");
    setCurrentUserId("user-123");
    setCurrentUserRole("HR");

    expect(getAccessToken()).toBe("jwt-memory-only");
    expect(getCurrentUserId()).toBe("user-123");
    expect(getCurrentUserRole()).toBe("HR");
    expect(localStorage.getItem("rikkei_access_token")).toBeNull();
    expect(localStorage.getItem("rikkei_user_id")).toBeNull();
    expect(localStorage.getItem("rikkei_auth_storage")).toBeNull();
    expect(axiosInstance.defaults.withCredentials).toBe(true);
  });

  it("clears in-memory auth session and purges legacy auth keys while preserving sessionStorage", () => {
    localStorage.setItem("rikkei_access_token", "legacy-jwt-abc");
    localStorage.setItem("rikkei_user_id", "user-123");
    localStorage.setItem("rikkei_auth_storage", JSON.stringify({ state: { user: { id: "user-123" } } }));
    localStorage.setItem("unrelated_theme_pref", "dark");
    sessionStorage.setItem("rikkei_meet_filter", "keep-me");
    setAccessToken("jwt-abc");
    setCurrentUserId("user-123");
    setCurrentUserRole("CANDIDATE");

    const onUnauthorized = vi.fn();
    registerUnauthorizedHandler(onUnauthorized);

    handleUnauthorizedSession();

    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    expect(getAccessToken()).toBeNull();
    expect(getCurrentUserId()).toBeNull();
    expect(getCurrentUserRole()).toBeNull();
    expect(localStorage.getItem("rikkei_access_token")).toBeNull();
    expect(localStorage.getItem("rikkei_user_id")).toBeNull();
    expect(localStorage.getItem("rikkei_auth_storage")).toBeNull();
    expect(localStorage.getItem("unrelated_theme_pref")).toBe("dark");
    expect(sessionStorage.getItem("rikkei_meet_filter")).toBe("keep-me");
  });

  it("coalesces concurrent refreshAccessToken calls into a single request", async () => {
    const refreshMock = vi.fn().mockImplementation(
      () =>
        new Promise<string | null>((resolve) => {
          setTimeout(() => resolve("rotated-access-token"), 50);
        })
    );
    registerTokenRefreshHandler(refreshMock);

    const p1 = refreshAccessToken();
    const p2 = refreshAccessToken();
    vi.advanceTimersByTime(50);

    const [t1, t2] = await Promise.all([p1, p2]);
    expect(t1).toBe("rotated-access-token");
    expect(t2).toBe("rotated-access-token");
    expect(refreshMock).toHaveBeenCalledTimes(1);
  });

  it("debounces repeated 401 unauthorized callbacks within 500ms", () => {
    const onUnauthorized = vi.fn();
    registerUnauthorizedHandler(onUnauthorized);

    setAccessToken("jwt-1");
    handleUnauthorizedSession();
    // Subsequent 401 calls during the 500ms cooldown should be ignored
    handleUnauthorizedSession();
    handleUnauthorizedSession();

    expect(onUnauthorized).toHaveBeenCalledTimes(1);

    vi.advanceTimersByTime(500);
    setAccessToken("jwt-3");
    handleUnauthorizedSession();
    expect(onUnauthorized).toHaveBeenCalledTimes(2);
  });

  it("resolves absolute, data/blob, and relative asset URLs properly", () => {
    expect(resolveAssetUrl(null)).toBe("");
    expect(resolveAssetUrl("https://cdn.example.com/logo.png")).toBe("https://cdn.example.com/logo.png");
    expect(resolveAssetUrl("data:image/png;base64,AAA")).toBe("data:image/png;base64,AAA");
    expect(resolveAssetUrl("blob:http://localhost:5173/123")).toBe("blob:http://localhost:5173/123");

    vi.stubEnv("VITE_API_BASE_URL", "/api/v1");
    expect(resolveAssetUrl("uploads/cv.pdf")).toBe("/uploads/cv.pdf");
    expect(resolveAssetUrl("/uploads/cv.pdf")).toBe("/uploads/cv.pdf");

    vi.stubEnv("VITE_API_BASE_URL", "https://api.rikkei.vn/api/v1");
    expect(resolveAssetUrl("uploads/cv.pdf")).toBe("https://api.rikkei.vn/uploads/cv.pdf");
  });

  it("builds dev identity headers only in DEV mode from in-memory user info", () => {
    setCurrentUserId("user-77");
    setCurrentUserRole("ADMIN");

    expect(buildDevIdentityHeaders()).toEqual({
      "X-User-Id": "user-77",
      "X-User-Role": "ADMIN",
    });

    vi.stubEnv("DEV", false);
    expect(buildDevIdentityHeaders()).toEqual({});
  });

  it("blocks SVG/HTML data URLs, dangerous schemes, and protocol-relative asset URLs", () => {
    expect(resolveAssetUrl("data:image/svg+xml;base64,PHN2Zz4=")).toBe("");
    expect(resolveAssetUrl("data:text/html,<script>alert(1)</script>")).toBe("");
    expect(resolveAssetUrl("javascript:alert(1)")).toBe("");
    expect(resolveAssetUrl("vbscript:msgbox(1)")).toBe("");
    expect(resolveAssetUrl("//evil.example.com/avatar.png")).toBe("");
    expect(resolveAssetUrl("https://evil.example.com/\nfoo.png")).toBe("");
    expect(resolveAssetUrl("data:image/webp;base64,UklGRh4=")).toBe("data:image/webp;base64,UklGRh4=");
  });

  it("includes credentials and retries once with refreshed token on 401 in fetchWithAuthRetry", async () => {
    setAccessToken("expired-token");
    registerTokenRefreshHandler(async () => "fresh-token");

    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(new Response("ok", { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);

    const res = await fetchWithAuthRetry("/api/v1/career-chat/stream", { method: "POST" });

    expect(res.status).toBe(200);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    const firstInit = fetchMock.mock.calls[0]?.[1];
    const secondInit = fetchMock.mock.calls[1]?.[1];
    expect(firstInit?.credentials).toBe("include");
    expect(new Headers(firstInit?.headers).get("Authorization")).toBe("Bearer expired-token");
    expect(new Headers(secondInit?.headers).get("Authorization")).toBe("Bearer fresh-token");
    vi.unstubAllGlobals();
  });
});
