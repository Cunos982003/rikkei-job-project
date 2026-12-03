import type { InterviewSlotInput } from "@/api/endpoints/interviews.api";

export const WEEKDAY_LABELS = [
  "Thứ 2",
  "Thứ 3",
  "Thứ 4",
  "Thứ 5",
  "Thứ 6",
  "Thứ 7",
  "Chủ nhật",
] as const;

export interface SlotDraft {
  startAt: string;
  endAt: string;
}

export function getMonday(date: Date): Date {
  const d = new Date(date);
  const day = d.getDay();
  const diff = day === 0 ? -6 : 1 - day;
  d.setDate(d.getDate() + diff);
  d.setHours(0, 0, 0, 0);
  return d;
}

export function addDays(date: Date, days: number): Date {
  const d = new Date(date);
  d.setDate(d.getDate() + days);
  return d;
}

export function toDayKey(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(
    date.getDate()
  ).padStart(2, "0")}`;
}

export function formatTime(iso: string): string {
  return new Date(iso).toLocaleTimeString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function formatDayShort(date: Date): string {
  const dd = String(date.getDate()).padStart(2, "0");
  const mm = String(date.getMonth() + 1).padStart(2, "0");
  return `${dd}/${mm}`;
}

export function formatWeekRangeLabel(
  monday: Date,
  sunday: Date,
  isCurrentWeek = false
): string {
  const sameYear = monday.getFullYear() === sunday.getFullYear();
  const rangeText = sameYear
    ? `${formatDayShort(monday)}–${formatDayShort(sunday)}/${sunday.getFullYear()}`
    : `${formatDayShort(monday)}/${monday.getFullYear()}–${formatDayShort(sunday)}/${sunday.getFullYear()}`;
  return `Tuần ${rangeText}${isCurrentWeek ? " (hiện tại)" : ""}`;
}

export interface WeekOption {
  key: string;
  monday: Date;
  sunday: Date;
  label: string;
  isCurrent: boolean;
}

export function generateWeekOptions(
  currentMonday: Date,
  selectedMonday: Date,
  weeksBefore = 6,
  weeksAfter = 10
): WeekOption[] {
  const byKey = new Map<string, WeekOption>();
  const currentKey = toDayKey(currentMonday);

  const addOption = (mondayDate: Date) => {
    const normalized = getMonday(mondayDate);
    const key = toDayKey(normalized);
    if (byKey.has(key)) return;
    const sunday = addDays(normalized, 6);
    const isCurrent = key === currentKey;
    byKey.set(key, {
      key,
      monday: normalized,
      sunday,
      label: formatWeekRangeLabel(normalized, sunday, isCurrent),
      isCurrent,
    });
  };

  for (let offset = -weeksBefore; offset <= weeksAfter; offset++) {
    addOption(addDays(currentMonday, offset * 7));
  }
  addOption(selectedMonday);

  return Array.from(byKey.values()).sort(
    (a, b) => a.monday.getTime() - b.monday.getTime()
  );
}

export function toLocalDateTimeInput(d: Date = new Date()): string {
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}

export function createDefaultSlotDraft(hoursAhead = 24, durationMinutes = 60): SlotDraft {
  const start = new Date(Date.now() + hoursAhead * 60 * 60 * 1000);
  start.setMinutes(0, 0, 0);
  const end = new Date(start.getTime() + durationMinutes * 60 * 1000);
  return {
    startAt: toLocalDateTimeInput(start),
    endAt: toLocalDateTimeInput(end),
  };
}

export function createSlotDraftForDate(
  targetDate?: Date | null,
  durationMinutes = 60
): { draft: SlotDraft; adjustedFromPast: boolean } {
  if (!targetDate) {
    return {
      draft: createDefaultSlotDraft(24, durationMinutes),
      adjustedFromPast: false,
    };
  }

  const now = new Date();
  const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const targetStart = new Date(
    targetDate.getFullYear(),
    targetDate.getMonth(),
    targetDate.getDate()
  );

  if (targetStart.getTime() < todayStart.getTime()) {
    return {
      draft: createDefaultSlotDraft(24, durationMinutes),
      adjustedFromPast: true,
    };
  }

  if (targetStart.getTime() === todayStart.getTime()) {
    const start = new Date(now.getTime() + 60 * 60 * 1000);
    start.setMinutes(0, 0, 0);
    if (start.getTime() <= now.getTime() + 5 * 60 * 1000) {
      start.setHours(start.getHours() + 1);
    }
    const end = new Date(start.getTime() + durationMinutes * 60 * 1000);
    return {
      draft: {
        startAt: toLocalDateTimeInput(start),
        endAt: toLocalDateTimeInput(end),
      },
      adjustedFromPast: false,
    };
  }

  const start = new Date(
    targetDate.getFullYear(),
    targetDate.getMonth(),
    targetDate.getDate(),
    9,
    0,
    0,
    0
  );
  const end = new Date(start.getTime() + durationMinutes * 60 * 1000);
  return {
    draft: {
      startAt: toLocalDateTimeInput(start),
      endAt: toLocalDateTimeInput(end),
    },
    adjustedFromPast: false,
  };
}

export function validateAndBuildSlotInputs(
  drafts: SlotDraft[],
  nowMs: number = Date.now()
): { error?: string; slots?: InterviewSlotInput[] } {
  if (drafts.length < 1 || drafts.length > 5) {
    return { error: "Vui lòng đề xuất từ 1 đến 5 khung giờ" };
  }

  const parsed: { start: number; end: number }[] = [];
  for (let i = 0; i < drafts.length; i++) {
    const { startAt, endAt } = drafts[i];
    if (!startAt || !endAt) {
      return {
        error: `Khung giờ #${i + 1}: Vui lòng nhập đầy đủ thời gian bắt đầu và kết thúc`,
      };
    }
    const s = new Date(startAt).getTime();
    const en = new Date(endAt).getTime();
    if (Number.isNaN(s) || Number.isNaN(en)) {
      return { error: `Khung giờ #${i + 1}: Thời gian không hợp lệ` };
    }
    if (s <= nowMs) {
      return { error: `Khung giờ #${i + 1}: Thời gian bắt đầu phải ở trong tương lai` };
    }
    if ((en - s) / 60000 < 30) {
      return { error: `Khung giờ #${i + 1}: Thời lượng mỗi khung phải từ 30 phút trở lên` };
    }
    parsed.push({ start: s, end: en });
  }

  const sorted = [...parsed].sort((a, b) => a.start - b.start);
  for (let i = 1; i < sorted.length; i++) {
    if (sorted[i - 1].end > sorted[i].start) {
      return { error: "Các khung giờ đề xuất không được chồng chéo lên nhau" };
    }
  }

  return {
    slots: sorted.map((s) => ({
      startAt: new Date(s.start).toISOString(),
      endAt: new Date(s.end).toISOString(),
    })),
  };
}

export type ResponseDeadlineMode = "NONE" | "12H" | "24H" | "48H" | "CUSTOM";

export function resolveResponseDeadlineIso(
  mode: ResponseDeadlineMode,
  customLocalValue: string,
  nowMs: number = Date.now()
): { error?: string; responseDeadline?: string } {
  if (mode === "NONE") {
    return {};
  }
  if (mode === "12H") {
    return { responseDeadline: new Date(nowMs + 12 * 60 * 60 * 1000).toISOString() };
  }
  if (mode === "24H") {
    return { responseDeadline: new Date(nowMs + 24 * 60 * 60 * 1000).toISOString() };
  }
  if (mode === "48H") {
    return { responseDeadline: new Date(nowMs + 48 * 60 * 60 * 1000).toISOString() };
  }
  if (!customLocalValue) {
    return { error: "Vui lòng chọn thời hạn phản hồi hoặc chọn chế độ khác" };
  }
  const deadlineMs = new Date(customLocalValue).getTime();
  if (Number.isNaN(deadlineMs)) {
    return { error: "Thời hạn phản hồi không hợp lệ" };
  }
  if (deadlineMs <= nowMs) {
    return { error: "Thời hạn phản hồi phải ở trong tương lai" };
  }
  return { responseDeadline: new Date(deadlineMs).toISOString() };
}

export function isSlotSelectable(
  slot: { status: string; startAt: string },
  responseDeadline: string | null | undefined,
  nowMs: number
): boolean {
  if (slot.status !== "OPEN") return false;
  const startMs = new Date(slot.startAt).getTime();
  if (Number.isNaN(startMs) || startMs <= nowMs) return false;
  if (responseDeadline) {
    const deadlineMs = new Date(responseDeadline).getTime();
    if (!Number.isNaN(deadlineMs) && deadlineMs <= nowMs) return false;
  }
  return true;
}

export function formatRecordingDuration(seconds?: number | null): string {
  if (!seconds || seconds <= 0) return "—";
  const hrs = Math.floor(seconds / 3600);
  const mins = Math.floor((seconds % 3600) / 60);
  const secs = Math.floor(seconds % 60);
  const pad = (n: number) => String(n).padStart(2, "0");
  return hrs > 0 ? `${hrs}:${pad(mins)}:${pad(secs)}` : `${pad(mins)}:${pad(secs)}`;
}

export function formatRecordingSize(bytes?: number | null): string {
  if (!bytes || bytes <= 0) return "—";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}
