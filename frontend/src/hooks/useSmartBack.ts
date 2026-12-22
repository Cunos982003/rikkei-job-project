import { useCallback } from "react";
import { useNavigate } from "react-router-dom";

let sessionStartHistoryIdx = 0;

/**
 * Ghi nhận mốc history index hiện tại khi bắt đầu/đăng xuất phiên làm việc
 * để nút "Quay lại" không lùi ngược sang phiên đăng nhập trước đó.
 */
export function markSessionHistoryBaseline(): void {
  if (typeof window === "undefined") return;
  const idx = (window.history.state as { idx?: number } | null)?.idx;
  sessionStartHistoryIdx = typeof idx === "number" ? idx : 0;
}

export function getSessionHistoryBaseline(): number {
  return sessionStartHistoryIdx;
}

/**
 * Quay lại đúng trang ngay trước đó trong lịch sử phiên hiện tại;
 * nếu mở trực tiếp URL (chưa có trang trước đó trong phiên), fallback về đường dẫn mặc định.
 */
export function useSmartBack(fallbackPath: string) {
  const navigate = useNavigate();

  return useCallback(() => {
    const currentIdx = (window.history.state as { idx?: number } | null)?.idx ?? 0;
    if (currentIdx > sessionStartHistoryIdx) {
      navigate(-1);
      return;
    }
    navigate(fallbackPath);
  }, [navigate, fallbackPath]);
}
