import { useState, useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { RefreshCw, Search, Download, X } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/common/Button";
import { Card, CardContent } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Skeleton } from "@/components/feedback/Skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { contactApi, type ContactAccessLog, type StaffContactAccessLogsParams, type ContactAccessVia } from "@/api/endpoints/contact.api";

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const VIA_BADGE: Record<ContactAccessVia, { label: string; variant: "default" | "primary" | "verified" }> = {
  APPLICATION: { label: "Ứng tuyển", variant: "verified" },
  APPROVED_REQUEST: { label: "Yêu cầu được duyệt", variant: "primary" },
};

export function StaffContactAccessLogsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();

  const [companyIdFilter, setCompanyIdFilter] = useState(searchParams.get("companyId") || "");
  const [userIdFilter, setUserIdFilter] = useState(searchParams.get("userId") || "");
  const [fromFilter, setFromFilter] = useState(searchParams.get("from") || "");
  const [toFilter, setToFilter] = useState(searchParams.get("to") || "");
  const [viaFilter, setViaFilter] = useState<ContactAccessVia | "">("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "company_asc">("newest");
  const [searchQuery, setSearchQuery] = useState(searchParams.get("q") || "");
  const [page, setPage] = useState(() => parseInt(searchParams.get("page") || "0", 10));
  const pageSize = 10;

  // Chỉ gửi param UUID lên backend khi khớp định dạng UUID đầy đủ; nếu nhập tên hoặc tiền tố thì lọc trên danh sách đã tải
  const params: StaffContactAccessLogsParams = useMemo(() => ({
    companyId: UUID_REGEX.test(companyIdFilter.trim()) ? companyIdFilter.trim() : undefined,
    userId: UUID_REGEX.test(userIdFilter.trim()) ? userIdFilter.trim() : undefined,
    from: fromFilter || undefined,
    to: toFilter || undefined,
  }), [companyIdFilter, userIdFilter, fromFilter, toFilter]);

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["staff", "contact-access-logs", params],
    queryFn: () => contactApi.getAccessLogs(params),
    staleTime: 30_000,
  });

  const logs: ContactAccessLog[] = useMemo(() => data?.data || [], [data?.data]);

  // Client-side filtering for search query, non-UUID company name/prefix, and user ID prefix
  const filteredLogs = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    const companyText = companyIdFilter.trim().toLowerCase().replace(/^#/, "");
    const userText = userIdFilter.trim().toLowerCase().replace(/^#/, "");
    const isCompanyUuid = UUID_REGEX.test(companyIdFilter.trim());
    const isUserUuid = UUID_REGEX.test(userIdFilter.trim());

    const list = logs.filter(log => {
      if (viaFilter && log.via !== viaFilter) return false;
      if (query && !(
        log.hrId.toLowerCase().includes(query) ||
        (log.hrName?.toLowerCase().includes(query) ?? false) ||
        (log.hrEmail?.toLowerCase().includes(query) ?? false) ||
        log.userId.toLowerCase().includes(query) ||
        (log.candidateName?.toLowerCase().includes(query) ?? false) ||
        (log.candidateEmail?.toLowerCase().includes(query) ?? false) ||
        log.companyId.toLowerCase().includes(query) ||
        (log.companyName?.toLowerCase().includes(query) ?? false)
      )) {
        return false;
      }
      if (companyText && !isCompanyUuid && !(
        log.companyId.toLowerCase().startsWith(companyText) ||
        (log.companyName?.toLowerCase().includes(companyText) ?? false)
      )) {
        return false;
      }
      if (userText && !isUserUuid && !log.userId.toLowerCase().startsWith(userText)) {
        return false;
      }
      return true;
    });
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "company_asc") {
        return (a.companyName || a.companyId || "").localeCompare(b.companyName || b.companyId || "", "vi");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [logs, searchQuery, companyIdFilter, userIdFilter, viaFilter, sortBy]);

  // Pagination
  const totalPages = Math.ceil(filteredLogs.length / pageSize);
  const paginatedLogs = filteredLogs.slice(page * pageSize, (page + 1) * pageSize);

  // Update URL when filters change
  const updateUrl = () => {
    const params = new URLSearchParams();
    if (companyIdFilter) params.set("companyId", companyIdFilter);
    if (userIdFilter) params.set("userId", userIdFilter);
    if (fromFilter) params.set("from", fromFilter);
    if (toFilter) params.set("to", toFilter);
    if (searchQuery) params.set("q", searchQuery);
    if (page > 0) params.set("page", page.toString());
    setSearchParams(params, { replace: true });
  };

  const handleFilterChange = () => {
    setPage(0);
    updateUrl();
  };

  const handleSearchChange = (query: string) => {
    setSearchQuery(query);
    setPage(0);
    updateUrl();
  };

  const handleExportCsv = () => {
    if (filteredLogs.length === 0) {
      toast.info("Không có dữ liệu để xuất.");
      return;
    }
    const escapeCell = (val: string) => `"${val.replace(/"/g, '""')}"`;
    const headers = ["HR", "Email HR", "HR ID", "Ứng viên", "Email ứng viên", "User ID", "Công ty", "Cách thức truy cập", "Thời gian"];
    const rows = filteredLogs.map((log) => [
      log.hrName || "",
      log.hrEmail || "",
      log.hrId,
      log.candidateName || "",
      log.candidateEmail || "",
      log.userId,
      log.companyName || log.companyId,
      VIA_BADGE[log.via]?.label || log.via,
      new Date(log.createdAt).toLocaleString("vi-VN"),
    ]);
    const csv = "\uFEFF" + [headers, ...rows].map((r) => r.map((c) => escapeCell(String(c))).join(",")).join("\r\n");
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `nhat-ky-xem-lien-he-${new Date().toISOString().slice(0, 10)}.csv`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
    toast.success(`Đã xuất ${filteredLogs.length} bản ghi nhật ký.`);
  };

  const hasActiveFilters = Boolean(
    searchQuery.trim() || viaFilter || fromFilter || toFilter || companyIdFilter.trim() || userIdFilter.trim() || sortBy !== "newest"
  );

  const handleResetAllFilters = () => {
    setSearchQuery("");
    setCompanyIdFilter("");
    setUserIdFilter("");
    setFromFilter("");
    setToFilter("");
    setViaFilter("");
    setSortBy("newest");
    setPage(0);
    setSearchParams(new URLSearchParams(), { replace: true });
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-4 border-b border-border">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold text-foreground">Nhật ký xem thông tin liên hệ</h1>
          <p className="text-xs sm:text-sm text-muted mt-0.5">Theo dõi lịch sử HR xem email và số điện thoại của ứng viên</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`} />}
            onClick={() => queryClient.invalidateQueries({ queryKey: ["staff", "contact-access-logs"] })}
          >
            Làm mới
          </Button>
          <Button
            variant="outline"
            size="sm"
            leftIcon={<Download className="h-3.5 w-3.5" />}
            onClick={handleExportCsv}
            disabled={filteredLogs.length === 0}
          >
            Xuất Excel
          </Button>
        </div>
      </div>

      <Card>
        <CardContent className="p-4 sm:p-5 space-y-4">
          {/* Unified Filter & Sort Toolbar */}
          <div className="rounded-xl border border-border bg-background/50 p-3 space-y-2.5">
            <div className="flex flex-col md:flex-row gap-2.5 items-stretch md:items-center">
              <div className="relative flex-1 min-w-0">
                <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                <input
                  type="search"
                  placeholder="Tìm kiếm tên/email/ID của HR, ứng viên hoặc công ty..."
                  value={searchQuery}
                  onChange={(e) => handleSearchChange(e.target.value)}
                  className="w-full h-9 pl-9 pr-3 rounded-lg border border-border bg-surface text-sm text-foreground placeholder:text-muted outline-none focus:border-primary focus:ring-2 focus:ring-primary/20"
                />
              </div>

              <div className="flex flex-wrap sm:flex-nowrap items-center gap-2 shrink-0">
                <select
                  aria-label="Lọc cách thức truy cập"
                  value={viaFilter}
                  onChange={(e) => { setViaFilter(e.target.value as ContactAccessVia | ""); setPage(0); }}
                  className="h-9 flex-1 sm:flex-none sm:w-44 rounded-lg border border-border bg-surface px-3 text-xs font-medium text-foreground outline-none focus:border-primary"
                >
                  <option value="">Tất cả cách thức</option>
                  <option value="APPLICATION">Ứng tuyển</option>
                  <option value="APPROVED_REQUEST">Yêu cầu được duyệt</option>
                </select>

                <select
                  aria-label="Sắp xếp nhật ký"
                  value={sortBy}
                  onChange={(e) => { setSortBy(e.target.value as typeof sortBy); setPage(0); }}
                  className="h-9 flex-1 sm:flex-none sm:w-36 rounded-lg border border-border bg-surface px-3 text-xs font-medium text-foreground outline-none focus:border-primary"
                >
                  <option value="newest">Mới nhất</option>
                  <option value="oldest">Cũ nhất</option>
                  <option value="company_asc">Công ty A → Z</option>
                </select>

                {hasActiveFilters && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    leftIcon={<X className="h-3.5 w-3.5" />}
                    onClick={handleResetAllFilters}
                    className="h-9 shrink-0 text-muted hover:text-foreground"
                  >
                    Xóa lọc
                  </Button>
                )}
              </div>
            </div>

            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 pt-2 border-t border-border-subtle">
              <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
                <span className="font-medium text-foreground">Khoảng thời gian:</span>
                <input
                  type="date"
                  aria-label="Từ ngày"
                  value={fromFilter}
                  onChange={(e) => { setFromFilter(e.target.value); handleFilterChange(); }}
                  className="h-8 rounded-lg border border-border bg-surface px-2.5 text-xs text-foreground outline-none focus:border-primary"
                />
                <span>đến</span>
                <input
                  type="date"
                  aria-label="Đến ngày"
                  value={toFilter}
                  onChange={(e) => { setToFilter(e.target.value); handleFilterChange(); }}
                  className="h-8 rounded-lg border border-border bg-surface px-2.5 text-xs text-foreground outline-none focus:border-primary"
                />
              </div>

              <span className="text-xs text-muted tabular-nums">
                Hiển thị <strong className="text-foreground">{filteredLogs.length}</strong> / {logs.length} bản ghi
              </span>
            </div>
          </div>

          {isLoading ? (
            <div className="space-y-3 py-4">
              {Array.from({ length: 5 }).map((_, i) => (
                <Skeleton key={i} className="h-11 w-full" />
              ))}
            </div>
          ) : isError ? (
            <ListErrorState
              title="Không thể tải nhật ký truy cập liên hệ"
              message="Đã xảy ra lỗi khi tải nhật ký. Vui lòng thử lại."
              onRetry={() => void refetch()}
              isRetrying={isFetching}
            />
          ) : filteredLogs.length === 0 ? (
            <EmptyState
              title="Không có nhật ký truy cập nào"
              description={
                hasActiveFilters
                  ? "Không có bản ghi nào khớp với điều kiện lọc hiện tại."
                  : "Chưa có lượt truy cập thông tin liên hệ nào được ghi nhận."
              }
              action={
                hasActiveFilters ? (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={handleResetAllFilters}
                  >
                    Xóa bộ lọc
                  </Button>
                ) : undefined
              }
            />
          ) : (
            <div className="overflow-x-auto rounded-xl border border-border">
              <table className="w-full text-sm">
                <thead className="bg-background/70 border-b border-border text-xs uppercase text-muted">
                  <tr>
                    <th className="text-left py-3 px-4 font-semibold">HR</th>
                    <th className="text-left py-3 px-4 font-semibold">Ứng viên</th>
                    <th className="text-left py-3 px-4 font-semibold">Công ty</th>
                    <th className="text-left py-3 px-4 font-semibold">Cách thức truy cập</th>
                    <th className="text-left py-3 px-4 font-semibold">Thời gian</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border-subtle">
                  {paginatedLogs.map((log) => (
                    <tr key={log.id} className="hover:bg-background/60 transition-colors">
                      <td className="py-3 px-4">
                        <div className="font-medium text-foreground">
                          {log.hrName || log.hrEmail || log.hrId}
                        </div>
                        {(log.hrName || log.hrEmail) && (
                          <div className="text-xs text-muted font-mono truncate max-w-[220px]" title={log.hrEmail || log.hrId}>
                            {log.hrName && log.hrEmail ? log.hrEmail : log.hrId}
                          </div>
                        )}
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-medium text-foreground">
                          {log.candidateName || log.candidateEmail || log.userId}
                        </div>
                        {(log.candidateName || log.candidateEmail) && (
                          <div className="text-xs text-muted font-mono truncate max-w-[220px]" title={log.candidateEmail || log.userId}>
                            {log.candidateName && log.candidateEmail ? log.candidateEmail : log.userId}
                          </div>
                        )}
                      </td>
                      <td className="py-3 px-4 text-foreground">{log.companyName || log.companyId}</td>
                      <td className="py-3 px-4 whitespace-nowrap">
                        <Badge variant={VIA_BADGE[log.via].variant}>
                          {VIA_BADGE[log.via].label}
                        </Badge>
                      </td>
                      <td className="py-3 px-4 whitespace-nowrap text-muted tabular-nums">
                        {new Date(log.createdAt).toLocaleString("vi-VN")}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {/* Pagination */}
          {totalPages > 1 && (
            <div className="flex items-center justify-center gap-2 mt-4">
              <Button
                variant="outline"
                size="sm"
                onClick={() => { setPage(page - 1); updateUrl(); }}
                disabled={page === 0}
              >
                Trước
              </Button>
              <span className="text-sm text-muted">
                Trang {page + 1} / {totalPages}
              </span>
              <Button
                variant="outline"
                size="sm"
                onClick={() => { setPage(page + 1); updateUrl(); }}
                disabled={page >= totalPages - 1}
              >
                Sau
              </Button>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}