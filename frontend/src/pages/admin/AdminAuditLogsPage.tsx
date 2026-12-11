import React, { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  ShieldCheck,
  Search,
  RotateCcw,
  Download,
  Eye,
  ChevronLeft,
  ChevronRight,
  RefreshCw,
} from "lucide-react";
import { toast } from "sonner";
import { auditApi, type AuditActorType, type AuditLogItem } from "../../api/endpoints/audit.api";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Modal } from "../../components/common/Modal";

const ACTOR_TYPES: Array<{ value: "" | AuditActorType; label: string }> = [
  { value: "", label: "Tất cả Actor" },
  { value: "ADMIN", label: "ADMIN" },
  { value: "STAFF", label: "STAFF" },
  { value: "USER", label: "USER" },
  { value: "PARTNER", label: "PARTNER" },
  { value: "SYSTEM", label: "SYSTEM" },
];

const ACTOR_BADGE: Record<string, "primary" | "self" | "verified" | "warning" | "default"> = {
  ADMIN: "primary",
  STAFF: "self",
  USER: "verified",
  PARTNER: "warning",
  SYSTEM: "default",
};

function formatDateTime(iso?: string | null): string {
  if (!iso) return "—";
  try {
    return new Date(iso).toLocaleString("vi-VN");
  } catch {
    return iso;
  }
}

export const AdminAuditLogsPage: React.FC = () => {
  const [actorType, setActorType] = useState<string>("");
  const [actorId, setActorId] = useState<string>("");
  const [action, setAction] = useState<string>("");
  const [targetType, setTargetType] = useState<string>("");
  const [traceId, setTraceId] = useState<string>("");
  const [keyword, setKeyword] = useState<string>("");
  const [from, setFrom] = useState<string>("");
  const [to, setTo] = useState<string>("");
  const [page, setPage] = useState<number>(0);
  const [selectedLog, setSelectedLog] = useState<AuditLogItem | null>(null);
  const [exportingFormat, setExportingFormat] = useState<"csv" | "json" | null>(null);

  const queryParams = {
    actorType: actorType || undefined,
    actorId: actorId || undefined,
    action: action || undefined,
    targetType: targetType || undefined,
    traceId: traceId || undefined,
    keyword: keyword || undefined,
    from: from || undefined,
    to: to || undefined,
    page,
    size: 20,
  };

  const { data, isLoading, isError, isFetching, refetch } = useQuery({
    queryKey: ["admin-audit-logs", queryParams],
    queryFn: () => auditApi.getLogs(queryParams),
  });

  const logsPage = data?.data;
  const items = logsPage?.items ?? [];
  const pagination = logsPage?.pagination;

  const handleReset = () => {
    setActorType("");
    setActorId("");
    setAction("");
    setTargetType("");
    setTraceId("");
    setKeyword("");
    setFrom("");
    setTo("");
    setPage(0);
  };

  const handleExport = async (format: "csv" | "json") => {
    try {
      setExportingFormat(format);
      const blob = await auditApi.exportLogs(format, {
        actorType: actorType || undefined,
        actorId: actorId || undefined,
        action: action || undefined,
        targetType: targetType || undefined,
        traceId: traceId || undefined,
        keyword: keyword || undefined,
        from: from || undefined,
        to: to || undefined,
      });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `audit-logs.${format}`;
      a.click();
      URL.revokeObjectURL(url);
      toast.success(`Đã xuất nhật ký kiểm toán (${format.toUpperCase()})`);
    } catch {
      toast.error("Không thể xuất nhật ký kiểm toán");
    } finally {
      setExportingFormat(null);
    }
  };

  return (
    <div className="w-full space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2.5">
            <ShieldCheck className="h-6 w-6 text-primary" />
            Nhật ký kiểm toán hệ thống (Audit Logs)
          </h1>
          <p className="mt-1 text-sm text-muted">
            Truy vết bất biến (append-only) các thao tác nhạy cảm trên toàn hệ thống theo schema chuẩn.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`} />}
            onClick={() => void refetch()}
          >
            Làm mới
          </Button>
          <Button
            variant="outline"
            size="sm"
            isLoading={exportingFormat === "csv"}
            leftIcon={<Download className="h-4 w-4" />}
            onClick={() => void handleExport("csv")}
          >
            Xuất CSV
          </Button>
          <Button
            variant="outline"
            size="sm"
            isLoading={exportingFormat === "json"}
            leftIcon={<Download className="h-4 w-4" />}
            onClick={() => void handleExport("json")}
          >
            Xuất JSON
          </Button>
        </div>
      </div>

      {/* Bộ lọc */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-base flex items-center gap-2">
            <Search className="h-4 w-4 text-primary" />
            Bộ lọc truy vấn
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Loại Actor</label>
              <select
                value={actorType}
                onChange={(e) => {
                  setActorType(e.target.value);
                  setPage(0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              >
                {ACTOR_TYPES.map((opt) => (
                  <option key={opt.value} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Actor ID (UUID)</label>
              <input
                type="text"
                value={actorId}
                onChange={(e) => {
                  setActorId(e.target.value);
                  setPage(0);
                }}
                placeholder="UUID người thao tác..."
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Hành động (Action)</label>
              <input
                type="text"
                value={action}
                onChange={(e) => {
                  setAction(e.target.value);
                  setPage(0);
                }}
                placeholder="VD: USER_LOCKED, SCORE_OVERRIDE..."
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Loại đối tượng (Target Type)</label>
              <input
                type="text"
                value={targetType}
                onChange={(e) => {
                  setTargetType(e.target.value);
                  setPage(0);
                }}
                placeholder="VD: USER_ACCOUNT, SKILL_OVERRIDE..."
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Trace ID</label>
              <input
                type="text"
                value={traceId}
                onChange={(e) => {
                  setTraceId(e.target.value);
                  setPage(0);
                }}
                placeholder="Tra theo traceId Grafana..."
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Từ thời điểm</label>
              <input
                type="datetime-local"
                value={from}
                onChange={(e) => {
                  setFrom(e.target.value);
                  setPage(0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Đến thời điểm</label>
              <input
                type="datetime-local"
                value={to}
                onChange={(e) => {
                  setTo(e.target.value);
                  setPage(0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              />
            </div>

            <div className="flex items-end gap-2">
              <div className="flex-1">
                <label className="mb-1 block text-xs font-semibold text-muted">Từ khóa chi tiết</label>
                <input
                  type="text"
                  value={keyword}
                  onChange={(e) => {
                    setKeyword(e.target.value);
                    setPage(0);
                  }}
                  placeholder="Tìm trong detail..."
                  className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
              </div>
              <Button variant="outline" size="sm" leftIcon={<RotateCcw className="h-3.5 w-3.5" />} onClick={handleReset}>
                Đặt lại
              </Button>
            </div>
          </div>
        </CardContent>
      </Card>

      {/* Bảng nhật ký */}
      <Card>
        <CardContent className="p-0">
          {isLoading ? (
            <div className="py-12 text-center text-sm text-muted">Đang tải nhật ký kiểm toán...</div>
          ) : isError ? (
            <div className="p-6 text-center text-sm text-rose-500">
              Không thể kết nối tới `audit-service`. Vui lòng thử lại sau.
            </div>
          ) : items.length === 0 ? (
            <div className="py-12 text-center text-sm text-muted">Không có bản ghi kiểm toán nào phù hợp bộ lọc.</div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-border bg-background text-xs font-semibold uppercase text-muted">
                  <tr>
                    <th className="px-4 py-3">Thời gian</th>
                    <th className="px-4 py-3">Actor</th>
                    <th className="px-4 py-3">Hành động</th>
                    <th className="px-4 py-3">Đối tượng</th>
                    <th className="px-4 py-3">Service / Trace</th>
                    <th className="px-4 py-3 text-right">Chi tiết</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {items.map((log) => (
                    <tr key={log.id} className="hover:bg-background/60">
                      <td className="px-4 py-3 whitespace-nowrap text-xs text-muted">
                        {formatDateTime(log.createdAt)}
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex flex-col gap-1">
                          <Badge variant={ACTOR_BADGE[log.actorType] ?? "default"}>{log.actorType}</Badge>
                          {log.actorId && (
                            <span className="font-mono text-[11px] text-muted truncate max-w-[140px]" title={log.actorId}>
                              {log.actorId}
                            </span>
                          )}
                        </div>
                      </td>
                      <td className="px-4 py-3 font-mono text-xs font-semibold text-foreground">{log.action}</td>
                      <td className="px-4 py-3">
                        <div className="text-xs font-semibold text-foreground">{log.targetType}</div>
                        {log.targetId && (
                          <div className="font-mono text-[11px] text-muted truncate max-w-[160px]" title={log.targetId}>
                            {log.targetId}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3 text-xs text-muted">
                        <div>{log.sourceService || "—"}</div>
                        {log.traceId && (
                          <div className="font-mono text-[11px] truncate max-w-[140px]" title={log.traceId}>
                            {log.traceId}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3 text-right">
                        <Button
                          variant="outline"
                          size="sm"
                          leftIcon={<Eye className="h-3.5 w-3.5" />}
                          onClick={() => setSelectedLog(log)}
                        >
                          Xem JSON
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {pagination && pagination.totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-border px-4 py-3 text-xs text-muted">
              <span>
                Trang {pagination.page + 1} / {pagination.totalPages} ({pagination.totalElements} bản ghi)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!pagination.hasPrevious}
                  leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Trước
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!pagination.hasNext}
                  rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      <Modal
        isOpen={Boolean(selectedLog)}
        onClose={() => setSelectedLog(null)}
        title="Chi tiết sự kiện kiểm toán"
        size="lg"
      >
        {selectedLog && (
          <div className="space-y-3 text-sm">
            <div className="grid grid-cols-2 gap-3 rounded-lg border border-border bg-background p-3 text-xs">
              <div>
                <span className="text-muted">Action:</span>{" "}
                <span className="font-mono font-semibold text-foreground">{selectedLog.action}</span>
              </div>
              <div>
                <span className="text-muted">Actor:</span>{" "}
                <span className="font-semibold text-foreground">
                  {selectedLog.actorType} {selectedLog.actorId ? `(${selectedLog.actorId})` : ""}
                </span>
              </div>
              <div>
                <span className="text-muted">Target:</span>{" "}
                <span className="font-semibold text-foreground">
                  {selectedLog.targetType} {selectedLog.targetId ? `(${selectedLog.targetId})` : ""}
                </span>
              </div>
              <div>
                <span className="text-muted">Trace ID:</span>{" "}
                <span className="font-mono text-foreground">{selectedLog.traceId || "—"}</span>
              </div>
            </div>
            <div>
              <div className="mb-1 text-xs font-semibold text-muted">Detail JSONB</div>
              <pre className="max-h-80 overflow-auto rounded-lg border border-border bg-background p-3 font-mono text-xs text-foreground">
                {JSON.stringify(selectedLog.detail ?? {}, null, 2)}
              </pre>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};
