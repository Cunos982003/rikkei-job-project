import { create } from "zustand";
import apiClient, {
  getAccessToken,
  setAccessToken,
  setCurrentUserId,
  setCurrentUserRole,
  setLoggingOutSession,
  clearAuthSession,
  registerUnauthorizedHandler,
  registerTokenRefreshHandler,
} from "../api/client";
import { syncMonitoringUserContext } from "../lib/monitoring";
import { authApi, type Role, type UserProfile, type AuthResponseData } from "../api/endpoints/auth.api";
import { notificationApi } from "../api/endpoints/notification.api";
import { queryClient } from "../lib/queryClient";
import { markSessionHistoryBaseline } from "../hooks/useSmartBack";

export const normalizeRole = (role?: string): Role => {
  if (!role) return "CANDIDATE";
  const clean = role.replace(/^ROLE_/, "").toUpperCase();
  if (["CANDIDATE", "HR", "MENTOR", "STAFF", "ADMIN"].includes(clean)) {
    return clean as Role;
  }
  return "CANDIDATE";
};

export const normalizeUser = (user: UserProfile): UserProfile => {
  return {
    ...user,
    role: normalizeRole(user.role),
  };
};

interface AuthState {
  user: UserProfile | null;
  accessToken: string | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  skipNextRedirectFrom: boolean;

  // Real API Actions
  login: (email: string, password: string) => Promise<AuthResponseData>;
  ssoLogin: (ticket: string) => Promise<AuthResponseData>;
  bootstrapSession: () => Promise<boolean>;
  refreshSession: () => Promise<string | null>;
  setSession: (accessToken: string, user: UserProfile) => void;
  refreshTokenAndUser: (accessToken: string, user?: Partial<UserProfile>) => void;
  fetchMe: () => Promise<void>;
  logout: (options?: { skipPresenceOffline?: boolean }) => void;
  updateUser: (partial: Partial<UserProfile>) => void;

  // Role Checks
  hasRole: (role: Role | Role[]) => boolean;
  isCandidate: () => boolean;
  isHr: () => boolean;
  isMentor: () => boolean;
  isStaff: () => boolean;
  isAdmin: () => boolean;
}

export const useAuthStore = create<AuthState>()((set, get) => ({
  user: null,
  accessToken: null,
  isAuthenticated: false,
  isLoading: false,
  skipNextRedirectFrom: false,

  login: async (email, password) => {
    setLoggingOutSession(false);
    set({ isLoading: true });
    try {
      // Xóa sạch session, token và cache query cũ trước khi thiết lập session mới
      clearAuthSession();
      queryClient.clear();
      markSessionHistoryBaseline();
      const res = await authApi.login({ email, password });
      const data = res.data;
      const token = data.accessToken;
      const user = normalizeUser(data.user);

      setAccessToken(token);
      setCurrentUserId(user.id);
      setCurrentUserRole(user.role);
      syncMonitoringUserContext(user);
      set({
        user,
        accessToken: token,
        isAuthenticated: true,
        isLoading: false,
      });

      return data;
    } catch (error) {
      set({ isLoading: false });
      throw error;
    }
  },

  ssoLogin: async (ticket) => {
    setLoggingOutSession(false);
    set({ isLoading: true });
    try {
      // Xóa sạch session, token và cache query cũ trước khi thiết lập session mới
      clearAuthSession();
      queryClient.clear();
      markSessionHistoryBaseline();
      const res = await authApi.ssoLogin({ ticket });
      const data = res.data;
      const token = data.accessToken;
      const user = normalizeUser(data.user);

      setAccessToken(token);
      setCurrentUserId(user.id);
      setCurrentUserRole(user.role);
      syncMonitoringUserContext(user);
      set({
        user,
        accessToken: token,
        isAuthenticated: true,
        isLoading: false,
      });

      return data;
    } catch (error) {
      set({ isLoading: false });
      throw error;
    }
  },

  refreshSession: async () => {
    try {
      const res = await authApi.refresh();
      const token = res?.data?.accessToken;
      const rawUser = res?.data?.user;
      if (!token || !rawUser) {
        return null;
      }
      const user = normalizeUser(rawUser);
      setAccessToken(token);
      setCurrentUserId(user.id);
      setCurrentUserRole(user.role);
      syncMonitoringUserContext(user);
      set({
        user,
        accessToken: token,
        isAuthenticated: true,
      });
      return token;
    } catch {
      return null;
    }
  },

  bootstrapSession: async () => {
    if (get().isAuthenticated && get().accessToken && get().user) {
      return true;
    }
    set({ isLoading: true });
    const token = await get().refreshSession();
    set({ isLoading: false });
    return Boolean(token);
  },

  setSession: (token, rawUser) => {
    clearAuthSession();
    queryClient.clear();
    markSessionHistoryBaseline();
    const user = normalizeUser(rawUser);
    setAccessToken(token);
    setCurrentUserId(user.id);
    setCurrentUserRole(user.role);
    syncMonitoringUserContext(user);
    set({
      user,
      accessToken: token,
      isAuthenticated: true,
      isLoading: false,
      skipNextRedirectFrom: false,
    });
  },

  refreshTokenAndUser: (token, partialUser) => {
    setAccessToken(token);
    const currentUser = get().user;
    const mergedUser =
      partialUser && currentUser
        ? normalizeUser({ ...currentUser, ...partialUser })
        : partialUser && partialUser.id
          ? normalizeUser(partialUser as UserProfile)
          : currentUser;
    if (mergedUser) {
      setCurrentUserId(mergedUser.id);
      setCurrentUserRole(mergedUser.role);
      syncMonitoringUserContext(mergedUser);
    }
    set({
      accessToken: token,
      user: mergedUser,
      isAuthenticated: true,
    });
  },

  fetchMe: async () => {
    try {
      const res = await authApi.getMe();
      const user = normalizeUser(res.data);
      setCurrentUserId(user.id);
      setCurrentUserRole(user.role);
      syncMonitoringUserContext(user);
      set({ user, isAuthenticated: true });
    } catch {
      // Lỗi 401 được interceptor xử lý tự động (refresh hoặc logout)
    }
  },

  logout: (options) => {
    // Khóa mọi luồng auto-refresh 401 & đánh dấu bỏ qua redirect về trang cũ trước khi xóa session
    const hadSession = Boolean(get().isAuthenticated || get().accessToken || get().user || getAccessToken());
    const currentToken = get().accessToken || getAccessToken();
    setLoggingOutSession(true);
    set({
      user: null,
      accessToken: null,
      isAuthenticated: false,
      isLoading: false,
      skipNextRedirectFrom: hadSession || get().skipNextRedirectFrom,
    });
    if (currentToken && !options?.skipPresenceOffline) {
      void notificationApi.markOffline(currentToken).catch(() => {});
    }
    void apiClient
      .delete("/monitoring/session", { silentError: true, skipAuthRefresh: true })
      .catch(() => {});
    void authApi.logout().catch(() => {});
    clearAuthSession();
    syncMonitoringUserContext(null);
    markSessionHistoryBaseline();
    queryClient.clear();
  },

  updateUser: (partial) => {
    const currentUser = get().user;
    if (!currentUser) return;
    const updated = normalizeUser({ ...currentUser, ...partial });
    setCurrentUserRole(updated.role);
    set({ user: updated });
  },

  hasRole: (role) => {
    const currentUser = get().user;
    if (!currentUser) return false;
    const userRole = normalizeRole(currentUser.role);
    if (Array.isArray(role)) {
      return role.map(normalizeRole).includes(userRole);
    }
    return userRole === normalizeRole(role);
  },

  isCandidate: () => normalizeRole(get().user?.role) === "CANDIDATE",
  isHr: () => normalizeRole(get().user?.role) === "HR",
  isMentor: () => normalizeRole(get().user?.role) === "MENTOR",
  isStaff: () => normalizeRole(get().user?.role) === "STAFF",
  isAdmin: () => normalizeRole(get().user?.role) === "ADMIN",
}));

registerTokenRefreshHandler(() => useAuthStore.getState().refreshSession());

// Đăng ký tự động logout khi nhận mã HTTP 401 không thể refresh từ backend/gateway
registerUnauthorizedHandler(() => {
  useAuthStore.getState().logout({ skipPresenceOffline: true });
});
