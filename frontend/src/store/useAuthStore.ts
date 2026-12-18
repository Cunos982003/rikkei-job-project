import { create } from "zustand";
import { persist, createJSONStorage } from "zustand/middleware";
import apiClient, { setAccessToken, setCurrentUserId, clearAuthSession, registerUnauthorizedHandler } from "../api/client";
import { syncMonitoringUserContext } from "../lib/monitoring";
import { authApi, type Role, type UserProfile, type AuthResponseData } from "../api/endpoints/auth.api";
import { queryClient } from "../lib/queryClient";

const AUTH_STORAGE_KEY = "rikkei_auth_storage";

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

  // Real API Actions
  login: (email: string, password: string) => Promise<AuthResponseData>;
  ssoLogin: (ticket: string) => Promise<AuthResponseData>;
  setSession: (accessToken: string, user: UserProfile) => void;
  refreshTokenAndUser: (accessToken: string, user?: Partial<UserProfile>) => void;
  fetchMe: () => Promise<void>;
  logout: () => void;
  updateUser: (partial: Partial<UserProfile>) => void;

  // Role Checks
  hasRole: (role: Role | Role[]) => boolean;
  isCandidate: () => boolean;
  isHr: () => boolean;
  isMentor: () => boolean;
  isStaff: () => boolean;
  isAdmin: () => boolean;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set, get) => ({
      user: null,
      accessToken: null,
      isAuthenticated: false,
      isLoading: false,

      login: async (email, password) => {
        set({ isLoading: true });
        try {
          // Xóa sạch session, token và cache query cũ trước khi thiết lập session mới
          clearAuthSession();
          queryClient.clear();
          const res = await authApi.login({ email, password });
          const data = res.data;
          const token = data.accessToken;
          const user = normalizeUser(data.user);

          setAccessToken(token);
          setCurrentUserId(user.id);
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
        set({ isLoading: true });
        try {
          // Xóa sạch session, token và cache query cũ trước khi thiết lập session mới
          clearAuthSession();
          queryClient.clear();
          const res = await authApi.ssoLogin({ ticket });
          const data = res.data;
          const token = data.accessToken;
          const user = normalizeUser(data.user);

          setAccessToken(token);
          setCurrentUserId(user.id);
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

      setSession: (token, rawUser) => {
        clearAuthSession();
        queryClient.clear();
        const user = normalizeUser(rawUser);
        setAccessToken(token);
        setCurrentUserId(user.id);
        syncMonitoringUserContext(user);
        set({
          user,
          accessToken: token,
          isAuthenticated: true,
          isLoading: false,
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
          syncMonitoringUserContext(user);
          set({ user, isAuthenticated: true });
        } catch {
          // Lỗi 401 được interceptor xử lý tự động
        }
      },

      logout: () => {
        // Xóa sạch toàn bộ token, session, cookie Grafana SSO, user ID, cached headers và TanStack Query cache
        void apiClient.delete("/monitoring/session").catch(() => {});
        clearAuthSession();
        syncMonitoringUserContext(null);
        queryClient.clear();
        set({
          user: null,
          accessToken: null,
          isAuthenticated: false,
          isLoading: false,
        });
      },

      updateUser: (partial) => {
        const currentUser = get().user;
        if (!currentUser) return;
        set({ user: normalizeUser({ ...currentUser, ...partial }) });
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
    }),
    {
      name: AUTH_STORAGE_KEY,
      storage: createJSONStorage(() => localStorage),
      partialize: (state) => ({
        user: state.user,
        accessToken: state.accessToken,
        isAuthenticated: state.isAuthenticated,
      }),
      onRehydrateStorage: () => (state) => {
        if (state?.accessToken) {
          setAccessToken(state.accessToken);
        }
        if (state?.user?.id) {
          setCurrentUserId(state.user.id);
        }
        if (state?.user) {
          syncMonitoringUserContext(state.user);
        }
      },
    }
  )
);

// Đăng ký tự động logout khi nhận mã HTTP 401 từ backend/gateway
registerUnauthorizedHandler(() => {
  useAuthStore.getState().logout();
});
