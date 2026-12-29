import { toSafeExternalUrl } from "../../utils/jobSafety";

export function resolveMeetRoomHref(
  meetUrl?: string | null,
  scheduleId?: string | null
): string {
  const raw = (meetUrl || "").trim();
  if (raw.startsWith("/interviews/room/")) {
    return raw;
  }
  const internalMatch = raw.match(/\/interviews\/room\/[a-zA-Z0-9-]+/);
  if (internalMatch) {
    return internalMatch[0];
  }
  if (raw.includes("meet.rikkei.edu.vn") && scheduleId) {
    return `/interviews/room/${scheduleId}`;
  }
  if (raw) {
    return toSafeExternalUrl(raw) || (scheduleId ? `/interviews/room/${scheduleId}` : "#");
  }
  return scheduleId ? `/interviews/room/${scheduleId}` : "#";
}

export function isInternalMeetHref(href: string): boolean {
  return href.startsWith("/interviews/room/");
}

export const MEET_ROOM_RETURN_MESSAGE = "RIKKEI_MEET_RETURN";

export function buildShareableMeetUrl(
  meetUrl?: string | null,
  scheduleId?: string | null
): string {
  const href = resolveMeetRoomHref(meetUrl, scheduleId);
  if (isInternalMeetHref(href) && typeof window !== "undefined") {
    return `${window.location.origin}${href}`;
  }
  return href;
}

export function openMeetRoomWindow(
  href: string,
  scheduleId?: string | null
): boolean {
  if (typeof window === "undefined" || !href || href === "#") {
    return false;
  }
  const windowName = scheduleId
    ? `rikkei-meet-${scheduleId.replace(/[^a-zA-Z0-9_-]/g, "")}`
    : "rikkei-meet-room";
  const availWidth = window.screen?.availWidth || 1280;
  const availHeight = window.screen?.availHeight || 800;
  const width = Math.min(1366, Math.max(1024, Math.floor(availWidth * 0.9)));
  const height = Math.min(860, Math.max(700, Math.floor(availHeight * 0.88)));
  const left = Math.max(0, Math.floor((availWidth - width) / 2));
  const top = Math.max(0, Math.floor((availHeight - height) / 2));
  const features = `popup=yes,width=${width},height=${height},left=${left},top=${top},resizable=yes,scrollbars=yes`;
  const popup = window.open(href, windowName, features);
  if (popup) {
    popup.focus();
    return true;
  }
  return false;
}

export function closeMeetRoomOrNavigate(
  backPath: string,
  navigate: (path: string) => void
): void {
  if (typeof window !== "undefined") {
    try {
      if (window.opener && !window.opener.closed) {
        window.opener.postMessage(
          { type: MEET_ROOM_RETURN_MESSAGE, backPath },
          window.location.origin
        );
        window.opener.focus();
        window.close();
        window.setTimeout(() => {
          if (!window.closed) {
            navigate(backPath);
          }
        }, 400);
        return;
      }
    } catch {
      // Cross-origin opener or blocked by browser; fallback to in-tab navigation
    }
  }
  navigate(backPath);
}
