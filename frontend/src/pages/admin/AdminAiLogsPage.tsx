import React, { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Activity,
  BarChart3,
  Clock,
  Eye,
  Filter,
  RotateCcw,
  ShieldBan,
  CheckCircle2,
  AlertTriangle,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
} from "recharts";
import {
  adminAiApi,
  type AiFeatureType,
  type AiLogDto,
  type AiLogStatusType,
} from "../../api/endpoints/adminAi.api";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Modal } from "../../components/common/Modal";

const FEATURE_LABELS: Record<AiFeatureType, string> = {
  RECOMMEND: "Gợi ý việc làm",
  CV: "Viết nháp CV",
  PRACTICE: "Luyện phỏng vấn",
  CHAT: "Trợ lý nghề nghiệp",
};

const STATUS_BADGE: Record<AiLogStatusType, "verified" | "danger" | "warning"> = {
  OK: "verified",
  ERROR: "danger",
  BLOCKED: "warning",
};

export const AdminAiLogsPage: React.FC = () => {
  const [feature, setFeature] = useState<AiFeatureType | "">("");
  const [userId, setUserId] = useState<string>("");
  const [status, setStatus] = useState<AiLogStatusType | "">("");
  const [from, setFrom] = useState<string>("");
  const [to, setTo] = useState<string>("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "tokens_desc" | "latency_desc">("newest");
  const [page, setPage] = useState<number>(0);
  const [selectedLog, setSelectedLog] = useState<AiLogDto | null>(null);

  const {
    data: summaryRes,
    isLoading: isSummaryLoading,
  } = useQuery({
    queryKey: ["admin-ai-usage-summary", from, to],
    queryFn: () => adminAiApi.getUsageSummary(from || undefined, to || undefined),
  });

  const {
    data: logsRes,
    isLoading: isLogsLoading,
    isError: isLogsError,
    refetch: refetchLogs,
    isFetching: isLogsFetching,
  } = useQuery({
    queryKey: ["admin-ai-logs", feature, userId, status, from, to, page],
    queryFn: () =>
      adminAiApi.getLogs({
        feature,
        userId,
        status,
        from: from || undefined,
        to: to || undefined,
        page,
        size: 15,
      }),
  });

  const summary = summaryRes?.data;
  const logPage = logsRes?.data;
  const logs = useMemo(() => {
    const raw = logPage?.items ?? [];
    const list = [...raw];
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "tokens_desc") {
        return ((b.tokensIn ?? 0) + (b.tokensOut ?? 0)) - ((a.tokensIn ?? 0) + (a.tokensOut ?? 0));
      }
      if (sortBy === "latency_desc") {
        return (b.latencyMs ?? 0) - (a.latencyMs ?? 0);
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [logPage?.items, sortBy]);

  const handleResetFilters = () => {
    setFeature("");
    setUserId("");
    setStatus("");
    setFrom("");
    setTo("");
    setPage(0);
  };

  const chartData = (summary?.byDate ?? []).map((item) => ({
    ...item,
    shortDate: item.date.slice(5),
  }));

  return (
    <div className="space-y-4 pb-4">
      {/* Header */}
      <div className="pb-3 border-b border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <span className="p-2 rounded-xl bg-primary-light text-primary">
            <BarChart3 className="h-5 w-5" />
          </span>
          <div>
            <h1 className="text-xl font-bold text-foreground">Nhật ký AI &amp; Thống kê</h1>
            <p className="text-xs text-muted mt-0.5">
              Theo dõi lượt gọi, token tiêu thụ, prompt đã che PII và phản hồi từ mô hình AI
            </p>
          </div>
        </div>
      </div>

      {/* Summary KPIs */}
      <div className="grid grid-cols-2 lg:grid-cols-5 gap-3">
        <Card className="border-border">
          <CardContent className="p-3">
            <div className="text-xs text-muted flex items-center gap-1.5">
              <Activity className="h-3.5 w-3.5 text-primary" /> Tổng lượt gọi
            </div>
            <div className="text-xl font-bold text-foreground mt-0.5">
              {isSummaryLoading ? "—" : (summary?.totalRequests ?? 0).toLocaleString("vi-VN")}
            </div>
          </CardContent>
        </Card>
        <Card className="border-border">
          <CardContent className="p-3">
            <div className="text-xs text-muted flex items-center gap-1.5">
              <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" /> Thành công (OK)
            </div>
            <div className="text-xl font-bold text-emerald-700 mt-0.5">
              {isSummaryLoading ? "—" : (summary?.okCount ?? 0).toLocaleString("vi-VN")}
            </div>
          </CardContent>
        </Card>
        <Card className="border-border">
          <CardContent className="p-3">
            <div className="text-xs text-muted flex items-center gap-1.5">
              <ShieldBan className="h-3.5 w-3.5 text-amber-600" /> Bị chặn (429)
            </div>
            <div className="text-xl font-bold text-amber-700 mt-0.5">
              {isSummaryLoading ? "—" : (summary?.blockedCount ?? 0).toLocaleString("vi-VN")}
            </div>
          </CardContent>
        </Card>
        <Card className="border-border">
          <CardContent className="p-3">
            <div className="text-xs text-muted flex items-center gap-1.5">
              <AlertTriangle className="h-3.5 w-3.5 text-rose-600" /> Lỗi (ERROR)
            </div>
            <div className="text-xl font-bold text-rose-700 mt-0.5">
              {isSummaryLoading ? "—" : (summary?.errorCount ?? 0).toLocaleString("vi-VN")}
            </div>
          </CardContent>
        </Card>
        <Card className="border-border col-span-2 lg:col-span-1">
          <CardContent className="p-3">
            <div className="text-xs text-muted">Tokens (In / Out)</div>
            <div className="text-base font-bold text-foreground mt-0.5">
              {isSummaryLoading
                ? "—"
                : `${(summary?.totalTokensIn ?? 0).toLocaleString("vi-VN")} / ${(summary?.totalTokensOut ?? 0).toLocaleString("vi-VN")}`}
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Charts & Feature Breakdown */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <Card className="border-border lg:col-span-2">
          <CardHeader className="pb-2">
            <CardTitle className="text-sm">Biểu đồ lượt dùng theo ngày</CardTitle>
          </CardHeader>
          <CardContent className="h-56">
            {chartData.length === 0 ? (
              <div className="h-full flex items-center justify-center text-sm text-muted">
                Chưa có dữ liệu trong khoảng thời gian đã chọn
              </div>
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={chartData}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="shortDate" tick={{ fontSize: 12 }} />
                  <YAxis allowDecimals={false} tick={{ fontSize: 12 }} />
                  <Tooltip />
                  <Legend />
                  <Bar dataKey="count" name="Lượt gọi" fill="#2563eb" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            )}
          </CardContent>
        </Card>

        <Card className="border-border">
          <CardHeader className="pb-2">
            <CardTitle className="text-sm">Theo tính năng</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2 max-h-56 overflow-y-auto">
            {(summary?.byFeature ?? []).map((item) => (
              <div
                key={item.feature}
                className="p-2.5 rounded-lg border border-border bg-background/60 flex items-center justify-between"
              >
                <div>
                  <div className="text-sm font-semibold text-foreground">
                    {FEATURE_LABELS[item.feature] || item.feature}
                  </div>
                  <div className="text-[11px] text-muted">
                    Tokens: {item.tokensIn.toLocaleString("vi-VN")} in / {item.tokensOut.toLocaleString("vi-VN")} out
                  </div>
                </div>
                <span className="text-sm font-bold text-primary">
                  {item.count.toLocaleString("vi-VN")} lượt
                </span>
              </div>
            ))}
          </CardContent>
        </Card>
      </div>

      {/* Filters */}
      <Card className="border-border">
        <CardContent className="p-4">
          <div className="flex items-center justify-between gap-2 mb-3">
            <div className="flex items-center gap-2 text-xs font-semibold text-muted uppercase tracking-wider">
              <Filter className="h-3.5 w-3.5" /> Bộ lọc nhật ký
            </div>
            <select
              aria-label="Sắp xếp nhật ký AI"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="tokens_desc">Token cao nhất</option>
              <option value="latency_desc">Độ trễ cao nhất</option>
            </select>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-3">
            <select
              value={feature}
              onChange={(e) => {
                setFeature(e.target.value as AiFeatureType | "");
                setPage(0);
              }}
              className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground"
            >
              <option value="">Tất cả tính năng</option>
              <option value="RECOMMEND">RECOMMEND</option>
              <option value="CV">CV</option>
              <option value="PRACTICE">PRACTICE</option>
              <option value="CHAT">CHAT</option>
            </select>

            <select
              value={status}
              onChange={(e) => {
                setStatus(e.target.value as AiLogStatusType | "");
                setPage(0);
              }}
              className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground"
            >
              <option value="">Tất cả trạng thái</option>
              <option value="OK">OK</option>
              <option value="BLOCKED">BLOCKED</option>
              <option value="ERROR">ERROR</option>
            </select>

            <input
              type="text"
              value={userId}
              onChange={(e) => {
                setUserId(e.target.value);
                setPage(0);
              }}
              placeholder="Lọc theo User UUID..."
              className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground"
            />

            <input
              type="date"
              value={from}
              onChange={(e) => {
                setFrom(e.target.value);
                setPage(0);
              }}
              aria-label="Từ ngày"
              className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground"
            />

            <input
              type="date"
              value={to}
              onChange={(e) => {
                setTo(e.target.value);
                setPage(0);
              }}
              aria-label="Đến ngày"
              className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground"
            />

            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={handleResetFilters}
              leftIcon={<RotateCcw className="h-4 w-4" />}
            >
              Đặt lại
            </Button>
          </div>
        </CardContent>
      </Card>

      {/* Logs Table */}
      <Card className="border-border">
        <CardContent className="p-0 overflow-x-auto">
          {isLogsLoading ? (
            <div className="p-8 text-center text-sm text-muted">Đang tải nhật ký AI...</div>
          ) : isLogsError ? (
            <div className="p-8 text-center space-y-3">
              <div className="text-sm font-semibold text-rose-700">Không thể tải nhật ký AI</div>
              <p className="text-xs text-muted">Vui lòng kiểm tra định dạng bộ lọc hoặc kết nối tới service.</p>
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => void refetchLogs()}
                isLoading={isLogsFetching}
              >
                Thử lại
              </Button>
            </div>
          ) : logs.length === 0 ? (
            <div className="p-10 text-center text-sm text-muted">
              Không có bản ghi nhật ký nào phù hợp với bộ lọc hiện tại.
            </div>
          ) : (
            <table className="w-full text-left border-collapse text-sm">
              <thead>
                <tr className="border-b border-border bg-background/60 text-xs text-muted uppercase">
                  <th className="py-3 px-4 font-semibold">Thời gian</th>
                  <th className="py-3 px-4 font-semibold">Tính năng</th>
                  <th className="py-3 px-4 font-semibold">User ID</th>
                  <th className="py-3 px-4 font-semibold">Provider / Model</th>
                  <th className="py-3 px-4 font-semibold">Tokens (In/Out)</th>
                  <th className="py-3 px-4 font-semibold">Latency</th>
                  <th className="py-3 px-4 font-semibold">Trạng thái</th>
                  <th className="py-3 px-4 font-semibold text-right">Chi tiết</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {logs.map((row) => (
                  <tr
                    key={row.id}
                    onClick={() => setSelectedLog(row)}
                    className="hover:bg-background/60 cursor-pointer transition-colors"
                  >
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-muted">
                      {new Date(row.createdAt).toLocaleString("vi-VN")}
                    </td>
                    <td className="py-3 px-4 whitespace-nowrap font-medium text-foreground">
                      {row.feature}
                    </td>
                    <td className="py-3 px-4 font-mono text-xs text-muted max-w-[140px] truncate">
                      {row.userId || "—"}
                    </td>
                    <td className="py-3 px-4 whitespace-nowrap text-xs">
                      <span className="font-semibold text-foreground">{row.provider}</span>
                      <span className="text-muted"> / {row.model}</span>
                    </td>
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-muted">
                      {row.tokensIn} / {row.tokensOut}
                    </td>
                    <td className="py-3 px-4 whitespace-nowrap text-xs text-muted">
                      <span className="inline-flex items-center gap-1">
                        <Clock className="h-3 w-3" /> {row.latencyMs} ms
                      </span>
                    </td>
                    <td className="py-3 px-4 whitespace-nowrap">
                      <Badge variant={STATUS_BADGE[row.status]}>{row.status}</Badge>
                    </td>
                    <td className="py-3 px-4 text-right">
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        onClick={(e) => {
                          e.stopPropagation();
                          setSelectedLog(row);
                        }}
                        leftIcon={<Eye className="h-3.5 w-3.5" />}
                      >
                        Xem
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}

          {/* Pagination */}
          {logPage && logPage.totalPages > 1 && (
            <div className="flex items-center justify-between px-4 py-3 border-t border-border bg-background/60 text-xs text-muted">
              <span>
                Trang {logPage.page + 1} / {logPage.totalPages} (Tổng {logPage.totalElements} dòng)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  disabled={logPage.page <= 0}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                >
                  Trước
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  disabled={logPage.page + 1 >= logPage.totalPages}
                  onClick={() => setPage((p) => p + 1)}
                  rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      {/* Log Detail Modal */}
      <Modal
        isOpen={Boolean(selectedLog)}
        onClose={() => setSelectedLog(null)}
        title="Chi tiết nhật ký gọi AI"
        size="xl"
        footer={
          <Button variant="outline" size="sm" onClick={() => setSelectedLog(null)}>
            Đóng
          </Button>
        }
      >
        {selectedLog && (
          <div className="space-y-4 text-sm">
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 rounded-lg border border-border bg-background/60 p-3 text-xs">
              <div>
                <span className="text-muted block">Tính năng</span>
                <span className="font-semibold text-foreground">{selectedLog.feature}</span>
              </div>
              <div>
                <span className="text-muted block">Provider / Model</span>
                <span className="font-semibold text-foreground">
                  {selectedLog.provider} / {selectedLog.model}
                </span>
              </div>
              <div>
                <span className="text-muted block">Tokens / Latency</span>
                <span className="font-semibold text-foreground">
                  {selectedLog.tokensIn} in / {selectedLog.tokensOut} out ({selectedLog.latencyMs} ms)
                </span>
              </div>
              <div>
                <span className="text-muted block">Trạng thái</span>
                <Badge variant={STATUS_BADGE[selectedLog.status]}>{selectedLog.status}</Badge>
              </div>
            </div>

            <div>
              <div className="text-xs font-semibold text-muted uppercase mb-1.5">
                Prompt đã che PII (prompt_masked)
              </div>
              <pre className="whitespace-pre-wrap break-words rounded-lg border border-border bg-slate-900 text-slate-100 p-3.5 text-xs max-h-60 overflow-y-auto">
                {selectedLog.promptMasked}
              </pre>
            </div>

            <div>
              <div className="text-xs font-semibold text-muted uppercase mb-1.5">
                Phản hồi từ AI (response)
              </div>
              <pre className="whitespace-pre-wrap break-words rounded-lg border border-border bg-background/60 text-foreground p-3.5 text-xs max-h-60 overflow-y-auto">
                {selectedLog.response || "(Không có phản hồi)"}
              </pre>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};

export default AdminAiLogsPage;
