import { describe, expect, it } from "vitest";
import type { AuditLogItem } from "../../../../api/endpoints/audit.api";
import {
  extractAuditDiffRows,
  extractAuditMetadataRows,
  extractAuditSummary,
  formatActorSubtitle,
  getActionMeta,
  getActorTypeMeta,
  getServiceLabel,
  getTargetTypeLabel,
} from "../auditLogFormatter";

function makeAudit(overrides: Partial<AuditLogItem> = {}): AuditLogItem {
  return {
    id: "11111111-1111-1111-1111-111111111111",
    actorType: "ADMIN",
    actorId: "7f07e166-c18f-41c0-9e4c-083c60000001",
    actorName: "Nguyễn Quản Trị",
    actorEmail: "admin@rikkei.edu.vn",
    action: "USER_UNLOCKED",
    targetType: "USER_ACCOUNT",
    targetId: "73c7c7f5-7621-44c9-a791-700000000002",
    sourceService: "auth-service",
    traceId: "66d8f695ab114b7faf194",
    detail: {
      before: { status: "LOCKED" },
      after: { status: "ACTIVE" },
      reason: "Đã xác minh tài khoản hợp lệ",
      sourceService: "auth-service",
      traceId: "66d8f695ab114b7faf194",
    },
    createdAt: "2026-12-16T03:34:48Z",
    ...overrides,
  };
}

describe("auditLogFormatter", () => {
  it("maps actor, action, target and service labels to Vietnamese", () => {
    expect(getActorTypeMeta("ADMIN").label).toBe("Quản trị viên");
    expect(getActorTypeMeta("SYSTEM").label).toBe("Hệ thống tự động");
    expect(getActionMeta("SCORE_OVERRIDE_APPROVED").label).toBe("Duyệt điều chỉnh điểm");
    expect(getActionMeta("SYSTEM_ANNOUNCEMENT_SENT").label).toBe("Gửi thông báo toàn hệ thống");
    expect(getTargetTypeLabel("USER_ACCOUNT")).toBe("Tài khoản người dùng");
    expect(getServiceLabel("evidence-service")).toBe("Dịch vụ Bằng chứng & Vi phạm");
  });

  it("extracts readable diff rows and summary from audit detail", () => {
    const log = makeAudit();
    const diffs = extractAuditDiffRows(log.detail);
    expect(diffs).toEqual([
      {
        label: "Trạng thái",
        before: "Đã khóa",
        after: "Đang hoạt động",
        changed: true,
      },
    ]);

    expect(extractAuditSummary(log)).toContain("Trạng thái: Đã khóa → Đang hoạt động");
    expect(extractAuditSummary(log)).toContain("Đã xác minh tài khoản hợp lệ");
  });

  it("formats announcement metadata and actor fallback cleanly", () => {
    const sysLog = makeAudit({
      actorType: "SYSTEM",
      actorId: null,
      actorName: null,
      actorEmail: null,
      action: "SYSTEM_ANNOUNCEMENT_SENT",
      targetType: "NOTIFICATION",
      detail: {
        metadata: {
          title: "Bảo trì hệ thống tối nay",
          recipientCount: 42,
        },
      },
    });

    expect(formatActorSubtitle(sysLog)).toBe("Tác vụ tự động");
    expect(extractAuditSummary(sysLog)).toContain("Bảo trì hệ thống tối nay");
    expect(extractAuditSummary(sysLog)).toContain("42 người nhận");
    const metaRows = extractAuditMetadataRows(sysLog.detail);
    expect(metaRows).toEqual([
      { label: "Tiêu đề", value: "Bảo trì hệ thống tối nay" },
      { label: "Số người nhận", value: "42" },
    ]);
  });
});
