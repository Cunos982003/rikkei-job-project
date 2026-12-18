import { Suspense, useEffect, useRef } from "react";
import { Outlet, useLocation } from "react-router-dom";
import { AppHeader } from "../components/layout/AppHeader";
import { Footer } from "../components/layout/Footer";
import { ForceChangePasswordModal } from "../components/auth/ForceChangePasswordModal";
import { RouteLoadingFallback } from "../components/feedback/RouteLoadingFallback";
import { useAutoReadNotificationsByRoute } from "../hooks/useAutoReadNotificationsByRoute";
import { useAuthStore } from "../store/useAuthStore";

export function MainLayout() {
  const { user } = useAuthStore();
  const { pathname } = useLocation();
  const mainRef = useRef<HTMLElement>(null);

  useAutoReadNotificationsByRoute();

  useEffect(() => {
    mainRef.current?.scrollTo({ top: 0, behavior: "auto" });
    window.scrollTo(0, 0);
  }, [pathname]);

  const mustChangePassword = Boolean(user?.mustChangePassword);

  return (
    <div className="h-screen flex flex-col bg-background text-foreground antialiased selection:bg-primary-light selection:text-primary overflow-hidden">
      {/* Modal bắt buộc đổi mật khẩu lần đầu nếu tài khoản đang mang mật khẩu tạm */}
      <ForceChangePasswordModal isOpen={mustChangePassword} />

      {/* 1. Header / Top Navigation (Thanh điều hướng trên cùng chuẩn hóa kiểu TopCV cho mọi vai trò: Candidate, HR, Staff, Admin, Mentor) */}
      <AppHeader />

      {/* 2. Main Workspace (Full-width, thoáng đãng không còn Sidebar bên trái gây chật chội) */}
      <div className="flex-1 flex overflow-hidden min-h-0">
        <main ref={mainRef} className="flex-1 flex flex-col overflow-y-auto min-h-0 min-w-0 bg-slate-50/50">
          <div className="flex-1 w-full max-w-[1600px] mx-auto p-4 sm:p-6 lg:p-8">
            {mustChangePassword ? (
              <div className="min-h-[50vh] flex items-center justify-center text-center text-sm text-muted">
                Vui lòng thiết lập mật khẩu mới lần đầu để tiếp tục truy cập hệ thống.
              </div>
            ) : (
              <Suspense fallback={<RouteLoadingFallback />}>
                <Outlet />
              </Suspense>
            )}
          </div>

          <Footer />
        </main>
      </div>
    </div>
  );
}
