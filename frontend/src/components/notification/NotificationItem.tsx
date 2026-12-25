import React from "react";
import { Check, Trash2 } from "lucide-react";
import type { NotificationItem as NotificationItemType } from "../../api/endpoints/notification.api";
import { cn } from "../../utils/cn";
import { formatRelativeTime, getNotificationVisual } from "./notificationVisuals";

interface NotificationItemProps {
  item: NotificationItemType;
  onSelect: (item: NotificationItemType) => void;
  onMarkAsRead: (item: NotificationItemType, e: React.MouseEvent) => void;
  onDelete?: (item: NotificationItemType, e: React.MouseEvent) => void;
}

export const NotificationItem: React.FC<NotificationItemProps> = ({
  item,
  onSelect,
  onMarkAsRead,
  onDelete,
}) => {
  const isUnread = !item.readAt && !item.isRead;
  const { icon: VisualIcon, iconClass } = getNotificationVisual(item.type);
  const relativeTime = formatRelativeTime(item.createdAt);

  return (
    <div
      onClick={() => onSelect(item)}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          onSelect(item);
        }
      }}
      className={cn(
        "group relative flex items-start gap-3 p-3 rounded-xl transition-all duration-150 cursor-pointer text-left select-none",
        isUnread
          ? "bg-primary-50/40 hover:bg-primary-50/70 border border-primary-100/60 dark:bg-primary-950/20 dark:border-primary-900/40"
          : "hover:bg-slate-50 border border-transparent dark:hover:bg-slate-800/40"
      )}
    >
      {/* Icon danh mục */}
      <div
        className={cn(
          "w-9 h-9 rounded-xl flex items-center justify-center shrink-0 shadow-xs transition-transform group-hover:scale-105",
          iconClass
        )}
      >
        <VisualIcon className="h-4 w-4" />
      </div>

      {/* Nội dung thông báo */}
      <div className="flex-1 min-w-0 pr-6">
        <div className="flex items-start gap-1.5">
          <p
            className={cn(
              "text-xs leading-snug line-clamp-2 break-words",
              isUnread
                ? "font-bold text-foreground"
                : "font-semibold text-foreground/90"
            )}
          >
            {item.title}
          </p>
          {isUnread && (
            <span className="w-1.5 h-1.5 rounded-full bg-primary shrink-0 mt-1 animate-pulse" />
          )}
        </div>

        <p className="text-xs text-muted leading-relaxed line-clamp-2 mt-0.5 break-words">
          {item.body}
        </p>

        {relativeTime && (
          <p className="text-[11px] text-muted-light mt-1.5 font-medium flex items-center gap-1">
            <span>{relativeTime}</span>
          </p>
        )}
      </div>

      {/* Nút hành động nhanh khi hover (Đánh dấu đã đọc / Xóa) */}
      {(isUnread || onDelete) && (
        <div
          className="absolute top-2.5 right-2 flex items-center gap-1 opacity-0 group-hover:opacity-100 transition-opacity bg-surface/90 backdrop-blur-xs p-0.5 rounded-lg border border-border shadow-xs"
          onClick={(e) => e.stopPropagation()}
        >
          {isUnread && (
            <button
              type="button"
              title="Đánh dấu đã đọc"
              aria-label="Đánh dấu đã đọc"
              onClick={(e) => onMarkAsRead(item, e)}
              className="p-1 rounded-md text-muted hover:text-primary hover:bg-primary-light transition-colors cursor-pointer"
            >
              <Check className="h-3.5 w-3.5" />
            </button>
          )}
          {onDelete && (
            <button
              type="button"
              title="Xóa thông báo"
              aria-label="Xóa thông báo"
              onClick={(e) => onDelete(item, e)}
              className="p-1 rounded-md text-muted hover:text-danger hover:bg-rose-50 transition-colors cursor-pointer"
            >
              <Trash2 className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      )}
    </div>
  );
};
