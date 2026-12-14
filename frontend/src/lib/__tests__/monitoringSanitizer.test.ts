import { afterEach, beforeEach, describe, expect, it } from "vitest";
import {
  sanitizeBreadcrumb,
  sanitizeSentryEvent,
  sanitizeUrl,
  scrubPiiText,
  setActiveSensitiveValues,
} from "@/lib/monitoringSanitizer";

describe("monitoringSanitizer", () => {
  beforeEach(() => {
    setActiveSensitiveValues(["user-001", "an.nv@rikkei.vn", "Nguyễn Văn An"]);
  });

  afterEach(() => {
    setActiveSensitiveValues([]);
  });

  it("scrubs emails, phone numbers, JWTs, and active user PII from plain text", () => {
    const rawMsg =
      "User candidate1@rikkeijobs.test (Nguyễn Văn An) phone 0987654321 failed with Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1MSJ9.sig123";

    const scrubbed = scrubPiiText(rawMsg);

    expect(scrubbed).not.toContain("candidate1@rikkeijobs.test");
    expect(scrubbed).not.toContain("Nguyễn Văn An");
    expect(scrubbed).not.toContain("0987654321");
    expect(scrubbed).not.toContain("eyJhbGciOi");
  });

  it("redacts sensitive path segments and query params while preserving safe params", () => {
    const rawUrl =
      "https://app.rikkei.vn/p/secret-cv-token?ticket=TICKET-123&email=test@rikkei.vn&page=1";

    const cleanUrl = sanitizeUrl(rawUrl);

    expect(cleanUrl).not.toContain("secret-cv-token");
    expect(cleanUrl).not.toContain("TICKET-123");
    expect(cleanUrl).not.toContain("test@rikkei.vn");
    expect(cleanUrl).toContain("page=1");
  });

  it("drops noisy/PII breadcrumbs and scrubs navigation breadcrumb URLs", () => {
    expect(sanitizeBreadcrumb({ category: "ui.input", message: "0912345678" })).toBeNull();
    expect(sanitizeBreadcrumb({ category: "console", message: "secret" })).toBeNull();

    const navBreadcrumb = sanitizeBreadcrumb({
      category: "navigation",
      data: { from: "/reset-password?token=abc123", to: "/evaluate/eval-secret-99" },
    });

    expect(navBreadcrumb).not.toBeNull();
    expect(String(navBreadcrumb?.data?.from)).not.toContain("abc123");
    expect(String(navBreadcrumb?.data?.to)).not.toContain("eval-secret-99");
  });

  it("strips PII and sensitive headers from full Sentry events while keeping non-PII context", () => {
    const fakeEvent = {
      event_id: "evt-1",
      message: "Lỗi tải hồ sơ của Nguyễn Văn An (an.nv@rikkei.vn - 0912345678)",
      user: {
        id: "user-001",
        email: "an.nv@rikkei.vn",
        username: "Nguyễn Văn An",
        ip_address: "10.0.0.5",
      },
      request: {
        url: "https://app.rikkei.vn/interviews/confirm?token=super-secret-token",
        headers: {
          Authorization: "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1MSJ9.sig123",
          "X-User-Id": "user-001",
          "Content-Type": "application/json",
        },
        cookies: { refresh_token: "cookie-secret" },
        data: { fullName: "Nguyễn Văn An", phone: "0912345678" },
      },
      exception: {
        values: [
          {
            type: "Error",
            value: "Cannot read property of an.nv@rikkei.vn",
            stacktrace: {
              frames: [
                {
                  filename: "https://app.rikkei.vn/p/cv-secret-token",
                  abs_path: "https://app.rikkei.vn/p/cv-secret-token",
                },
              ],
            },
          },
        ],
      },
      tags: {
        user_role: "CANDIDATE",
        email: "an.nv@rikkei.vn",
      },
      extra: {
        fullName: "Nguyễn Văn An",
        phoneNumber: "+84912345678",
        safeCount: 5,
      },
    } as Parameters<typeof sanitizeSentryEvent>[0];

    const cleaned = sanitizeSentryEvent(fakeEvent);
    const serialized = JSON.stringify(cleaned);

    expect(cleaned.user).toBeUndefined();
    expect(cleaned.request?.cookies).toBeUndefined();
    expect(cleaned.request?.data).toBeUndefined();
    expect(serialized).not.toContain("an.nv@rikkei.vn");
    expect(serialized).not.toContain("0912345678");
    expect(serialized).not.toContain("+84912345678");
    expect(serialized).not.toContain("Nguyễn Văn An");
    expect(serialized).not.toContain("super-secret-token");
    expect(serialized).not.toContain("cv-secret-token");
    expect(serialized).not.toContain("eyJhbGciOi");
    expect(serialized).not.toContain("user-001");
    expect(cleaned.tags?.user_role).toBe("CANDIDATE");
    expect(cleaned.extra?.safeCount).toBe(5);
  });
});
