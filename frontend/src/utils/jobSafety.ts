import axios from "axios";

/**
 * Response interceptor trong api/client.ts đã tự hiển thị toast.error cho mọi lỗi axios
 * (trừ request bị hủy hoặc request bật `silentError: true`).
 * Trong catch / onError của trang, chỉ toast khi:
 * - lỗi KHÔNG phải lỗi axios (validate client, lỗi logic cục bộ), hoặc
 * - request axios đó chủ động bật `silentError: true`.
 */
export function shouldToastInCatch(err: unknown): boolean {
  if (axios.isCancel(err)) {
    return false;
  }
  if (axios.isAxiosError(err)) {
    if (err.code === "ERR_CANCELED") {
      return false;
    }
    return err.config?.silentError === true;
  }
  return true;
}

/**
 * Trích xuất thông báo lỗi từ lỗi cục bộ hoặc lỗi axios có silentError: true.
 * Không tự ghép thêm thông tin cá nhân (email/tên) vào message trả về từ backend.
 */
export function extractJobErrorMessage(err: unknown, fallback: string): string {
  if (axios.isAxiosError(err)) {
    const data = err.response?.data as
      | {
          message?: string;
          detail?: string;
          data?: { errors?: Array<{ message?: string }> };
        }
      | undefined;
    return (
      data?.data?.errors?.[0]?.message ||
      data?.message ||
      data?.detail ||
      fallback
    );
  }
  if (err instanceof Error && err.message) {
    return err.message;
  }
  return fallback;
}

function hasControlOrWhitespaceChar(value: string): boolean {
  for (let i = 0; i < value.length; i += 1) {
    const code = value.charCodeAt(i);
    if (code <= 32 || code === 127) {
      return true;
    }
  }
  return /\s/.test(value);
}

/**
 * Kiểm tra link ngoài trước khi render vào `<a href>`.
 * Chỉ chấp nhận giao thức http: hoặc https:, chặn javascript:, data:, vbscript:, mailto:...
 */
export function toSafeExternalUrl(rawUrl?: string | null): string | null {
  if (!rawUrl) return null;
  const trimmed = rawUrl.trim();
  if (!trimmed) return null;

  if (trimmed.startsWith("//") || hasControlOrWhitespaceChar(trimmed)) {
    return null;
  }

  const hasScheme = /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(trimmed);
  if (hasScheme && !/^https?:\/\//i.test(trimmed)) {
    return null;
  }

  const candidate = hasScheme ? trimmed : `https://${trimmed}`;

  try {
    const parsed = new URL(candidate);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return null;
    }
    if (!parsed.hostname) {
      return null;
    }
    return parsed.href;
  } catch {
    return null;
  }
}
