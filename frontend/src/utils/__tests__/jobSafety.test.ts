import axios, { AxiosError, type AxiosHeaders, type InternalAxiosRequestConfig } from "axios";
import { toast } from "sonner";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { api } from "@/api/client";
import {
  escapeCsvCell,
  extractJobErrorMessage,
  getEnrolledInternStatusMeta,
  shouldToastInCatch,
  toSafeExternalUrl,
  toSafeFileOrExternalUrl,
} from "@/utils/jobSafety";

function createMockAxiosError(
  config: InternalAxiosRequestConfig,
  status: number,
  data: unknown
): AxiosError {
  return new AxiosError(
    `Request failed with status code ${status}`,
    "ERR_BAD_REQUEST",
    config,
    undefined,
    {
      status,
      statusText: "Error",
      headers: {} as AxiosHeaders,
      config,
      data,
    }
  );
}

describe("jobSafety & client error toast deduplication", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("produces exactly 1 error toast when an axios request fails without silentError", async () => {
    const toastErrorSpy = vi.spyOn(toast, "error").mockImplementation(() => "");

    try {
      await api.post(
        "/jobs",
        { title: "Backend Intern" },
        {
          adapter: async (config) => {
            throw createMockAxiosError(config, 400, {
              success: false,
              statusCode: 400,
              message: "Người dùng được chọn không có vai trò Mentor",
              data: null,
            });
          },
        }
      );
    } catch (err: unknown) {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể lưu tin tuyển dụng"));
      }
    }

    expect(toastErrorSpy).toHaveBeenCalledTimes(1);
    expect(toastErrorSpy).toHaveBeenCalledWith("Người dùng được chọn không có vai trò Mentor");
  });

  it("displays backend ProblemDetail detail message exactly once via interceptor", async () => {
    const toastErrorSpy = vi.spyOn(toast, "error").mockImplementation(() => "");

    try {
      await api.post(
        "/jobs/submit-test",
        {},
        {
          adapter: async (config) => {
            throw createMockAxiosError(config, 422, {
              detail: "Thiếu kỹ năng bắt buộc cho tin tuyển dụng",
            });
          },
        }
      );
    } catch (err: unknown) {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Fallback error"));
      }
    }

    expect(toastErrorSpy).toHaveBeenCalledTimes(1);
    expect(toastErrorSpy).toHaveBeenCalledWith("Thiếu kỹ năng bắt buộc cho tin tuyển dụng");
  });

  it("lets local catch toast exactly once when request opts into silentError: true", async () => {
    const toastErrorSpy = vi.spyOn(toast, "error").mockImplementation(() => "");

    try {
      await api.get("/candidate/saved-jobs", {
        silentError: true,
        adapter: async (config) => {
          throw createMockAxiosError(config, 404, {
            success: false,
            statusCode: 404,
            message: "Không tìm thấy danh sách việc làm đã lưu",
            data: null,
          });
        },
      });
    } catch (err: unknown) {
      if (shouldToastInCatch(err)) {
        toast.error(extractJobErrorMessage(err, "Không thể tải danh sách"));
      }
    }

    expect(toastErrorSpy).toHaveBeenCalledTimes(1);
    expect(toastErrorSpy).toHaveBeenCalledWith("Không tìm thấy danh sách việc làm đã lưu");
  });

  it("toasts non-axios client errors and skips canceled requests", () => {
    expect(shouldToastInCatch(new Error("Dữ liệu phía client không hợp lệ"))).toBe(true);
    expect(extractJobErrorMessage(new Error("Dữ liệu phía client không hợp lệ"), "Fallback")).toBe(
      "Dữ liệu phía client không hợp lệ"
    );

    const canceledErr = new axios.CanceledError("canceled");
    expect(shouldToastInCatch(canceledErr)).toBe(false);
  });

  it("validates external URLs to allow only http/https protocols", () => {
    expect(toSafeExternalUrl("https://rikkei.vn/careers")).toBe("https://rikkei.vn/careers");
    expect(toSafeExternalUrl("http://example.com")).toBe("http://example.com/");
    expect(toSafeExternalUrl("rikkei.vn")).toBe("https://rikkei.vn/");

    expect(toSafeExternalUrl("javascript:alert(1)")).toBeNull();
    expect(toSafeExternalUrl("JAVASCRIPT:alert(1)")).toBeNull();
    expect(toSafeExternalUrl("data:text/html,<script>alert(1)</script>")).toBeNull();
    expect(toSafeExternalUrl("vbscript:msgbox(1)")).toBeNull();
    expect(toSafeExternalUrl("mailto:intern@example.com")).toBeNull();
    expect(toSafeExternalUrl("http:javascript:alert(1)")).toBeNull();
    expect(toSafeExternalUrl("//evil.example.com")).toBeNull();
    expect(toSafeExternalUrl("   ")).toBeNull();
  });

  it("maps enrolled intern status COMPLETED to Đã hoàn thành instead of Đã gỡ", () => {
    expect(getEnrolledInternStatusMeta("ACTIVE", true).label).toBe("Đang thực tập");
    expect(getEnrolledInternStatusMeta("ACTIVE", false).label).toBe("Chờ duyệt ghi danh");
    expect(getEnrolledInternStatusMeta("COMPLETED", true).label).toBe("Đã hoàn thành");
    expect(getEnrolledInternStatusMeta("CLOSED", true).label).toBe("Đã đóng");
    expect(getEnrolledInternStatusMeta("REMOVED", true).label).toBe("Đã gỡ");
  });

  it("validates relative file paths and external URLs in toSafeFileOrExternalUrl", () => {
    expect(toSafeFileOrExternalUrl("/api/v1/files/certs/abc.pdf")).toBe("/api/v1/files/certs/abc.pdf");
    expect(toSafeFileOrExternalUrl("/files/cv/123.pdf")).toBe("/files/cv/123.pdf");
    expect(toSafeFileOrExternalUrl("https://creds.example.com/cert/1")).toBe("https://creds.example.com/cert/1");

    expect(toSafeFileOrExternalUrl("javascript:alert(1)")).toBeNull();
    expect(toSafeFileOrExternalUrl("data:image/svg+xml;base64,PHN2Zz4=")).toBeNull();
    expect(toSafeFileOrExternalUrl("//evil.example.com/payload.pdf")).toBeNull();
    expect(toSafeFileOrExternalUrl("  ")).toBeNull();
  });

  it("neutralizes CSV formula injection characters and escapes quotes", () => {
    expect(escapeCsvCell("=CMD('calc')")).toBe(`"'=CMD('calc')"`);
    expect(escapeCsvCell("+1+1")).toBe(`"'+1+1"`);
    expect(escapeCsvCell("-2+3")).toBe(`"'-2+3"`);
    expect(escapeCsvCell("@SUM(A1:A2)")).toBe(`"'@SUM(A1:A2)"`);
    expect(escapeCsvCell("\t=1")).toBe(`"'\t=1"`);
    expect(escapeCsvCell(`He said "Hi"`)).toBe(`"He said ""Hi"""`);
    expect(escapeCsvCell(null)).toBe(`""`);
  });
});

