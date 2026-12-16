import { describe, expect, it } from "vitest";
import type { ChangeLog } from "../../../../api/endpoints/admin-management.api";
import {
  buildDiffRows,
  formatActorDisplay,
  formatChangeValue,
  formatReadableReason,
  getActionLabel,
  getEntityMeta,
} from "../changeLogFormatter";

function makeLog(overrides: Partial<ChangeLog> = {}): ChangeLog {
  return {
    id: "11111111-1111-1111-1111-111111111111",
    entity: "TEMPLATE",
    entityId: "5178813f-1234-4ee4-a293-414400000001",
    field: "toggle_active",
    oldValue: "false",
    newValue: "true",
    reason: "Admin febb9201-6c38-4ee4-a293-414400000002 toggle_active: false -> true",
    adminId: "febb9201-6c38-4ee4-a293-414400000002",
    adminName: "Unknown",
    createdAt: "2026-12-16T03:30:08Z",
    ...overrides,
  };
}

describe("changeLogFormatter", () => {
  it("translates entity and toggle_active values into clear Vietnamese", () => {
    const log = makeLog();
    expect(getEntityMeta(log.entity).label).toBe("Mẫu đánh giá");
    expect(getActionLabel(log.entity, log.field)).toBe("Bật / Tắt hoạt động");
    expect(formatChangeValue(log.entity, log.field, log.oldValue).text).toBe("Đang tạm tắt");
    expect(formatChangeValue(log.entity, log.field, log.newValue).text).toBe("Đang hoạt động");
    expect(formatReadableReason(log)).toBe("Bật trạng thái hoạt động cho mẫu đánh giá");
  });

  it("replaces Unknown actor with clean fallback and displays real name/role when present", () => {
    const unknownActor = formatActorDisplay(makeLog({ adminName: "Unknown" }));
    expect(unknownActor.name).toBe("Tài khoản #febb9201");
    expect(unknownActor.isFallback).toBe(true);

    const realActor = formatActorDisplay(
      makeLog({
        adminName: "Nguyễn Quản Trị",
        adminRole: "ROLE_ADMIN",
        adminEmail: "admin@rikkei.edu.vn",
      })
    );
    expect(realActor.name).toBe("Nguyễn Quản Trị");
    expect(realActor.roleLabel).toBe("Admin");
    expect(realActor.email).toBe("admin@rikkei.edu.vn");
    expect(realActor.isFallback).toBe(false);
  });

  it("parses key=value snapshots into structured Vietnamese diff rows", () => {
    const log = makeLog({
      field: "update",
      oldValue: "name=Soft Skill, context=INTERNSHIP, position=Backend, active=false",
      newValue: "name=Soft Skill IOC, context=INTERNSHIP, position=Fullstack, active=true",
      reason: "Cập nhật thông tin mẫu đánh giá",
    });

    const rows = buildDiffRows(log);
    expect(rows.find((r) => r.label === "Tên")).toEqual({
      label: "Tên",
      before: "Soft Skill",
      after: "Soft Skill IOC",
      changed: true,
    });
    expect(rows.find((r) => r.label === "Bối cảnh")).toEqual({
      label: "Bối cảnh",
      before: "Thực tập IOC",
      after: "Thực tập IOC",
      changed: false,
    });
    expect(rows.find((r) => r.label === "Trạng thái")).toEqual({
      label: "Trạng thái",
      before: "Đang tạm tắt",
      after: "Đang hoạt động",
      changed: true,
    });
  });

  it("preserves manual Vietnamese reasons without overwriting", () => {
    const log = makeLog({
      entity: "SCORE_ADJUSTMENT",
      field: "JAVA.verified_score",
      oldValue: "89",
      newValue: "75",
      reason: "Hạ điểm do phúc khảo code review",
    });

    expect(getActionLabel(log.entity, log.field)).toBe("Chỉnh điểm kỹ năng JAVA");
    expect(formatChangeValue(log.entity, log.field, log.newValue).text).toBe("75 điểm");
    expect(formatReadableReason(log)).toBe("Hạ điểm do phúc khảo code review");
  });
});
