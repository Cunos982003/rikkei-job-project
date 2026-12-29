import { Suspense, useEffect, useRef } from "react";
import { Outlet, useLocation, useNavigationType } from "react-router-dom";
import { AppHeader } from "../components/layout/AppHeader";
import { Footer } from "../components/layout/Footer";
import { RouteLoadingFallback } from "../components/feedback/RouteLoadingFallback";
import { useAutoReadNotificationsByRoute } from "../hooks/useAutoReadNotificationsByRoute";
import { recordSessionRoute } from "../hooks/useSmartBack";

export function MainLayout() {
  const { pathname, search } = useLocation();
  const navigationType = useNavigationType();
  const mainRef = useRef<HTMLElement>(null);

  useAutoReadNotificationsByRoute();

  useEffect(() => {
    recordSessionRoute(`${pathname}${search}`, navigationType);
  }, [pathname, search, navigationType]);

  useEffect(() => {
    mainRef.current?.scrollTo({ top: 0, behavior: "auto" });
    window.scrollTo(0, 0);
  }, [pathname]);

  return (
    <div className="h-[100dvh] flex flex-col bg-background text-foreground antialiased selection:bg-primary-light selection:text-primary overflow-hidden">
      {/* 1. Header / Top Navigation (Thanh điều hướng trên cùng chuẩn hóa cho mọi vai trò: Candidate, HR, Staff, Admin, Mentor) */}
      <AppHeader />

      {/* 2. Main Workspace (Full-width, tối ưu khoảng đệm để ưu tiên hiển thị dữ liệu) */}
      <div className="flex-1 flex overflow-hidden min-h-0">
        <main ref={mainRef} className="flex-1 flex flex-col overflow-y-auto min-h-0 min-w-0 bg-background">
          <div className="flex-1 w-full max-w-[1600px] mx-auto p-3 sm:p-4 lg:p-5">
            <Suspense fallback={<RouteLoadingFallback />}>
              <Outlet />
            </Suspense>
          </div>

          <Footer />
        </main>
      </div>
    </div>
  );
}
