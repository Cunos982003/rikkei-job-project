import React from "react";
import { Inbox, Plus, ArrowRightLeft } from "lucide-react";
import { cn } from "../../utils/cn";
import type { BoardColumn, RecruitmentStatus, BoardCard } from "../../api/endpoints/board.api";
import { useDroppable, useDraggable } from "@dnd-kit/core";
import { KanbanCardBody } from "./KanbanBoard";
import { BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";

interface KanbanColumnProps {
  column: BoardColumn;
  isReadOnly?: boolean;
  onCardClick: (card: BoardCard) => void;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status' | 'reject') => void;
  totalCount?: number;
}

// Column config - no emoji, using lucide icons for empty states
const COLUMN_CONFIG: Record<RecruitmentStatus, {
  color: string;
  bg: string;
  border: string;
  dot: string;
  text: string;
  label: string;
  badgeBg: string;
  emptyIcon: React.ReactNode;
  emptyMessage: string;
  emptyActionReadOnly?: string;
  emptyActionInteractive?: string;
}> = {
  SUBMITTED: {
    color: "blue",
    bg: "bg-blue-50",
    border: "border-blue-200",
    dot: "bg-blue-500",
    text: "text-blue-700",
    label: "Đã nộp",
    badgeBg: "bg-blue-50 border-blue-200 text-blue-700",
    emptyIcon: <Inbox className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa có đơn nào",
    emptyActionReadOnly: "Ứng viên mới sẽ xuất hiện ở đây",
    emptyActionInteractive: "Ứng viên mới sẽ xuất hiện ở đây"
  },
  SCREENING: {
    color: "amber",
    bg: "bg-amber-50",
    border: "border-amber-200",
    dot: "bg-amber-500",
    text: "text-amber-700",
    label: "Sàng lọc CV",
    badgeBg: "bg-amber-50 border-amber-200 text-amber-700",
    emptyIcon: <ArrowRightLeft className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa sàng lọc",
    emptyActionReadOnly: "Đơn từ 'Đã nộp' sẽ chuyển về đây khi sàng lọc",
    emptyActionInteractive: "Kéo đơn từ 'Đã nộp' để bắt đầu sàng lọc"
  },
  INTERVIEW: {
    color: "purple",
    bg: "bg-purple-50",
    border: "border-purple-200",
    dot: "bg-purple-500",
    text: "text-purple-700",
    label: "Phỏng vấn",
    badgeBg: "bg-purple-50 border-purple-200 text-purple-700",
    emptyIcon: <Plus className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa có lịch PV",
    emptyActionReadOnly: "Đơn đạt sàng lọc sẽ chuyển về đây",
    emptyActionInteractive: "Kéo đơn từ 'Sàng lọc' hoặc đặt lịch phỏng vấn"
  },
  OFFER: {
    color: "emerald",
    bg: "bg-emerald-50",
    border: "border-emerald-200",
    dot: "bg-emerald-500",
    text: "text-emerald-700",
    label: "Đề xuất",
    badgeBg: "bg-emerald-50 border-emerald-200 text-emerald-700",
    emptyIcon: <Plus className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa có offer",
    emptyActionReadOnly: "Đơn đạt phỏng vấn sẽ chuyển về đây",
    emptyActionInteractive: "Kéo đơn từ 'Phỏng vấn' khi ứng viên đạt"
  },
  HIRED: {
    color: "teal",
    bg: "bg-teal-50",
    border: "border-teal-200",
    dot: "bg-teal-500",
    text: "text-teal-700",
    label: "Đã tuyển",
    badgeBg: "bg-teal-50 border-teal-200 text-teal-700",
    emptyIcon: <Inbox className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa tuyển được ai",
    emptyActionReadOnly: "Đơn 'Đề xuất' chấp nhận sẽ về đây",
    emptyActionInteractive: "Đơn 'Đề xuất' chấp nhận sẽ về đây"
  },
  REJECTED: {
    color: "rose",
    bg: "bg-rose-50",
    border: "border-rose-200",
    dot: "bg-rose-500",
    text: "text-rose-700",
    label: "Không đạt",
    badgeBg: "bg-rose-50 border-rose-200 text-rose-700",
    emptyIcon: <Inbox className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa loại ai",
    emptyActionReadOnly: "Đơn không đạt sẽ chuyển về đây",
    emptyActionInteractive: "Đơn không đạt sẽ chuyển về đây"
  },
  WITHDRAWN: {
    color: "slate",
    bg: "bg-slate-50",
    border: "border-slate-200",
    dot: "bg-slate-400",
    text: "text-slate-600",
    label: "Đã rút",
    badgeBg: "bg-slate-50 border-slate-200 text-slate-600",
    emptyIcon: <Inbox className="h-6 w-6 opacity-40" />,
    emptyMessage: "Chưa ai rút đơn",
    emptyActionReadOnly: "Đơn ứng viên rút sẽ xuất hiện ở đây",
    emptyActionInteractive: "Đơn ứng viên rút sẽ xuất hiện ở đây"
  },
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

  const displayCount = column.items.length;
  const total = totalCount ?? column.count ?? column.items.length;
  const isFiltered = totalCount !== undefined && displayCount !== total;
  const isEmpty = displayCount === 0;
  const isFilteredEmpty = isFiltered && displayCount === 0 && total > 0;

  const config = COLUMN_CONFIG[column.status as RecruitmentStatus] || COLUMN_CONFIG.SUBMITTED;
  const badgeClasses = BOARD_COLUMN_COLORS[column.status as RecruitmentStatus] || "";

  return (
    <div
      ref={setNodeRef}
      className={cn(
        "flex flex-col h-full min-h-[480px] rounded-2xl border bg-white shadow-sm transition-all duration-300 overflow-hidden min-w-0",
        config.border,
        isOver && "ring-2 ring-indigo-500 ring-inset bg-indigo-50/30 border-indigo-300 shadow-lg"
      )}
      aria-label={`Cột ${config.label}`}
    >
      {/* Column Header */}
      <div className={cn("flex items-center justify-between px-3 py-2.5 border-b sticky top-0 z-10 backdrop-blur-sm", config.bg, config.border)}>
        <div className="flex items-center gap-2 min-w-0">
          <span className={cn("w-2.5 h-2.5 rounded-full shrink-0 shadow-sm", config.dot)} />
          <h3 className={cn("font-bold text-xs xl:text-sm truncate", config.text)}>
            {config.label}
          </h3>
        </div>
        <span className={cn("text-xs font-semibold px-2 py-0.5 rounded-full border shadow-sm bg-white/90 shrink-0", badgeClasses)}>
          {displayCount}
        </span>
      </div>

      {/* Cards Container - independent vertical scroll */}
      <div
        className="flex-1 min-h-0 overflow-y-auto p-3 gap-2.5 flex flex-col"
        role="list"
        aria-label={`Danh sách ${config.label}`}
      >
        {isEmpty ? (
          <div className="flex flex-col items-center justify-center h-full min-h-[200px] text-center text-slate-500 py-8 px-2 flex-shrink-0">
            <div className="w-12 h-12 rounded-full bg-slate-100 flex items-center justify-center mb-2">
              {config.emptyIcon}
            </div>
            <p className="text-xs font-medium text-slate-500">{config.emptyMessage}</p>
            {isFilteredEmpty ? (
              <p className="text-[11px] text-slate-400 mt-1">Không có kết quả phù hợp với bộ lọc</p>
            ) : (
              <p className="text-[11px] text-slate-400 mt-1">
                {isReadOnly ? config.emptyActionReadOnly : config.emptyActionInteractive}
              </p>
            )}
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

      {/* Column Footer - only when filtering */}
      {isFiltered && (
        <div className="px-4 py-2 border-t border-slate-100 bg-slate-50/50">
          <div className="flex items-center justify-between text-[11px] font-medium">
            <span className="text-slate-500">Tổng: <span className="font-semibold text-slate-700">{total}</span></span>
            <span className="text-indigo-600 font-semibold bg-indigo-50 px-2 py-0.5 rounded">
              Đã lọc: {displayCount}/{total}
            </span>
          </div>
        </div>
      )}
    </div>
  );
};

const KanbanCardInner: React.FC<{
  card: BoardCard;
  status: RecruitmentStatus;
  isReadOnly?: boolean;
  onClick: (card: BoardCard) => void;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status' | 'reject') => void;
}> = ({ card, status, isReadOnly, onClick, onQuickViewCv, onQuickActions }) => {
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
      className="select-none"
    >
      <div
        className={cn(
          "group relative bg-white border border-slate-200 rounded-xl shadow-sm hover:shadow-md hover:border-slate-300 transition-all duration-200",
          isDragging && "opacity-40 ring-2 ring-primary",
          !isReadOnly && !isDragging && "cursor-grab active:cursor-grabbing hover:-translate-y-0.5 hover:shadow-md",
          isReadOnly && "cursor-pointer hover:shadow-md"
        )}
        onClick={() => !isDragging && onClick(card)}
      >
        <KanbanCardBody
          card={card}
          onQuickViewCv={onQuickViewCv}
          onQuickActions={onQuickActions}
          currentColumnStatus={status}
        />
      </div>
    </div>
  );
};