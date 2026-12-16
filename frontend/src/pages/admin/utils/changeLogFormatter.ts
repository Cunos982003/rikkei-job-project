import type { BadgeProps } from "../../../components/common/Badge";
import type { ChangeLog } from "../../../api/endpoints/admin-management.api";

export const ENTITY_FILTER_OPTIONS = [
  { value: "", label: "Tất cả đối tượng" },
  { value: "TEMPLATE", label: "Mẫu đánh giá" },
  { value: "SKILL", label: "Kỹ năng" },
  { value: "WEIGHT", label: "Trọng số điểm" },
  { value: "SCORE_ADJUSTMENT", label: "Điều chỉnh điểm kỹ năng" },
  { value: "EVIDENCE", label: "Bằng chứng kỹ năng" },
  { value: "PROFILE", label: "Hồ sơ ứng viên" },
  { value: "BADGE", label: "Huy hiệu năng lực" },
] as const;

export const WEIGHT_SOURCE_META: Record<
  string,
  { label: string; shortLabel: string; description: string }
> = {
  LMS: {
    label: "Học tập LMS",
    shortLabel: "LMS",
    description: "Điểm hoàn thành khóa học và bài tập trên hệ thống LMS",
  },
  EXAM: {
    label: "Khảo thí / Bài thi",
    shortLabel: "Khảo thí",
    description: "Kết quả bài kiểm tra năng lực và kỳ thi đánh giá",
  },
  INTERNSHIP: {
    label: "Thực tập IOC",
    shortLabel: "Thực tập IOC",
    description: "Điểm nghiệm thu task và tổng kết đợt thực tập IOC",
  },
  MENTOR: {
    label: "Đánh giá từ Mentor",
    shortLabel: "Mentor",
    description: "Điểm chấm trực tiếp từ phiếu đánh giá của giảng viên / Mentor",
  },
};

export interface EntityMeta {
  label: string;
  variant: NonNullable<BadgeProps["variant"]>;
}

export function getEntityMeta(entity: string | null | undefined): EntityMeta {
  const code = (entity || "").trim().toUpperCase();
  switch (code) {
    case "TEMPLATE":
      return { label: "Mẫu đánh giá", variant: "primary" };
    case "SKILL":
      return { label: "Kỹ năng", variant: "self" };
    case "WEIGHT":
      return { label: "Trọng số điểm", variant: "warning" };
    case "SCORE_ADJUSTMENT":
      return { label: "Điều chỉnh điểm", variant: "danger" };
    case "EVIDENCE":
      return { label: "Bằng chứng", variant: "verified" };
    case "PROFILE":
      return { label: "Hồ sơ ứng viên", variant: "default" };
    case "BADGE":
      return { label: "Huy hiệu", variant: "verified" };
    default:
      return { label: code || "Hệ thống", variant: "outline" };
  }
}

export function getActionLabel(entity: string | null | undefined, field: string | null | undefined): string {
  const normalizedEntity = (entity || "").trim().toUpperCase();
  const rawField = (field || "").trim();
  const normalizedField = rawField.toLowerCase();

  if (normalizedEntity === "WEIGHT") {
    const src = WEIGHT_SOURCE_META[rawField.toUpperCase()];
    return src ? `Đổi trọng số • ${src.shortLabel}` : `Đổi trọng số (${rawField})`;
  }

  if (normalizedEntity === "SCORE_ADJUSTMENT") {
    if (normalizedField.endsWith(".verified_score")) {
      const code = rawField.slice(0, -".verified_score".length);
      return `Chỉnh điểm kỹ năng ${code}`;
    }
    if (normalizedField.endsWith(".removed_at")) {
      const code = rawField.slice(0, -".removed_at".length);
      return `Gỡ chỉnh điểm kỹ năng ${code}`;
    }
  }

  switch (normalizedField) {
    case "toggle_active":
      return "Bật / Tắt hoạt động";
    case "create":
      return "Tạo mới";
    case "update":
      return "Cập nhật thông tin";
    case "delete":
      return "Xóa";
    case "deactivate":
      return "Vô hiệu hóa";
    case "add_criteria":
      return "Thêm tiêu chí";
    case "update_criteria":
      return "Cập nhật tiêu chí";
    case "delete_criteria":
      return "Xóa tiêu chí";
    default:
      return rawField || "Cập nhật";
  }
}

const SNAPSHOT_KEY_LABELS: Record<string, string> = {
  name: "Tên",
  code: "Mã",
  group: "Nhóm",
  context: "Bối cảnh",
  position: "Vị trí áp dụng",
  active: "Trạng thái",
  description: "Mô tả",
  skill: "Kỹ năng",
  category: "Nhóm năng lực",
  weight: "Trọng số",
  minscore: "Điểm tối thiểu",
  required: "Bắt buộc",
  score: "Điểm số",
  verified: "Đã xác thực",
};

function formatSnapshotScalar(key: string, val: string): string {
  const trimmed = val.trim();
  if (!trimmed || trimmed.toLowerCase() === "null") {
    return "Chưa thiết lập";
  }
  const keyLower = key.toLowerCase();
  if (keyLower === "active") {
    return trimmed.toLowerCase() === "true" ? "Đang hoạt động" : "Đang tạm tắt";
  }
  if (keyLower === "required") {
    return trimmed.toLowerCase() === "true" ? "Bắt buộc" : "Tùy chọn";
  }
  if (keyLower === "verified") {
    return trimmed.toLowerCase() === "true" ? "Đã xác thực" : "Chưa xác thực";
  }
  if (keyLower === "context") {
    if (trimmed.toUpperCase() === "INTERNSHIP") return "Thực tập IOC";
    if (trimmed.toUpperCase() === "INTERVIEW") return "Phỏng vấn";
  }
  if (keyLower === "weight") {
    return trimmed.endsWith("%") ? trimmed : `${trimmed}%`;
  }
  if (keyLower === "minscore" || keyLower === "score") {
    return `${trimmed} điểm`;
  }
  return trimmed;
}

export function parseKeyValueSnapshot(raw: string | null | undefined): Record<string, string> | null {
  if (!raw || !raw.includes("=")) {
    return null;
  }
  const text = raw.trim();
  const keyRegex = /(?:^|,\s*)([a-zA-Z_][a-zA-Z0-9_]*)=/g;
  const matches: { key: string; valueStart: number; matchStart: number }[] = [];
  let match: RegExpExecArray | null = keyRegex.exec(text);
  while (match !== null) {
    matches.push({
      key: match[1],
      matchStart: match.index,
      valueStart: match.index + match[0].length,
    });
    match = keyRegex.exec(text);
  }
  if (matches.length === 0) {
    return null;
  }

  const parsed: Record<string, string> = {};
  for (let i = 0; i < matches.length; i++) {
    const current = matches[i];
    const nextStart = i + 1 < matches.length ? matches[i + 1].matchStart : text.length;
    parsed[current.key] = text.slice(current.valueStart, nextStart).trim();
  }
  return parsed;
}

export interface FormattedChangeValue {
  text: string;
  badgeVariant?: NonNullable<BadgeProps["variant"]>;
}

export function formatChangeValue(
  entity: string | null | undefined,
  field: string | null | undefined,
  raw: string | null | undefined
): FormattedChangeValue {
  if (raw === null || raw === undefined || raw.trim() === "" || raw.trim().toLowerCase() === "null") {
    return { text: "Không có" };
  }

  const trimmed = raw.trim();
  const normalizedEntity = (entity || "").trim().toUpperCase();
  const normalizedField = (field || "").trim().toLowerCase();

  if (normalizedField === "toggle_active" || normalizedField === "active") {
    if (trimmed.toLowerCase() === "true") {
      return { text: "Đang hoạt động", badgeVariant: "verified" };
    }
    if (trimmed.toLowerCase() === "false") {
      return { text: "Đang tạm tắt", badgeVariant: "default" };
    }
  }

  if (normalizedEntity === "WEIGHT" && /^-?\d+(\.\d+)?$/.test(trimmed)) {
    return { text: `${Number(trimmed)}%`, badgeVariant: "outline" };
  }

  if (normalizedEntity === "SCORE_ADJUSTMENT" && /^-?\d+(\.\d+)?$/.test(trimmed)) {
    return { text: `${trimmed} điểm`, badgeVariant: "outline" };
  }

  const parsed = parseKeyValueSnapshot(trimmed);
  if (parsed) {
    const entries = Object.entries(parsed);
    const prioritized = entries
      .filter(([, value]) => value && value.toLowerCase() !== "null")
      .slice(0, 3)
      .map(([k, v]) => {
        const label = SNAPSHOT_KEY_LABELS[k.toLowerCase()] ?? k;
        return `${label}: ${formatSnapshotScalar(k, v)}`;
      });
    if (prioritized.length > 0) {
      return { text: prioritized.join(" • ") };
    }
  }

  if (trimmed.toLowerCase() === "true") return { text: "Có", badgeVariant: "verified" };
  if (trimmed.toLowerCase() === "false") return { text: "Không", badgeVariant: "default" };

  return { text: trimmed };
}

const LEGACY_AUTO_REASON_REGEX =
  /^Admin\s+[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\s+/i;

export function formatReadableReason(log: ChangeLog): string {
  const raw = (log.reason || "").trim();
  const normalizedEntity = (log.entity || "").trim().toUpperCase();
  const normalizedField = (log.field || "").trim().toLowerCase();

  // Preserve manual / already human-readable reasons
  if (raw && !LEGACY_AUTO_REASON_REGEX.test(raw)) {
    return raw;
  }

  const entityLabel = getEntityMeta(log.entity).label.toLowerCase();
  if (normalizedEntity === "TEMPLATE") {
    switch (normalizedField) {
      case "toggle_active":
        return (log.newValue || "").toLowerCase() === "true"
          ? "Bật trạng thái hoạt động cho mẫu đánh giá"
          : "Tạm tắt trạng thái hoạt động của mẫu đánh giá";
      case "create":
        return "Tạo mới mẫu đánh giá";
      case "update":
        return "Cập nhật thông tin mẫu đánh giá";
      case "delete":
        return "Xóa mẫu đánh giá";
      case "add_criteria":
        return "Thêm tiêu chí vào mẫu đánh giá";
      case "update_criteria":
        return "Cập nhật tiêu chí đánh giá";
      case "delete_criteria":
        return "Xóa tiêu chí khỏi mẫu đánh giá";
      default:
        break;
    }
  }

  if (normalizedEntity === "SKILL") {
    switch (normalizedField) {
      case "create":
        return "Tạo mới kỹ năng trong danh mục";
      case "update":
        return "Cập nhật thông tin kỹ năng";
      case "deactivate":
        return "Vô hiệu hóa kỹ năng";
      case "delete":
        return "Xóa kỹ năng khỏi danh mục";
      default:
        break;
    }
  }

  if (normalizedEntity === "WEIGHT") {
    const src = WEIGHT_SOURCE_META[(log.field || "").toUpperCase()];
    const srcLabel = src ? src.label : log.field;
    return `Điều chỉnh trọng số nguồn ${srcLabel} từ ${log.oldValue ?? "0"}% sang ${log.newValue ?? "0"}%`;
  }

  return `${getActionLabel(log.entity, log.field)} ${entityLabel}`;
}

export interface FormattedActor {
  name: string;
  roleLabel: string | null;
  roleVariant: NonNullable<BadgeProps["variant"]>;
  email: string | null;
  shortId: string;
  isFallback: boolean;
}

export function formatActorDisplay(log: ChangeLog): FormattedActor {
  const shortId = log.adminId ? log.adminId.slice(0, 8) : "—";
  const rawName = (log.adminName || "").trim();
  const isUnknown = !rawName || rawName.toLowerCase() === "unknown";
  const normalizedRole = (log.adminRole || "").trim().toUpperCase().replace(/^ROLE_/, "");

  let roleLabel: string | null = null;
  let roleVariant: NonNullable<BadgeProps["variant"]> = "outline";
  if (normalizedRole === "ADMIN") {
    roleLabel = "Admin";
    roleVariant = "primary";
  } else if (normalizedRole === "STAFF") {
    roleLabel = "Staff";
    roleVariant = "self";
  } else if (normalizedRole) {
    roleLabel = normalizedRole;
  }

  if (isUnknown) {
    return {
      name: `Tài khoản #${shortId}`,
      roleLabel,
      roleVariant,
      email: log.adminEmail || null,
      shortId,
      isFallback: true,
    };
  }

  return {
    name: rawName,
    roleLabel,
    roleVariant,
    email: log.adminEmail || null,
    shortId,
    isFallback: false,
  };
}

export interface ChangeDiffRow {
  label: string;
  before: string;
  after: string;
  changed: boolean;
}

export function buildDiffRows(log: ChangeLog): ChangeDiffRow[] {
  const oldParsed = parseKeyValueSnapshot(log.oldValue);
  const newParsed = parseKeyValueSnapshot(log.newValue);

  if (oldParsed || newParsed) {
    const keys = Array.from(
      new Set([...Object.keys(oldParsed ?? {}), ...Object.keys(newParsed ?? {})])
    );
    return keys.map((key) => {
      const before = oldParsed?.[key] !== undefined ? formatSnapshotScalar(key, oldParsed[key]) : "—";
      const after = newParsed?.[key] !== undefined ? formatSnapshotScalar(key, newParsed[key]) : "—";
      return {
        label: SNAPSHOT_KEY_LABELS[key.toLowerCase()] ?? key,
        before,
        after,
        changed: before !== after,
      };
    });
  }

  const beforeFormatted = formatChangeValue(log.entity, log.field, log.oldValue).text;
  const afterFormatted = formatChangeValue(log.entity, log.field, log.newValue).text;
  return [
    {
      label: getActionLabel(log.entity, log.field),
      before: beforeFormatted,
      after: afterFormatted,
      changed: beforeFormatted !== afterFormatted,
    },
  ];
}
