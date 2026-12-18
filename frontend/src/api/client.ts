import axios, {
  AxiosError,
  type AxiosInstance,
  type InternalAxiosRequestConfig,
  type AxiosRequestConfig,
  type AxiosResponse,
} from "axios";
import { toast } from "sonner";
import type { ApiResponse, CustomRequestConfig, ApiErrorDetail } from "./types/api";

declare module "axios" {
  export interface AxiosRequestConfig extends CustomRequestConfig {}
  export interface InternalAxiosRequestConfig extends CustomRequestConfig {}
}

const TOKEN_STORAGE_KEY = "rikkei_access_token";
const USER_ID_STORAGE_KEY = "rikkei_user_id";
const AUTH_STORAGE_KEY = "rikkei_auth_storage";

export const getCurrentUserRole = (): string | null => {
  if (typeof window === "undefined") return null;
  try {
    const stored = localStorage.getItem(AUTH_STORAGE_KEY);
    if (!stored) return null;
    const parsed = JSON.parse(stored);
    return parsed.state?.user?.role || null;
  } catch {
    return null;
  }
};

let inMemoryAccessToken: string | null =
  typeof window !== "undefined" ? localStorage.getItem(TOKEN_STORAGE_KEY) : null;
let inMemoryUserId: string | null =
  typeof window !== "undefined" ? localStorage.getItem(USER_ID_STORAGE_KEY) : null;
let onUnauthorizedCallback: (() => void) | null = null;
let isHandlingUnauthorized = false;

export const setAccessToken = (token: string | null) => {
  inMemoryAccessToken = token;
  if (token) {
    isHandlingUnauthorized = false;
  }
  if (typeof window !== "undefined") {
    if (token) {
      try {
        localStorage.setItem(TOKEN_STORAGE_KEY, token);
      } catch {}
    } else {
      try {
        localStorage.removeItem(TOKEN_STORAGE_KEY);
      } catch {}
    }
  }
  if (token) {
    axiosInstance.defaults.headers.common["Authorization"] = `Bearer ${token}`;
  } else {
    delete axiosInstance.defaults.headers.common["Authorization"];
  }
};

export const getAccessToken = (): string | null => {
  if (inMemoryAccessToken) return inMemoryAccessToken;
  if (typeof window !== "undefined") {
    try {
      inMemoryAccessToken = localStorage.getItem(TOKEN_STORAGE_KEY);
      return inMemoryAccessToken;
    } catch {}
  }
  return null;
};

/**
 * Các service nội bộ (profile-service, evidence-service...) xác định danh tính
 * qua header X-User-Id do gateway truyền xuống, không đọc JWT.
 */
export const setCurrentUserId = (userId: string | null) => {
  inMemoryUserId = userId;
  if (typeof window !== "undefined") {
    if (userId) {
      try {
        localStorage.setItem(USER_ID_STORAGE_KEY, userId);
      } catch {}
    } else {
      try {
        localStorage.removeItem(USER_ID_STORAGE_KEY);
      } catch {}
    }
  }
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
 * Xóa sạch toàn bộ phiên đăng nhập (Access Token, User ID, Storage và Axios Headers)
 * khi người dùng Đăng xuất để đảm bảo không còn sót lại dữ liệu/token của tài khoản cũ.
 */
export const clearAuthSession = () => {
  inMemoryAccessToken = null;
  inMemoryUserId = null;
  if (typeof window !== "undefined") {
    try {
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      localStorage.removeItem(USER_ID_STORAGE_KEY);
      localStorage.removeItem(AUTH_STORAGE_KEY);
    } catch {}
  }
  delete axiosInstance.defaults.headers.common["Authorization"];
  delete axiosInstance.defaults.headers.common["X-User-Id"];
  delete axiosInstance.defaults.headers.common["X-User-Role"];
};

export const getCurrentUserId = (): string | null => {
  if (inMemoryUserId) return inMemoryUserId;
  if (typeof window !== "undefined") {
    try {
      inMemoryUserId = localStorage.getItem(USER_ID_STORAGE_KEY);
      return inMemoryUserId;
    } catch {}
  }
  return null;
};

export const registerUnauthorizedHandler = (handler: () => void) => {
  onUnauthorizedCallback = handler;
};

export const handleUnauthorizedSession = () => {
  if (isHandlingUnauthorized) return;

  const hadSession = Boolean(
    inMemoryAccessToken ||
      inMemoryUserId ||
      (typeof window !== "undefined" &&
        (localStorage.getItem(TOKEN_STORAGE_KEY) || localStorage.getItem(AUTH_STORAGE_KEY)))
  );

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
export function resolveAssetUrl(path: string | null | undefined): string {
  if (!path) return "";
  if (/^https?:\/\//i.test(path) || path.startsWith("data:") || path.startsWith("blob:")) {
    return path;
  }
  const normalizedPath = path.startsWith("/") ? path : `/${path}`;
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

    const token = getAccessToken();
    if (token) {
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

    const isSilent = error.config?.silentError === true;
    const status = error.response?.status;
    const errorData = error.response?.data;

    let errorMessage = "Đã xảy ra lỗi không xác định, vui lòng thử lại sau";

    if (!error.response) {
      // Lỗi mất kết nối mạng hoặc không gọi được Gateway/Backend
      errorMessage = "Không thể kết nối đến máy chủ. Vui lòng kiểm tra đường truyền mạng";
      if (!isSilent) showDeduplicatedErrorToast(errorMessage);
      return Promise.reject(error);
    }

    // Lấy message chuẩn từ Backend Envelope hoặc ProblemDetail nếu có
    const errorDetail = (errorData as { detail?: string } | undefined)?.detail;
    if (errorData?.message) {
      errorMessage = errorData.message;
    } else if (errorDetail) {
      errorMessage = errorDetail;
    } else {
      switch (status) {
        case 400:
          errorMessage = "Dữ liệu yêu cầu không hợp lệ hoặc sai định dạng";
          break;
        case 401:
          errorMessage = "Phiên đăng nhập đã hết hạn hoặc bạn chưa được xác thực";
          break;
        case 403:
          errorMessage = "Bạn không có quyền thực hiện thao tác này";
          break;
        case 404:
          errorMessage = "Không tìm thấy dữ liệu yêu cầu hoặc dữ liệu đã bị xóa";
          break;
        case 409:
          errorMessage = "Dữ liệu đã tồn tại hoặc đang bị xung đột trạng thái";
          break;
        case 422:
          errorMessage = "Không thể thực hiện thao tác do vi phạm điều kiện nghiệp vụ";
          break;
        case 429:
          errorMessage = "Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau ít phút";
          break;
        case 500:
        case 502:
        case 503:
          errorMessage = "Đã xảy ra sự cố trên hệ thống máy chủ, vui lòng thử lại sau";
          break;
      }
    }

    // Xử lý riêng mã 401 Unauthorized (bỏ qua các endpoint xác thực mật khẩu/login để tránh đá đăng xuất nhầm)
    const requestUrl = error.config?.url || "";
    const isAuthCredentialEndpoint =
      /\/auth\/(login|sso|change-password|first-time-password|forgot-password|reset-password)/.test(
        requestUrl
      );
    if (status === 401 && !isAuthCredentialEndpoint) {
      handleUnauthorizedSession();
    }

    // Hiển thị Toast tiếng Việt nếu không cấu hình silentError
    if (!isSilent) {
      // Nếu có lỗi validation theo từng field, hiển thị lỗi trường đầu tiên hoặc thông báo chung
      const firstFieldError = errorData?.data?.errors?.[0]?.message;
      showDeduplicatedErrorToast(firstFieldError || errorMessage);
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

