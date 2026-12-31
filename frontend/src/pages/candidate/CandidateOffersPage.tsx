import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertCircle,
  Briefcase,
  Building2,
  Calendar,
  CheckCircle2,
  Clock,
  DollarSign,
  Gift,
  Lock,
  MapPin,
  Search,
  XCircle,
} from "lucide-react";
import { toast } from "sonner";
import { Card, CardContent, CardFooter, CardHeader, CardTitle } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { Skeleton } from "@/components/feedback/Skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { offersApi, type OfferItem, type OfferStatus } from "@/api/endpoints/offers.api";
import { candidateKeys } from "@/api/queryKeys";
import { useAuthStore } from "@/store/useAuthStore";
import { shouldToastInCatch } from "@/utils/jobSafety";

const OFFER_STATUS_CONFIG: Record<
  OfferStatus,
  { label: string; variant: "primary" | "verified" | "danger" | "warning" }
> = {
  SENT: { label: "Chờ bạn phản hồi", variant: "primary" },
  ACCEPTED: { label: "Đã chấp nhận (HIRED)", variant: "verified" },
  DECLINED: { label: "Đã từ chối", variant: "danger" },
  EXPIRED: { label: "Đã hết hạn (EXPIRED)", variant: "warning" },
};

function formatCurrencyVnd(amount: number): string {
  return new Intl.NumberFormat("vi-VN", {
    style: "currency",
    currency: "VND",
    maximumFractionDigits: 0,
  }).format(amount);
}

function formatCountdown(msRemaining: number): string {
  if (msRemaining <= 0) return "Đã hết hạn phản hồi";
  const totalSeconds = Math.floor(msRemaining / 1000);
  const days = Math.floor(totalSeconds / 86400);
  const hours = Math.floor((totalSeconds % 86400) / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  const parts: string[] = [];
  if (days > 0) parts.push(`${days} ngày`);
  parts.push(`${String(hours).padStart(2, "0")}:${String(minutes).padStart(2, "0")}:${String(seconds).padStart(2, "0")}`);
  return `Còn ${parts.join(" ")}`;
}

function OfferCountdownBadge({
  deadline,
  onExpired,
}: {
  deadline: string;
  onExpired: () => void;
}) {
  const deadlineMs = useMemo(() => new Date(deadline).getTime(), [deadline]);
  const [remainingMs, setRemainingMs] = useState(() => deadlineMs - Date.now());
  const notifiedExpiredRef = useRef(false);

  useEffect(() => {
    notifiedExpiredRef.current = false;
    const update = () => {
      const next = deadlineMs - Date.now();
      setRemainingMs(next);
      if (next <= 0) {
        if (!notifiedExpiredRef.current) {
          notifiedExpiredRef.current = true;
          onExpired();
        }
        return true;
      }
      return false;
    };
    if (update()) return;
    const timer = window.setInterval(() => {
      if (update()) {
        window.clearInterval(timer);
      }
    }, 1000);
    return () => window.clearInterval(timer);
  }, [deadlineMs, onExpired]);

  const expired = remainingMs <= 0;
  return (
    <div
      className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold border ${
        expired
          ? "bg-amber-50 text-amber-800 border-amber-200 dark:bg-amber-500/15 dark:text-amber-200 dark:border-amber-500/30"
          : "bg-primary-light text-primary border-primary-border"
      }`}
    >
      <Clock className="h-3.5 w-3.5" />
      <span>{formatCountdown(remainingMs)}</span>
    </div>
  );
}

export function CandidateOffersPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { user } = useAuthStore();

  const [nowMs, setNowMs] = useState(() => Date.now());
  const handleOfferExpired = useCallback(() => setNowMs(Date.now()), []);
  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<"ALL" | OfferStatus>("ALL");
  const [sortBy, setSortBy] = useState<"newest" | "salary_desc" | "deadline_asc">("newest");
  const [acceptTarget, setAcceptTarget] = useState<OfferItem | null>(null);
  const [declineTarget, setDeclineTarget] = useState<OfferItem | null>(null);
  const [declineReason, setDeclineReason] = useState("");
  const [declineError, setDeclineError] = useState("");

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: candidateKeys.offers.list(user?.id),
    queryFn: () => offersApi.listMyOffers(),
  });

  const acceptMutation = useMutation({
    mutationFn: (offerId: string) => offersApi.acceptOffer(offerId),
    onSuccess: (res) => {
      toast.success("Chúc mừng! Bạn đã chấp nhận Offer. Kinh nghiệm mới đã được ghi nhận vào hồ sơ của bạn.");
      setAcceptTarget(null);
      if (res?.data) {
        queryClient.setQueryData(
          candidateKeys.offers.list(user?.id),
          (prev: { data?: OfferItem[] } | undefined) => {
            if (!prev?.data) return prev;
            return {
              ...prev,
              data: prev.data.map((item) => (item.id === res.data.id ? res.data : item)),
            };
          }
        );
      }
      queryClient.invalidateQueries({ queryKey: candidateKeys.offers.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.profile.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.jobs.all() });
    },
    onError: (err: any) => {
      if (shouldToastInCatch(err)) {
        toast.error(err?.response?.data?.message || "Không thể chấp nhận Offer. Vui lòng thử lại sau.");
      }
    },
  });

  const declineMutation = useMutation({
    mutationFn: ({ offerId, reason }: { offerId: string; reason: string }) =>
      offersApi.declineOffer(offerId, reason),
    onSuccess: (res) => {
      toast.success("Bạn đã từ chối Offer và gửi phản hồi tới nhà tuyển dụng.");
      setDeclineTarget(null);
      setDeclineReason("");
      setDeclineError("");
      if (res?.data) {
        queryClient.setQueryData(
          candidateKeys.offers.list(user?.id),
          (prev: { data?: OfferItem[] } | undefined) => {
            if (!prev?.data) return prev;
            return {
              ...prev,
              data: prev.data.map((item) => (item.id === res.data.id ? res.data : item)),
            };
          }
        );
      }
      queryClient.invalidateQueries({ queryKey: candidateKeys.offers.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.recruitments.all() });
      queryClient.invalidateQueries({ queryKey: candidateKeys.jobs.all() });
    },
    onError: (err: any) => {
      if (shouldToastInCatch(err)) {
        toast.error(err?.response?.data?.message || "Không thể từ chối Offer. Vui lòng thử lại sau.");
      }
    },
  });

  const offers = useMemo(() => data?.data ?? [], [data?.data]);

  const filteredOffers = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = offers.filter((offer) => {
      const deadlineMs = new Date(offer.responseDeadline).getTime();
      const effectiveStatus: OfferStatus =
        offer.status === "EXPIRED" || (offer.status === "SENT" && deadlineMs <= nowMs)
          ? "EXPIRED"
          : offer.status;
      if (statusFilter !== "ALL" && effectiveStatus !== statusFilter) return false;
      if (!q) return true;
      return [offer.position, offer.companyName, offer.workLocation]
        .filter(Boolean)
        .join(" ")
        .toLowerCase()
        .includes(q);
    });
    list.sort((a, b) => {
      if (sortBy === "salary_desc") return (b.salary ?? 0) - (a.salary ?? 0);
      if (sortBy === "deadline_asc") {
        return new Date(a.responseDeadline || 0).getTime() - new Date(b.responseDeadline || 0).getTime();
      }
      return new Date(b.createdAt || b.responseDeadline || 0).getTime() - new Date(a.createdAt || a.responseDeadline || 0).getTime();
    });
    return list;
  }, [offers, searchQuery, statusFilter, sortBy, nowMs]);

  const handleDeclineSubmit = () => {
    if (!declineTarget) return;
    const trimmed = declineReason.trim();
    if (!trimmed) {
      setDeclineError("Vui lòng nhập lý do từ chối trước khi xác nhận.");
      return;
    }
    setDeclineError("");
    declineMutation.mutate({ offerId: declineTarget.id, reason: trimmed });
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2">
            <Gift className="h-6 w-6 text-primary" />
            Thư mời nhận việc (Offer)
          </h1>
          <p className="text-sm text-muted mt-1">
            Xem chi tiết đề nghị tuyển dụng, theo dõi thời hạn phản hồi và xác nhận nhận việc. Khi bạn chấp nhận Offer, công việc mới sẽ tự động hiển thị trên hồ sơ của bạn.
          </p>
        </div>

        <Button variant="outline" size="sm" onClick={() => navigate("/candidate/profile")}>
          Xem hồ sơ cá nhân
        </Button>
      </div>

      {isLoading ? (
        <div className="space-y-4">
          <Skeleton className="h-44 w-full" />
          <Skeleton className="h-44 w-full" />
        </div>
      ) : isError ? (
        <ListErrorState
          title="Không thể tải danh sách thư mời nhận việc"
          message="Đã xảy ra lỗi khi kết nối máy chủ. Vui lòng thử lại."
          onRetry={() => void refetch()}
          isRetrying={isFetching}
        />
      ) : offers.length === 0 ? (
        <EmptyState
          icon={<Gift className="h-7 w-7" />}
          title="Bạn chưa có thư mời nhận việc nào"
          description="Khi doanh nghiệp gửi Offer sau vòng phỏng vấn đạt (PASS), thông tin sẽ xuất hiện tại đây."
          action={
            <Button variant="primary" size="sm" onClick={() => navigate("/candidate/jobs")}>
              Tìm việc làm ngay
            </Button>
          }
        />
      ) : (
        <div className="space-y-4">
          <div className="flex flex-col sm:flex-row gap-2.5 bg-surface p-3 rounded-xl border border-border">
            <div className="relative flex-1">
              <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Tìm theo vị trí, doanh nghiệp, địa điểm..."
                className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-background text-foreground placeholder:text-muted outline-none focus:border-primary"
              />
            </div>
            <select
              aria-label="Lọc trạng thái Offer"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as typeof statusFilter)}
              className="rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="SENT">Chờ phản hồi</option>
              <option value="ACCEPTED">Đã chấp nhận</option>
              <option value="DECLINED">Đã từ chối</option>
              <option value="EXPIRED">Đã hết hạn</option>
            </select>
            <select
              aria-label="Sắp xếp thư mời nhận việc"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="newest">Mới nhất</option>
              <option value="salary_desc">Mức lương cao nhất</option>
              <option value="deadline_asc">Hạn phản hồi gần nhất</option>
            </select>
          </div>

          {filteredOffers.length === 0 ? (
            <Card>
              <CardContent className="py-10 text-center text-xs text-muted">
                Không có thư mời nhận việc nào khớp với bộ lọc hiện tại.
              </CardContent>
            </Card>
          ) : (
        <div className="grid gap-5">
          {filteredOffers.map((offer) => {
            const deadlineMs = new Date(offer.responseDeadline).getTime();
            const remainingMs = deadlineMs - nowMs;
            const isExpiredNow = offer.status === "EXPIRED" || (offer.status === "SENT" && remainingMs <= 0);
            const effectiveStatus: OfferStatus = isExpiredNow ? "EXPIRED" : offer.status;
            const statusCfg = OFFER_STATUS_CONFIG[effectiveStatus];
            const isJobClosed = offer.jobStatus === "CLOSED";
            const canRespond = offer.status === "SENT" && !isExpiredNow && !isJobClosed;

            return (
              <Card key={offer.id} className={effectiveStatus === "ACCEPTED" ? "border-emerald-300" : ""}>
                <CardHeader>
                  <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                    <div className="space-y-1">
                      <CardTitle className="text-lg flex items-center gap-2 flex-wrap">
                        <Briefcase className="h-5 w-5 text-primary" />
                        <span>{offer.position}</span>
                        <Badge variant={statusCfg.variant} size="sm">
                          {statusCfg.label}
                        </Badge>
                        {isJobClosed && (
                          <Badge variant="outline" size="sm" className="bg-amber-500/10 border-amber-500/30 text-amber-700 dark:text-amber-300">
                            <Lock className="h-3 w-3 mr-1" />
                            Tin đã đóng • Chỉ xem
                          </Badge>
                        )}
                      </CardTitle>
                      <p className="text-sm text-muted flex items-center gap-1.5">
                        <Building2 className="h-4 w-4" />
                        {offer.companyName || "Doanh nghiệp tuyển dụng"}
                      </p>
                    </div>

                    {/* Đếm ngược hạn trả lời */}
                    {offer.status === "SENT" && !isJobClosed && (
                      <OfferCountdownBadge
                        deadline={offer.responseDeadline}
                        onExpired={handleOfferExpired}
                      />
                    )}
                  </div>
                </CardHeader>

                <CardContent className="space-y-4">
                  <div className="grid sm:grid-cols-3 gap-3 text-sm">
                    <div className="rounded-xl bg-slate-50 border border-border p-3">
                      <span className="text-xs text-muted flex items-center gap-1">
                        <DollarSign className="h-3.5 w-3.5 text-emerald-600" />
                        Mức lương đề nghị
                      </span>
                      <p className="font-bold text-foreground mt-1">{formatCurrencyVnd(offer.salary)}</p>
                    </div>
                    <div className="rounded-xl bg-slate-50 border border-border p-3">
                      <span className="text-xs text-muted flex items-center gap-1">
                        <Calendar className="h-3.5 w-3.5 text-primary" />
                        Ngày bắt đầu dự kiến
                      </span>
                      <p className="font-semibold text-foreground mt-1">
                        {new Date(offer.startDate).toLocaleDateString("vi-VN")}
                      </p>
                    </div>
                    <div className="rounded-xl bg-slate-50 border border-border p-3">
                      <span className="text-xs text-muted flex items-center gap-1">
                        <Clock className="h-3.5 w-3.5 text-amber-600" />
                        Hạn phản hồi
                      </span>
                      <p className="font-semibold text-foreground mt-1">
                        {new Date(offer.responseDeadline).toLocaleString("vi-VN")}
                      </p>
                    </div>
                  </div>

                  <div className="text-sm text-foreground flex items-start gap-2">
                    <MapPin className="h-4 w-4 text-muted shrink-0 mt-0.5" />
                    <span>
                      <span className="text-muted">Địa điểm làm việc: </span>
                      {offer.workLocation}
                    </span>
                  </div>

                  {offer.note && (
                    <div className="rounded-xl bg-slate-50 border border-border p-3 text-xs text-foreground/90 leading-relaxed">
                      <span className="font-semibold text-foreground">Lời nhắn từ HR: </span>
                      {offer.note}
                    </div>
                  )}

                  {isJobClosed && (
                    <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-xs text-amber-800 dark:text-amber-200 flex items-center gap-2">
                      <Lock className="h-4 w-4 shrink-0 text-amber-600 dark:text-amber-400" />
                      <span>Tin tuyển dụng đã đóng — thư mời nhận việc hiện ở chế độ chỉ xem, không thể chấp nhận hoặc từ chối.</span>
                    </div>
                  )}

                  {effectiveStatus === "EXPIRED" && (
                    <div className="rounded-xl bg-amber-50 border border-amber-200 p-3 text-xs text-amber-900 flex items-center gap-2">
                      <AlertCircle className="h-4 w-4 shrink-0" />
                      <span>Offer này đã quá hạn trả lời nên không thể chấp nhận hoặc từ chối được nữa.</span>
                    </div>
                  )}

                  {effectiveStatus === "DECLINED" && offer.declineReason && (
                    <div className="rounded-xl bg-rose-50 border border-rose-200 p-3 text-xs text-rose-900">
                      <span className="font-semibold">Lý do bạn đã từ chối: </span>
                      {offer.declineReason}
                    </div>
                  )}

                  {effectiveStatus === "ACCEPTED" && (
                    <div className="rounded-xl bg-emerald-50 border border-emerald-200 p-3 text-xs text-emerald-900 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                      <span className="flex items-center gap-1.5 font-medium">
                        <CheckCircle2 className="h-4 w-4 shrink-0" />
                        Đã ghi nhận vào hồ sơ: Kinh nghiệm: {offer.position} tại {offer.companyName || "Doanh nghiệp tuyển dụng"}
                        {offer.confirmedAt
                          ? ` · HR đã xác nhận đi làm (${new Date(offer.confirmedAt).toLocaleDateString("vi-VN")})`
                          : " · Đang chờ HR xác nhận ngày đi làm"}
                      </span>
                      <Button size="sm" variant="outline" onClick={() => navigate("/candidate/profile")}>
                        Xem trên hồ sơ
                      </Button>
                    </div>
                  )}
                </CardContent>

                <CardFooter className="justify-end gap-2">
                  <Button
                    size="sm"
                    variant="outline"
                    disabled={!canRespond}
                    leftIcon={<XCircle className="h-4 w-4" />}
                    onClick={() => {
                      setDeclineTarget(offer);
                      setDeclineReason("");
                      setDeclineError("");
                    }}
                  >
                    Từ chối Offer
                  </Button>
                  <Button
                    size="sm"
                    variant="primary"
                    disabled={!canRespond}
                    leftIcon={<CheckCircle2 className="h-4 w-4" />}
                    onClick={() => setAcceptTarget(offer)}
                  >
                    Chấp nhận Offer
                  </Button>
                </CardFooter>
              </Card>
            );
          })}
        </div>
          )}
        </div>
      )}

      {/* Modal: Xác nhận Chấp nhận Offer */}
      <Modal
        isOpen={!!acceptTarget}
        onClose={() => setAcceptTarget(null)}
        title="Xác nhận chấp nhận Offer"
        description={
          acceptTarget
            ? `Bạn xác nhận nhận việc ở vị trí "${acceptTarget.position}" tại ${acceptTarget.companyName || "doanh nghiệp"}? Các đơn ứng tuyển khác của bạn vẫn được giữ nguyên để bạn tự quyết định.`
            : ""
        }
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setAcceptTarget(null)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={acceptMutation.isPending}
              onClick={() => {
                if (acceptTarget) acceptMutation.mutate(acceptTarget.id);
              }}
            >
              Xác nhận nhận việc
            </Button>
          </>
        }
      >
        {acceptTarget && (
          <div className="text-xs text-muted space-y-1.5">
            <p>
              • Mức lương: <strong className="text-foreground">{formatCurrencyVnd(acceptTarget.salary)}</strong>
            </p>
            <p>
              • Ngày bắt đầu: <strong className="text-foreground">{new Date(acceptTarget.startDate).toLocaleDateString("vi-VN")}</strong>
            </p>
            <p>
              • Sau khi xác nhận, đơn sẽ chuyển sang <strong>HIRED</strong> và hồ sơ của bạn sẽ hiển thị mục{" "}
              <strong>&quot;Kinh nghiệm: {acceptTarget.position} tại {acceptTarget.companyName || "Doanh nghiệp"}&quot;</strong>.
            </p>
          </div>
        )}
      </Modal>

      {/* Modal: Từ chối Offer (Bắt buộc nhập lý do) */}
      <Modal
        isOpen={!!declineTarget}
        onClose={() => setDeclineTarget(null)}
        title="Từ chối thư mời nhận việc"
        description="Vui lòng cho nhà tuyển dụng biết lý do bạn từ chối Offer này (bắt buộc)."
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setDeclineTarget(null)}>
              Hủy
            </Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={declineMutation.isPending}
              onClick={handleDeclineSubmit}
            >
              Xác nhận từ chối
            </Button>
          </>
        }
      >
        <div className="space-y-2">
          <label htmlFor="declineReason" className="block text-sm font-medium text-foreground">
            Lý do từ chối <span className="text-danger">*</span>
          </label>
          <textarea
            id="declineReason"
            rows={4}
            value={declineReason}
            onChange={(e) => {
              setDeclineReason(e.target.value);
              if (declineError) setDeclineError("");
            }}
            placeholder="Ví dụ: Em đã nhận đề nghị phù hợp hơn về khoảng cách địa lý / thời gian bắt đầu..."
            className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground placeholder:text-muted outline-none focus:border-primary focus:ring-2 focus:ring-primary/20"
          />
          {declineError && <p className="text-xs text-danger font-medium">{declineError}</p>}
        </div>
      </Modal>
    </div>
  );
}
