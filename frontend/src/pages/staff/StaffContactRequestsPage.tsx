import { useState, useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { RefreshCw, Search, ShieldCheck, X } from "lucide-react";
import { Button } from "@/components/common/Button";
import { Card, CardContent } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Skeleton } from "@/components/feedback/Skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { contactApi, type ContactRequest, type ContactRequestStatus } from "@/api/endpoints/contact.api";

const STATUS_BADGE: Record<ContactRequestStatus, { label: string; variant: "default" | "primary" | "warning" | "danger" | "verified" }> = {
  PENDING: { label: "Chờ ứng viên duyệt", variant: "warning" },
  APPROVED: { label: "Đã chấp thuận", variant: "verified" },
  REJECTED: { label: "Đã từ chối", variant: "danger" },
};

export function StaffContactRequestsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();

  const [statusFilter, setStatusFilter] = useState<ContactRequestStatus | "">(
    (searchParams.get("status") as ContactRequestStatus) || ""
  );
  const [searchQuery, setSearchQuery] = useState(searchParams.get("q") || "");
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "status">("newest");
  const [page, setPage] = useState(() => parseInt(searchParams.get("page") || "0", 10));
  const pageSize = 10;

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["staff", "contact-requests", statusFilter],
    queryFn: () => contactApi.getContactRequests(statusFilter || undefined),
    staleTime: 30_000,
  });

  const requests: ContactRequest[] = useMemo(() => data?.data || [], [data?.data]);

  const filteredRequests = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    const list = query
      ? requests.filter((req) =>
          req.reason.toLowerCase().includes(query) ||
          req.userId.toLowerCase().includes(query) ||
          req.companyId.toLowerCase().includes(query) ||
          (req.companyName?.toLowerCase().includes(query) ?? false) ||
          (req.hrName?.toLowerCase().includes(query) ?? false) ||
          (req.hrEmail?.toLowerCase().includes(query) ?? false) ||
          (req.candidateName?.toLowerCase().includes(query) ?? false) ||
          (req.candidateEmail?.toLowerCase().includes(query) ?? false) ||
          (req.rejectReason?.toLowerCase().includes(query) ?? false)
        )
      : [...requests];
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (sortBy === "status") {
        return (a.status || "").localeCompare(b.status || "");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [requests, searchQuery, sortBy]);

  const updateUrl = (nextStatus = statusFilter, nextQuery = searchQuery, nextPage = page) => {
    const params = new URLSearchParams();
    if (nextStatus) params.set("status", nextStatus);
    if (nextQuery) params.set("q", nextQuery);
    if (nextPage > 0) params.set("page", nextPage.toString());
    setSearchParams(params, { replace: true });
  };

  const totalPages = Math.max(1, Math.ceil(filteredRequests.length / pageSize));
  const safePage = Math.min(page, totalPages - 1);
  const paginatedRequests = filteredRequests.slice(safePage * pageSize, (safePage + 1) * pageSize);
  const hasActiveFilter = Boolean(statusFilter || searchQuery.trim() || sortBy !== "newest");

  return (
    <div className="space-y-5">
      <div className="pb-4 border-b border-border flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold text-foreground flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-primary shrink-0" />
            Quản lý yêu cầu mở liên hệ
          </h1>
          <p className="text-xs sm:text-sm text-muted mt-0.5">
            Theo dõi lịch sử các yêu cầu mở thông tin liên hệ giữa HR và Ứng viên (chế độ giám sát chỉ xem).
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          className="self-start sm:self-auto"
          isLoading={isFetching}
          onClick={() => void queryClient.invalidateQueries({ queryKey: ["staff", "contact-requests"] })}
          leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
        >
          Làm mới
        </Button>
      </div>

      <Card className="bg-surface border-border">
        <CardContent className="p-4 space-y-4">
          <div className="flex flex-col sm:flex-row gap-3 items-stretch sm:items-center">
            <div className="relative flex-1 min-w-[200px]">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
              <input
                type="search"
                placeholder="Tìm kiếm lý do, ứng viên, HR hoặc công ty..."
                value={searchQuery}
                onChange={(e) => {
                  const val = e.target.value;
                  setSearchQuery(val);
                  setPage(0);
                  updateUrl(statusFilter, val, 0);
                }}
                className="w-full h-9 rounded-lg border border-border bg-background pl-9 pr-3 text-sm text-foreground placeholder:text-muted outline-none focus:border-primary"
              />
            </div>
            <select
              aria-label="Lọc trạng thái yêu cầu mở liên hệ"
              value={statusFilter}
              onChange={(e) => {
                const next = e.target.value as ContactRequestStatus | "";
                setStatusFilter(next);
                setPage(0);
                updateUrl(next, searchQuery, 0);
              }}
              className="h-9 border border-border rounded-lg px-3 text-xs bg-background text-foreground outline-none focus:border-primary w-full sm:w-48"
            >
              <option value="">Tất cả trạng thái</option>
              <option value="PENDING">Chờ ứng viên duyệt</option>
              <option value="APPROVED">Đã chấp thuận</option>
              <option value="REJECTED">Đã từ chối</option>
            </select>
            <select
              aria-label="Sắp xếp yêu cầu mở liên hệ"
              value={sortBy}
              onChange={(e) => {
                setSortBy(e.target.value as typeof sortBy);
                setPage(0);
              }}
              className="h-9 border border-border rounded-lg px-3 text-xs bg-background text-foreground outline-none focus:border-primary w-full sm:w-44"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="status">Theo trạng thái</option>
            </select>
            {hasActiveFilter && (
              <Button
                variant="ghost"
                size="sm"
                leftIcon={<X className="h-3.5 w-3.5" />}
                onClick={() => {
                  setStatusFilter("");
                  setSearchQuery("");
                  setSortBy("newest");
                  setPage(0);
                  updateUrl("", "", 0);
                }}
              >
                Đặt lại
              </Button>
            )}
          </div>

          {isLoading ? (
            <div className="space-y-3 py-4">
              {Array.from({ length: 4 }).map((_, i) => (
                <Skeleton key={i} className="h-12 w-full" />
              ))}
            </div>
          ) : isError ? (
            <ListErrorState
              title="Không thể tải danh sách yêu cầu liên hệ"
              message="Vui lòng kiểm tra kết nối máy chủ và thử lại."
              onRetry={() => void refetch()}
              isRetrying={isFetching}
            />
          ) : paginatedRequests.length === 0 ? (
            <EmptyState
              title="Không có yêu cầu liên hệ nào"
              description={
                hasActiveFilter
                  ? "Không tìm thấy yêu cầu phù hợp với bộ lọc hiện tại."
                  : "Hiện chưa có yêu cầu mở khóa liên hệ nào được ghi nhận."
              }
              action={
                hasActiveFilter ? (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => {
                      setStatusFilter("");
                      setSearchQuery("");
                      setSortBy("newest");
                      setPage(0);
                      updateUrl("", "", 0);
                    }}
                  >
                    Xóa bộ lọc
                  </Button>
                ) : undefined
              }
            />
          ) : (
            <div className="overflow-x-auto rounded-xl border border-border">
              <table className="w-full text-sm">
                <thead className="bg-background/80 border-b border-border text-xs uppercase text-muted">
                  <tr>
                    <th className="text-left py-3 px-4 font-semibold">HR / Công ty</th>
                    <th className="text-left py-3 px-4 font-semibold">Ứng viên</th>
                    <th className="text-left py-3 px-4 font-semibold">Lý do HR</th>
                    <th className="text-left py-3 px-4 font-semibold">Trạng thái</th>
                    <th className="text-left py-3 px-4 font-semibold">Phản hồi / Lý do từ chối</th>
                    <th className="text-left py-3 px-4 font-semibold">Ngày tạo</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border-subtle">
                  {paginatedRequests.map((req) => {
                    const hrDisplay = req.hrName || req.hrEmail || req.companyName || req.companyId;
                    const companySuffix = req.companyName && hrDisplay !== req.companyName ? ` (${req.companyName})` : "";
                    return (
                      <tr key={req.id} className="hover:bg-background/60 transition-colors">
                        <td className="py-3 px-4">
                          <div className="font-medium text-foreground">
                            {hrDisplay}{companySuffix}
                          </div>
                          {(req.hrEmail || req.hrId) && (
                            <div
                              className="text-xs text-muted font-mono truncate max-w-[240px]"
                              title={req.hrEmail || req.hrId || undefined}
                            >
                              {req.hrEmail || req.hrId}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4">
                          <div className="font-medium text-foreground">
                            {req.candidateName || req.candidateEmail || req.userId}
                          </div>
                          {(req.candidateEmail || req.candidateName) && (
                            <div
                              className="text-xs text-muted font-mono truncate max-w-[220px]"
                              title={req.candidateEmail || req.userId}
                            >
                              {req.candidateEmail || req.userId}
                            </div>
                          )}
                        </td>
                        <td className="py-3 px-4 max-w-[240px] truncate text-foreground" title={req.reason}>
                          {req.reason}
                        </td>
                        <td className="py-3 px-4 whitespace-nowrap">
                          <Badge variant={STATUS_BADGE[req.status].variant}>
                            {STATUS_BADGE[req.status].label}
                          </Badge>
                        </td>
                        <td className="py-3 px-4 max-w-[220px]">
                          {req.reviewedAt ? (
                            <div>
                              <div className="text-xs text-muted tabular-nums">
                                {new Date(req.reviewedAt).toLocaleString("vi-VN")}
                              </div>
                              {req.rejectReason && (
                                <div className="text-xs text-danger truncate" title={req.rejectReason}>
                                  {req.rejectReason}
                                </div>
                              )}
                            </div>
                          ) : (
                            <span className="text-xs text-muted">—</span>
                          )}
                        </td>
                        <td className="py-3 px-4 whitespace-nowrap text-muted tabular-nums">
                          {new Date(req.createdAt).toLocaleDateString("vi-VN")}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}

          {totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-border pt-3 text-xs text-muted">
              <span>
                Trang <strong className="text-foreground">{safePage + 1}</strong> / {totalPages} ({filteredRequests.length} yêu cầu)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    const next = Math.max(0, safePage - 1);
                    setPage(next);
                    updateUrl(statusFilter, searchQuery, next);
                  }}
                  disabled={safePage === 0}
                >
                  Trước
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    const next = Math.min(totalPages - 1, safePage + 1);
                    setPage(next);
                    updateUrl(statusFilter, searchQuery, next);
                  }}
                  disabled={safePage >= totalPages - 1}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
