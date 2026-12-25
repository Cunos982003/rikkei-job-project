import { useState, useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { RefreshCw, CheckCircle2, XCircle, Search } from "lucide-react";
import { toast } from "sonner";
import { confirmAction } from "@/store/useConfirmStore";
import { Button } from "@/components/common/Button";
import { Card, CardContent } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Modal } from "@/components/common/Modal";
import { Input } from "@/components/common/Input";
import { Skeleton } from "@/components/feedback/Skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { contactApi, type ContactRequest, type ContactRequestStatus } from "@/api/endpoints/contact.api";

const STATUS_BADGE: Record<ContactRequestStatus, { label: string; variant: "default" | "primary" | "warning" | "danger" | "verified" }> = {
  PENDING: { label: "Chờ duyệt", variant: "warning" },
  APPROVED: { label: "Đã duyệt", variant: "verified" },
  REJECTED: { label: "Đã từ chối", variant: "danger" },
};

export function StaffContactRequestsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();

  const [statusFilter, setStatusFilter] = useState<ContactRequestStatus | "">(
    (searchParams.get("status") as ContactRequestStatus) || ""
  );
  const [searchQuery, setSearchQuery] = useState(
    searchParams.get("q") || ""
  );
  const [sortBy, setSortBy] = useState<"newest" | "oldest" | "status">("newest");
  const [page, setPage] = useState(() => parseInt(searchParams.get("page") || "0", 10));
  const pageSize = 10;

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["staff", "contact-requests", statusFilter, searchQuery, page],
    queryFn: () => contactApi.getContactRequests(statusFilter || undefined),
    staleTime: 30_000,
  });

  const requests: ContactRequest[] = useMemo(() => data?.data || [], [data?.data]);

  // Client-side filtering & sorting
  const filteredRequests = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    const list = query
      ? requests.filter(req =>
          req.reason.toLowerCase().includes(query) ||
          req.userId.toLowerCase().includes(query) ||
          req.companyId.toLowerCase().includes(query) ||
          (req.companyName?.toLowerCase().includes(query) ?? false) ||
          (req.hrName?.toLowerCase().includes(query) ?? false) ||
          (req.hrEmail?.toLowerCase().includes(query) ?? false) ||
          (req.candidateName?.toLowerCase().includes(query) ?? false) ||
          (req.candidateEmail?.toLowerCase().includes(query) ?? false)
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

  const [rejectModal, setRejectModal] = useState<{ id: string; reason: string } | null>(null);
  const [rejectError, setRejectError] = useState("");

  const approveMutation = useMutation({
    mutationFn: (id: string) => contactApi.approveContactRequest(id),
    onSuccess: () => {
      toast.success("Đã duyệt yêu cầu mở khóa liên hệ");
      queryClient.invalidateQueries({ queryKey: ["staff", "contact-requests"] });
    },
  });

  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      contactApi.rejectContactRequest(id, reason),
    onSuccess: () => {
      toast.success("Đã từ chối yêu cầu mở khóa liên hệ");
      setRejectModal(null);
      setRejectError("");
      queryClient.invalidateQueries({ queryKey: ["staff", "contact-requests"] });
    },
  });

  const handleApprove = async (id: string) => {
    const ok = await confirmAction({
      title: "Duyệt yêu cầu mở liên hệ",
      message: "Bạn có chắc chắn muốn duyệt yêu cầu mở khóa thông tin liên hệ này?",
      confirmLabel: "Duyệt yêu cầu",
    });
    if (ok) approveMutation.mutate(id);
  };

  const handleReject = (id: string) => {
    setRejectError("");
    setRejectModal({ id, reason: "" });
  };

  const confirmReject = () => {
    if (!rejectModal) return;
    const reason = rejectModal.reason.trim();
    if (!reason) {
      setRejectError("Vui lòng nhập lý do từ chối yêu cầu.");
      return;
    }
    setRejectError("");
    rejectMutation.mutate({ id: rejectModal.id, reason });
  };

  // Update URL when filters change
  const updateUrl = () => {
    const params = new URLSearchParams();
    if (statusFilter) params.set("status", statusFilter);
    if (searchQuery) params.set("q", searchQuery);
    if (page > 0) params.set("page", page.toString());
    setSearchParams(params, { replace: true });
  };

  const handleStatusChange = (status: ContactRequestStatus | "") => {
    setStatusFilter(status);
    setPage(0);
    updateUrl();
  };

  const handleSearchChange = (query: string) => {
    setSearchQuery(query);
    setPage(0);
    updateUrl();
  };

  // Pagination
  const totalPages = Math.ceil(filteredRequests.length / pageSize);
  const paginatedRequests = filteredRequests.slice(page * pageSize, (page + 1) * pageSize);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold">Quản lý yêu cầu mở liên hệ</h1>
          <p className="text-sm text-muted">Duyệt/từ chối yêu cầu của HR xem liên hệ ứng viên</p>
        </div>
        <Button variant="outline" size="sm" className="self-start sm:self-auto" onClick={() => queryClient.invalidateQueries({ queryKey: ["staff", "contact-requests"] })}>
          <RefreshCw className="h-3.5 w-3.5" /> Làm mới
        </Button>
      </div>

      <Card>
        <CardContent className="space-y-4">
          <div className="flex flex-col sm:flex-row gap-4">
            <div className="relative flex-1">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted" />
              <Input
                type="search"
                placeholder="Tìm kiếm lý do, ứng viên, công ty..."
                value={searchQuery}
                onChange={(e) => handleSearchChange(e.target.value)}
                className="pl-10"
              />
            </div>
            <select
              value={statusFilter}
              onChange={(e) => handleStatusChange(e.target.value as ContactRequestStatus | "")}
              className="border border-border rounded-lg px-3 py-2 text-sm bg-surface text-foreground w-full sm:w-44"
            >
              <option value="">Tất cả trạng thái</option>
              <option value="PENDING">Chờ duyệt</option>
              <option value="APPROVED">Đã duyệt</option>
              <option value="REJECTED">Đã từ chối</option>
            </select>
            <select
              aria-label="Sắp xếp yêu cầu mở liên hệ"
              value={sortBy}
              onChange={(e) => { setSortBy(e.target.value as typeof sortBy); setPage(0); }}
              className="border border-border rounded-lg px-3 py-2 text-sm bg-surface text-foreground w-full sm:w-44"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="status">Theo trạng thái</option>
            </select>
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
                statusFilter || searchQuery
                  ? "Không tìm thấy yêu cầu phù hợp với bộ lọc hiện tại."
                  : "Hiện chưa có yêu cầu mở khóa liên hệ nào từ doanh nghiệp."
              }
              action={
                statusFilter || searchQuery ? (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => {
                      setStatusFilter("");
                      setSearchQuery("");
                    }}
                  >
                    Xóa bộ lọc
                  </Button>
                ) : undefined
              }
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead>
                  <tr className="border-b border-border">
                    <th className="text-left py-2 px-3">HR / Công ty</th>
                    <th className="text-left py-2 px-3">Ứng viên</th>
                    <th className="text-left py-2 px-3">Lý do</th>
                    <th className="text-left py-2 px-3">Trạng thái</th>
                    <th className="text-left py-2 px-3">Ngày tạo</th>
                    <th className="text-right py-2 px-3">Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {paginatedRequests.map((req) => {
                    const hrDisplay = req.hrName || req.hrEmail || req.companyName || req.companyId;
                    const companySuffix = req.companyName && hrDisplay !== req.companyName ? ` (${req.companyName})` : "";
                    return (
                    <tr key={req.id} className="border-b border-border/50 hover:bg-background/60 transition-colors">
                      <td className="py-3 px-3">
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
                      <td className="py-3 px-3">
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
                      <td className="py-3 px-3 max-w-xs truncate" title={req.reason}>{req.reason}</td>
                      <td className="py-3 px-3 whitespace-nowrap">
                        <Badge variant={STATUS_BADGE[req.status].variant}>
                          {STATUS_BADGE[req.status].label}
                        </Badge>
                      </td>
                      <td className="py-3 px-3 whitespace-nowrap text-muted tabular-nums">
                        {new Date(req.createdAt).toLocaleDateString("vi-VN")}
                      </td>
                      <td className="py-3 px-3 text-right whitespace-nowrap">
                        {req.status === "PENDING" && (
                          <div className="flex items-center justify-end gap-2">
                            <Button variant="primary" size="sm" onClick={() => handleApprove(req.id)} isLoading={approveMutation.isPending}>
                              <CheckCircle2 className="h-3.5 w-3.5" /> Duyệt
                            </Button>
                            <Button variant="outline" size="sm" onClick={() => handleReject(req.id)}>
                              <XCircle className="h-3.5 w-3.5" /> Từ chối
                            </Button>
                          </div>
                        )}
                      </td>
                    </tr>
                    );
                  })}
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

      {/* Reject Modal */}
      <Modal
        isOpen={!!rejectModal}
        onClose={() => {
          if (!rejectMutation.isPending) {
            setRejectModal(null);
            setRejectError("");
          }
        }}
        closeOnOverlayClick={!rejectMutation.isPending}
        title="Từ chối yêu cầu"
        size="md"
      >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="reject-contact-reason" className="block text-sm font-medium text-foreground">
              Lý do từ chối <span className="text-danger">*</span>
            </label>
            <textarea
              id="reject-contact-reason"
              value={rejectModal?.reason || ""}
              disabled={rejectMutation.isPending}
              onChange={(e) => {
                setRejectModal({ ...rejectModal!, reason: e.target.value });
                if (rejectError) setRejectError("");
              }}
              placeholder="Nhập lý do từ chối..."
              rows={3}
              aria-invalid={rejectError ? true : undefined}
              className={`w-full rounded-lg border bg-surface px-3 py-2 text-sm text-foreground placeholder:text-muted transition-colors outline-none focus:ring-2 resize-none ${
                rejectError
                  ? "border-danger focus:border-danger focus:ring-danger/20"
                  : "border-border focus:border-primary focus:ring-primary/20"
              }`}
            />
            {rejectError && (
              <p className="text-xs text-danger font-medium" role="alert">
                {rejectError}
              </p>
            )}
          </div>
          <div className="flex justify-end gap-2">
            <Button
              variant="outline"
              disabled={rejectMutation.isPending}
              onClick={() => {
                setRejectModal(null);
                setRejectError("");
              }}
            >
              Hủy
            </Button>
            <Button variant="danger" onClick={confirmReject} isLoading={rejectMutation.isPending}>
              Từ chối
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}