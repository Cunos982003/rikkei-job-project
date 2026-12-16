import type { AuditLogItem } from "../../../api/endpoints/audit.api";
import type { BadgeProps } from "../../../components/common/Badge";

export type BadgeVariant = NonNullable<BadgeProps["variant"]>;

export const AUDIT_ACTOR_OPTIONS = [
  { value: "", label: "Tất cả vai trò" },
  { value: "ADMIN", label: "Quản trị viên (Admin)" },
  { value: "STAFF", label: "Giáo vụ / Vận hành (Staff)" },
  { value: "USER", label: "Người dùng" },
  { value: "PARTNER", label: "Doanh nghiệp / HR" },
  { value: "SYSTEM", label: "Hệ thống tự động" },
] as const;

export const AUDIT_ACTION_OPTIONS = [
  { value: "", label: "Tất cả hành động" },
  { value: "USER_CREATED", label: "Tạo tài khoản nội bộ" },
  { value: "USER_LOCKED", label: "Khóa tài khoản" },
  { value: "USER_UNLOCKED", label: "Mở khóa tài khoản" },
  { value: "USER_ROLE_CHANGED", label: "Thay đổi vai trò tài khoản" },
  { value: "USER_PASSWORD_RESET", label: "Cấp lại mật khẩu tạm thời" },
  { value: "SCORE_OVERRIDE_APPROVED", label: "Phê duyệt khiếu nại / điều chỉnh điểm" },
  { value: "SCORE_OVERRIDE_REJECTED", label: "Từ chối khiếu nại điểm" },
  { value: "VIOLATION_REPORT_RESOLVED", label: "Xử lý báo cáo vi phạm" },
  { value: "VIOLATION_REPORT_DISMISSED", label: "Bỏ qua báo cáo vi phạm" },
  { value: "SYSTEM_ANNOUNCEMENT_SENT", label: "Gửi thông báo toàn hệ thống" },
  { value: "EMAIL_TEMPLATE_UPDATED", label: "Cập nhật mẫu email" },
  { value: "SYSTEM_SETTING_UPDATED", label: "Cập nhật tham số hệ thống" },
  { value: "FEATURE_FLAG_TOGGLED", label: "Bật / Tắt tính năng (Feature Flag)" },
  { value: "MAINTENANCE_MODE_CHANGED", label: "Thay đổi chế độ bảo trì" },
] as const;

export const AUDIT_TARGET_OPTIONS = [
  { value: "", label: "Tất cả loại đối tượng" },
  { value: "USER_ACCOUNT", label: "Tài khoản người dùng" },
  { value: "SKILL_OVERRIDE", label: "Khiếu nại / Điểm kỹ năng" },
  { value: "VIOLATION_REPORT", label: "Báo cáo vi phạm" },
  { value: "SYSTEM_ANNOUNCEMENT", label: "Thông báo toàn hệ thống" },
  { value: "NOTIFICATION", label: "Thông báo In-app" },
  { value: "EMAIL_TEMPLATE", label: "Mẫu email hệ thống" },
  { value: "SYSTEM_SETTING", label: "Tham số vận hành" },
] as const;

const ACTOR_META_MAP: Record<string, { label: string; variant: BadgeVariant }> = {
  ADMIN: { label: "Quản trị viên", variant: "primary" },
  STAFF: { label: "Giáo vụ / Staff", variant: "self" },
  USER: { label: "Người dùng", variant: "verified" },
  PARTNER: { label: "Doanh nghiệp / HR", variant: "warning" },
  SYSTEM: { label: "Hệ thống tự động", variant: "default" },
};

const ACTION_META_MAP: Record<string, { label: string; variant: BadgeVariant }> = {
  USER_CREATED: { label: "Tạo tài khoản nội bộ", variant: "verified" },
  USER_LOCKED: { label: "Khóa tài khoản", variant: "danger" },
  USER_UNLOCKED: { label: "Mở khóa tài khoản", variant: "verified" },
  USER_ROLE_CHANGED: { label: "Đổi vai trò tài khoản", variant: "warning" },
  USER_PASSWORD_RESET: { label: "Cấp lại mật khẩu tạm", variant: "warning" },
  SCORE_OVERRIDE_APPROVED: { label: "Duyệt điều chỉnh điểm", variant: "verified" },
  SCORE_OVERRIDE_REJECTED: { label: "Từ chối điều chỉnh điểm", variant: "danger" },
  EVIDENCE_OVERRIDE_APPROVED: { label: "Duyệt khiếu nại bằng chứng", variant: "verified" },
  EVIDENCE_OVERRIDE_REJECTED: { label: "Từ chối khiếu nại bằng chứng", variant: "danger" },
  VIOLATION_REPORT_RESOLVED: { label: "Đã xử lý báo cáo vi phạm", variant: "verified" },
  VIOLATION_REPORT_DISMISSED: { label: "Bỏ qua báo cáo vi phạm", variant: "default" },
  SYSTEM_ANNOUNCEMENT_SENT: { label: "Gửi thông báo toàn hệ thống", variant: "self" },
  EMAIL_TEMPLATE_UPDATED: { label: "Cập nhật mẫu email", variant: "self" },
  SYSTEM_SETTING_UPDATED: { label: "Cập nhật tham số hệ thống", variant: "warning" },
  FEATURE_FLAG_TOGGLED: { label: "Bật / Tắt Feature Flag", variant: "warning" },
  MAINTENANCE_MODE_CHANGED: { label: "Đổi chế độ bảo trì", variant: "danger" },
};

const TARGET_LABEL_MAP: Record<string, string> = {
  USER_ACCOUNT: "Tài khoản người dùng",
  USER: "Tài khoản người dùng",
  SKILL_OVERRIDE: "Khiếu nại / Điểm kỹ năng",
  EVIDENCE_REPORT: "Báo sai bằng chứng",
  VIOLATION_REPORT: "Báo cáo vi phạm",
  SYSTEM_ANNOUNCEMENT: "Thông báo toàn hệ thống",
  NOTIFICATION: "Thông báo In-app",
  EMAIL_TEMPLATE: "Mẫu email",
  SYSTEM_SETTING: "Tham số vận hành",
  JOB_POSTING: "Tin tuyển dụng",
  COMPANY: "Doanh nghiệp",
};

const SERVICE_LABEL_MAP: Record<string, string> = {
  "auth-service": "Dịch vụ Tài khoản",
  "notification-service": "Dịch vụ Thông báo",
  "evidence-service": "Dịch vụ Bằng chứng & Vi phạm",
  "assessment-service": "Dịch vụ Đánh giá năng lực",
  "profile-service": "Dịch vụ Hồ sơ ứng viên",
  "job-service": "Dịch vụ Việc làm",
  "recruitment-service": "Dịch vụ Tuyển dụng",
  "learning-service": "Dịch vụ Học tập LMS",
  "ai-career-service": "Dịch vụ Trợ lý AI",
  "audit-service": "Dịch vụ Kiểm toán",
};

const FIELD_LABEL_MAP: Record<string, string> = {
  status: "Trạng thái",
  role: "Vai trò",
  score: "Điểm số",
  reason: "Lý do",
  resolution: "Hướng xử lý",
  title: "Tiêu đề",
  subject: "Tiêu đề email",
  email: "Email",
  key: "Mã tham số",
  value: "Giá trị",
  enabled: "Trạng thái bật/tắt",
  mustChangePassword: "Bắt buộc đổi mật khẩu",
  targetRoles: "Nhóm người nhận",
  recipientCount: "Số người nhận",
  templateCode: "Mã mẫu email",
  skillId: "Mã kỹ năng",
  reportType: "Loại báo cáo",
  targetType: "Đối tượng báo cáo",
  userId: "Mã người dùng",
  channel: "Kênh gửi",
  notificationType: "Loại thông báo",
  announcementId: "Mã thông báo",
  message: "Nội dung",
};

const ENUM_VALUE_MAP: Record<string, string> = {
  ACTIVE: "Đang hoạt động",
  LOCKED: "Đã khóa",
  PENDING: "Chờ xử lý",
  RESOLVED: "Đã duyệt / xử lý",
  REJECTED: "Đã từ chối",
  DISMISSED: "Đã bỏ qua",
  ADMIN: "Quản trị viên",
  STAFF: "Giáo vụ / Staff",
  MENTOR: "Mentor",
  HR: "Nhà tuyển dụng (HR)",
  CANDIDATE: "Ứng viên",
  SYSTEM_ANNOUNCEMENT: "Thông báo toàn hệ thống",
  true: "Bật / Có",
  false: "Tắt / Không",
};

export function getActorTypeMeta(actorType: string | null | undefined): {
  label: string;
  variant: BadgeVariant;
} {
  const key = (actorType || "").trim().toUpperCase();
  return ACTOR_META_MAP[key] ?? { label: key || "Không rõ", variant: "default" };
}

export function getActionMeta(action: string | null | undefined): {
  label: string;
  variant: BadgeVariant;
} {
  const key = (action || "").trim().toUpperCase();
  return ACTION_META_MAP[key] ?? { label: action || "Thao tác hệ thống", variant: "outline" };
}

export function getTargetTypeLabel(targetType: string | null | undefined): string {
  const key = (targetType || "").trim().toUpperCase();
  return TARGET_LABEL_MAP[key] ?? (targetType || "Đối tượng");
}

export function getServiceLabel(sourceService: string | null | undefined): string {
  if (!sourceService || !sourceService.trim()) return "Hệ thống";
  const key = sourceService.trim().toLowerCase();
  return SERVICE_LABEL_MAP[key] ?? sourceService;
}

export function formatActorSubtitle(log: AuditLogItem): string | null {
  if (log.actorName && log.actorName.trim()) {
    return log.actorName.trim();
  }
  const type = (log.actorType || "").trim().toUpperCase();
  if (type === "SYSTEM") {
    return "Tác vụ tự động";
  }
  if (log.actorId) {
    return `Mã #${log.actorId.slice(0, 8)}`;
  }
  return null;
}

function asRecord(val: unknown): Record<string, unknown> | null {
  if (val && typeof val === "object" && !Array.isArray(val)) {
    return val as Record<string, unknown>;
  }
  return null;
}

export function formatAuditValue(val: unknown): string {
  if (val === null || val === undefined || val === "") return "—";
  if (typeof val === "boolean") return val ? "Bật / Có" : "Tắt / Không";
  if (typeof val === "number") return String(val);
  if (Array.isArray(val)) {
    if (val.length === 0) return "Không có";
    return val.map((item) => formatAuditValue(item)).join(", ");
  }
  if (typeof val === "object") {
    return JSON.stringify(val);
  }
  const str = String(val).trim();
  return ENUM_VALUE_MAP[str] ?? str;
}

export interface AuditDiffRow {
  label: string;
  before: string;
  after: string;
  changed: boolean;
}

export function extractAuditDiffRows(detail: Record<string, unknown> | null | undefined): AuditDiffRow[] {
  if (!detail) return [];
  const beforeObj = asRecord(detail.before);
  const afterObj = asRecord(detail.after);

  if (beforeObj || afterObj) {
    const keys = Array.from(
      new Set([...Object.keys(beforeObj ?? {}), ...Object.keys(afterObj ?? {})])
    );
    return keys.map((key) => {
      const beforeStr = beforeObj && key in beforeObj ? formatAuditValue(beforeObj[key]) : "—";
      const afterStr = afterObj && key in afterObj ? formatAuditValue(afterObj[key]) : "—";
      return {
        label: FIELD_LABEL_MAP[key] ?? key,
        before: beforeStr,
        after: afterStr,
        changed: beforeStr !== afterStr,
      };
    });
  }

  if ("before" in detail || "after" in detail) {
    const beforeStr = formatAuditValue(detail.before);
    const afterStr = formatAuditValue(detail.after);
    return [
      {
        label: "Giá trị",
        before: beforeStr,
        after: afterStr,
        changed: beforeStr !== afterStr,
      },
    ];
  }

  return [];
}

const IGNORED_METADATA_KEYS = new Set([
  "eventId",
  "sourceService",
  "traceId",
  "occurredAt",
  "before",
  "after",
  "reason",
  "metadata",
]);

export function extractAuditMetadataRows(
  detail: Record<string, unknown> | null | undefined
): Array<{ label: string; value: string }> {
  if (!detail) return [];
  const rows: Array<{ label: string; value: string }> = [];

  const metaObj = asRecord(detail.metadata);
  if (metaObj) {
    for (const [k, v] of Object.entries(metaObj)) {
      if (v === null || v === undefined || v === "") continue;
      rows.push({
        label: FIELD_LABEL_MAP[k] ?? k,
        value: formatAuditValue(v),
      });
    }
  }

  for (const [k, v] of Object.entries(detail)) {
    if (IGNORED_METADATA_KEYS.has(k) || v === null || v === undefined || v === "") continue;
    rows.push({
      label: FIELD_LABEL_MAP[k] ?? k,
      value: formatAuditValue(v),
    });
  }

  return rows;
}

export function extractAuditReason(detail: Record<string, unknown> | null | undefined): string | null {
  if (!detail) return null;
  const candidates = [detail.reason, detail.resolution, detail.note];
  for (const c of candidates) {
    if (typeof c === "string" && c.trim()) {
      return c.trim();
    }
  }
  return null;
}

export function extractAuditSummary(log: AuditLogItem): string {
  const detail = log.detail;
  if (!detail) return "Không có ghi chú bổ sung";

  const parts: string[] = [];
  const reason = extractAuditReason(detail);
  const meta = asRecord(detail.metadata);
  const diffRows = extractAuditDiffRows(detail);

  const title =
    (typeof meta?.title === "string" && meta.title.trim()) ||
    (typeof detail.title === "string" && detail.title.trim()) ||
    null;
  if (title) {
    parts.push(`"${title}"`);
  }

  const recipientCount = meta?.recipientCount ?? detail.recipientCount;
  if (typeof recipientCount === "number" || (typeof recipientCount === "string" && /^\d+$/.test(recipientCount))) {
    parts.push(`Gửi tới ${recipientCount} người nhận`);
  }

  const email = (typeof meta?.email === "string" && meta.email.trim()) || (typeof detail.email === "string" && detail.email.trim()) || null;
  if (email) {
    parts.push(email);
  }

  const settingKey = (typeof meta?.key === "string" && meta.key.trim()) || (typeof detail.key === "string" && detail.key.trim()) || null;
  if (settingKey) {
    parts.push(`Tham số: ${settingKey}`);
  }

  for (const row of diffRows) {
    if (row.changed && parts.length < 2) {
      parts.push(`${row.label}: ${row.before} → ${row.after}`);
    }
  }

  if (reason && parts.length < 2) {
    parts.push(reason);
  }

  if (parts.length > 0) {
    return parts.join(" • ");
  }

  return `Thao tác trên ${getTargetTypeLabel(log.targetType).toLowerCase()}`;
}
