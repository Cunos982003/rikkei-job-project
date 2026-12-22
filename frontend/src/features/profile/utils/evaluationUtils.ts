export type FiveScaleValue = 1 | 2 | 3 | 4 | 5;

export const FIVE_SCALE_LEVELS: FiveScaleValue[] = [1, 2, 3, 4, 5];

export const FIVE_SCALE_LABELS: Record<FiveScaleValue, string> = {
  1: "Kém",
  2: "Chưa đạt",
  3: "Đạt",
  4: "Tốt",
  5: "Xuất sắc",
};

export const EVALUATION_CATEGORY_ORDER = [
  "Kiến thức chuyên môn",
  "Kỹ năng thực hành",
  "Kỹ năng mềm",
  "Thái độ làm việc",
] as const;

export function fiveScaleToScore(level: FiveScaleValue): number {
  return level * 20;
}

export function scoreToFiveScale(score100: number): number {
  const clamped = Math.max(0, Math.min(100, score100));
  return Math.round((clamped / 20) * 100) / 100;
}

export function scoreToFiveLevel(score100: number): FiveScaleValue {
  if (score100 >= 85) return 5;
  if (score100 >= 70) return 4;
  if (score100 >= 50) return 3;
  if (score100 >= 30) return 2;
  return 1;
}

export function computeWeightedAverage(
  items: ReadonlyArray<{ score?: number | null; weight?: number | null }>
): number | null {
  const valid = items.filter(
    (item): item is { score: number; weight?: number | null } =>
      typeof item.score === "number" && !Number.isNaN(item.score)
  );
  if (valid.length === 0) return null;
  const weightTotal = valid.reduce(
    (sum, item) => sum + (typeof item.weight === "number" && item.weight > 0 ? item.weight : 0),
    0
  );
  const raw =
    weightTotal > 0
      ? valid.reduce(
          (sum, item) =>
            sum + item.score * (typeof item.weight === "number" && item.weight > 0 ? item.weight : 0),
          0
        ) / weightTotal
      : valid.reduce((sum, item) => sum + item.score, 0) / valid.length;
  return Math.round(raw * 100) / 100;
}

export function groupCriteriaByCategory<T extends { category?: string | null }>(
  items: T[]
): Array<{ category: string; items: T[] }> {
  const groups = new Map<string, T[]>();
  for (const item of items) {
    const key = item.category?.trim() || "Tiêu chí đánh giá";
    const list = groups.get(key) ?? [];
    list.push(item);
    groups.set(key, list);
  }

  const orderedKeys: string[] = [];
  for (const std of EVALUATION_CATEGORY_ORDER) {
    if (groups.has(std)) orderedKeys.push(std);
  }
  for (const key of groups.keys()) {
    if (!orderedKeys.includes(key)) orderedKeys.push(key);
  }
  return orderedKeys.map((category) => ({
    category,
    items: groups.get(category) ?? [],
  }));
}

export type InternshipPeriodCategory = "ACTIVE" | "ENDED" | "NONE";

export type MentorTaskSortField =
  | "candidateName"
  | "batchOrRoundName"
  | "internshipStatus"
  | "deadline"
  | "status"
  | "averageScore";

export type SortDirection = "asc" | "desc";

export interface InternshipPeriodStatusMeta {
  category: InternshipPeriodCategory;
  label: string;
  isOverdueEndDate: boolean;
  badgeClassName: string;
}

export interface MentorTaskSortableFields {
  context: "INTERNSHIP" | "INTERVIEW" | string;
  candidateName: string;
  batchOrRoundName: string;
  periodLabel?: string | null;
  deadline: string | null;
  status: "PENDING" | "DRAFT" | "SUBMITTED" | string;
  averageScore?: number | null;
  internshipStatus?: string | null;
}

function parseDateStartMs(raw: string | null | undefined): number | null {
  if (!raw || !raw.trim()) return null;
  const trimmed = raw.trim();
  const dateOnlyMatch = /^(\d{4})-(\d{2})-(\d{2})$/.exec(trimmed);
  if (dateOnlyMatch) {
    const year = Number(dateOnlyMatch[1]);
    const month = Number(dateOnlyMatch[2]) - 1;
    const day = Number(dateOnlyMatch[3]);
    const d = new Date(year, month, day);
    return Number.isNaN(d.getTime()) ? null : d.getTime();
  }
  const parsed = new Date(trimmed);
  return Number.isNaN(parsed.getTime()) ? null : parsed.getTime();
}

export function getInternshipPeriodStatusMeta(
  task: Pick<MentorTaskSortableFields, "context" | "internshipStatus" | "deadline">,
  now: Date = new Date()
): InternshipPeriodStatusMeta {
  if (task.context !== "INTERNSHIP") {
    return {
      category: "NONE",
      label: "—",
      isOverdueEndDate: false,
      badgeClassName: "",
    };
  }

  const normalized = task.internshipStatus ? task.internshipStatus.trim().toUpperCase() : "ACTIVE";
  if (
    normalized === "COMPLETED" ||
    normalized === "CLOSED" ||
    normalized === "ĐÃ KẾT THÚC" ||
    normalized === "ĐÃ ĐÓNG"
  ) {
    return {
      category: "ENDED",
      label: "Đã kết thúc",
      isOverdueEndDate: false,
      badgeClassName: "text-emerald-700 border-emerald-200 bg-emerald-50",
    };
  }

  const deadlineMs = parseDateStartMs(task.deadline);
  const todayStartMs = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const isPastExpectedEnd = deadlineMs !== null && deadlineMs < todayStartMs;

  if (isPastExpectedEnd) {
    return {
      category: "ACTIVE",
      label: "Đang thực tập (Quá hạn dự kiến)",
      isOverdueEndDate: true,
      badgeClassName: "text-amber-700 border-amber-300 bg-amber-50",
    };
  }

  return {
    category: "ACTIVE",
    label: "Đang thực tập",
    isOverdueEndDate: false,
    badgeClassName: "text-sky-700 border-sky-200 bg-sky-50",
  };
}

const EVAL_STATUS_RANK: Record<string, number> = {
  PENDING: 0,
  DRAFT: 1,
  SUBMITTED: 2,
};

export function sortMentorEvaluationTasks<T extends MentorTaskSortableFields>(
  tasks: readonly T[],
  sortField: MentorTaskSortField | null,
  sortDirection: SortDirection,
  now: Date = new Date()
): T[] {
  if (!sortField) {
    return [...tasks];
  }
  const factor = sortDirection === "asc" ? 1 : -1;

  return [...tasks].sort((a, b) => {
    switch (sortField) {
      case "candidateName":
        return (a.candidateName || "").localeCompare(b.candidateName || "", "vi") * factor;

      case "batchOrRoundName": {
        const primary = (a.batchOrRoundName || "").localeCompare(b.batchOrRoundName || "", "vi");
        if (primary !== 0) return primary * factor;
        return (a.periodLabel || "").localeCompare(b.periodLabel || "", "vi") * factor;
      }

      case "internshipStatus": {
        const metaA = getInternshipPeriodStatusMeta(a, now);
        const metaB = getInternshipPeriodStatusMeta(b, now);
        if (metaA.category === "NONE" && metaB.category === "NONE") return 0;
        if (metaA.category === "NONE") return 1;
        if (metaB.category === "NONE") return -1;
        const rankA = metaA.category === "ACTIVE" ? (metaA.isOverdueEndDate ? 1 : 0) : 2;
        const rankB = metaB.category === "ACTIVE" ? (metaB.isOverdueEndDate ? 1 : 0) : 2;
        return (rankA - rankB) * factor;
      }

      case "deadline": {
        const msA = parseDateStartMs(a.deadline);
        const msB = parseDateStartMs(b.deadline);
        if (msA === null && msB === null) return 0;
        if (msA === null) return 1;
        if (msB === null) return -1;
        return (msA - msB) * factor;
      }

      case "status": {
        const rankA = EVAL_STATUS_RANK[a.status] ?? 99;
        const rankB = EVAL_STATUS_RANK[b.status] ?? 99;
        return (rankA - rankB) * factor;
      }

      case "averageScore": {
        const scoreA = typeof a.averageScore === "number" && !Number.isNaN(a.averageScore) ? a.averageScore : null;
        const scoreB = typeof b.averageScore === "number" && !Number.isNaN(b.averageScore) ? b.averageScore : null;
        if (scoreA === null && scoreB === null) return 0;
        if (scoreA === null) return 1;
        if (scoreB === null) return -1;
        return (scoreA - scoreB) * factor;
      }
    }
  });
}
