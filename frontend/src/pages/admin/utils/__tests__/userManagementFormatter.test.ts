import { describe, expect, it } from "vitest";
import {
  ROLE_DISPLAY_META,
  formatIpAddress,
  formatLoginStatus,
  parseUserAgentSummary,
  translateLoginFailureReason,
} from "../userManagementFormatter";

describe("userManagementFormatter", () => {
  it("formats login status and IP addresses into clear Vietnamese", () => {
    expect(formatLoginStatus("SUCCESS")).toEqual({ label: "Thành công", variant: "verified" });
    expect(formatLoginStatus("FAILED")).toEqual({ label: "Thất bại", variant: "danger" });
    expect(formatIpAddress("127.0.0.1")).toBe("Nội bộ (localhost)");
    expect(formatIpAddress("::1")).toBe("Nội bộ (localhost)");
    expect(formatIpAddress("203.0.113.10")).toBe("203.0.113.10");
    expect(formatIpAddress(null)).toBe("Không rõ");
  });

  it("parses common browser and OS user agents", () => {
    expect(
      parseUserAgentSummary(
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0 coc_coc_browser/124.0"
      )
    ).toBe("Cốc Cốc • Windows");
    expect(
      parseUserAgentSummary(
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) AppleWebKit/605.1.15 Version/17.0 Safari/605.1.15"
      )
    ).toBe("Safari • macOS");
    expect(parseUserAgentSummary("")).toBe("Không xác định");
  });

  it("translates backend login failure reasons cleanly", () => {
    expect(translateLoginFailureReason("Invalid email or password")).toBe("Sai email hoặc mật khẩu");
    expect(
      translateLoginFailureReason(
        "Account is locked due to 5 consecutive failed login attempts. Please try again in 12 minute(s)."
      )
    ).toBe("Tài khoản bị khóa tạm do nhập sai 5 lần (còn ~12 phút)");
    expect(translateLoginFailureReason("Account is locked")).toBe("Tài khoản đang bị khóa");
    expect(ROLE_DISPLAY_META.STAFF.label).toBe("Giáo vụ");
  });
});
