import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  buildDevIdentityHeaders,
  clearAuthSession,
  getAccessToken,
  getCurrentUserId,
  handleUnauthorizedSession,
  registerUnauthorizedHandler,
  resolveAssetUrl,
  setAccessToken,
  setCurrentUserId,
} from "@/api/client";

describe("api/client", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    localStorage.clear();
    sessionStorage.clear();
    clearAuthSession();
  });

  afterEach(() => {
    vi.advanceTimersByTime(600);
    vi.useRealTimers();
    vi.unstubAllEnvs();
    registerUnauthorizedHandler(() => {});
  });

  it("clears only auth keys and preserves sessionStorage on handleUnauthorizedSession", () => {
    localStorage.setItem("rikkei_access_token", "jwt-abc");
    localStorage.setItem("rikkei_user_id", "user-123");
    localStorage.setItem("rikkei_auth_storage", JSON.stringify({ state: { user: { id: "user-123" } } }));
    localStorage.setItem("unrelated_theme_pref", "dark");
    sessionStorage.setItem("rikkei_meet_filter", "keep-me");
    setAccessToken("jwt-abc");
    setCurrentUserId("user-123");

    const onUnauthorized = vi.fn();
    registerUnauthorizedHandler(onUnauthorized);

    handleUnauthorizedSession();

    expect(onUnauthorized).toHaveBeenCalledTimes(1);
    expect(getAccessToken()).toBeNull();
    expect(getCurrentUserId()).toBeNull();
    expect(localStorage.getItem("rikkei_access_token")).toBeNull();
    expect(localStorage.getItem("rikkei_user_id")).toBeNull();
    expect(localStorage.getItem("rikkei_auth_storage")).toBeNull();
    expect(localStorage.getItem("unrelated_theme_pref")).toBe("dark");
    expect(sessionStorage.getItem("rikkei_meet_filter")).toBe("keep-me");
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

  it("builds dev identity headers only in DEV mode when user info exists", () => {
    setCurrentUserId("user-77");
    localStorage.setItem(
      "rikkei_auth_storage",
      JSON.stringify({ state: { user: { role: "ADMIN" } } })
    );

    expect(buildDevIdentityHeaders()).toEqual({
      "X-User-Id": "user-77",
      "X-User-Role": "ADMIN",
    });

    vi.stubEnv("DEV", false);
    expect(buildDevIdentityHeaders()).toEqual({});
  });
});
