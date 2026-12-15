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
