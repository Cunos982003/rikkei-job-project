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
    return raw;
  }
  return scheduleId ? `/interviews/room/${scheduleId}` : "#";
}

export function isInternalMeetHref(href: string): boolean {
  return href.startsWith("/interviews/room/");
}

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
