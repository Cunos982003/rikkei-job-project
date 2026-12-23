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

function routeMatchesAnySuffix(route: string, excludeSuffixes?: string[]): boolean {
  if (!excludeSuffixes || excludeSuffixes.length === 0) return false;
  const pathOnly = route.split("?")[0] || route;
  return excludeSuffixes.some((suffix) => pathOnly.endsWith(suffix));
}

export interface UseSmartBackOptions {
  excludeSuffixes?: string[];
}

/**
 * Quay lại đúng trang ngay trước đó trong lịch sử phiên hiện tại;
 * tránh vòng lặp với route con (/edit, /board...) khi truyền excludeSuffixes và tránh PUSH vòng tròn ở fallback.
 */
export function useSmartBack(fallbackPath: string, options?: UseSmartBackOptions) {
  const navigate = useNavigate();
  const location = useLocation();
  const excludeSuffixes = options?.excludeSuffixes;

  return useCallback(() => {
    const currentFull = `${location.pathname}${location.search}`;
    const currentIdx = (window.history.state as { idx?: number } | null)?.idx ?? 0;

    // Tìm chỉ số đứng ngay trước trang hiện tại (hoặc cuối trail nếu hiện tại chưa nằm cuối trail)
    let searchStartIdx = sessionRouteTrail.length - 1;
    if (searchStartIdx >= 0 && sessionRouteTrail[searchStartIdx] === currentFull) {
      searchStartIdx -= 1;
    }

    const immediatePrevious = searchStartIdx >= 0 ? sessionRouteTrail[searchStartIdx] : null;
    const immediateIsExcluded =
      immediatePrevious !== null && routeMatchesAnySuffix(immediatePrevious, excludeSuffixes);

    let targetTrailIndex = -1;
    for (let i = searchStartIdx; i >= 0; i--) {
      const candidate = sessionRouteTrail[i];
      if (candidate !== currentFull && !routeMatchesAnySuffix(candidate, excludeSuffixes)) {
        targetTrailIndex = i;
        break;
      }
    }
    const previousTrailRoute = targetTrailIndex >= 0 ? sessionRouteTrail[targetTrailIndex] : null;

    if (
      currentIdx > sessionStartHistoryIdx &&
      !immediateIsExcluded &&
      (previousTrailRoute || sessionRouteTrail.length === 0)
    ) {
      navigate(-1);
      return;
    }

    if (previousTrailRoute) {
      // Cắt ngắn trail và dùng replace: true để không PUSH thêm cặp A <-> B gây vòng lặp vô tận
      sessionRouteTrail = sessionRouteTrail.slice(0, targetTrailIndex + 1);
      navigate(previousTrailRoute, { replace: true });
      return;
    }

    sessionRouteTrail = [fallbackPath];
    navigate(fallbackPath, { replace: true });
  }, [navigate, fallbackPath, location.pathname, location.search, excludeSuffixes]);
}
