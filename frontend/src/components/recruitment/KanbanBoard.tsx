import React, { useState, useCallback, useMemo, useEffect } from "react";
import { DndContext, pointerWithin, KeyboardSensor, PointerSensor, useSensor, useSensors, DragOverlay } from "@dnd-kit/core";
import { Card, CardContent } from "../ui/card";
import { Input } from "../common/Input";
import { Button } from "../common/Button";
import { Slider } from "../ui/slider";
import { Filter, X, Search, SlidersHorizontal, ChevronDown, ChevronUp } from "lucide-react";
import { KanbanColumn } from "./KanbanColumn";
import { useKanbanDragDrop } from "./useKanbanDragDrop";
import type { BoardResponse, RecruitmentStatus, BoardCard, BoardFilterParams } from "../../api/endpoints/board.api";
import { BOARD_COLUMNS } from "../../api/endpoints/board.api";
import { Badge } from "../common/Badge";
import { cn } from "../../utils/cn";

interface KanbanBoardProps {
  boardData: BoardResponse;
  isReadOnly?: boolean;
  onCardClick: (card: BoardCard) => void;
  selectedJobId: string;
}

// Debounce hook
function useDebounce<T>(value: T, delay: number): T {
  const [debouncedValue, setDebouncedValue] = useState(value);
  useEffect(() => {
    const handler = setTimeout(() => setDebouncedValue(value), delay);
    return () => clearTimeout(handler);
  }, [value, delay]);
  return debouncedValue;
}

// Shared card body component - used by both column card and drag overlay
export const KanbanCardBody: React.FC<{ card: BoardCard; isOverlay?: boolean }> = ({ card, isOverlay = false }) => {
  const formatDate = (dateString: string | null | undefined): string => {
    if (!dateString) return "—";
    try {
      const date = new Date(dateString);
      return date.toLocaleDateString("vi-VN", {
        day: "2-digit",
        month: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
      });
    } catch {
      return "—";
    }
  };

  const formatMatchScore = (score: number | null): string => {
    if (score === null || score === undefined) return "N/A";
    return `${score}%`;
  };

  const getMatchScoreVariant = (score: number | null): "verified" | "self" | "warning" | "danger" | "default" => {
    if (score === null || score === undefined) return "default";
    if (score >= 80) return "verified";
    if (score >= 60) return "self";
    if (score >= 40) return "warning";
    return "danger";
  };

  const candidateName = card.candidateName ?? "Không có tên";

  const baseClass = isOverlay
    ? "w-72 cursor-grabbing rotate-1 shadow-lg ring-2 ring-primary opacity-90"
    : "";

  return (
    <Card className={cn(baseClass, !isOverlay && undefined)}>
      <CardContent className="p-4 space-y-3">
        {/* Header: Candidate name and match score */}
        <div className="flex items-start justify-between gap-2">
          <div className="flex-1 min-w-0">
            <div className="flex items-center gap-1.5">
              <svg className="h-4 w-4 text-muted shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z" />
              </svg>
              <span className="font-medium text-foreground truncate">{candidateName}</span>
            </div>
          </div>
          <Badge
            variant={getMatchScoreVariant(card.matchScore)}
            size="sm"
            showIcon={card.matchScore !== null && card.matchScore !== undefined}
          >
            {formatMatchScore(card.matchScore)}
          </Badge>
        </div>

        {/* Applied date */}
        <div className="flex items-center gap-1.5 text-xs text-muted">
          <svg className="h-3 w-3 shrink-0" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z" />
          </svg>
          <span>Nộp: {formatDate(card.appliedAt)}</span>
        </div>

        {/* Next interview */}
        {card.nextInterviewAt && (
          <div className="flex items-center gap-1.5 text-xs text-blue-600 bg-blue-50 rounded-lg px-2 py-1.5">
            <svg className="h-3 w-3 shrink-0" fill="currentColor" viewBox="0 0 24 24">
              <path d="M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z" />
            </svg>
            <span>Lịch PV: {formatDate(card.nextInterviewAt)}</span>
          </div>
        )}
      </CardContent>
    </Card>
  );
};

// Drag overlay card component - renders a single card being dragged
const DragOverlayCard: React.FC<{ card: BoardCard }> = ({ card }) => (
  <KanbanCardBody card={card} isOverlay={true} />
);

export const KanbanBoard: React.FC<KanbanBoardProps> = ({
  boardData,
  isReadOnly = false,
  onCardClick,
  selectedJobId,
}) => {
  const [filter, setFilter] = useState<BoardFilterParams>({
    minMatchScore: 0,
    maxMatchScore: 100,
    search: "",
  });
  const [showFilters, setShowFilters] = useState(true);
  const [activeCard, setActiveCard] = useState<BoardCard | null>(null);

  const { handleDragEnd } = useKanbanDragDrop({
    jobId: selectedJobId,
    isReadOnly,
  });

  // Debounce search input
  const debouncedSearchValue = useDebounce(filter.search, 250);

  // Always call useSensors to satisfy Rules of Hooks; pass empty array when read-only
  const sensors = useSensors(
    useSensor(PointerSensor, {
      activationConstraint: {
        distance: 5,
      },
    }),
    useSensor(KeyboardSensor)
  );

  // Filter columns based on search and score filters (single source of truth)
  const filteredColumns = useMemo(() => {
    return boardData.columns.map((column) => {
      const filteredItems = column.items.filter((card) => {
        // Only filter by matchScore if card actually has a score
        if (filter.minMatchScore !== undefined && card.matchScore !== null && card.matchScore < filter.minMatchScore) {
          return false;
        }
        if (filter.maxMatchScore !== undefined && card.matchScore !== null && card.matchScore > filter.maxMatchScore) {
          return false;
        }
        if (debouncedSearchValue) {
          const searchLower = debouncedSearchValue.toLowerCase();
          const candidateName = card.candidateName ?? "";
          if (!candidateName.toLowerCase().includes(searchLower)) {
            return false;
          }
        }
        return true;
      });

      return {
        ...column,
        items: filteredItems,
      };
    });
  }, [boardData.columns, filter, debouncedSearchValue]);

  const handleDragStart = useCallback((event: any) => {
    const { active } = event;
    const card = boardData.columns
      .flatMap((c) => c.items)
      .find((c) => c.applicationId === active.id);
    if (card) {
      setActiveCard(card);
    }
  }, [boardData.columns]);

  const handleDragEndWrapper = useCallback(
    (event: any) => {
      if (isReadOnly) return;

      const { active, over } = event;
      if (!over) {
        setActiveCard(null);
        return;
      }

      const applicationId = active.id as string;
      const sourceStatus = active.data.current?.status as RecruitmentStatus;
      const destinationStatus = over.id as RecruitmentStatus;

      // Don't trigger API call if dropped in same column
      if (sourceStatus !== destinationStatus) {
        handleDragEnd(applicationId, sourceStatus, destinationStatus);
      }
      setActiveCard(null);
    },
    [handleDragEnd, isReadOnly]
  );

  const handleDragCancel = useCallback(() => {
    setActiveCard(null);
  }, []);

  const clearFilters = () => {
    setFilter({ minMatchScore: 0, maxMatchScore: 100, search: "" });
  };

  const hasActiveFilters = filter.search || (filter.minMatchScore ?? 0) > 0 || (filter.maxMatchScore ?? 100) < 100;

  return (
    <div className="flex flex-col h-full">
      {/* Filter Bar */}
      {showFilters && (
        <Card className="mb-4">
          <CardContent className="p-4">
            <div className="flex flex-col sm:flex-row gap-4 items-start sm:items-center">
              {/* Search */}
              <div className="relative flex-1">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted" />
                <Input
                  placeholder="Tìm kiếm theo tên ứng viên..."
                  value={filter.search}
                  onChange={(e) => setFilter({ ...filter, search: e.target.value })}
                  className="pl-10"
                />
              </div>

              {/* Match Score Range */}
              <div className="flex items-center gap-4 w-full sm:w-auto">
                <SlidersHorizontal className="h-4 w-4 text-muted" />
                <div className="flex-1 max-w-xs">
                  <label className="text-xs text-muted mb-1 block">Độ phù hợp: {filter.minMatchScore ?? 0}% - {filter.maxMatchScore ?? 100}%</label>
                  <Slider
                    min={0}
                    max={100}
                    step={5}
                    value={[filter.minMatchScore ?? 0, filter.maxMatchScore ?? 100]}
                    onValueChange={(values) => {
                      const vals = Array.isArray(values) ? values : [values];
                      setFilter({ ...filter, minMatchScore: vals[0], maxMatchScore: vals[1] });
                    }}
                    className="w-full"
                  />
                </div>
              </div>

              {/* Clear Filters */}
              {hasActiveFilters && (
                <Button variant="ghost" size="sm" onClick={clearFilters}>
                  <X className="h-4 w-4 mr-1" />
                  Xóa bộ lọc
                </Button>
              )}

              {/* Toggle Filters */}
              <Button variant="outline" size="sm" onClick={() => setShowFilters(!showFilters)}>
                <Filter className="h-4 w-4 mr-1" />
                {showFilters ? (
                  <>
                    <ChevronUp className="h-4 w-4 mr-1" />
                    Thu gọn
                  </>
                ) : (
                  <>
                    <ChevronDown className="h-4 w-4 mr-1" />
                    Bộ lọc
                    {hasActiveFilters && (
                      <span className="absolute -top-1 -right-1 bg-primary text-white text-[10px] rounded-full w-4 h-4 flex items-center justify-center ml-1">
                        {((filter.search ? 1 : 0) + ((filter.minMatchScore ?? 0) > 0 ? 1 : 0) + ((filter.maxMatchScore ?? 100) < 100 ? 1 : 0))}
                      </span>
                    )}
                  </>
                )}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {/* Kanban Board */}
      <DndContext
        sensors={isReadOnly ? [] : sensors}
        collisionDetection={pointerWithin}
        onDragStart={handleDragStart}
        onDragEnd={handleDragEndWrapper}
        onDragCancel={handleDragCancel}
      >
        <DragOverlay>
          {activeCard && <DragOverlayCard card={activeCard} />}
        </DragOverlay>
        <div className="overflow-x-auto pb-4">
          <div
            className="grid grid-cols-[repeat(6,minmax(260px,1fr))] gap-4 min-h-[600px]"
            role="region"
            aria-label="Bảng Kanban tuyển dụng"
          >
            {BOARD_COLUMNS.map((status) => {
              const column = filteredColumns.find((c) => c.status === status);
              if (!column) return null;

              return (
                <KanbanColumn
                  key={status}
                  column={column}
                  isReadOnly={isReadOnly}
                  onCardClick={onCardClick}
                  totalCount={boardData.columns.find((c) => c.status === status)?.count}
                />
              );
            })}
          </div>
        </div>
      </DndContext>
    </div>
  );
};