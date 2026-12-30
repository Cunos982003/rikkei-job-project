import { useEffect, useRef } from "react";
import { Navigate, Outlet, useLocation } from "react-router-dom";
import { getAccessToken } from "../../api/client";
import { useAuthStore } from "../../store/useAuthStore";
import { ForceChangePasswordModal } from "./ForceChangePasswordModal";

interface ProtectedRouteProps {
  children?: React.ReactNode;
}

export function ProtectedRoute({ children }: ProtectedRouteProps) {
  const { isAuthenticated, isLoading, user, accessToken, skipNextRedirectFrom, fetchMe, logout } = useAuthStore();
  const location = useLocation();
  const attemptedTokenRef = useRef<string | null>(null);

  useEffect(() => {
    if (!isAuthenticated || user) {
      if (user) {
        attemptedTokenRef.current = null;
      }
      return;
    }

    const token = accessToken || getAccessToken();
    if (!token) {
      logout();
      return;
    }

    if (attemptedTokenRef.current === token) {
      return;
    }
    attemptedTokenRef.current = token;

    let cancelled = false;
    void fetchMe().finally(() => {
      if (cancelled) return;
      const latest = useAuthStore.getState();
      if (latest.isAuthenticated && !latest.user) {
        latest.logout();
      }
    });

    return () => {
      cancelled = true;
    };
  }, [accessToken, fetchMe, isAuthenticated, logout, user]);

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-background">
        <div className="flex flex-col items-center gap-3">
          <div className="w-8 h-8 rounded-full border-2 border-primary border-t-transparent animate-spin" />
          <p className="text-xs text-muted font-medium">Đang kiểm tra quyền truy cập...</p>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    if (skipNextRedirectFrom) {
      return <Navigate to="/login" replace />;
    }
    // Lưu lại vị trí định truy cập để sau khi đăng nhập xong redirect trở lại
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (!user) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-background">
        <div className="flex flex-col items-center gap-3">
          <div className="w-8 h-8 rounded-full border-2 border-primary border-t-transparent animate-spin" />
          <p className="text-xs text-muted font-medium">Đang tải thông tin người dùng...</p>
        </div>
      </div>
    );
  }

  if (user.mustChangePassword) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-background p-4">
        <ForceChangePasswordModal isOpen />
        <p className="text-sm text-muted text-center">
          Vui lòng thiết lập mật khẩu mới lần đầu để tiếp tục truy cập hệ thống.
        </p>
      </div>
    );
  }

  return children ? <>{children}</> : <Outlet />;
}
