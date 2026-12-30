import { renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessToken, setCurrentUserId, clearAuthSession } from "../../api/client";
import { profileApi } from "../../api/endpoints/profile.api";
import {
  clearSignedFileUrlCache,
  registerSignedFileUrl,
  useSignedFileUrl,
} from "../useSignedFileUrl";

describe("useSignedFileUrl", () => {
  beforeEach(() => {
    clearSignedFileUrlCache();
    clearAuthSession();
    vi.restoreAllMocks();
  });

  it("signs unsigned /api/v1/files/minio/* URLs when authenticated without issuing raw unsigned URL first", async () => {
    setAccessToken("jwt-token");
    setCurrentUserId("cand-1");
    const signSpy = vi
      .spyOn(profileApi, "signFileUrl")
      .mockResolvedValue({
        success: true,
        statusCode: 200,
        message: "OK",
        data: { url: "/api/v1/files/minio/avatar-1.png?exp=9999999999&sig=abc123" },
        timestamp: "",
      });

    const { result } = renderHook(() => useSignedFileUrl("/api/v1/files/minio/avatar-1.png"));

    expect(result.current).toBe("");

    await waitFor(() => {
      expect(result.current).toContain("/api/v1/files/minio/avatar-1.png?exp=9999999999&sig=abc123");
    });
    expect(signSpy).toHaveBeenCalledTimes(1);
    expect(signSpy).toHaveBeenCalledWith("/api/v1/files/minio/avatar-1.png");
  });

  it("uses registerSignedFileUrl immediately without calling signFileUrl", () => {
    setAccessToken("jwt-token");
    setCurrentUserId("cand-1");
    const signSpy = vi.spyOn(profileApi, "signFileUrl");

    registerSignedFileUrl(
      "/api/v1/files/minio/fresh.png",
      "/api/v1/files/minio/fresh.png?exp=9999999999&sig=instant"
    );

    const { result } = renderHook(() => useSignedFileUrl("/api/v1/files/minio/fresh.png"));
    expect(result.current).toContain("/api/v1/files/minio/fresh.png?exp=9999999999&sig=instant");
    expect(signSpy).not.toHaveBeenCalled();
  });

  it("passes through external, data, blob, and unauthenticated public URLs directly", () => {
    const signSpy = vi.spyOn(profileApi, "signFileUrl");

    const { result: publicRes } = renderHook(() => useSignedFileUrl("/api/v1/files/minio/pub.png"));
    expect(publicRes.current).toContain("/api/v1/files/minio/pub.png");

    setAccessToken("jwt-token");
    setCurrentUserId("cand-1");
    const { result: extRes } = renderHook(() => useSignedFileUrl("https://cdn.example.com/a.png"));
    expect(extRes.current).toBe("https://cdn.example.com/a.png");
    expect(signSpy).not.toHaveBeenCalled();
  });
});
