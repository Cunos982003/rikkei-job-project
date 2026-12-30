import axios, {
  AxiosError,
  type AxiosInstance,
  type InternalAxiosRequestConfig,
  type AxiosRequestConfig,
  type AxiosResponse,
} from "axios";
import { toast } from "sonner";
import type { ApiResponse, CustomRequestConfig, ApiErrorDetail } from "./types/api";
import { localizeErrorMessage } from "../utils/viErrorMessages";

declare module "axios" {
  export interface AxiosRequestConfig extends CustomRequestConfig {
    _retry?: boolean;
  }
  export interface InternalAxiosRequestConfig extends CustomRequestConfig {
    _retry?: boolean;
  }
}

const LEGACY_TOKEN_STORAGE_KEY = "rikkei_access_token";
const LEGACY_USER_ID_STORAGE_KEY = "rikkei_user_id";
const LEGACY_AUTH_STORAGE_KEY = "rikkei_auth_storage";

let inMemoryAccessToken: string | null = null;
let inMemoryUserId: string | null = null;
let inMemoryUserRole: string | null = null;
let onUnauthorizedCallback: (() => void) | null = null;
let refreshAccessTokenHandler: (() => Promise<string | null>) | null = null;
let refreshInFlightPromise: Promise<string | null> | null = null;
let isHandlingUnauthorized = false;
let isLoggingOutSession = false;

export const setLoggingOutSession = (loggingOut: boolean) => {
  isLoggingOutSession = loggingOut;
};

export const getLoggingOutSession = (): boolean => {
  return isLoggingOutSession;
};

export const getCurrentUserRole = (): string | null => {
  return inMemoryUserRole;
};

export const setCurrentUserRole = (role: string | null) => {
  inMemoryUserRole = role;
  if (import.meta.env.DEV && role) {
    axiosInstance.defaults.headers.common["X-User-Role"] = role;
  } else {
    delete axiosInstance.defaults.headers.common["X-User-Role"];
  }
};

export const setAccessToken = (token: string | null) => {
  inMemoryAccessToken = token;
  if (token) {
    isHandlingUnauthorized = false;
    isLoggingOutSession = false;
  }
  if (token) {
    axiosInstance.defaults.headers.common["Authorization"] = `Bearer ${token}`;
  } else {
    delete axiosInstance.defaults.headers.common["Authorization"];
  }
};

export const getAccessToken = (): string | null => {
  return inMemoryAccessToken;
};

/**
 * Các service nội bộ (profile-service, evidence-service...) xác định danh tính
 * qua header X-User-Id do gateway truyền xuống, không đọc JWT.
 */
export const setCurrentUserId = (userId: string | null) => {
  inMemoryUserId = userId;
  if (import.meta.env.DEV && userId) {
    axiosInstance.defaults.headers.common["X-User-Id"] = userId;
  } else {
    delete axiosInstance.defaults.headers.common["X-User-Id"];
  }
};

/**
 * Chỉ đính kèm header X-User-Id / X-User-Role ở môi trường DEV để tương thích Mock Server (:9000).
 * Ở production, api-gateway tự xác minh JWT và gắn header định danh tin cậy.
 */
export const buildDevIdentityHeaders = (): Record<string, string> => {
  if (!import.meta.env.DEV) {
    return {};
  }
  const headers: Record<string, string> = {};
  const userId = getCurrentUserId();
  if (userId) {
    headers["X-User-Id"] = userId;
  }
  const userRole = getCurrentUserRole();
  if (userRole) {
    headers["X-User-Role"] = userRole;
  }
  return headers;
};

/**
 * Xóa sạch toàn bộ phiên đăng nhập trong RAM, Axios headers và dọn key legacy nếu còn sót trong localStorage.
 */
export const clearAuthSession = () => {
  inMemoryAccessToken = null;
  inMemoryUserId = null;
  inMemoryUserRole = null;
  if (typeof window !== "undefined") {
    try {
      localStorage.removeItem(LEGACY_TOKEN_STORAGE_KEY);
      localStorage.removeItem(LEGACY_USER_ID_STORAGE_KEY);
      localStorage.removeItem(LEGACY_AUTH_STORAGE_KEY);
    } catch {}
  }
  delete axiosInstance.defaults.headers.common["Authorization"];
  delete axiosInstance.defaults.headers.common["X-User-Id"];
  delete axiosInstance.defaults.headers.common["X-User-Role"];
};

export const getCurrentUserId = (): string | null => {
  return inMemoryUserId;
};

export const registerUnauthorizedHandler = (handler: () => void) => {
  onUnauthorizedCallback = handler;
};

export const registerTokenRefreshHandler = (handler: (() => Promise<string | null>) | null) => {
  refreshAccessTokenHandler = handler;
};

export const refreshAccessToken = async (): Promise<string | null> => {
  if (!refreshAccessTokenHandler) {
    return null;
  }
  if (!refreshInFlightPromise) {
    refreshInFlightPromise = refreshAccessTokenHandler()
      .catch(() => null)
      .finally(() => {
        refreshInFlightPromise = null;
      });
  }
  return refreshInFlightPromise;
};

/**
 * Wrapper cho raw `fetch` (SSE / binary blob) bảo đảm đính kèm `credentials: "include"`,
 * header `Authorization` hiện hành và tự retry 1 lần qua `refreshAccessToken()` khi gặp 401.
 */
export const fetchWithAuthRetry = async (
  input: RequestInfo | URL,
  init: RequestInit = {}
): Promise<Response> => {
  const buildHeaders = (tokenOverride?: string | null) => {
    const headers = new Headers(init.headers);
    const activeToken = tokenOverride ?? getAccessToken();
    if (activeToken && !headers.has("Authorization")) {
      headers.set("Authorization", `Bearer ${activeToken}`);
    } else if (tokenOverride) {
      headers.set("Authorization", `Bearer ${tokenOverride}`);
    }
    return headers;
  };

  let response = await fetch(input, {
    ...init,
    credentials: "include",
    headers: buildHeaders(),
  });

  if (response.status === 401 && !isLoggingOutSession) {
    const refreshed = await refreshAccessToken();
    if (refreshed) {
      response = await fetch(input, {
        ...init,
        credentials: "include",
        headers: buildHeaders(refreshed),
      });
    }
  }
  return response;
};

export const handleUnauthorizedSession = () => {
  if (isHandlingUnauthorized) return;

  const hadSession = Boolean(inMemoryAccessToken || inMemoryUserId || inMemoryUserRole);

  isHandlingUnauthorized = true;
  try {
    clearAuthSession();
    if (hadSession && onUnauthorizedCallback) {
      onUnauthorizedCallback();
    }
  } finally {
    setTimeout(() => {
      isHandlingUnauthorized = false;
    }, 500);
  }
};

/**
 * Helper chuẩn hóa URL tài nguyên tĩnh (logo công ty, file upload).
 * - Nếu là URL tuyệt đối (http://, https://, blob:, data:) thì giữ nguyên.
 * - Nếu là đường dẫn tương đối:
 *   + Nếu VITE_API_BASE_URL là URL tuyệt đối: ghép với origin của VITE_API_BASE_URL.
 *   + Nếu VITE_API_BASE_URL là đường dẫn tương đối (qua proxy/gateway): dùng chính nó.
 *   + Nếu VITE_API_BASE_URL không được cấu hình: mặc định ghép với origin window.location.origin.
 */
const SAFE_DATA_IMAGE_RE = /^data:image\/(?:png|jpeg|jpg|webp|gif);base64,[a-zA-Z0-9+/=]+$/i;

function hasControlChar(value: string): boolean {
  for (let i = 0; i < value.length; i += 1) {
    const code = value.charCodeAt(i);
    if (code < 32 || code === 127) {
      return true;
    }
  }
  return false;
}

export function resolveAssetUrl(path: string | null | undefined): string {
  if (!path) return "";
  const trimmed = path.trim();
  if (!trimmed || hasControlChar(trimmed)) return "";
  if (/^data:/i.test(trimmed)) {
    return SAFE_DATA_IMAGE_RE.test(trimmed) ? trimmed : "";
  }
  if (/^https?:\/\//i.test(trimmed) || trimmed.startsWith("blob:")) {
    return trimmed;
  }
  if (trimmed.startsWith("//") || /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(trimmed)) {
    return "";
  }
  const normalizedPath = trimmed.startsWith("/") ? trimmed : `/${trimmed}`;
  const rawBaseUrl = import.meta.env.VITE_API_BASE_URL;

  if (rawBaseUrl) {
    if (/^https?:\/\//i.test(rawBaseUrl)) {
      try {
        const parsed = new URL(rawBaseUrl);
        return `${parsed.origin}${normalizedPath}`;
      } catch {
        // Fallback below
      }
    } else {
      return normalizedPath;
    }
  }

  const defaultOrigin = typeof window !== "undefined" ? window.location.origin : "";
  return `${defaultOrigin}${normalizedPath}`;
}

/**
 * Khởi tạo Axios Instance chính
 */
export const axiosInstance: AxiosInstance = axios.create({
  baseURL: "/api/v1",
  timeout: 30000,
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
  },
});

// -------------------------------------------------------------
// REQUEST INTERCEPTOR: Gắn Token & Request Header
// -------------------------------------------------------------
axiosInstance.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    // Để trình duyệt tự sinh boundary cho multipart/form-data
    if (typeof FormData !== "undefined" && config.data instanceof FormData) {
      config.headers.delete("Content-Type");
    }

    const requestUrl = config.url || "";
    const isMonitoringDelete =
      requestUrl.includes("/monitoring/session") && config.method?.toLowerCase() === "delete";
    const skipBearerHeader =
      isMonitoringDelete ||
      /\/auth\/(login|hr\/login|sso|refresh|logout|forgot-password|reset-password)/.test(
        requestUrl
      );
    const hasExplicitAuth = config.headers.has("Authorization");
    const token = getAccessToken();
    if (skipBearerHeader) {
      config.headers.delete("Authorization");
    } else if (!hasExplicitAuth && token) {
      config.headers.set("Authorization", `Bearer ${token}`);
    }

    const devHeaders = buildDevIdentityHeaders();
    for (const [key, value] of Object.entries(devHeaders)) {
      config.headers.set(key, value);
    }

    return config;
  },
  (error: AxiosError) => {
    return Promise.reject(error);
  }
);

const lastToastTimes = new Map<string, number>();
const TOAST_DEBOUNCE_MS = 1500;

function showDeduplicatedErrorToast(msg: string) {
  const now = Date.now();
  const lastTime = lastToastTimes.get(msg) || 0;
  if (now - lastTime < TOAST_DEBOUNCE_MS) {
    return;
  }
  lastToastTimes.set(msg, now);
  if (lastToastTimes.size > 20) {
    const cutoff = now - 5000;
    for (const [k, v] of lastToastTimes.entries()) {
      if (v < cutoff) lastToastTimes.delete(k);
    }
  }
  toast.error(msg);
}

// -------------------------------------------------------------
// RESPONSE INTERCEPTOR: Trích xuất Envelope & Bắt lỗi chuẩn tiếng Việt
// -------------------------------------------------------------
axiosInstance.interceptors.response.use(
  (response: AxiosResponse) => {
    const resData = response.data;
    // Nếu response đã đóng gói chuẩn Envelope { success: true, data: ... }
    if (resData && typeof resData === "object" && "success" in resData && "data" in resData) {
      return resData;
    }
    // Chuẩn hóa response thô (ví dụ từ Mock Server) về Envelope chuẩn
    return {
      success: true,
      statusCode: response.status,
      message: "Thao tác thành công",
      data: resData,
      timestamp: new Date().toISOString(),
    };
  },
  (error: AxiosError<ApiResponse<ApiErrorDetail>>) => {
    if (axios.isCancel(error) || error.code === "ERR_CANCELED") {
      return Promise.reject(error);
    }

    const originalRequest = error.config;
    const isSilent = originalRequest?.silentError === true || isLoggingOutSession;
    const skipRefresh = originalRequest?.skipAuthRefresh === true || isLoggingOutSession;
    const status = error.response?.status;
    const errorData = error.response?.data;

    let errorMessage = "Đã xảy ra lỗi không xác định, vui lòng thử lại sau";

    if (!error.response) {
      // Lỗi mất kết nối mạng hoặc không gọi được Gateway/Backend
      errorMessage = "Không thể kết nối đến máy chủ. Vui lòng kiểm tra đường truyền mạng";
      if (!isSilent) showDeduplicatedErrorToast(errorMessage);
      return Promise.reject(error);
    }

    const requestUrl = originalRequest?.url || "";
    const isAuthCredentialEndpoint =
      /\/auth\/(login|hr\/login|sso|refresh|logout|change-password|first-time-password|forgot-password|reset-password)/.test(
        requestUrl
      );

    // Tự động làm mới access token qua HttpOnly refresh cookie một lần (single-flight) khi gặp 401
    if (
      status === 401 &&
      !isAuthCredentialEndpoint &&
      !skipRefresh &&
      originalRequest &&
      !originalRequest._retry &&
      refreshAccessTokenHandler
    ) {
      originalRequest._retry = true;
      return refreshAccessToken().then((nextToken) => {
        if (nextToken) {
          originalRequest.headers.set("Authorization", `Bearer ${nextToken}`);
          return axiosInstance.request(originalRequest);
        }
        handleUnauthorizedSession();
        return Promise.reject(error);
      });
    }

    // Lấy message chuẩn từ Backend Envelope hoặc ProblemDetail và chuẩn hóa về tiếng Việt
    const errorDetail = (errorData as { detail?: string } | undefined)?.detail;
    const rawMessage = errorData?.message || errorDetail;
    errorMessage = localizeErrorMessage(rawMessage, status);

    if (errorData && typeof errorData === "object" && "message" in errorData) {
      errorData.message = errorMessage;
    }

    // Xử lý riêng mã 401 Unauthorized (bỏ qua các endpoint xác thực hoặc request khi đang đăng xuất)
    if (status === 401 && !isAuthCredentialEndpoint && !skipRefresh) {
      handleUnauthorizedSession();
    }

    // Hiển thị Toast tiếng Việt nếu không cấu hình silentError
    if (!isSilent) {
      // Nếu có lỗi validation theo từng field, hiển thị lỗi trường đầu tiên hoặc thông báo chung
      const rawFieldError = errorData?.data?.errors?.[0]?.message;
      const localizedFieldError = rawFieldError ? localizeErrorMessage(rawFieldError, status) : null;
      showDeduplicatedErrorToast(localizedFieldError || errorMessage);
    }

    return Promise.reject(error);
  }
);

// -------------------------------------------------------------
// WRAPPER HELPER: Cung cấp các hàm gọi API chuẩn Type
// -------------------------------------------------------------
export const api = {
  get<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<ApiResponse<T>> {
    return axiosInstance.get(url, config) as unknown as Promise<ApiResponse<T>>;
  },

  post<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<ApiResponse<T>> {
    return axiosInstance.post(url, data, config) as unknown as Promise<ApiResponse<T>>;
  },

  put<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<ApiResponse<T>> {
    return axiosInstance.put(url, data, config) as unknown as Promise<ApiResponse<T>>;
  },

  patch<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<ApiResponse<T>> {
    return axiosInstance.patch(url, data, config) as unknown as Promise<ApiResponse<T>>;
  },

  delete<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<ApiResponse<T>> {
    return axiosInstance.delete(url, config) as unknown as Promise<ApiResponse<T>>;
  },
};

export default api;

