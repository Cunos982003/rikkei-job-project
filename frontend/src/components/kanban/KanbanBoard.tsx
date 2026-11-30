import React, { useState, useCallback } from "react";
import {
  DndContext,
  DragOverlay,
  closestCorners,
  KeyboardSensor,
  PointerSensor,
  useSensor,
  useSensors,
} from "@dnd-kit/core";
import { SortableContext, verticalListSortingStrategy } from "@dnd-kit/sortable";
import { Loader2, Columns, AlertTriangle } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/common/Badge";
import { BoardColumn } from "./BoardColumn";
import { ApplicationCard } from "./ApplicationCard";
import { BoardSidebar } from "./BoardSidebar";
import type { BoardColumn as BoardColumnType, BoardItem } from "@/api/endpoints/recruitment.api";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";
import { useMutation } from "@tanstack/react-query";

interface KanbanBoardProps {
  jobId: string;
  isReadOnly?: boolean;
}

export function KanbanBoard({ jobId, isReadOnly = false }: KanbanBoardProps) {
  const [columns, setColumns] = useState<BoardColumnType[]>([]);
  const [activeCard, setActiveCard] = useState<BoardItem | null>(null);
  const [isSidebarOpen, setIsSidebarOpen] = useState(false);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // DnD sensors - disable for read-only mode
  const sensors = useSensors(
    useSensor(PointerSensor, {
      activationConstraint: {
        distance: 8,
      },
    }),
    useSensor(KeyboardSensor)
  );

  // Fetch board data
  const fetchBoard = useCallback(async () => {
    try {
      setIsLoading(true);
      setError(null);
      const response = await recruitmentApi.getBoard(jobId);
      if (response.data?.columns) {
        setColumns(response.data.columns);
      }
    } catch (err: any) {
      const message = err.response?.data?.message || "Không thể tải dữ liệu Kanban board";
      setError(message);
      toast.error(message);
    } finally {
      setIsLoading(false);
    }
  }, [jobId]);

  // Initial load
  React.useEffect(() => {
    fetchBoard();
  }, [fetchBoard]);

  // Transition status mutation
  const transitionMutation = useMutation({
    mutationFn: ({ applicationId, toStatus }: { applicationId: string; toStatus: string }) =>
      recruitmentApi.transitionStatus(applicationId, { toStatus: toStatus as any }),
    onSuccess: () => {
      toast.success("Chuyển trạng thái thành công");
      fetchBoard(); // Refresh board data
      setIsSidebarOpen(false);
      setActiveCard(null);
    },
    onError: (err: any) => {
      const message = err.response?.data?.message || "Không thể chuyển trạng thái";
      toast.error(message);
      fetchBoard(); // Revert by refetching
    },
  });

  // Handle drag end
  const handleDragEnd = (event: any) => {
    const { active, over } = event;

    if (!over || active.id === over.id) return;

    const activeId = active.id as string;
    const overId = over.id as string;

    // Find the card and its current column
    let activeCardData: BoardItem | undefined;
    let fromColumnStatus: string | undefined;
    let toColumnStatus: string | undefined;

    for (const column of columns) {
      const card = column.items.find((item) => item.applicationId === activeId);
      if (card) {
        activeCardData = card;
        fromColumnStatus = column.status;
        break;
      }
    }

    // Find target column
    for (const column of columns) {
      const card = column.items.find((item) => item.applicationId === overId);
      if (card) {
        toColumnStatus = column.status;
        break;
      }
      // Check if over is a column droppable area (using column status as ID)
      if (column.status === overId) {
        toColumnStatus = column.status;
        break;
      }
    }

    if (activeCardData && fromColumnStatus && toColumnStatus && fromColumnStatus !== toColumnStatus) {
      transitionMutation.mutate({
        applicationId: activeCardData.applicationId,
        toStatus: toColumnStatus,
      });
    }
  };

  const handleCardClick = (card: BoardItem) => {
    setActiveCard(card);
    setIsSidebarOpen(true);
  };

  const handleSidebarClose = () => {
    setIsSidebarOpen(false);
    setActiveCard(null);
  };

  // Column order as specified
  const columnOrder: BoardColumnType["status"][] = [
    "SUBMITTED",
    "SCREENING",
    "INTERVIEW",
    "OFFER",
    "HIRED",
    "REJECTED",
  ];

  // Vietnamese labels from backend
  const columnLabels: Record<string, string> = {
    SUBMITTED: "Đã gửi",
    SCREENING: "Sàng lọc",
    INTERVIEW: "Phỏng vấn",
    OFFER: "Đã gửi Offer",
    HIRED: "Nhận việc",
    REJECTED: "Không đạt",
  };

  const orderedColumns = columnOrder
    .map((status) => columns.find((col) => col.status === status))
    .filter((col): col is BoardColumnType => col !== undefined);

  if (isLoading) {
    return (
      <div className="flex h-full items-center justify-center">
        <div className="flex items-center gap-3">
          <Loader2 className="h-8 w-8 animate-spin text-primary" />
          <span className="text-sm font-medium text-muted">Đang tải Kanban board...</span>
        </div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="flex flex-col items-center justify-center h-full p-8 text-center">
        <AlertTriangle className="h-12 w-12 text-danger mb-4" />
        <h3 className="text-lg font-semibold text-foreground mb-2">Không thể tải dữ liệu</h3>
        <p className="text-sm text-muted mb-4">{error}</p>
        <button
          onClick={fetchBoard}
          className="px-4 py-2 bg-primary text-white rounded-lg text-sm hover:bg-primary/90 transition-colors"
        >
          Thử lại
        </button>
      </div>
    );
  }

  // Drag overlay render function
  const renderDragOverlay = (active: { id: string; data: { current: { card?: BoardItem } } } | null) => {
    if (!active) return null;
    const cardData = active.data.current?.card;
    if (!cardData) return null;
    return (
      <ApplicationCard
        item={cardData}
        isDragging={true}
        isReadOnly={isReadOnly}
        onClick={() => {}}
      />
    );
  };

  return (
    <DndContext
      sensors={isReadOnly ? [] : sensors}
      collisionDetection={closestCorners}
      onDragEnd={isReadOnly ? undefined : handleDragEnd}
    >
      <div className="relative h-full flex flex-col">
        {/* Board Header */}
        <div className="flex items-center justify-between mb-4 pb-3 border-b border-border">
          <h2 className="text-lg font-semibold text-foreground flex items-center gap-2">
            <Columns className="h-5 w-5 text-primary" />
            Kanban Board
          </h2>
          <Badge variant="outline" className="text-xs">
            {columns.reduce((sum, col) => sum + col.count, 0)} ứng tuyển
          </Badge>
        </div>

        {/* Kanban Columns */}
        <div className="flex-1 overflow-x-auto overflow-y-hidden pb-4">
          <div className="flex gap-4 min-w-max h-full">
            <SortableContext items={orderedColumns.map((c) => c.status)} strategy={verticalListSortingStrategy}>
              {orderedColumns.map((column) => (
                <BoardColumn
                  key={column.status}
                  column={column}
                  label={columnLabels[column.status] || column.status}
                  isReadOnly={isReadOnly}
                  onCardClick={handleCardClick}
                />
              ))}
            </SortableContext>
          </div>
        </div>

        {/* Drag Overlay */}
        <DragOverlay>
          {/* @ts-ignore - DragOverlay render prop type mismatch */}
          {renderDragOverlay}
        </DragOverlay>

        {/* Sidebar */}
        {isSidebarOpen && activeCard && (
          <BoardSidebar
            card={activeCard}
            onClose={handleSidebarClose}
            onTransitionSuccess={() => {
              handleSidebarClose();
              fetchBoard();
            }}
          />
        )}
      </div>
    </DndContext>
  );
}