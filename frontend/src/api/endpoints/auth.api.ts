import { api } from "../client";
import type { ApiResponse } from "../types/api";

export type Role = "CANDIDATE" | "HR" | "MENTOR" | "STAFF" | "ADMIN";

export interface UserProfile {
  id: string;
  email: string;
  fullName: string;
  role: Role;
  avatarUrl?: string;
  companyId?: string | number;
  mustChangePassword?: boolean;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface SsoLoginRequest {
  ticket: string;
}

export interface AuthResponseData {
  accessToken: string;
  tokenType?: string;
  expiresIn?: number;
  user: UserProfile;
}

export interface DemoAccount {
  role: Role;
  email: string;
  label: string;
}

export const DEMO_ACCOUNTS: DemoAccount[] = [
  { role: "CANDIDATE", email: "candidate1@rikkeijobs.test", label: "Ứng viên (Nguyễn Văn An)" },
  { role: "HR", email: "hr1@rikkeijobs.test", label: "Doanh nghiệp HR (Rikkeisoft)" },
  { role: "MENTOR", email: "mentor1@rikkeijobs.test", label: "Mentor (Phạm Minh Đức)" },
  { role: "STAFF", email: "staff1@rikkeijobs.test", label: "Cán bộ tuyển dụng" },
  { role: "ADMIN", email: "admin1@rikkeijobs.test", label: "Quản trị hệ thống" },
];

/**
 * Endpoints xác thực người dùng (auth-service)
 */
export const authApi = {
  /**
   * Lấy danh sách tài khoản demo phục vụ kiểm thử nhanh
   */
  getDemoAccounts(): Promise<ApiResponse<DemoAccount[]>> {
    return api.get<DemoAccount[]>("/auth/demo-accounts", { silentError: true });
  },

  /**
   * Đăng nhập HR / Cán bộ bằng email & mật khẩu
   */
  login(payload: LoginRequest): Promise<ApiResponse<AuthResponseData>> {
    return api.post<AuthResponseData>("/auth/login", payload);
  },

  /**
   * Đăng nhập SSO bằng vé dùng một lần từ Rikkei LMS
   */
  ssoLogin(payload: SsoLoginRequest): Promise<ApiResponse<AuthResponseData>> {
    return api.post<AuthResponseData>("/auth/sso", payload);
  },

  /**
   * Lấy thông tin người dùng đang đăng nhập
   */
  getMe(): Promise<ApiResponse<UserProfile>> {
    return api.get<UserProfile>("/auth/me");
  },

  /**
   * Quên mật khẩu (gửi link reset qua email)
   */
  forgotPassword(email: string): Promise<ApiResponse<null>> {
    return api.post<null>("/auth/forgot-password", { email });
  },

  /**
   * Đặt lại mật khẩu với token từ email
   */
  resetPassword(payload: { token: string; newPassword: string }): Promise<ApiResponse<null>> {
    return api.post<null>("/auth/reset-password", payload);
  },

  /**
   * Đổi mật khẩu (backend trả về JWT mới và thu hồi các token cũ)
   */
  changePassword(currentPassword: string, newPassword: string): Promise<ApiResponse<AuthResponseData | null>> {
    return api.post<AuthResponseData | null>("/auth/change-password", { currentPassword, newPassword });
  },

  /**
   * Đặt lại mật khẩu lần đầu (kích hoạt tài khoản khi mustChangePassword = true)
   * Không yêu cầu nhập lại mật khẩu tạm thời vừa đăng nhập; backend trả về JWT mới với mustChangePassword = false
   */
  firstTimePassword(newPassword: string): Promise<ApiResponse<AuthResponseData | null>> {
    return api.post<AuthResponseData | null>("/auth/first-time-password", { newPassword }, { silentError: true });
  },

  /**
   * Làm mới access token từ HttpOnly refresh cookie (không đọc/gửi token qua localStorage)
   */
  refresh(): Promise<ApiResponse<AuthResponseData>> {
    return api.post<AuthResponseData>("/auth/refresh", undefined, { silentError: true });
  },

  /**
   * Đăng xuất: thu hồi token phía backend và xóa HttpOnly refresh cookie
   */
  logout(): Promise<ApiResponse<null>> {
    return api.post<null>("/auth/logout", undefined, { silentError: true });
  },
};

