import React from "react";
import { useSortable } from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { Grip, TrendingUp, Calendar, Clock, ChevronRight } from "lucide-react";
import { Badge } from "@/components/common/Badge";
import { cn } from "@/utils/cn";
import type { BoardItem } from "@/api/endpoints/recruitment.api";

interface ApplicationCardProps {
  item: BoardItem;
  isReadOnly?: boolean;
  isDragging?: boolean;
  onClick: (card: BoardItem) => void;
}

export function ApplicationCard({ item, isReadOnly = false, isDragging = false, onClick }: ApplicationCardProps) {
  const {
    attributes,
    listeners,
    setNodeRef,
    transform,
    transition,
    isDragging: isSortableDragging,
  } = useSortable({ id: item.applicationId, disabled: isReadOnly });

  const style = {
    transform: CSS.Transform.toString(transform),
    transition,
    opacity: isSortableDragging || isDragging ? 0.5 : 1,
  };

  // Format match score with color
  const getMatchScoreColor = (score: number) => {
    if (score >= 80) return "text-emerald-600 bg-emerald-50 border-emerald-200";
    if (score >= 60) return "text-amber-600 bg-amber-50 border-amber-200";
    if (score >= 40) return "text-orange-600 bg-orange-50 border-orange-200";
    return "text-rose-600 bg-rose-50 border-rose-200";
  };

  // Format date
  const formatDate = (dateStr: string) => {
    return new Date(dateStr).toLocaleDateString("vi-VN", {
      day: "2-digit",
      month: "2-digit",
      year: "numeric",
    });
  };

  const formatDateTime = (dateStr: string | null) => {
    if (!dateStr) return null;
    return new Date(dateStr).toLocaleString("vi-VN", {
      day: "2-digit",
      month: "2-digit",
      year: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
  };

  const handleClick = (e: React.MouseEvent) => {
    // Don't open sidebar if clicking on drag handle
    if ((e.target as HTMLElement).closest("[data-drag-handle]")) {
      return;
    }
    onClick(item);
  };

  return (
    <div
      ref={setNodeRef}
      style={style}
      className={cn(
        "relative bg-white dark:bg-slate-800 rounded-lg border border-border shadow-sm hover:shadow-md transition-all duration-200 cursor-pointer",
        isReadOnly && "cursor-default",
        isSortableDragging && "shadow-lg ring-2 ring-primary/50 rotate-1 scale-[1.02] z-50",
        isDragging && "shadow-lg ring-2 ring-primary/50 rotate-1 scale-[1.02] z-50"
      )}
      onClick={handleClick}
      {...attributes}
      {...listeners}
    >
      {/* Drag Handle */}
      {!isReadOnly && (
        <div
          className="absolute left-2 top-1/2 -translate-y-1/2 p-1 rounded text-muted hover:text-foreground hover:bg-slate-100 dark:hover:bg-slate-700 cursor-grab active:cursor-grabbing transition-colors z-10"
          data-drag-handle
          {...attributes}
          {...listeners}
          aria-label="Kéo để di chuyển"
        >
          <Grip className="h-5 w-5" />
        </div>
      )}

      {/* Card Content */}
      <div className="p-3 pl-10" data-drag-handle="false">
        {/* Candidate Name & Match Score */}
        <div className="flex items-start justify-between gap-2 mb-2">
          <div className="flex-1 min-w-0">
            <h4 className="font-medium text-sm text-foreground truncate">{item.candidateName}</h4>
            <div className="flex items-center gap-1.5 mt-1">
              <TrendingUp className="h-3 w-3 text-muted" />
              <Badge
                variant="outline"
                size="sm"
                className={cn("font-semibold px-2 py-0.5", getMatchScoreColor(item.matchScore))}
              >
                {item.matchScore}%
              </Badge>
            </div>
          </div>
        </div>

        {/* Applied Date */}
        <div className="flex items-center gap-1.5 text-[11px] text-muted mb-2">
          <Calendar className="h-3 w-3 shrink-0" />
          <span>Nộp: {formatDate(item.appliedAt)}</span>
        </div>

        {/* Next Interview */}
        {item.nextInterviewAt && (
          <div className="flex items-center gap-1.5 text-[11px] text-primary bg-primary/5 border border-primary/10 rounded-lg p-2 mb-2">
            <Clock className="h-3 w-3 shrink-0" />
            <span className="font-medium">Lịch phỏng vấn:</span>
            <span className="truncate">{formatDateTime(item.nextInterviewAt)}</span>
          </div>
        )}

        {/* Click hint */}
        {!isReadOnly && (
          <div className="flex items-center justify-end gap-1 text-[10px] text-muted-light mt-2 pt-2 border-t border-border-subtle">
            <ChevronRight className="h-3 w-3" />
            <span>Nhấn để xem chi tiết</span>
          </div>
        )}
      </div>
    </div>
  );
}