import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuthStore, normalizeRole } from "../../store/useAuthStore";
import type { Role } from "../../api/endpoints/auth.api";

interface RoleGuardProps {
  allowedRoles: Role[];
  children?: React.ReactNode;
}

export function RoleGuard({ allowedRoles, children }: RoleGuardProps) {
  const { user, isAuthenticated, skipNextRedirectFrom } = useAuthStore();
  const location = useLocation();

  if (!isAuthenticated) {
    if (skipNextRedirectFrom) {
      return <Navigate to="/login" replace />;
    }
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  // Đợi ProtectedRoute hoàn tất fetchMe()/logout() nếu phiên có token nhưng chưa có user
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

  const userRole = normalizeRole(user.role);
  const normalizedAllowedRoles = allowedRoles.map((r) => normalizeRole(r));

  if (!normalizedAllowedRoles.includes(userRole)) {
    return <Navigate to="/unauthorized" replace />;
  }

  return children ? <>{children}</> : <Outlet />;
}
