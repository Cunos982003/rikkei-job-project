import React from "react";
import { Search } from "lucide-react";
import { cn } from "../../utils/cn";
import { Card } from "../ui/card";
import { Badge } from "../common/Badge";
import type { BoardColumn, RecruitmentStatus, BoardCard } from "../../api/endpoints/board.api";
import { BOARD_COLUMN_LABELS, BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";
import { useDroppable } from "@dnd-kit/core";
import { useDraggable } from "@dnd-kit/core";
import { KanbanCardBody } from "./KanbanBoard";

interface KanbanColumnProps {
  column: BoardColumn;
  isReadOnly?: boolean;
  onCardClick: (card: BoardCard) => void;
  totalCount?: number;
}

export const KanbanColumn: React.FC<KanbanColumnProps> = ({
  column,
  isReadOnly = false,
  onCardClick,
  totalCount,
}) => {
  const { setNodeRef, isOver } = useDroppable({ id: column.status });

  // Display count is already filtered items (filtering done in Board)
  const displayCount = column.items.length;
  // Total count from backend (before filtering)
  const total = totalCount ?? column.count ?? column.items.length;
  const isFiltered = totalCount !== undefined && displayCount !== total;
  const isEmpty = displayCount === 0;

  return (
    <div
      ref={setNodeRef}
      className={cn(
        "flex flex-col h-full min-h-[500px] max-h-[calc(100vh-200px)] overflow-hidden",
        BOARD_COLUMN_COLORS[column.status as RecruitmentStatus],
        isOver && "ring-2 ring-primary"
      )}
      role="list"
      aria-label={`Cột ${BOARD_COLUMN_LABELS[column.status as RecruitmentStatus]}`}
    >
      {/* Column Header */}
      <div className="flex items-center justify-between p-4 border-b border-border-subtle sticky top-0 bg-background/95 backdrop-blur-sm z-10">
        <div className="flex items-center gap-2">
          <Badge
            variant="outline"
            size="sm"
            className={cn(BOARD_COLUMN_COLORS[column.status as RecruitmentStatus], "whitespace-nowrap")}
          >
            <span className="flex items-center gap-1.5">
              {BOARD_COLUMN_LABELS[column.status as RecruitmentStatus]}
              <span className="text-xs font-medium">{displayCount}</span>
            </span>
          </Badge>
        </div>
      </div>

      {/* Cards Container */}
      <div
        className={cn(
          "flex-1 flex flex-col gap-3 p-3 overflow-y-auto",
          isEmpty && "justify-center items-center"
        )}
        role="list"
      >
        {isEmpty ? (
          <div className="flex flex-col items-center justify-center h-full text-center text-muted py-8 px-2">
            <Search className="h-8 w-8 mb-2 opacity-50" />
            <p className="text-sm">Không có ứng viên</p>
            <p className="text-xs">Kéo thả hoặc lọc để tìm</p>
          </div>
        ) : (
          column.items.map((card) => (
            <KanbanCardInner
              key={card.applicationId}
              card={card}
              status={column.status}
              isReadOnly={isReadOnly}
              onClick={onCardClick}
            />
          ))
        )}
      </div>

      {/* Column Footer */}
      <div className="p-3 border-t border-border-subtle bg-background/50">
        <div className="flex items-center justify-between text-xs text-muted">
          <span>Tổng: {total} ứng viên</span>
          {isFiltered && (
            <span className="text-primary">Lọc: {displayCount}/{total}</span>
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
}> = ({ card, status, isReadOnly, onClick }) => {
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
        <KanbanCardBody card={card} />
      </Card>
    </div>
  );
};