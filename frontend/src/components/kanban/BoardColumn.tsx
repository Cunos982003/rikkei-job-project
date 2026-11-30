import { useDroppable } from "@dnd-kit/core";
import { SortableContext, verticalListSortingStrategy } from "@dnd-kit/sortable";
import { GripVertical } from "lucide-react";
import { Badge } from "@/components/common/Badge";
import { ApplicationCard } from "./ApplicationCard";
import type { BoardColumn as BoardColumnType, BoardItem } from "@/api/endpoints/recruitment.api";
import { cn } from "@/utils/cn";

interface BoardColumnProps {
  column: BoardColumnType;
  label: string;
  isReadOnly?: boolean;
  onCardClick: (card: BoardItem) => void;
}

export function BoardColumn({ column, label, isReadOnly = false, onCardClick }: BoardColumnProps) {
  const { setNodeRef, isOver } = useDroppable({ id: column.status });

  return (
    <div
      ref={setNodeRef}
      className={cn(
        "flex flex-col min-w-[280px] max-w-[320px] w-[280px] h-full bg-slate-50 dark:bg-slate-800/50 rounded-xl border border-border-subtle transition-all duration-200",
        isOver && !isReadOnly && "border-primary/50 bg-primary/5 shadow-lg ring-1 ring-primary/20"
      )}
    >
      {/* Column Header */}
      <div className="flex items-center justify-between p-3 border-b border-border-subtle bg-slate-100 dark:bg-slate-800/30 rounded-t-xl">
        <div className="flex items-center gap-2">
          <span className="font-semibold text-sm text-foreground">{label}</span>
          <Badge variant="default" size="sm" className="font-medium">
            {column.count}
          </Badge>
        </div>
        {!isReadOnly && (
          <div className="p-1 rounded-lg bg-primary/10 text-primary opacity-0 hover:opacity-100 transition-opacity group-hover:opacity-100">
            <GripVertical className="h-4 w-4" />
          </div>
        )}
      </div>

      {/* Column Content - Droppable Area */}
      <div className="flex-1 overflow-y-auto p-2 min-h-[400px]">
        <SortableContext items={column.items.map((item) => item.applicationId)} strategy={verticalListSortingStrategy}>
          {column.items.length === 0 ? (
            <div className="h-full flex flex-col items-center justify-center text-muted border-2 border-dashed border-border-subtle rounded-lg p-4">
              <GripVertical className="h-8 w-8 text-muted-light mb-2 opacity-50" />
              <p className="text-xs font-medium">Kéo thẻ vào đây</p>
              <p className="text-[11px] text-muted-light mt-1 text-center px-2">
                Thả ứng tuyển có trạng thái <strong>{label}</strong> vào khu vực này
              </p>
            </div>
          ) : (
            column.items.map((item) => (
              <ApplicationCard
                key={item.applicationId}
                item={item}
                isReadOnly={isReadOnly}
                onClick={onCardClick}
              />
            ))
          )}
        </SortableContext>
      </div>
    </div>
  );
}