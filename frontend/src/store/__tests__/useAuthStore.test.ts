import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { normalizeRole, normalizeUser, useAuthStore } from "@/store/useAuthStore";
import { authApi, type UserProfile } from "@/api/endpoints/auth.api";
import { queryClient } from "@/lib/queryClient";
import * as clientModule from "@/api/client";

describe("useAuthStore", () => {
  beforeEach(() => {
    localStorage.clear();
    queryClient.clear();
    useAuthStore.getState().logout();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("normalizes role strings with or without ROLE_ prefix and falls back to CANDIDATE", () => {
    expect(normalizeRole("ROLE_ADMIN")).toBe("ADMIN");
    expect(normalizeRole("hr")).toBe("HR");
    expect(normalizeRole("STAFF")).toBe("STAFF");
    expect(normalizeRole("unknown-role")).toBe("CANDIDATE");
    expect(normalizeRole(undefined)).toBe("CANDIDATE");

    const normalized = normalizeUser({
      id: "u-1",
      email: "u@rikkei.vn",
      fullName: "User",
      role: "ROLE_MENTOR" as unknown as UserProfile["role"],
    });
    expect(normalized.role).toBe("MENTOR");
  });

  it("sets token, normalized user, and clears prior cache on login", async () => {
    queryClient.setQueryData(["stale-key"], { stale: true });
    const clearSpy = vi.spyOn(queryClient, "clear");
    const loginSpy = vi.spyOn(authApi, "login").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: new Date().toISOString(),
      data: {
        accessToken: "fresh-jwt-token",
        user: {
          id: "hr-42",
          email: "hr@rikkei.vn",
          fullName: "HR User",
          role: "ROLE_HR" as unknown as UserProfile["role"],
        },
      },
    });

    await useAuthStore.getState().login("hr@rikkei.vn", "Secret123");

    expect(loginSpy).toHaveBeenCalledWith({ email: "hr@rikkei.vn", password: "Secret123" });
    expect(clearSpy).toHaveBeenCalled();
    expect(queryClient.getQueryData(["stale-key"])).toBeUndefined();

    const state = useAuthStore.getState();
    expect(state.isAuthenticated).toBe(true);
    expect(state.accessToken).toBe("fresh-jwt-token");
    expect(state.user?.role).toBe("HR");
    expect(clientModule.getAccessToken()).toBe("fresh-jwt-token");
    expect(clientModule.getCurrentUserId()).toBe("hr-42");
    expect(state.hasRole(["ADMIN", "HR"])).toBe(true);
    expect(state.isHr()).toBe(true);
    expect(state.isAdmin()).toBe(false);
  });

  it("clears auth session, storage, and query cache on logout", () => {
    queryClient.setQueryData(["user-data"], { ok: true });
    localStorage.setItem("rikkei_access_token", "tok");
    localStorage.setItem("rikkei_user_id", "u-9");
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "tok",
      user: {
        id: "u-9",
        email: "staff@rikkei.vn",
        fullName: "Staff",
        role: "STAFF",
      },
    });

    useAuthStore.getState().logout();

    const state = useAuthStore.getState();
    expect(state.isAuthenticated).toBe(false);
    expect(state.accessToken).toBeNull();
    expect(state.user).toBeNull();
    expect(localStorage.getItem("rikkei_access_token")).toBeNull();
    expect(localStorage.getItem("rikkei_user_id")).toBeNull();
    expect(queryClient.getQueryData(["user-data"])).toBeUndefined();
  });

  it("refreshes access token and merges user flags without clearing session on password change", () => {
    useAuthStore.getState().setSession("temp-token", {
      id: "hr-99",
      email: "hr99@rikkei.vn",
      fullName: "New HR",
      role: "HR",
      mustChangePassword: true,
    });

    useAuthStore.getState().refreshTokenAndUser("upgraded-token", {
      mustChangePassword: false,
    });

    const state = useAuthStore.getState();
    expect(state.isAuthenticated).toBe(true);
    expect(state.accessToken).toBe("upgraded-token");
    expect(clientModule.getAccessToken()).toBe("upgraded-token");
    expect(state.user?.id).toBe("hr-99");
    expect(state.user?.mustChangePassword).toBe(false);
  });
});
