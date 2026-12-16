import type { AdminUserRole } from "../../../api/endpoints/adminUsers.api";
import type { BadgeProps } from "../../../components/common/Badge";

export interface RoleDisplayMeta {
  label: string;
  fullLabel: string;
  description: string;
  variant: NonNullable<BadgeProps["variant"]>;
}

export const ROLE_DISPLAY_META: Record<AdminUserRole, RoleDisplayMeta> = {
  CANDIDATE: {
    label: "Ứng viên",
    fullLabel: "Ứng viên (CANDIDATE)",
    description: "Học viên / ứng viên tìm việc và tham gia thực tập IOC",
    variant: "self",
  },
  HR: {
    label: "Nhà tuyển dụng",
    fullLabel: "Nhà tuyển dụng (HR)",
    description: "Đăng tin tuyển dụng, phỏng vấn và gửi Offer",
    variant: "warning",
  },
  MENTOR: {
    label: "Mentor",
    fullLabel: "Giảng viên / Mentor (MENTOR)",
    description: "Hướng dẫn thực tập sinh IOC và chấm phiếu đánh giá năng lực",
    variant: "verified",
  },
  STAFF: {
    label: "Giáo vụ",
    fullLabel: "Giáo vụ / Vận hành (STAFF)",
    description: "Điều phối thực tập IOC, đồng bộ dữ liệu và quản lý mẫu đánh giá",
    variant: "default",
  },
  ADMIN: {
    label: "Quản trị",
    fullLabel: "Quản trị hệ thống (ADMIN)",
    description: "Toàn quyền cấu hình hệ thống, tài khoản và phân quyền",
    variant: "primary",
  },
};

export function formatLoginStatus(status: string | null | undefined): {
  label: string;
  variant: NonNullable<BadgeProps["variant"]>;
} {
  const normalized = (status || "").trim().toUpperCase();
  if (normalized === "SUCCESS") {
    return { label: "Thành công", variant: "verified" };
  }
  return { label: "Thất bại", variant: "danger" };
}

export function formatIpAddress(ip: string | null | undefined): string {
  if (!ip || !ip.trim()) return "Không rõ";
  const clean = ip.trim();
  if (clean === "127.0.0.1" || clean === "::1" || clean === "0:0:0:0:0:0:0:1") {
    return "Nội bộ (localhost)";
  }
  return clean;
}

export function parseUserAgentSummary(userAgent: string | null | undefined): string {
  if (!userAgent || !userAgent.trim()) {
    return "Không xác định";
  }
  const ua = userAgent;
  let browser = "Trình duyệt";
  if (/coc_coc_browser/i.test(ua)) browser = "Cốc Cốc";
  else if (/Edg\//i.test(ua)) browser = "Edge";
  else if (/OPR\/|Opera/i.test(ua)) browser = "Opera";
  else if (/Firefox\//i.test(ua)) browser = "Firefox";
  else if (/Chrome\//i.test(ua) && !/Chromium/i.test(ua)) browser = "Chrome";
  else if (/Safari\//i.test(ua) && !/Chrome\//i.test(ua)) browser = "Safari";
  else if (/curl|Postman|Insomnia/i.test(ua)) browser = "API Client";

  let os = "";
  if (/Windows/i.test(ua)) os = "Windows";
  else if (/Android/i.test(ua)) os = "Android";
  else if (/iPhone|iPad|iOS/i.test(ua)) os = "iOS";
  else if (/Mac OS X|Macintosh/i.test(ua)) os = "macOS";
  else if (/Linux/i.test(ua)) os = "Linux";

  return os ? `${browser} • ${os}` : browser;
}

export function translateLoginFailureReason(reason: string | null | undefined): string {
  if (!reason || !reason.trim()) return "—";
  const clean = reason.trim();
  const lower = clean.toLowerCase();

  if (lower.includes("invalid email or password")) {
    return "Sai email hoặc mật khẩu";
  }
  if (lower.includes("locked for 15 minutes") || lower.includes("5 consecutive failed")) {
    const minutesMatch = clean.match(/(\d+)\s*minute/i);
    if (minutesMatch) {
      return `Tài khoản bị khóa tạm do nhập sai 5 lần (còn ~${minutesMatch[1]} phút)`;
    }
    return "Tài khoản bị khóa tạm 15 phút do nhập sai 5 lần liên tiếp";
  }
  if (lower === "account is locked") {
    return "Tài khoản đang bị khóa";
  }
  if (lower.includes("sso ticket has expired")) {
    return "Phiên SSO đã hết hạn";
  }
  if (lower.includes("sso ticket has already been used")) {
    return "Mã đăng nhập SSO đã được sử dụng";
  }
  return clean;
}
