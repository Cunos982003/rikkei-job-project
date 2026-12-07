import React from "react";
import { Inbox } from "lucide-react";
import { cn } from "../../utils/cn";
import { Card } from "../ui/card";
import type { BoardColumn, RecruitmentStatus, BoardCard } from "../../api/endpoints/board.api";
import { useDroppable } from "@dnd-kit/core";
import { useDraggable } from "@dnd-kit/core";
import { KanbanCardBody } from "./KanbanBoard";
import { BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";

interface KanbanColumnProps {
  column: BoardColumn;
  isReadOnly?: boolean;
  onCardClick: (card: BoardCard) => void;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status') => void;
  totalCount?: number;
}

// Column config for enterprise styling - synced with stats bar badges
const COLUMN_CONFIG: Record<RecruitmentStatus, {
  color: string;
  bg: string;
  border: string;
  dot: string;
  text: string;
  icon: string;
  label: string;
  badgeBg: string;  // Matches BOARD_COLUMN_COLORS from stats bar
}> = {
  SUBMITTED: { color: "blue", bg: "bg-blue-50", border: "border-blue-200", dot: "bg-blue-500", text: "text-blue-700", icon: "📥", label: "Đã nộp", badgeBg: "bg-blue-50 border-blue-200 text-blue-700" },
  SCREENING: { color: "amber", bg: "bg-amber-50", border: "border-amber-200", dot: "bg-amber-500", text: "text-amber-700", icon: "🔍", label: "Sàng lọc CV", badgeBg: "bg-amber-50 border-amber-200 text-amber-700" },
  INTERVIEW: { color: "purple", bg: "bg-purple-50", border: "border-purple-200", dot: "bg-purple-500", text: "text-purple-700", icon: "🎤", label: "Phỏng vấn", badgeBg: "bg-purple-50 border-purple-200 text-purple-700" },
  OFFER: { color: "emerald", bg: "bg-emerald-50", border: "border-emerald-200", dot: "bg-emerald-500", text: "text-emerald-700", icon: "📋", label: "Đề xuất", badgeBg: "bg-emerald-50 border-emerald-200 text-emerald-700" },
  HIRED: { color: "teal", bg: "bg-teal-50", border: "border-teal-200", dot: "bg-teal-500", text: "text-teal-700", icon: "✅", label: "Đã tuyển", badgeBg: "bg-teal-50 border-teal-200 text-teal-700" },
  REJECTED: { color: "rose", bg: "bg-rose-50", border: "border-rose-200", dot: "bg-rose-500", text: "text-rose-700", icon: "❌", label: "Không đạt", badgeBg: "bg-rose-50 border-rose-200 text-rose-700" },
  WITHDRAWN: { color: "slate", bg: "bg-slate-50", border: "border-slate-200", dot: "bg-slate-400", text: "text-slate-600", icon: "↩️", label: "Đã rút", badgeBg: "bg-slate-50 border-slate-200 text-slate-600" },
};

export const KanbanColumn: React.FC<KanbanColumnProps> = ({
  column,
  isReadOnly = false,
  onCardClick,
  onQuickViewCv,
  onQuickActions,
  totalCount,
}) => {
  const { setNodeRef, isOver } = useDroppable({ id: column.status });

  // Display count is already filtered items (filtering done in Board)
  const displayCount = column.items.length;
  // Total count from backend (before filtering)
  const total = totalCount ?? column.count ?? column.items.length;
  const isFiltered = totalCount !== undefined && displayCount !== total;
  const isEmpty = displayCount === 0;

  const config = COLUMN_CONFIG[column.status as RecruitmentStatus] || COLUMN_CONFIG.SUBMITTED;
  const badgeClasses = BOARD_COLUMN_COLORS[column.status as RecruitmentStatus] || "";

  return (
    <div
      ref={setNodeRef}
      className={cn(
        "flex flex-col h-full rounded-2xl border bg-white shadow-sm transition-all duration-300 overflow-hidden min-w-0",
        config.border,
        isOver && "ring-2 ring-indigo-500 ring-offset-2 bg-indigo-50/30 border-indigo-300 shadow-lg"
      )}
      role="list"
      aria-label={`Cột ${config.label}`}
    >
      {/* Column Header - Synced with stats bar colors */}
      <div className={cn("flex items-center justify-between px-4 py-3.5 border-b sticky top-0 z-10 backdrop-blur-sm", config.bg, config.border)}>
        <div className="flex items-center gap-2.5">
          <span className={cn("w-2.5 h-2.5 rounded-full shrink-0 shadow-sm", config.dot)} />
          <span className="text-[12px] font-bold uppercase tracking-wider text-slate-600">
            {config.icon}
          </span>
          <h3 className={cn("font-bold text-sm truncate", config.text)}>
            {config.label}
          </h3>
        </div>
        <span className={cn("text-xs font-semibold px-2.5 py-1 rounded-full border shadow-sm bg-white/90", badgeClasses)}>
          {displayCount}
        </span>
      </div>

      {/* Cards Container */}
      <div
        className={cn(
          "flex-1 flex flex-col gap-3 p-3",
          isEmpty && "justify-center items-center"
        )}
        role="list"
      >
        {isEmpty ? (
          <div className="flex flex-col items-center justify-center h-full text-center text-slate-400 py-6 px-2">
            <div className="w-6 h-6 rounded-full bg-slate-100 flex items-center justify-center mb-1.5">
              <Inbox className="h-3 w-3 opacity-40 text-slate-400" />
            </div>
            <p className="text-xs font-medium text-slate-400">Trống</p>
            <p className="text-[10px] text-slate-300 mt-0.5">Kéo thả</p>
          </div>
        ) : (
          column.items.map((card) => (
            <KanbanCardInner
              key={card.applicationId}
              card={card}
              status={column.status}
              isReadOnly={isReadOnly}
              onClick={onCardClick}
              onQuickViewCv={onQuickViewCv}
              onQuickActions={onQuickActions}
            />
          ))
        )}
      </div>

      {/* Column Footer */}
      <div className="px-4 py-3 border-t border-slate-100 bg-slate-50/50">
        <div className="flex items-center justify-between text-[11px] text-slate-400 font-medium">
          <span className="text-slate-500">Tổng: <span className="font-semibold text-slate-700">{total}</span></span>
          {isFiltered && (
            <span className="text-indigo-600 font-semibold bg-indigo-50 px-2 py-0.5 rounded">
              Đã lọc: {displayCount}/{total}
            </span>
          )}
        </div>
      </div>
    </div>
  );
};

const KanbanCardInner: React.FC<{
  card: BoardCard;
  status: RecruitmentStatus;
  isReadOnly?: boolean;
  onClick: (card: BoardCard) => void;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status') => void;
}> = ({ card, status, isReadOnly, onClick, onQuickViewCv, onQuickActions }) => {
  // Make card draggable - pass status in data so Board can read active.data.current?.status
  const {
    attributes,
    listeners,
    setNodeRef,
    isDragging,
  } = useDraggable({
    id: card.applicationId,
    disabled: isReadOnly,
    data: { status },
  });

  // When dragging, the DragOverlay shows the card, so original card only fades out
  // No transform to avoid clipping by column overflow-hidden
  const style = {
    opacity: isDragging ? 0.4 : 1,
  };

  return (
    <div
      ref={setNodeRef}
      style={style}
      {...attributes}
      {...listeners}
      role="listitem"
      className="touch-none"
    >
      <Card
        hoverable={!isReadOnly}
        className={cn(
          "cursor-pointer transition-all duration-200 select-none",
          isDragging && "opacity-40",
          !isReadOnly && !isDragging && "hover:-translate-y-1 hover:shadow-lg"
        )}
        onClick={() => onClick(card)} // Allow click for STAFF to open drawer, drag is disabled by isReadOnly
      >
        <KanbanCardBody card={card} onQuickViewCv={onQuickViewCv} onQuickActions={onQuickActions} currentColumnStatus={status} />
      </Card>
    </div>
  );
};