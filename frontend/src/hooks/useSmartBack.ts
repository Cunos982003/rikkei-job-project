import { useCallback } from "react";
import { useLocation, useNavigate } from "react-router-dom";

let sessionStartHistoryIdx = 0;
let sessionRouteTrail: string[] = [];

const IGNORED_TRAIL_PREFIXES = ["/login", "/reset-password", "/unauthorized"];

function isIgnoredTrailRoute(route: string): boolean {
  return !route || IGNORED_TRAIL_PREFIXES.some((prefix) => route.startsWith(prefix));
}

/**
 * Ghi nhận mốc history index & xóa lịch sử đường dẫn cũ khi bắt đầu/đăng xuất phiên làm việc
 * để nút "Quay lại" không lùi ngược sang phiên đăng nhập trước đó.
 */
export function markSessionHistoryBaseline(): void {
  sessionRouteTrail = [];
  if (typeof window === "undefined") return;
  const idx = (window.history.state as { idx?: number } | null)?.idx;
  sessionStartHistoryIdx = typeof idx === "number" ? idx : 0;
}

export function getSessionHistoryBaseline(): number {
  return sessionStartHistoryIdx;
}

/**
 * Ghi nhận lịch sử điều hướng trong phiên hiện tại (gọi từ MainLayout).
 */
export function recordSessionRoute(
  route: string,
  navigationType: "PUSH" | "REPLACE" | "POP" = "PUSH"
): void {
  if (isIgnoredTrailRoute(route)) return;

  if (navigationType === "REPLACE") {
    if (sessionRouteTrail.length === 0) {
      sessionRouteTrail = [route];
    } else {
      sessionRouteTrail[sessionRouteTrail.length - 1] = route;
    }
    return;
  }

  if (navigationType === "POP") {
    const existingIdx = sessionRouteTrail.lastIndexOf(route);
    if (existingIdx >= 0) {
      sessionRouteTrail = sessionRouteTrail.slice(0, existingIdx + 1);
    } else {
      sessionRouteTrail = [route];
    }
    return;
  }

  if (sessionRouteTrail[sessionRouteTrail.length - 1] !== route) {
    sessionRouteTrail.push(route);
    if (sessionRouteTrail.length > 50) {
      sessionRouteTrail = sessionRouteTrail.slice(-50);
    }
  }
}

/**
 * Quay lại đúng trang ngay trước đó trong lịch sử phiên hiện tại;
 * nếu mở trực tiếp URL (chưa có trang trước đó trong phiên), fallback về đường dẫn mặc định.
 */
export function useSmartBack(fallbackPath: string) {
  const navigate = useNavigate();
  const location = useLocation();

  return useCallback(() => {
    const currentFull = `${location.pathname}${location.search}`;
    const currentIdx = (window.history.state as { idx?: number } | null)?.idx ?? 0;

    let previousTrailRoute: string | null = null;
    if (sessionRouteTrail.length >= 2 && sessionRouteTrail[sessionRouteTrail.length - 1] === currentFull) {
      previousTrailRoute = sessionRouteTrail[sessionRouteTrail.length - 2];
    } else if (
      sessionRouteTrail.length >= 1 &&
      sessionRouteTrail[sessionRouteTrail.length - 1] !== currentFull
    ) {
      previousTrailRoute = sessionRouteTrail[sessionRouteTrail.length - 1];
    }

    if (currentIdx > sessionStartHistoryIdx && (previousTrailRoute || sessionRouteTrail.length === 0)) {
      navigate(-1);
      return;
    }

    if (previousTrailRoute) {
      navigate(previousTrailRoute);
      return;
    }

    navigate(fallbackPath);
  }, [navigate, fallbackPath, location.pathname, location.search]);
}
