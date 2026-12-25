import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowRight,
  Bell,
  Check,
  CheckCheck,
  Inbox,
  RefreshCw,
  Search,
  Trash2,
} from "lucide-react";
import {
  notificationApi,
  type NotificationItem,
} from "@/api/endpoints/notification.api";
import { notificationKeys } from "@/api/queryKeys";
import { Button } from "@/components/common/Button";
import { Skeleton } from "@/components/feedback/Skeleton";
import {
  formatExactDateTime,
  getNotificationVisual,
} from "@/components/notification/notificationVisuals";
import { cn } from "@/utils/cn";

const PAGE_SIZE = 15;

export function NotificationsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<"ALL" | "UNREAD">("ALL");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest">("newest");
  const [page, setPage] = useState(0);

  const { data: unreadRes } = useQuery({
    queryKey: notificationKeys.unreadCount(),
    queryFn: () => notificationApi.getUnreadCount(),
    refetchInterval: 10 * 1000,
    refetchIntervalInBackground: false,
    staleTime: 5 * 1000,
  });

  const {
    data: listRes,
    isLoading,
    isError,
    isFetching,
    refetch,
  } = useQuery({
    queryKey: notificationKeys.list({
      unreadOnly: activeTab === "UNREAD",
      page,
      size: PAGE_SIZE,
    }),
    queryFn: () =>
      notificationApi.getMyNotifications({
        unreadOnly: activeTab === "UNREAD",
        page,
        size: PAGE_SIZE,
      }),
    refetchInterval: 10 * 1000,
    refetchIntervalInBackground: false,
    staleTime: 5 * 1000,
  });

  const markAsReadMutation = useMutation({
    mutationFn: (id: string) => notificationApi.markAsRead(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: notificationKeys.all() });
    },
  });

  const markAllAsReadMutation = useMutation({
    mutationFn: () => notificationApi.markAllAsRead(),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: notificationKeys.all() });
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => notificationApi.deleteNotification(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: notificationKeys.all() });
    },
  });

  const unreadCount = unreadRes?.data?.unreadCount ?? 0;
  const items = useMemo(() => {
    const raw = listRes?.data?.items ?? [];
    const q = searchQuery.trim().toLowerCase();
    const list = q
      ? raw.filter((item) =>
          (item.title || "").toLowerCase().includes(q) ||
          (item.body || "").toLowerCase().includes(q)
        )
      : [...raw];
    list.sort((a, b) => {
      const ta = new Date(a.createdAt || 0).getTime();
      const tb = new Date(b.createdAt || 0).getTime();
      return sortBy === "oldest" ? ta - tb : tb - ta;
    });
    return list;
  }, [listRes?.data?.items, searchQuery, sortBy]);
  const pagination = listRes?.data?.pagination;
  const totalPages = pagination?.totalPages ?? 0;

  const handleOpenDetail = (item: NotificationItem) => {
    const isUnread = !item.readAt && !item.isRead;
    if (isUnread) {
      markAsReadMutation.mutate(item.id);
    }
    if (item.actionUrl) {
      navigate(item.actionUrl);
    }
  };

  return (
    <div className="mx-auto max-w-4xl space-y-5 pb-12">
      {/* Page Header matching reference */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pb-2">
        <div className="flex items-center gap-2.5">
          <h1 className="text-2xl font-bold text-foreground">Thông báo</h1>
          {unreadCount > 0 && (
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold bg-primary-light text-primary border border-primary-border tabular-nums">
              {unreadCount} mới
            </span>
          )}
        </div>

        <div className="flex items-center gap-2">
          <Button
            type="button"
            size="sm"
            variant="outline"
            leftIcon={
              <RefreshCw
                className={`h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`}
              />
            }
            onClick={() => void refetch()}
          >
            Làm mới
          </Button>
          <Button
            type="button"
            size="sm"
            variant="outline"
            isLoading={markAllAsReadMutation.isPending}
            disabled={unreadCount === 0 || markAllAsReadMutation.isPending}
            leftIcon={<CheckCheck className="h-4 w-4 text-primary" />}
            onClick={() => markAllAsReadMutation.mutate()}
          >
            Đánh dấu đã đọc tất cả
          </Button>
        </div>
      </div>

      {/* Filter Bar */}
      <div className="rounded-2xl border border-border bg-surface px-3 py-2 flex flex-col sm:flex-row sm:items-center justify-between gap-2 shadow-2xs">
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => {
              setActiveTab("ALL");
              setPage(0);
            }}
            className={cn(
              "px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors cursor-pointer",
              activeTab === "ALL"
                ? "bg-primary-light text-primary border border-primary-border shadow-2xs"
                : "text-muted hover:text-foreground hover:bg-slate-50 dark:hover:bg-slate-800/40"
            )}
          >
            Tất cả
          </button>
          <button
            type="button"
            onClick={() => {
              setActiveTab("UNREAD");
              setPage(0);
            }}
            className={cn(
              "px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors cursor-pointer inline-flex items-center gap-1.5",
              activeTab === "UNREAD"
                ? "bg-primary-light text-primary border border-primary-border shadow-2xs"
                : "text-muted hover:text-foreground hover:bg-slate-50 dark:hover:bg-slate-800/40"
            )}
          >
            <span>Chưa đọc</span>
            {unreadCount > 0 && (
              <span className="w-1.5 h-1.5 rounded-full bg-primary" />
            )}
          </button>
        </div>

        <div className="flex items-center gap-2">
          <div className="relative flex-1 sm:w-56">
            <Search className="h-3.5 w-3.5 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm tiêu đề, nội dung..."
              className="w-full pl-8 pr-3 py-1.5 text-xs rounded-xl border border-border bg-background text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Sắp xếp thông báo"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-xl border border-border bg-background px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
          >
            <option value="newest">Mới nhất</option>
            <option value="oldest">Cũ nhất</option>
          </select>
        </div>
      </div>

      {/* Full Notifications List */}
      {isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 5 }).map((_, idx) => (
            <Skeleton key={idx} className="h-24 rounded-2xl" />
          ))}
        </div>
      ) : isError ? (
        <div className="rounded-2xl border border-border bg-surface p-10 text-center space-y-3">
          <p className="text-sm font-medium text-danger">
            Không thể tải danh sách thông báo. Vui lòng thử lại sau.
          </p>
          <Button size="sm" variant="outline" onClick={() => void refetch()}>
            Thử lại
          </Button>
        </div>
      ) : items.length === 0 ? (
        <div className="rounded-2xl border border-border bg-surface py-14 px-4 text-center space-y-2.5">
          <div className="w-12 h-12 rounded-2xl bg-slate-100 dark:bg-slate-800 text-muted flex items-center justify-center mx-auto">
            {activeTab === "UNREAD" ? (
              <Inbox className="h-6 w-6 text-muted-light" />
            ) : (
              <Bell className="h-6 w-6 text-muted-light" />
            )}
          </div>
          <h2 className="text-sm font-semibold text-foreground">
            {activeTab === "UNREAD"
              ? "Không có thông báo chưa đọc"
              : "Chưa có thông báo nào"}
          </h2>
          <p className="text-xs text-muted max-w-md mx-auto">
            {activeTab === "UNREAD"
              ? "Bạn đã xem toàn bộ thông báo."
              : "Các cập nhật về đơn ứng tuyển, lịch phỏng vấn và Offer sẽ hiển thị đầy đủ tại đây."}
          </p>
        </div>
      ) : (
        <div className="space-y-3">
          {items.map((item) => {
            const isUnread = !item.readAt && !item.isRead;
            const { icon: VisualIcon, iconClass } = getNotificationVisual(item.type);

            return (
              <article
                key={item.id}
                className={cn(
                  "rounded-2xl border bg-surface p-4 sm:p-5 transition-colors flex items-start gap-3.5 shadow-2xs",
                  isUnread
                    ? "border-primary/35 bg-primary-50/30 dark:bg-primary-950/15"
                    : "border-border hover:border-border/80"
                )}
              >
                {/* Category Icon + unread dot */}
                <div className="relative shrink-0 mt-0.5">
                  <div
                    className={cn(
                      "w-10 h-10 rounded-xl flex items-center justify-center",
                      iconClass
                    )}
                  >
                    <VisualIcon className="h-4.5 w-4.5" />
                  </div>
                  {isUnread && (
                    <span
                      title="Chưa đọc"
                      className="absolute -top-1 -right-1 w-2.5 h-2.5 rounded-full bg-primary ring-2 ring-surface"
                    />
                  )}
                </div>

                {/* Full untruncated content */}
                <div className="flex-1 min-w-0 space-y-1.5">
                  <div className="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-1 sm:gap-4">
                    <h2
                      className={cn(
                        "text-sm leading-snug break-words",
                        isUnread
                          ? "font-bold text-foreground"
                          : "font-semibold text-foreground/95"
                      )}
                    >
                      {item.title}
                    </h2>
                    <span className="text-xs text-muted tabular-nums whitespace-nowrap shrink-0">
                      {formatExactDateTime(item.createdAt)}
                    </span>
                  </div>

                  <p className="text-xs sm:text-[13px] text-muted leading-relaxed whitespace-pre-wrap break-words">
                    {item.body}
                  </p>

                  <div className="pt-1.5 flex flex-wrap items-center justify-between gap-2">
                    <div>
                      {item.actionUrl && (
                        <button
                          type="button"
                          onClick={() => handleOpenDetail(item)}
                          className="inline-flex items-center gap-1 text-xs font-semibold text-primary hover:underline cursor-pointer"
                        >
                          <span>Xem chi tiết</span>
                          <ArrowRight className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>

                    <div className="flex items-center gap-1.5">
                      {isUnread && (
                        <button
                          type="button"
                          onClick={() => markAsReadMutation.mutate(item.id)}
                          disabled={markAsReadMutation.isPending}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-border bg-surface hover:bg-slate-50 text-[11px] font-medium text-muted hover:text-primary transition-colors cursor-pointer"
                        >
                          <Check className="h-3 w-3" />
                          <span>Đã đọc</span>
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => deleteMutation.mutate(item.id)}
                        disabled={deleteMutation.isPending && deleteMutation.variables === item.id}
                        title="Xóa thông báo"
                        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-border bg-surface hover:bg-danger/10 text-[11px] font-medium text-muted hover:text-danger hover:border-danger/30 transition-colors cursor-pointer"
                      >
                        <Trash2 className="h-3 w-3" />
                        <span>Xóa</span>
                      </button>
                    </div>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}

      {/* Pagination */}
      {totalPages > 1 && (
        <div className="rounded-2xl border border-border bg-surface px-4 py-3 flex items-center justify-between text-xs text-muted">
          <span>
            Trang {page + 1} / {totalPages}
          </span>
          <div className="flex items-center gap-2">
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Trang trước
            </Button>
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
            >
              Trang sau
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}
