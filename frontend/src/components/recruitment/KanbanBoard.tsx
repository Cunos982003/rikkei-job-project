import React, { useState, useCallback, useMemo, useEffect } from "react";
import { DndContext, pointerWithin, KeyboardSensor, PointerSensor, useSensor, useSensors, DragOverlay } from "@dnd-kit/core";
import { Card, CardContent } from "../ui/card";
import { Input } from "../common/Input";
import { Button } from "../common/Button";
import { Slider } from "../ui/slider";
import { Filter, X, Search, SlidersHorizontal, ChevronDown, ChevronUp, Calendar, FileText, CheckCircle, MapPin, Briefcase, Star, AlertTriangle, Clock } from "lucide-react";
import { KanbanColumn } from "./KanbanColumn";
import { useKanbanDragDrop } from "./useKanbanDragDrop";
import type { BoardResponse, RecruitmentStatus, BoardCard, BoardFilterParams } from "../../api/endpoints/board.api";
import { BOARD_COLUMNS } from "../../api/endpoints/board.api";
import { cn } from "../../utils/cn";

interface KanbanBoardProps {
  boardData: BoardResponse;
  isReadOnly?: boolean;
  onCardClick: (card: BoardCard) => void;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status') => void;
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
// KHÔNG bọc thêm <Card> ở đây - KanbanCardInner đã bọc Card rồi
export const KanbanCardBody: React.FC<{ card: BoardCard; isOverlay?: boolean; onQuickViewCv?: (cvId: string, applicationId: string) => void; onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status') => void; currentColumnStatus?: string }> = ({ card, isOverlay = false, onQuickViewCv, onQuickActions, currentColumnStatus }) => {
  const formatDate = (dateString: string | null | undefined): string => {
    if (!dateString) return "—";
    try {
      const date = new Date(dateString);
      return date.toLocaleDateString("vi-VN", {
        day: "2-digit",
        month: "2-digit",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
      });
    } catch {
      return "—";
    }
  };

  const formatRelativeTime = (dateString: string | null | undefined): { text: string; color: string } => {
    if (!dateString) return { text: "—", color: "text-slate-400" };
    try {
      const date = new Date(dateString);
      const now = new Date();
      const diffMs = now.getTime() - date.getTime();
      const diffDays = Math.floor(diffMs / (1000 * 60 * 60 * 24));
      const diffHours = Math.floor(diffMs / (1000 * 60 * 60));

      if (diffDays >= 14) return { text: `Chờ ${diffDays} ngày`, color: "text-rose-700 bg-rose-50 border-rose-200" };
      if (diffDays >= 7) return { text: `Chờ ${diffDays} ngày`, color: "text-amber-700 bg-amber-50 border-amber-200" };
      if (diffDays >= 1) return { text: `Chờ ${diffDays} ngày`, color: "text-emerald-700 bg-emerald-50 border-emerald-200" };
      if (diffHours >= 1) return { text: `Chờ ${diffHours}h`, color: "text-emerald-700 bg-emerald-50 border-emerald-200" };
      return { text: "Vừa nộp", color: "text-emerald-700 bg-emerald-50 border-emerald-200" };
    } catch {
      return { text: "—", color: "text-slate-400 bg-slate-50 border-slate-200" };
    }
  };

  const getMatchScoreColor = (score: number | null | undefined): string => {
    if (score === null || score === undefined) return "bg-slate-100 text-slate-500 border-slate-200";
    if (score >= 80) return "bg-emerald-100 text-emerald-700 border-emerald-300";
    if (score >= 60) return "bg-amber-100 text-amber-700 border-amber-300";
    return "bg-rose-100 text-rose-700 border-rose-300";
  };

  // Helper: Check if a string looks like an email
  const isEmail = (str: string): boolean => {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(str);
  };

  // Helper: Derive display name from email prefix
  const deriveNameFromEmail = (email: string): string => {
    const prefix = email.split('@')[0];
    return prefix.charAt(0).toUpperCase() + prefix.slice(1).replace(/[._]/g, ' ');
  };

  // Fix candidate name/email contradiction:
  // - If candidateName is email-like, use it as email and derive name from prefix
  // - Otherwise use candidateName as name, candidateEmail as email
  let displayName: string;
  let displayEmail: string;

  if (card.candidateName && isEmail(card.candidateName)) {
    // Backend returned email in candidateName field
    displayEmail = card.candidateName;
    displayName = card.candidateEmail && !isEmail(card.candidateEmail)
      ? card.candidateEmail
      : deriveNameFromEmail(card.candidateName);
  } else {
    // Normal case: candidateName is actual name
    displayName = card.candidateName ?? "Không có tên";
    displayEmail = card.candidateEmail ?? "";
  }

  const initials = displayName
    .split(" ")
    .filter(Boolean)
    .slice(-2)
    .map((n) => n[0])
    .join("")
    .toUpperCase() || "ỨV";

  // Additional fields from card (may come from backend extensions)
  // Use selectedJobTitle for position instead of "Vị trí không xác định"
  // BỎ hiển thị vị trí trên card vì cùng 1 job thì vị trí giống nhau
  const experienceYears = (card as any).experienceYears ?? null;
  const currentCompany = (card as any).currentCompany ?? null;
  const skills = (card as any).skills ?? [];
  const missingCv = !card.cvId;
  const missingEmail = !displayEmail;
  const missingMatchScore = card.matchScore === null || card.matchScore === undefined;

  // Terminal states where quick actions should be disabled
  const isTerminalStatus = Boolean(currentColumnStatus && ["REJECTED", "HIRED", "WITHDRAWN"].includes(currentColumnStatus));

  const baseClass = isOverlay
    ? "w-72 cursor-grabbing rotate-3 shadow-[0_25px_50px_-12px_rgba(0,0,0,0.25)] ring-2 ring-primary bg-white opacity-95 scale-105 transition-transform z-50"
    : "bg-white border border-slate-200 shadow-sm hover:shadow-md hover:border-slate-300 transition-all duration-200 rounded-xl relative group";

  const showMatchScore = card.matchScore !== null && card.matchScore !== undefined;
  const relativeTime = formatRelativeTime(card.appliedAt);

  // Quick actions - chỉ hiện khi hover (desktop) hoặc luôn hiện (mobile/overlay)
  const renderQuickActions = () => (
    <div className="flex gap-1.5 pt-2 border-t border-slate-100 opacity-0 group-hover:opacity-100 transition-opacity duration-150 lg:opacity-0 lg:group-hover:opacity-100">
      {card.cvId && onQuickViewCv && (
        <button
          type="button"
          className="flex-1 min-w-[32px] min-h-[32px] text-center text-[11px] text-indigo-600 hover:text-indigo-700 font-medium py-1.5 rounded-lg bg-indigo-50 hover:bg-indigo-100 transition-colors"
          onClick={(e) => {
            e.stopPropagation();
            onQuickViewCv(card.cvId!, card.applicationId);
          }}
          aria-label="Xem CV chi tiết"
          title="Xem CV chi tiết"
        >
          <FileText className="h-4 w-4 mx-auto" />
        </button>
      )}
      <button
        type="button"
        disabled={isTerminalStatus}
        className={cn(
          "flex-1 min-w-[32px] min-h-[32px] text-center text-[11px] font-medium py-1.5 rounded-lg transition-colors",
          isTerminalStatus
            ? "text-slate-300 bg-slate-100 cursor-not-allowed"
            : "text-orange-600 hover:text-orange-700 bg-orange-50 hover:bg-orange-100"
        )}
        onClick={(e) => {
          e.stopPropagation();
          if (!isTerminalStatus) onQuickActions?.(card, 'interview');
        }}
        aria-label={isTerminalStatus ? "Không thể đặt lịch ở trạng thái này" : "Đặt lịch phỏng vấn"}
        title={isTerminalStatus ? "Không thể đặt lịch ở trạng thái này" : "Đặt lịch phỏng vấn"}
      >
        <Calendar className="h-4 w-4 mx-auto" />
      </button>
      <button
        type="button"
        disabled={isTerminalStatus}
        className={cn(
          "flex-1 min-w-[32px] min-h-[32px] text-center text-[11px] font-medium py-1.5 rounded-lg transition-colors",
          isTerminalStatus
            ? "text-slate-300 bg-slate-100 cursor-not-allowed"
            : "text-emerald-600 hover:text-emerald-700 bg-emerald-50 hover:bg-emerald-100"
        )}
        onClick={(e) => {
          e.stopPropagation();
          if (!isTerminalStatus) onQuickActions?.(card, 'status');
        }}
        aria-label={isTerminalStatus ? "Không thể chuyển trạng thái ở trạng thái này" : "Chuyển trạng thái/Đạt"}
        title={isTerminalStatus ? "Không thể chuyển trạng thái ở trạng thái này" : "Chuyển trạng thái/Đạt"}
      >
        <CheckCircle className="h-4 w-4 mx-auto" />
      </button>
      {/* Nút "Loại" - chỉ hiện khi không phải terminal, có confirm qua onQuickActions */}
      {!isTerminalStatus && onQuickActions && (
        <button
          type="button"
          className="flex-1 min-w-[32px] min-h-[32px] text-center text-[11px] font-medium py-1.5 rounded-lg text-rose-600 hover:text-rose-700 bg-rose-50 hover:bg-rose-100 transition-colors"
          onClick={(e) => {
            e.stopPropagation();
            if (window.confirm("Xác nhận loại ứng viên này?")) {
              onQuickActions?.(card, 'status'); // Sẽ xử lý loại ở parent
            }
          }}
          aria-label="Loại ứng viên"
          title="Loại ứng viên (cần xác nhận)"
        >
          <X className="h-4 w-4 mx-auto" />
        </button>
      )}
    </div>
  );

  return (
    <div className={cn(baseClass, "overflow-hidden")}>
      <div className="p-3 space-y-2.5">
        {/* (a) Avatar + tên + điểm AI match */}
        <div className="flex items-start justify-between gap-2">
          <div className="flex items-center gap-2 min-w-0 flex-1">
            <div className="w-8 h-8 rounded-full bg-gradient-to-br from-indigo-500 to-purple-600 text-white text-xs font-semibold flex items-center justify-center shrink-0 shadow-sm">
              {initials}
            </div>
            <div className="min-w-0 flex-1">
              <h4 className="font-semibold text-base text-slate-800 truncate leading-snug group-hover:text-indigo-600 transition-colors">
                {displayName}
              </h4>
              {/* BỎ dòng vị trí - trùng lặp trong cùng job */}
            </div>
          </div>

          {/* Match Score Badge - nổi bật nhất, KHÔNG dùng emoji */}
          <div className="flex flex-col items-end gap-1 shrink-0">
            <span className={cn("font-semibold px-2.5 py-1 rounded-full text-xs border", getMatchScoreColor(card.matchScore))}>
              {showMatchScore ? (
                <span>{card.matchScore}%</span>
              ) : (
                <span className="text-slate-500">Chưa đánh giá</span>
              )}
            </span>
            {/* SLA/Aging indicator - chỉ hiện khi có ý nghĩa (>= 1 ngày) */}
            {relativeTime.text !== "Vừa nộp" && relativeTime.text !== "—" && (
              <span className={cn("px-2 py-0.5 rounded-full text-[10px] font-medium border", relativeTime.color)}>
                <Clock className="h-3 w-3 inline mr-1" />
                {relativeTime.text}
              </span>
            )}
          </div>
        </div>

        {/* (b) 1 dòng meta: kinh nghiệm · công ty hiện tại */}
        {(experienceYears || currentCompany) && (
          <div className="flex items-center gap-2 text-xs text-slate-500 flex-wrap">
            {experienceYears && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-blue-50 text-blue-700 rounded-full font-medium">
                <Briefcase className="h-3 w-3" />
                {experienceYears} năm
              </span>
            )}
            {currentCompany && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-slate-50 text-slate-600 rounded-full truncate max-w-[140px]" title={currentCompany}>
                <MapPin className="h-3 w-3" />
                {currentCompany}
              </span>
            )}
          </div>
        )}

        {/* (c) Badge trạng thái đáng chú ý - gộp tối đa 2 chip */}
        <div className="flex flex-wrap gap-1">
          {card.nextInterviewAt && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-indigo-50 text-indigo-700 rounded-full text-xs font-medium border border-indigo-100">
              <Calendar className="h-3 w-3" />
              PV: {formatDate(card.nextInterviewAt)}
            </span>
          )}
          {relativeTime.text !== "Vừa nộp" && relativeTime.text !== "—" && (
            <span className={cn("inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-xs font-medium border", relativeTime.color)}>
              <Clock className="h-3 w-3" />
              {relativeTime.text}
            </span>
          )}
          {missingCv && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-rose-50 text-rose-700 rounded-full text-xs font-medium border border-rose-100">
              <AlertTriangle className="h-3 w-3" />
              Thiếu CV
            </span>
          )}
          {missingEmail && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-amber-50 text-amber-700 rounded-full text-xs font-medium border border-amber-100">
              <AlertTriangle className="h-3 w-3" />
              Thiếu email
            </span>
          )}
          {missingMatchScore && !missingCv && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-amber-50 text-amber-700 rounded-full text-xs font-medium border border-amber-100">
              <Star className="h-3 w-3" />
              Chưa AI Match
            </span>
          )}
        </div>

        {/* (d) Skills tối đa 3 tag + "+N" */}
        {skills.length > 0 && (
          <div className="flex flex-wrap gap-1">
            {skills.slice(0, 3).map((skill: string, idx: number) => (
              <span key={idx} className="px-2 py-0.5 bg-white border border-slate-200 text-slate-600 rounded-full text-xs font-medium hover:bg-slate-50 transition-colors">
                {skill}
              </span>
            ))}
            {skills.length > 3 && (
              <span className="px-2 py-0.5 bg-white border border-slate-200 text-slate-400 rounded-full text-xs font-medium">
                +{skills.length - 3}
              </span>
            )}
          </div>
        )}

        {/* (e) Quick Actions - chỉ hiện khi hover (desktop) */}
        {!isOverlay && onQuickActions && renderQuickActions()}
      </div>
    </div>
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
  onQuickViewCv,
  onQuickActions,
  selectedJobId,
}) => {
  const [filter, setFilter] = useState<BoardFilterParams>({
    minMatchScore: 0,
    maxMatchScore: 100,
    search: "",
  });
  const [showFilters, setShowFilters] = useState(true);
  const [activeCard, setActiveCard] = useState<BoardCard | null>(null);
  const [sortBy, setSortBy] = useState<"matchScore" | "appliedAt" | "none">("none");
  const [sortOrder, setSortOrder] = useState<"asc" | "desc">("desc");

  const handleDragEnd = useKanbanDragDrop({
    jobId: selectedJobId,
    isReadOnly,
  }).handleDragEnd;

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
      let filteredItems = column.items.filter((card) => {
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

      // Apply sorting
      if (sortBy !== "none") {
        filteredItems = [...filteredItems].sort((a, b) => {
          let aVal: number | string | Date = 0;
          let bVal: number | string | Date = 0;

          if (sortBy === "matchScore") {
            aVal = a.matchScore ?? -1;
            bVal = b.matchScore ?? -1;
          } else if (sortBy === "appliedAt") {
            aVal = a.appliedAt ? new Date(a.appliedAt).getTime() : 0;
            bVal = b.appliedAt ? new Date(b.appliedAt).getTime() : 0;
          }

          if (sortOrder === "asc") {
            return aVal > bVal ? 1 : aVal < bVal ? -1 : 0;
          } else {
            return aVal < bVal ? 1 : aVal > bVal ? -1 : 0;
          }
        });
      }

      return {
        ...column,
        items: filteredItems,
      };
    });
  }, [boardData.columns, filter, debouncedSearchValue, sortBy, sortOrder]);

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
    [boardData.columns, isReadOnly, handleDragEnd]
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
      {/* Filter Bar - Always show toggle button outside collapsible area */}
      <div className="mb-4">
        {/* Filter Content - Collapsible */}
        {showFilters && (
          <Card className="mb-2 border-slate-200 bg-white shadow-sm">
            <CardContent className="p-4">
              <div className="flex flex-col gap-4">
                {/* Search - full width on mobile */}
                <div className="relative w-full min-w-0">
                  <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400" />
                  <Input
                    placeholder="Tìm kiếm ứng viên theo tên..."
                    value={filter.search}
                    onChange={(e) => setFilter({ ...filter, search: e.target.value })}
                    className="pl-10 h-10 border-slate-200 focus:border-indigo-500 focus:ring-indigo-500/20"
                  />
                </div>

                {/* Match Score Range & Sort Controls - side by side on larger screens */}
                <div className="flex flex-col sm:flex-row gap-4 items-stretch sm:items-center w-full">
                  {/* Match Score Range */}
                  <div className="flex items-center gap-3 w-full sm:flex-1 min-w-0 max-w-md">
                    <div className="flex items-center gap-2 bg-slate-50 rounded-lg px-3 py-2 whitespace-nowrap shrink-0">
                      <SlidersHorizontal className="h-4 w-4 text-slate-400 shrink-0" />
                      <span className="text-xs font-medium text-slate-600">
                        Độ phù hợp:
                      </span>
                    </div>
                    <div className="relative flex-1 min-w-0" style={{ width: '100%' }}>
                      {/* Labels */}
                      <div className="flex justify-between text-[10px] text-slate-400 font-mono mb-1.5 px-0.5">
                        <span>0%</span>
                        <span>25%</span>
                        <span>50%</span>
                        <span>75%</span>
                        <span>100%</span>
                      </div>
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
                      {/* Current values display */}
                      <div className="flex justify-between text-[10px] text-slate-500 mt-1 px-0.5 font-medium">
                        <span>{filter.minMatchScore ?? 0}%</span>
                        <span>{filter.maxMatchScore ?? 100}%</span>
                      </div>
                    </div>
                  </div>

                  {/* Sort Controls */}
                  <div className="flex items-center gap-2 w-full sm:w-auto shrink-0">
                    <label className="text-xs font-medium text-slate-600 whitespace-nowrap">Sắp xếp:</label>
                    <select
                      value={sortBy}
                      onChange={(e) => setSortBy(e.target.value as "matchScore" | "appliedAt" | "none")}
                      className="flex-1 sm:w-[140px] h-10 px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white focus:border-indigo-500 focus:ring-indigo-500/20 focus:outline-none appearance-none cursor-pointer"
                    >
                      <option value="none">Mặc định</option>
                      <option value="matchScore">Độ phù hợp</option>
                      <option value="appliedAt">Ngày nộp</option>
                    </select>
                    <button
                      type="button"
                      onClick={() => setSortOrder(sortOrder === "asc" ? "desc" : "asc")}
                      className="h-10 px-3 py-2 border border-slate-200 rounded-lg bg-white hover:bg-slate-50 focus:border-indigo-500 focus:ring-indigo-500/20 focus:outline-none transition-colors"
                      title={sortOrder === "asc" ? "Sắp xếp giảm dần" : "Sắp xếp tăng dần"}
                      aria-label={sortOrder === "asc" ? "Sắp xếp giảm dần" : "Sắp xếp tăng dần"}
                    >
                      {sortOrder === "asc" ? (
                        <svg className="h-5 w-5 text-slate-600" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M5 15l7-7 7 7" />
                        </svg>
                      ) : (
                        <svg className="h-5 w-5 text-slate-600" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 9l-7 7-7-7" />
                        </svg>
                      )}
                    </button>
                  </div>
                </div>

                {/* Action Buttons - Clear Filters */}
                <div className="flex flex-wrap items-center gap-2 pt-2 border-t border-slate-100">
                  {hasActiveFilters && (
                    <Button variant="outline" size="sm" onClick={clearFilters} className="h-10 px-4 bg-white text-red-700 hover:bg-red-50 border-red-300 shrink-0">
                      <X className="h-4 w-4 mr-1" />
                      Xóa bộ lọc
                    </Button>
                  )}
                </div>
              </div>
            </CardContent>
          </Card>
        )}

        {/* Toggle Filters Button - Always visible, outside collapsible area */}
        <Button
          variant="outline"
          size="sm"
          onClick={() => setShowFilters(!showFilters)}
          className={cn("h-10 px-4 shrink-0 bg-white text-slate-700 hover:bg-slate-50 border-slate-300", hasActiveFilters && "border-orange-300 text-orange-700 bg-orange-50")}
        >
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
                <span className="relative -top-1 -right-1 ml-1 bg-orange-600 text-white text-[10px] rounded-full w-4 h-4 flex items-center justify-center">
                  {((filter.search ? 1 : 0) + ((filter.minMatchScore ?? 0) > 0 ? 1 : 0) + ((filter.maxMatchScore ?? 100) < 100 ? 1 : 0))}
                </span>
              )}
            </>
          )}
        </Button>
      </div>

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
            className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 2xl:grid-cols-6 gap-3 min-h-[400px] min-w-0"
            role="region"
            aria-label="Bảng Kanban tuyển dụng"
            style={{ gridAutoFlow: 'column', gridAutoColumns: 'minmax(320px, 1fr)' }}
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
                  onQuickViewCv={onQuickViewCv}
                  onQuickActions={onQuickActions}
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