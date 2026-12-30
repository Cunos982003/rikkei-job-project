import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Building2,
  CheckCircle2,
  Clock,
  KeyRound,
  Mail,
  RefreshCw,
  Search,
  ShieldCheck,
  X,
  XCircle,
} from "lucide-react";
import { toast } from "sonner";
import {
  contactApi,
  type ContactRequest,
  type ContactRequestStatus,
} from "@/api/endpoints/contact.api";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Card, CardContent } from "@/components/common/Card";
import { Modal } from "@/components/common/Modal";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { Skeleton } from "@/components/feedback/Skeleton";
import { confirmAction } from "@/store/useConfirmStore";
import { shouldToastInCatch } from "@/utils/jobSafety";

const STATUS_BADGE: Record<
  ContactRequestStatus,
  { label: string; variant: "warning" | "verified" | "danger" }
> = {
  PENDING: { label: "Chờ bạn duyệt", variant: "warning" },
  APPROVED: { label: "Đã chấp thuận", variant: "verified" },
  REJECTED: { label: "Đã từ chối", variant: "danger" },
};

const STATUS_TABS: Array<{ value: ContactRequestStatus | ""; label: string }> = [
  { value: "", label: "Tất cả" },
  { value: "PENDING", label: "Chờ duyệt" },
  { value: "APPROVED", label: "Đã chấp thuận" },
  { value: "REJECTED", label: "Đã từ chối" },
];

export function CandidateContactRequestsPage() {
  const queryClient = useQueryClient();
  const [statusFilter, setStatusFilter] = useState<ContactRequestStatus | "">("");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest">("newest");
  const [page, setPage] = useState(0);
  const pageSize = 10;

  const [rejectModal, setRejectModal] = useState<{
    req: ContactRequest;
    reason: string;
  } | null>(null);

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["candidate", "contact-requests"],
    queryFn: () => contactApi.getMyContactRequests(),
    staleTime: 30_000,
  });

  const allRequests: ContactRequest[] = useMemo(() => data?.data ?? [], [data?.data]);

  const counts = useMemo(() => {
    let pending = 0;
    let approved = 0;
    let rejected = 0;
    for (const req of allRequests) {
      if (req.status === "PENDING") pending++;
      else if (req.status === "APPROVED") approved++;
      else if (req.status === "REJECTED") rejected++;
    }
    return { total: allRequests.length, pending, approved, rejected };
  }, [allRequests]);

  const filteredRequests = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = allRequests.filter((req) => {
      if (statusFilter && req.status !== statusFilter) return false;
      if (!q) return true;
      return (
        (req.companyName?.toLowerCase().includes(q) ?? false) ||
        (req.hrName?.toLowerCase().includes(q) ?? false) ||
        (req.hrEmail?.toLowerCase().includes(q) ?? false) ||
        (req.reason?.toLowerCase().includes(q) ?? false)
      );
    });
    list.sort((a, b) => {
      const ta = new Date(a.createdAt || 0).getTime();
      const tb = new Date(b.createdAt || 0).getTime();
      return sortBy === "oldest" ? ta - tb : tb - ta;
    });
    return list;
  }, [allRequests, statusFilter, searchQuery, sortBy]);

  const totalPages = Math.max(1, Math.ceil(filteredRequests.length / pageSize));
  const safePage = Math.min(page, totalPages - 1);
  const paginatedRequests = filteredRequests.slice(
    safePage * pageSize,
    (safePage + 1) * pageSize
  );

  const approveMutation = useMutation({
    mutationFn: (id: string) => contactApi.approveMyContactRequest(id),
    onSuccess: () => {
      toast.success("Đã chấp thuận chia sẻ thông tin liên hệ với doanh nghiệp");
      void queryClient.invalidateQueries({ queryKey: ["candidate", "contact-requests"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể chấp thuận yêu cầu");
      }
    },
  });

  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason?: string }) =>
      contactApi.rejectMyContactRequest(id, reason),
    onSuccess: () => {
      toast.success("Đã từ chối yêu cầu mở thông tin liên hệ");
      setRejectModal(null);
      void queryClient.invalidateQueries({ queryKey: ["candidate", "contact-requests"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể từ chối yêu cầu");
      }
    },
  });

  const handleApprove = async (req: ContactRequest) => {
    const company = req.companyName || "Doanh nghiệp này";
    const actorLabel = req.hrName ? `${req.hrName} (${company})` : company;
    const ok = await confirmAction({
      title: "Chấp thuận mở thông tin liên hệ",
      message: `${actorLabel} sẽ được xem Email và Số điện thoại trong hồ sơ của bạn. Các tài khoản HR khác chưa được cấp quyền vẫn không xem được. Bạn có chắc chắn muốn chấp thuận không?`,
      confirmLabel: "Chấp thuận",
    });
    if (ok) {
      approveMutation.mutate(req.id);
    }
  };

  const hasActiveFilter = Boolean(statusFilter || searchQuery.trim() || sortBy !== "newest");

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      {/* 1. Page Header */}
      <div className="pb-4 border-b border-border flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl sm:text-2xl font-bold text-foreground flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-primary shrink-0" />
            Yêu cầu mở thông tin liên hệ
          </h1>
          <p className="text-xs sm:text-sm text-muted mt-0.5">
            Chủ động phê duyệt hoặc từ chối khi nhà tuyển dụng đề nghị xem Email và Số điện thoại của bạn.
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          onClick={() => void refetch()}
          isLoading={isFetching}
          leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
        >
          Làm mới
        </Button>
      </div>

      {/* 2. KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <Card>
          <CardContent className="p-4 flex items-center justify-between gap-3">
            <div>
              <p className="text-xs text-muted">Tổng yêu cầu</p>
              <p className="text-xl sm:text-2xl font-bold text-foreground mt-0.5 tabular-nums">
                {counts.total}
              </p>
            </div>
            <KeyRound className="h-5 w-5 text-muted shrink-0" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between gap-3">
            <div>
              <p className="text-xs text-muted">Chờ bạn duyệt</p>
              <p className="text-xl sm:text-2xl font-bold text-amber-500 mt-0.5 tabular-nums">
                {counts.pending}
              </p>
            </div>
            <Clock className="h-5 w-5 text-amber-500 shrink-0" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between gap-3">
            <div>
              <p className="text-xs text-muted">Đã chấp thuận</p>
              <p className="text-xl sm:text-2xl font-bold text-emerald-500 mt-0.5 tabular-nums">
                {counts.approved}
              </p>
            </div>
            <CheckCircle2 className="h-5 w-5 text-emerald-500 shrink-0" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 flex items-center justify-between gap-3">
            <div>
              <p className="text-xs text-muted">Đã từ chối</p>
              <p className="text-xl sm:text-2xl font-bold text-danger mt-0.5 tabular-nums">
                {counts.rejected}
              </p>
            </div>
            <XCircle className="h-5 w-5 text-danger shrink-0" />
          </CardContent>
        </Card>
      </div>

      {/* 3. Unified Filter & Action Toolbar */}
      <div className="bg-surface border border-border rounded-xl p-3 space-y-3">
        <div className="flex flex-wrap items-center gap-1.5">
          {STATUS_TABS.map((t) => {
            const active = statusFilter === t.value;
            return (
              <button
                key={t.value || "ALL"}
                type="button"
                onClick={() => {
                  setStatusFilter(t.value);
                  setPage(0);
                }}
                className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-colors cursor-pointer ${
                  active
                    ? "bg-primary text-white"
                    : "bg-background/60 text-muted hover:text-foreground border border-border"
                }`}
              >
                {t.label}
              </button>
            );
          })}
        </div>

        <div className="flex flex-col sm:flex-row gap-2.5 items-stretch sm:items-center">
          <div className="relative flex-1 min-w-[200px]">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => {
                setSearchQuery(e.target.value);
                setPage(0);
              }}
              placeholder="Tìm theo tên công ty, nhà tuyển dụng, email hoặc lý do..."
              className="w-full h-9 rounded-lg border border-border bg-background pl-9 pr-3 text-sm text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>

          <select
            aria-label="Sắp xếp yêu cầu mở liên hệ"
            value={sortBy}
            onChange={(e) => {
              setSortBy(e.target.value as "newest" | "oldest");
              setPage(0);
            }}
            className="h-9 rounded-lg border border-border bg-background px-3 text-xs text-foreground outline-none focus:border-primary sm:w-40"
          >
            <option value="newest">Mới nhất trước</option>
            <option value="oldest">Cũ nhất trước</option>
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
              }}
            >
              Đặt lại
            </Button>
          )}
        </div>
      </div>

      {/* 4. Content Area */}
      {isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 4 }).map((_, i) => (
            <Skeleton key={i} className="h-28 w-full rounded-xl" />
          ))}
        </div>
      ) : isError ? (
        <ListErrorState
          title="Không thể tải danh sách yêu cầu mở liên hệ"
          message="Vui lòng kiểm tra kết nối máy chủ và thử lại."
          onRetry={() => void refetch()}
          isRetrying={isFetching}
        />
      ) : paginatedRequests.length === 0 ? (
        <EmptyState
          icon={<KeyRound className="h-6 w-6" />}
          title={
            hasActiveFilter
              ? "Không tìm thấy yêu cầu khớp bộ lọc"
              : "Chưa có yêu cầu mở liên hệ nào"
          }
          description={
            hasActiveFilter
              ? "Thử thay đổi bộ lọc trạng thái hoặc từ khóa tìm kiếm."
              : "Khi có doanh nghiệp muốn xem Email và Số điện thoại trên hồ sơ công khai của bạn, yêu cầu sẽ hiển thị tại đây để bạn xét duyệt."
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
                }}
              >
                Xóa bộ lọc
              </Button>
            ) : undefined
          }
        />
      ) : (
        <div className="space-y-3">
          {paginatedRequests.map((req) => {
            const statusMeta = STATUS_BADGE[req.status];
            const hrDisplay = req.hrName || req.hrEmail || "Nhà tuyển dụng";
            return (
              <Card key={req.id} className="border-border bg-surface">
                <CardContent className="p-4 sm:p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4">
                  <div className="min-w-0 flex-1 space-y-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="inline-flex items-center gap-1.5 text-sm sm:text-base font-semibold text-foreground">
                        <Building2 className="h-4 w-4 text-primary shrink-0" />
                        {req.companyName || "Doanh nghiệp"}
                      </span>
                      <Badge variant={statusMeta.variant} size="sm">
                        {statusMeta.label}
                      </Badge>
                      <span className="text-xs text-muted tabular-nums">
                        Gửi lúc: {new Date(req.createdAt).toLocaleString("vi-VN")}
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <Mail className="h-3.5 w-3.5 shrink-0" />
                        <span className="text-foreground font-medium">{hrDisplay}</span>
                        {req.hrEmail && req.hrName && (
                          <span className="font-mono">({req.hrEmail})</span>
                        )}
                      </span>
                      {req.reviewedAt && (
                        <span className="tabular-nums">
                          Phản hồi lúc: {new Date(req.reviewedAt).toLocaleString("vi-VN")}
                        </span>
                      )}
                    </div>

                    <div
                      className="rounded-lg border border-border bg-background/60 px-3 py-2 text-xs sm:text-sm text-foreground"
                      title={req.reason}
                    >
                      <span className="font-medium text-muted">Lý do: </span>
                      <span className="line-clamp-2">{req.reason}</span>
                    </div>

                    {req.status === "REJECTED" && req.rejectReason && (
                      <p className="text-xs text-danger" title={req.rejectReason}>
                        Lý do bạn đã từ chối: {req.rejectReason}
                      </p>
                    )}
                  </div>

                  {req.status === "PENDING" && (
                    <div className="flex flex-wrap items-center gap-2 shrink-0">
                      <Button
                        variant="primary"
                        size="sm"
                        leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                        isLoading={
                          approveMutation.isPending && approveMutation.variables === req.id
                        }
                        disabled={approveMutation.isPending || rejectMutation.isPending}
                        onClick={() => void handleApprove(req)}
                      >
                        Chấp thuận
                      </Button>
                      <Button
                        variant="danger"
                        size="sm"
                        leftIcon={<XCircle className="h-3.5 w-3.5" />}
                        disabled={approveMutation.isPending || rejectMutation.isPending}
                        onClick={() => setRejectModal({ req, reason: "" })}
                      >
                        Từ chối
                      </Button>
                    </div>
                  )}
                </CardContent>
              </Card>
            );
          })}

          {totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-border pt-3 text-xs text-muted">
              <span>
                Trang <strong className="text-foreground">{safePage + 1}</strong> / {totalPages} (
                {filteredRequests.length} yêu cầu)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={safePage === 0}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Trước
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={safePage >= totalPages - 1}
                  onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Reject Modal */}
      <Modal
        isOpen={rejectModal !== null}
        onClose={() => {
          if (!rejectMutation.isPending) setRejectModal(null);
        }}
        closeOnOverlayClick={!rejectMutation.isPending}
        title="Từ chối yêu cầu mở liên hệ"
        size="md"
      >
        <div className="space-y-4">
          <p className="text-sm text-muted">
            Bạn đang từ chối yêu cầu xem thông tin liên hệ từ{" "}
            <strong className="text-foreground">
              {rejectModal?.req.companyName || "doanh nghiệp"}
            </strong>
            . Bạn có thể ghi thêm lý do (không bắt buộc):
          </p>
          <textarea
            value={rejectModal?.reason ?? ""}
            onChange={(e) =>
              setRejectModal((prev) => (prev ? { ...prev, reason: e.target.value } : null))
            }
            rows={3}
            maxLength={500}
            disabled={rejectMutation.isPending}
            placeholder="Ví dụ: Hiện tại mình chưa có nhu cầu tìm việc mới..."
            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground placeholder:text-muted outline-none focus:border-primary resize-none"
          />
          <div className="flex justify-end gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={rejectMutation.isPending}
              onClick={() => setRejectModal(null)}
            >
              Hủy
            </Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={rejectMutation.isPending}
              onClick={() => {
                if (!rejectModal) return;
                const cleanReason = rejectModal.reason.trim();
                rejectMutation.mutate({
                  id: rejectModal.req.id,
                  reason: cleanReason || undefined,
                });
              }}
            >
              Xác nhận từ chối
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}

export default CandidateContactRequestsPage;
