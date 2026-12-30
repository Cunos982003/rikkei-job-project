import React, { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Activity,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Clock,
  Code2,
  Copy,
  Download,
  Eye,
  FileText,
  RefreshCw,
  RotateCcw,
  Search,
  Server,
  ShieldCheck,
  SlidersHorizontal,
  UserCheck,
} from "lucide-react";
import { toast } from "sonner";
import { auditApi, type AuditLogItem } from "../../api/endpoints/audit.api";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Modal } from "../../components/common/Modal";
import { Skeleton } from "../../components/feedback/Skeleton";
import {
  AUDIT_ACTION_OPTIONS,
  AUDIT_ACTOR_OPTIONS,
  AUDIT_TARGET_OPTIONS,
  extractAuditDiffRows,
  extractAuditMetadataRows,
  extractAuditReason,
  extractAuditSummary,
  formatActorSubtitle,
  getActionMeta,
  getActorTypeMeta,
  getServiceLabel,
  getTargetTypeLabel,
} from "./utils/auditLogFormatter";
import { shouldToastInCatch } from "@/utils/jobSafety";

type TimePreset = "ALL" | "TODAY" | "7D" | "30D" | "CUSTOM";

function toLocalDateTimeInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function formatDateTime(iso?: string | null): string {
  if (!iso) return "—";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

export const AdminAuditLogsPage: React.FC = () => {
  const [actorType, setActorType] = useState<string>("");
  const [actorId, setActorId] = useState<string>("");
  const [action, setAction] = useState<string>("");
  const [targetType, setTargetType] = useState<string>("");
  const [traceId, setTraceId] = useState<string>("");
  const [keywordInput, setKeywordInput] = useState<string>("");
  const [debouncedKeyword, setDebouncedKeyword] = useState<string>("");
  const [timePreset, setTimePreset] = useState<TimePreset>("ALL");
  const [from, setFrom] = useState<string>("");
  const [to, setTo] = useState<string>("");
  const [showAdvanced, setShowAdvanced] = useState<boolean>(false);
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "action_asc">("newest");
  const [page, setPage] = useState<number>(0);

  const [selectedLog, setSelectedLog] = useState<AuditLogItem | null>(null);
  const [detailTab, setDetailTab] = useState<"readable" | "json">("readable");
  const [exportingFormat, setExportingFormat] = useState<"csv" | "json" | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedKeyword(keywordInput);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [keywordInput]);

  const queryParams = {
    actorType: actorType || undefined,
    actorId: actorId || undefined,
    action: action || undefined,
    targetType: targetType || undefined,
    traceId: traceId || undefined,
    keyword: debouncedKeyword || undefined,
    from: from || undefined,
    to: to || undefined,
    page,
    size: 20,
  };

  const { data: summaryRes, refetch: refetchSummary } = useQuery({
    queryKey: ["admin-audit-logs-summary"],
    queryFn: () => auditApi.getSummary(),
  });

  const { data, isLoading, isError, isFetching, refetch } = useQuery({
    queryKey: ["admin-audit-logs", queryParams],
    queryFn: () => auditApi.getLogs(queryParams),
  });

  const summary = summaryRes?.data;
  const logsPage = data?.data;
  const items = useMemo(() => {
    const raw = logsPage?.items ?? [];
    const list = [...raw];
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "action_asc") {
        return (a.action || "").localeCompare(b.action || "");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [logsPage?.items, sortBy]);
  const pagination = logsPage?.pagination;

  const advancedFilterCount = [actorId.trim(), traceId.trim(), timePreset === "CUSTOM" && (from || to) ? "1" : ""].filter(Boolean).length;
  const hasAnyFilter = Boolean(
    actorType || actorId.trim() || action || targetType || traceId.trim() || keywordInput.trim() || from || to
  );

  const applyTimePreset = (preset: TimePreset) => {
    setTimePreset(preset);
    setPage(0);
    const now = new Date();
    if (preset === "ALL") {
      setFrom("");
      setTo("");
    } else if (preset === "TODAY") {
      const start = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0);
      setFrom(toLocalDateTimeInput(start));
      setTo("");
    } else if (preset === "7D") {
      const start = new Date(now.getTime() - 7 * 24 * 60 * 60 * 1000);
      setFrom(toLocalDateTimeInput(start));
      setTo("");
    } else if (preset === "30D") {
      const start = new Date(now.getTime() - 30 * 24 * 60 * 60 * 1000);
      setFrom(toLocalDateTimeInput(start));
      setTo("");
    } else if (preset === "CUSTOM") {
      setShowAdvanced(true);
    }
  };

  const handleReset = () => {
    setActorType("");
    setActorId("");
    setAction("");
    setTargetType("");
    setTraceId("");
    setKeywordInput("");
    setDebouncedKeyword("");
    setTimePreset("ALL");
    setFrom("");
    setTo("");
    setPage(0);
  };

  const handleRefreshAll = () => {
    void refetch();
    void refetchSummary();
  };

  const handleCopy = async (text: string, label: string) => {
    try {
      await navigator.clipboard.writeText(text);
      toast.success(`Đã sao chép ${label}`);
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể sao chép vào bộ nhớ tạm");
      }
    }
  };

  const openDetailModal = (log: AuditLogItem) => {
    setSelectedLog(log);
    setDetailTab("readable");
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
        keyword: debouncedKeyword || undefined,
        from: from || undefined,
        to: to || undefined,
      });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `nhat-ky-kiem-toan.${format}`;
      a.click();
      URL.revokeObjectURL(url);
      toast.success(`Đã xuất nhật ký kiểm toán (${format.toUpperCase()})`);
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể xuất nhật ký kiểm toán");
      }
    } finally {
      setExportingFormat(null);
    }
  };

  return (
    <div className="w-full space-y-4 pb-4">
      {/* Header */}
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-primary shrink-0" />
            Nhật ký kiểm toán hệ thống
          </h1>
          <p className="mt-0.5 text-xs text-muted">
            Lưu trữ bất biến mọi thao tác quan trọng về tài khoản, phân quyền, thông báo toàn hệ thống và xử lý khiếu nại.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`} />}
            onClick={handleRefreshAll}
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
            Xuất Excel / CSV
          </Button>
          <Button
            variant="outline"
            size="sm"
            isLoading={exportingFormat === "json"}
            leftIcon={<Code2 className="h-4 w-4" />}
            onClick={() => void handleExport("json")}
          >
            Xuất JSON
          </Button>
        </div>
      </div>

      {/* KPI Summary Cards */}
      {summary && (
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Tổng sự kiện ghi nhận</p>
                <p className="text-xl font-bold text-foreground mt-0.5">{summary.totalLogs}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-primary/10 text-primary flex items-center justify-center">
                <Activity className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Trong 24 giờ qua</p>
                <p className="text-xl font-bold text-emerald-700 mt-0.5">{summary.last24Hours}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-emerald-50 text-emerald-600 flex items-center justify-center">
                <Clock className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Thao tác Quản trị &amp; Staff</p>
                <p className="text-xl font-bold text-foreground mt-0.5">{summary.adminAndStaffActions}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-blue-50 text-blue-600 flex items-center justify-center">
                <UserCheck className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Tác vụ hệ thống tự động</p>
                <p className="text-xl font-bold text-foreground mt-0.5">{summary.systemActions}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-slate-100 text-slate-700 flex items-center justify-center">
                <Server className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
        </div>
      )}

      {/* Bộ lọc dễ tiếp cận */}
      <Card>
        <CardHeader className="pb-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <CardTitle className="text-base flex items-center gap-2">
              <Search className="h-4 w-4 text-primary" />
              Tìm kiếm &amp; Lọc nhật ký
            </CardTitle>

            <div className="flex flex-wrap items-center gap-1.5">
              {(
                [
                  { id: "ALL", label: "Tất cả thời gian" },
                  { id: "TODAY", label: "Hôm nay" },
                  { id: "7D", label: "7 ngày qua" },
                  { id: "30D", label: "30 ngày qua" },
                  { id: "CUSTOM", label: "Tùy chọn ngày" },
                ] as const
              ).map((pill) => (
                <button
                  key={pill.id}
                  type="button"
                  onClick={() => applyTimePreset(pill.id)}
                  className={`px-2.5 py-1 rounded-full text-xs font-medium border transition-colors cursor-pointer whitespace-nowrap ${
                    timePreset === pill.id
                      ? "bg-primary text-white border-primary"
                      : "bg-surface text-muted border-border hover:text-foreground hover:bg-slate-50"
                  }`}
                >
                  {pill.label}
                </button>
              ))}
              <select
                aria-label="Sắp xếp nhật ký kiểm toán"
                value={sortBy}
                onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
                className="rounded-lg border border-border bg-surface px-2.5 py-1 text-xs text-foreground outline-none focus:border-primary"
              >
                <option value="newest">Mới nhất</option>
                <option value="oldest">Cũ nhất</option>
                <option value="action_asc">Hành động A → Z</option>
              </select>
            </div>
          </div>
        </CardHeader>
        <CardContent className="space-y-4">
          {/* Hàng lọc chính */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <div>
              <label htmlFor="audit-keyword" className="mb-1 block text-xs font-semibold text-muted">
                Tìm kiếm nội dung
              </label>
              <div className="relative">
                <Search className="h-3.5 w-3.5 text-muted absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  id="audit-keyword"
                  type="text"
                  value={keywordInput}
                  onChange={(e) => {
                    setKeywordInput(e.target.value);
                    setPage(0);
                  }}
                  placeholder="Tìm lý do, tiêu đề, email..."
                  className="w-full h-9 rounded-lg border border-border bg-background pl-8 pr-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
              </div>
            </div>

            <div>
              <label htmlFor="audit-action" className="mb-1 block text-xs font-semibold text-muted">
                Hành động
              </label>
              <select
                id="audit-action"
                value={action}
                onChange={(e) => {
                  setAction(e.target.value);
                  setPage(0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              >
                {AUDIT_ACTION_OPTIONS.map((opt) => (
                  <option key={opt.value || "ALL"} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="audit-target" className="mb-1 block text-xs font-semibold text-muted">
                Loại đối tượng
              </label>
              <select
                id="audit-target"
                value={targetType}
                onChange={(e) => {
                  setTargetType(e.target.value);
                  setPage(0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              >
                {AUDIT_TARGET_OPTIONS.map((opt) => (
                  <option key={opt.value || "ALL"} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="audit-actor-type" className="mb-1 block text-xs font-semibold text-muted">
                Vai trò người thực hiện
              </label>
              <select
                id="audit-actor-type"
                value={actorType}
                onChange={(e) => {
                  setActorType(e.target.value);
                  setPage(0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
              >
                {AUDIT_ACTOR_OPTIONS.map((opt) => (
                  <option key={opt.value || "ALL"} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {/* Thanh mở rộng bộ lọc kỹ thuật & nút đặt lại */}
          <div className="flex flex-wrap items-center justify-between gap-2 pt-1 border-t border-border/60">
            <button
              type="button"
              onClick={() => setShowAdvanced((v) => !v)}
              className="inline-flex items-center gap-1.5 text-xs font-medium text-muted hover:text-foreground transition-colors cursor-pointer"
            >
              <SlidersHorizontal className="h-3.5 w-3.5" />
              Bộ lọc kỹ thuật nâng cao (UUID, Trace ID, Giờ cụ thể)
              {advancedFilterCount > 0 && (
                <Badge variant="primary" size="sm">
                  {advancedFilterCount}
                </Badge>
              )}
              {showAdvanced ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
            </button>

            {hasAnyFilter && (
              <Button variant="ghost" size="sm" leftIcon={<RotateCcw className="h-3.5 w-3.5" />} onClick={handleReset}>
                Đặt lại bộ lọc
              </Button>
            )}
          </div>

          {/* Bộ lọc kỹ thuật nâng cao (thu gọn mặc định) */}
          {showAdvanced && (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 pt-2 rounded-lg bg-slate-50/70 border border-border p-3">
              <div>
                <label htmlFor="audit-actor-id" className="mb-1 block text-xs font-semibold text-muted">
                  Mã người thực hiện (UUID)
                </label>
                <input
                  id="audit-actor-id"
                  type="text"
                  value={actorId}
                  onChange={(e) => {
                    setActorId(e.target.value);
                    setPage(0);
                  }}
                  placeholder="Nhập UUID tài khoản..."
                  className="w-full h-9 rounded-lg border border-border bg-surface px-3 text-xs font-mono text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
              </div>

              <div>
                <label htmlFor="audit-trace-id" className="mb-1 block text-xs font-semibold text-muted">
                  Trace ID (Grafana / Loki)
                </label>
                <input
                  id="audit-trace-id"
                  type="text"
                  value={traceId}
                  onChange={(e) => {
                    setTraceId(e.target.value);
                    setPage(0);
                  }}
                  placeholder="Nhập mã Trace ID..."
                  className="w-full h-9 rounded-lg border border-border bg-surface px-3 text-xs font-mono text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
              </div>

              <div>
                <label htmlFor="audit-from" className="mb-1 block text-xs font-semibold text-muted">
                  Từ thời điểm
                </label>
                <input
                  id="audit-from"
                  type="datetime-local"
                  value={from}
                  onChange={(e) => {
                    setFrom(e.target.value);
                    setTimePreset("CUSTOM");
                    setPage(0);
                  }}
                  className="w-full h-9 rounded-lg border border-border bg-surface px-3 text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
              </div>

              <div>
                <label htmlFor="audit-to" className="mb-1 block text-xs font-semibold text-muted">
                  Đến thời điểm
                </label>
                <input
                  id="audit-to"
                  type="datetime-local"
                  value={to}
                  onChange={(e) => {
                    setTo(e.target.value);
                    setTimePreset("CUSTOM");
                    setPage(0);
                  }}
                  className="w-full h-9 rounded-lg border border-border bg-surface px-3 text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                />
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      {/* Bảng nhật ký dễ đọc */}
      <Card>
        <CardHeader className="pb-3 border-b border-border">
          <div className="flex items-center justify-between gap-2">
            <CardTitle className="text-base">
              Danh sách sự kiện ({pagination?.totalElements ?? items.length})
            </CardTitle>
            <span className="text-xs text-muted">Bấm vào từng dòng để xem chi tiết đầy đủ</span>
          </div>
        </CardHeader>
        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-4 space-y-3">
              {[1, 2, 3, 4, 5].map((i) => (
                <Skeleton key={i} className="h-12 rounded-lg" />
              ))}
            </div>
          ) : isError ? (
            <div className="p-8 text-center text-sm text-rose-600">
              Không thể kết nối tới dịch vụ kiểm toán. Vui lòng thử lại sau.
            </div>
          ) : items.length === 0 ? (
            <div className="py-12 text-center text-sm text-muted">
              Không có bản ghi kiểm toán nào phù hợp với điều kiện lọc.
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full min-w-[920px] text-left text-sm">
                <thead className="border-b border-border bg-slate-50/80 text-xs font-semibold uppercase text-muted">
                  <tr>
                    <th className="px-4 py-3">Thời gian</th>
                    <th className="px-4 py-3">Người thực hiện</th>
                    <th className="px-4 py-3">Hành động</th>
                    <th className="px-4 py-3">Đối tượng &amp; Nội dung tóm tắt</th>
                    <th className="px-4 py-3">Nguồn hệ thống</th>
                    <th className="px-4 py-3 text-right">Chi tiết</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {items.map((log) => {
                    const actorMeta = getActorTypeMeta(log.actorType);
                    const actionMeta = getActionMeta(log.action);
                    const actorSub = formatActorSubtitle(log);
                    const targetLabel = getTargetTypeLabel(log.targetType);
                    const summaryText = extractAuditSummary(log);
                    const serviceLabel = getServiceLabel(log.sourceService);

                    return (
                      <tr
                        key={log.id}
                        onClick={() => openDetailModal(log)}
                        className="hover:bg-slate-50/80 cursor-pointer transition-colors"
                      >
                        <td className="px-4 py-3 whitespace-nowrap text-xs text-muted">
                          {formatDateTime(log.createdAt)}
                        </td>
                        <td className="px-4 py-3">
                          <div className="space-y-1">
                            <Badge variant={actorMeta.variant} size="sm">
                              {actorMeta.label}
                            </Badge>
                            {actorSub && (
                              <div
                                className="text-xs font-medium text-foreground truncate max-w-[170px]"
                                title={log.actorEmail || log.actorId || actorSub}
                              >
                                {actorSub}
                              </div>
                            )}
                            {log.actorEmail && log.actorEmail !== actorSub && (
                              <div className="text-[11px] text-muted truncate max-w-[170px]" title={log.actorEmail}>
                                {log.actorEmail}
                              </div>
                            )}
                          </div>
                        </td>
                        <td className="px-4 py-3 whitespace-nowrap">
                          <Badge variant={actionMeta.variant} size="sm" title={log.action}>
                            {actionMeta.label}
                          </Badge>
                        </td>
                        <td className="px-4 py-3">
                          <div className="space-y-0.5 max-w-[300px]">
                            <div className="text-xs font-semibold text-foreground">{targetLabel}</div>
                            <div className="text-xs text-muted line-clamp-2" title={summaryText}>
                              {summaryText}
                            </div>
                          </div>
                        </td>
                        <td className="px-4 py-3 text-xs">
                          <div className="font-medium text-foreground whitespace-nowrap">{serviceLabel}</div>
                          {log.sourceService && (
                            <div className="text-[11px] text-muted font-mono">{log.sourceService}</div>
                          )}
                        </td>
                        <td className="px-4 py-3 text-right" onClick={(e) => e.stopPropagation()}>
                          <Button
                            variant="outline"
                            size="sm"
                            leftIcon={<Eye className="h-3.5 w-3.5" />}
                            onClick={() => openDetailModal(log)}
                          >
                            Chi tiết
                          </Button>
                        </td>
                      </tr>
                    );
                  })}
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
                  Trang trước
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!pagination.hasNext}
                  rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Trang sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      {/* Modal chi tiết sự kiện (Tổng quan dễ đọc + Dữ liệu kỹ thuật JSON) */}
      <Modal
        isOpen={Boolean(selectedLog)}
        onClose={() => setSelectedLog(null)}
        title="Chi tiết sự kiện kiểm toán"
        size="lg"
        footer={
          <div className="flex items-center justify-between w-full">
            <div className="inline-flex rounded-lg border border-border bg-slate-50 p-0.5 text-xs">
              <button
                type="button"
                onClick={() => setDetailTab("readable")}
                className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md font-medium transition-colors cursor-pointer ${
                  detailTab === "readable"
                    ? "bg-surface text-foreground shadow-2xs"
                    : "text-muted hover:text-foreground"
                }`}
              >
                <FileText className="h-3.5 w-3.5" />
                Tổng quan dễ đọc
              </button>
              <button
                type="button"
                onClick={() => setDetailTab("json")}
                className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md font-medium transition-colors cursor-pointer ${
                  detailTab === "json"
                    ? "bg-surface text-foreground shadow-2xs"
                    : "text-muted hover:text-foreground"
                }`}
              >
                <Code2 className="h-3.5 w-3.5" />
                Dữ liệu kỹ thuật (JSON)
              </button>
            </div>
            <Button variant="outline" size="sm" onClick={() => setSelectedLog(null)}>
              Đóng
            </Button>
          </div>
        }
      >
        {selectedLog && (() => {
          const actorMeta = getActorTypeMeta(selectedLog.actorType);
          const actionMeta = getActionMeta(selectedLog.action);
          const actorSub = formatActorSubtitle(selectedLog);
          const reason = extractAuditReason(selectedLog.detail);
          const diffRows = extractAuditDiffRows(selectedLog.detail);
          const metadataRows = extractAuditMetadataRows(selectedLog.detail);

          if (detailTab === "json") {
            const rawJson = JSON.stringify(selectedLog, null, 2);
            return (
              <div className="space-y-3">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-muted">Dữ liệu gốc từ hệ thống kiểm toán</span>
                  <Button
                    variant="outline"
                    size="sm"
                    leftIcon={<Copy className="h-3.5 w-3.5" />}
                    onClick={() => void handleCopy(rawJson, "dữ liệu JSON")}
                  >
                    Sao chép JSON
                  </Button>
                </div>
                <pre className="max-h-96 overflow-auto rounded-lg border border-border bg-slate-50 p-3 font-mono text-xs text-foreground">
                  {rawJson}
                </pre>
              </div>
            );
          }

          return (
            <div className="space-y-4 text-sm">
              {/* Khối thông tin chính */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 rounded-lg border border-border bg-slate-50/70 p-3.5 text-xs">
                <div>
                  <div className="text-muted">Hành động</div>
                  <div className="mt-1 flex flex-wrap items-center gap-1.5">
                    <Badge variant={actionMeta.variant} size="sm">
                      {actionMeta.label}
                    </Badge>
                    <span className="font-mono text-[11px] text-muted">{selectedLog.action}</span>
                  </div>
                </div>

                <div>
                  <div className="text-muted">Thời gian ghi nhận</div>
                  <div className="mt-1 font-semibold text-foreground">{formatDateTime(selectedLog.createdAt)}</div>
                </div>

                <div>
                  <div className="text-muted">Người thực hiện</div>
                  <div className="mt-1 flex flex-wrap items-center gap-1.5">
                    <Badge variant={actorMeta.variant} size="sm">
                      {actorMeta.label}
                    </Badge>
                    {actorSub && <span className="font-semibold text-foreground">{actorSub}</span>}
                  </div>
                  {selectedLog.actorEmail && (
                    <div className="mt-0.5 text-[11px] text-muted">{selectedLog.actorEmail}</div>
                  )}
                </div>

                <div>
                  <div className="text-muted">Đối tượng bị tác động</div>
                  <div className="mt-1 font-semibold text-foreground">
                    {getTargetTypeLabel(selectedLog.targetType)}
                  </div>
                  {selectedLog.targetId && (
                    <div className="mt-0.5 flex items-center gap-1 font-mono text-[11px] text-muted">
                      <span className="truncate max-w-[200px]" title={selectedLog.targetId}>
                        {selectedLog.targetId}
                      </span>
                      <button
                        type="button"
                        onClick={() => void handleCopy(selectedLog.targetId!, "mã đối tượng")}
                        className="p-0.5 hover:text-foreground cursor-pointer"
                        title="Sao chép mã đối tượng"
                      >
                        <Copy className="h-3 w-3" />
                      </button>
                    </div>
                  )}
                </div>

                <div>
                  <div className="text-muted">Dịch vụ phát sinh</div>
                  <div className="mt-1 font-semibold text-foreground">
                    {getServiceLabel(selectedLog.sourceService)}
                    {selectedLog.sourceService && (
                      <span className="ml-1.5 font-mono text-[11px] font-normal text-muted">
                        ({selectedLog.sourceService})
                      </span>
                    )}
                  </div>
                </div>

                <div>
                  <div className="text-muted">Mã truy vết (Trace ID)</div>
                  <div className="mt-1 flex items-center gap-1.5 font-mono text-[11px] text-foreground">
                    <span className="truncate max-w-[210px]" title={selectedLog.traceId || ""}>
                      {selectedLog.traceId || "—"}
                    </span>
                    {selectedLog.traceId && (
                      <button
                        type="button"
                        onClick={() => void handleCopy(selectedLog.traceId!, "Trace ID")}
                        className="p-0.5 text-muted hover:text-foreground cursor-pointer"
                        title="Sao chép Trace ID"
                      >
                        <Copy className="h-3 w-3" />
                      </button>
                    )}
                  </div>
                </div>
              </div>

              {/* Lý do / Ghi chú */}
              {reason && (
                <div>
                  <div className="mb-1 text-xs font-semibold text-muted">Lý do / Ghi chú xử lý</div>
                  <div className="rounded-lg border border-border bg-surface p-3 text-sm text-foreground">
                    {reason}
                  </div>
                </div>
              )}

              {/* So sánh Trước -> Sau */}
              {diffRows.length > 0 && (
                <div>
                  <div className="mb-1.5 text-xs font-semibold text-muted">Thay đổi dữ liệu (Trước → Sau)</div>
                  <div className="overflow-hidden rounded-lg border border-border">
                    <table className="w-full text-left text-xs">
                      <thead className="border-b border-border bg-slate-50 text-muted">
                        <tr>
                          <th className="px-3 py-2 font-semibold">Thông số</th>
                          <th className="px-3 py-2 font-semibold">Trước khi đổi</th>
                          <th className="px-3 py-2 font-semibold">Sau khi đổi</th>
                        </tr>
                      </thead>
                      <tbody>
                        {diffRows.map((row) => (
                          <tr key={row.label} className="border-b border-border-subtle last:border-b-0">
                            <td className="px-3 py-2 font-medium text-foreground">{row.label}</td>
                            <td className="px-3 py-2 text-muted break-words">{row.before}</td>
                            <td
                              className={`px-3 py-2 break-words ${
                                row.changed ? "font-semibold text-primary" : "text-foreground"
                              }`}
                            >
                              {row.after}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}

              {/* Thông tin bổ sung */}
              {metadataRows.length > 0 && (
                <div>
                  <div className="mb-1.5 text-xs font-semibold text-muted">Thông tin bổ sung</div>
                  <div className="divide-y divide-border rounded-lg border border-border bg-surface text-xs">
                    {metadataRows.map((row, idx) => (
                      <div key={`${row.label}-${idx}`} className="flex flex-col sm:flex-row sm:items-center justify-between gap-1 px-3 py-2">
                        <span className="text-muted font-medium">{row.label}</span>
                        <span className="text-foreground font-medium break-words sm:text-right">{row.value}</span>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              {!reason && diffRows.length === 0 && metadataRows.length === 0 && (
                <div className="rounded-lg border border-dashed border-border py-6 text-center text-xs text-muted">
                  Sự kiện này không có chi tiết bổ sung nào khác. Bạn có thể chuyển sang tab &quot;Dữ liệu kỹ thuật (JSON)&quot; để xem đầy đủ.
                </div>
              )}
            </div>
          );
        })()}
      </Modal>
    </div>
  );
};
