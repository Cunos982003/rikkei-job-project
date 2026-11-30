import React, { useState, useCallback, useMemo } from "react";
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
import { Loader2, Columns, AlertTriangle, Search, Filter, X } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/common/Badge";
import { BoardColumn } from "./BoardColumn";
import { ApplicationCard } from "./ApplicationCard";
import { BoardSidebar } from "./BoardSidebar";
import type { BoardColumn as BoardColumnType, BoardItem } from "@/api/endpoints/recruitment.api";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";
import { useMutation } from "@tanstack/react-query";
import { Button } from "@/components/common/Button";
import { Input } from "@/components/common/Input";
import { cn } from "@/utils/cn";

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

  // Filter state
  const [searchQuery, setSearchQuery] = useState("");
  const [minMatchScore, setMinMatchScore] = useState<number | null>(null);
  const [appliedDateFrom, setAppliedDateFrom] = useState("");
  const [appliedDateTo, setAppliedDateTo] = useState("");
  const [isFilterOpen, setIsFilterOpen] = useState(false);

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

  // Filter columns client-side
  const filteredColumns = useMemo(() => {
    return columnOrder
      .map((status) => {
        const column = columns.find((col) => col.status === status);
        if (!column) return null;

        // Filter items within the column
        const filteredItems = column.items.filter((item) => {
          // Search by candidate name
          if (searchQuery && !item.candidateName.toLowerCase().includes(searchQuery.toLowerCase())) {
            return false;
          }
          // Filter by minimum match score
          if (minMatchScore !== null && item.matchScore < minMatchScore) {
            return false;
          }
          // Filter by applied date range
          if (appliedDateFrom) {
            const appliedDate = new Date(item.appliedAt);
            const fromDate = new Date(appliedDateFrom);
            fromDate.setHours(0, 0, 0, 0);
            if (appliedDate < fromDate) return false;
          }
          if (appliedDateTo) {
            const appliedDate = new Date(item.appliedAt);
            const toDate = new Date(appliedDateTo);
            toDate.setHours(23, 59, 59, 999);
            if (appliedDate > toDate) return false;
          }
          return true;
        });

        return { ...column, items: filteredItems, count: filteredItems.length };
      })
      .filter((col): col is BoardColumnType => col !== undefined);
  }, [columns, searchQuery, minMatchScore, appliedDateFrom, appliedDateTo]);

  const orderedColumns = filteredColumns;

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
            {filteredColumns.reduce((sum, col) => sum + col.count, 0)} / {columns.reduce((sum, col) => sum + col.count, 0)} ứng tuyển
          </Badge>
        </div>

        {/* Filter Bar */}
        {!isReadOnly && (
          <div className="mb-4">
            <div className="flex items-center gap-2 mb-2">
              <Button
                variant="outline"
                size="sm"
                leftIcon={<Filter className="h-3.5 w-3.5" />}
                onClick={() => setIsFilterOpen(!isFilterOpen)}
                className={cn(isFilterOpen && "bg-primary/10 border-primary text-primary")}
              >
                Bộ lọc
              </Button>
              {(searchQuery || minMatchScore !== null || appliedDateFrom || appliedDateTo) && (
                <Button
                  variant="ghost"
                  size="sm"
                  leftIcon={<X className="h-3.5 w-3.5" />}
                  onClick={() => {
                    setSearchQuery("");
                    setMinMatchScore(null);
                    setAppliedDateFrom("");
                    setAppliedDateTo("");
                  }}
                  className="text-muted hover:text-foreground"
                >
                  Xóa bộ lọc
                </Button>
              )}
            </div>

            {isFilterOpen && (
              <div className="flex flex-wrap items-end gap-3 p-3 bg-slate-50 dark:bg-slate-800/30 rounded-lg border border-border-subtle animate-in fade-in slide-in-from-top-2 duration-200">
                {/* Search by candidate name */}
                <div className="flex-1 min-w-[200px]">
                  <label className="block text-xs font-medium text-muted mb-1">Tìm theo tên ứng viên</label>
                  <div className="relative">
                    <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted" />
                    <Input
                      type="text"
                      placeholder="Nhập tên ứng viên..."
                      value={searchQuery}
                      onChange={(e) => setSearchQuery(e.target.value)}
                      className="pl-9"
                    />
                  </div>
                </div>

                {/* Minimum match score */}
                <div className="w-[160px]">
                  <label className="block text-xs font-medium text-muted mb-1">Điểm khớp tối thiểu</label>
                  <select
                    value={minMatchScore !== null ? String(minMatchScore) : ""}
                    onChange={(e) => setMinMatchScore(e.target.value ? Number(e.target.value) : null)}
                    className="w-full px-3 py-1.5 text-sm border border-border rounded-lg bg-white dark:bg-slate-800 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                  >
                    <option value="">Tất cả</option>
                    <option value="80">80% trở lên</option>
                    <option value="60">60% trở lên</option>
                    <option value="40">40% trở lên</option>
                    <option value="20">20% trở lên</option>
                  </select>
                </div>

                {/* Applied date from */}
                <div className="w-[160px]">
                  <label className="block text-xs font-medium text-muted mb-1">Ngày nộp từ</label>
                  <Input
                    type="date"
                    value={appliedDateFrom}
                    onChange={(e) => setAppliedDateFrom(e.target.value)}
                    className="px-3 py-1.5 text-sm border border-border rounded-lg bg-white dark:bg-slate-800 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                  />
                </div>

                {/* Applied date to */}
                <div className="w-[160px]">
                  <label className="block text-xs font-medium text-muted mb-1">Ngày nộp đến</label>
                  <Input
                    type="date"
                    value={appliedDateTo}
                    onChange={(e) => setAppliedDateTo(e.target.value)}
                    className="px-3 py-1.5 text-sm border border-border rounded-lg bg-white dark:bg-slate-800 text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                  />
                </div>
              </div>
            )}
          </div>
        )}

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