import React, { useState, useCallback, useMemo, useEffect, useRef } from "react";
import { DndContext, pointerWithin, KeyboardSensor, PointerSensor, useSensor, useSensors, DragOverlay } from "@dnd-kit/core";
import { Card, CardContent } from "../ui/card";
import { Input } from "../common/Input";
import { Button } from "../common/Button";
import { Slider } from "../ui/slider";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "../ui/select";
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription, DialogFooter } from "../ui/dialog";
import { Filter, X, Search, SlidersHorizontal, ChevronDown, ChevronUp, Calendar, FileText, CheckCircle, MapPin, Briefcase, Star, AlertTriangle, Clock } from "lucide-react";
import { KanbanColumn } from "./KanbanColumn";
import { useKanbanDragDrop } from "./useKanbanDragDrop";
import type { BoardResponse, BoardColumn, RecruitmentStatus, BoardCard, BoardFilterParams } from "../../api/endpoints/board.api";
import { cn } from "../../utils/cn";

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
// NO extra <Card> wrapper here - KanbanCardInner provides the card styling
export const KanbanCardBody: React.FC<{
  card: BoardCard;
  isOverlay?: boolean;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status' | 'reject') => void;
  currentColumnStatus?: string
}> = ({ card, isOverlay = false, onQuickViewCv, onQuickActions, currentColumnStatus }) => {
  const formatDateOnly = (dateString: string | null | undefined): string => {
    if (!dateString) return "—";
    try {
      const date = new Date(dateString);
      return date.toLocaleDateString("vi-VN", {
        day: "2-digit",
        month: "2-digit",
        year: "numeric",
      });
    } catch {
      return "—";
    }
  };

  const [nowMs, setNowMs] = useState(() => Date.now());

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  const formatRelativeTime = (dateString: string | null | undefined, currentTimeMs: number): { text: string; color: string } => {
    if (!dateString) return { text: "—", color: "text-slate-400" };
    try {
      const date = new Date(dateString);
      const diffMs = currentTimeMs - date.getTime();
      const diffDays = Math.floor(diffMs / (1000 * 60 * 60 * 24));
      const diffHours = Math.floor(diffMs / (1000 * 60 * 60));

      if (diffDays >= 14) return { text: `${diffDays} ngày`, color: "text-rose-700 bg-rose-50 border-rose-200" };
      if (diffDays >= 7) return { text: `${diffDays} ngày`, color: "text-amber-700 bg-amber-50 border-amber-200" };
      if (diffDays >= 1) return { text: `${diffDays} ngày`, color: "text-emerald-700 bg-emerald-50 border-emerald-200" };
      if (diffHours >= 1) return { text: `${diffHours}h`, color: "text-emerald-700 bg-emerald-50 border-emerald-200" };
      return { text: "Vừa nộp", color: "text-emerald-700 bg-emerald-50 border-emerald-200" };
    } catch {
      return { text: "—", color: "text-slate-400 bg-background/60 border-border" };
    }
  };

  const getMatchScoreColor = (score: number | null | undefined): string => {
    if (score === null || score === undefined) return "bg-slate-100 text-muted border-border";
    if (score >= 80) return "bg-emerald-100 text-emerald-700 border-emerald-300";
    if (score >= 60) return "bg-amber-100 text-amber-700 border-amber-300";
    return "bg-rose-100 text-rose-700 border-rose-300";
  };

  const isEmail = (str: string): boolean => {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(str);
  };

  const deriveNameFromEmail = (email: string): string => {
    const prefix = email.split('@')[0];
    return prefix.charAt(0).toUpperCase() + prefix.slice(1).replace(/[._]/g, ' ');
  };

  let displayName: string;
  let displayEmail: string;

  if (card.candidateName && isEmail(card.candidateName)) {
    displayEmail = card.candidateName;
    displayName = card.candidateEmail && !isEmail(card.candidateEmail)
      ? card.candidateEmail
      : deriveNameFromEmail(card.candidateName);
  } else if (!card.candidateName || card.candidateName === "Không có tên") {
    displayEmail = card.candidateEmail ?? "";
    displayName = displayEmail
      ? deriveNameFromEmail(displayEmail)
      : "Ứng viên";
  } else {
    displayName = card.candidateName;
    displayEmail = card.candidateEmail ?? "";
  }

  const initials = displayName
    .split(" ")
    .filter(Boolean)
    .slice(-2)
    .map((n) => n[0])
    .join("")
    .toUpperCase() || "ỨV";

  const experienceYears = (card as any).experienceYears ?? null;
  const currentCompany = (card as any).currentCompany ?? null;
  const skills = (card as any).skills ?? [];
  const missingCv = !card.cvId;
  const missingEmail = !displayEmail;
  const missingMatchScore = card.matchScore === null || card.matchScore === undefined;

  const isTerminalStatus = Boolean(currentColumnStatus && ["REJECTED", "HIRED", "WITHDRAWN"].includes(currentColumnStatus));

  const showMatchScore = card.matchScore !== null && card.matchScore !== undefined;
  const relativeTime = formatRelativeTime(card.appliedAt, nowMs);

  // Build priority chips: max 2, priority order
  const buildPriorityChips = () => {
    const chips: React.ReactNode[] = [];

    // 1. Interview schedule (highest priority)
    if (card.nextInterviewAt) {
      chips.push(
        <span key="interview" className="inline-flex items-center gap-1 px-2 py-0.5 bg-indigo-50 text-indigo-700 rounded-full text-xs font-medium border border-indigo-100">
          <Calendar className="h-3 w-3" />
          PV: {formatDateOnly(card.nextInterviewAt)}
        </span>
      );
    }

    // 2. SLA overdue (only if >= 1 day and not "Vừa nộp")
    if (relativeTime.text !== "Vừa nộp" && relativeTime.text !== "—" && chips.length < 2) {
      chips.push(
        <span key="sla" className={cn("inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-xs font-medium border", relativeTime.color)}>
          <Clock className="h-3 w-3" />
          {relativeTime.text}
        </span>
      );
    }

    // 3. Missing CV
    if (missingCv && chips.length < 2) {
      chips.push(
        <span key="missingCv" className="inline-flex items-center gap-1 px-2 py-0.5 bg-rose-50 text-rose-700 rounded-full text-xs font-medium border border-rose-100">
          <AlertTriangle className="h-3 w-3" />
          Thiếu CV
        </span>
      );
    }

    // 4. Missing email
    if (missingEmail && chips.length < 2) {
      chips.push(
        <span key="missingEmail" className="inline-flex items-center gap-1 px-2 py-0.5 bg-amber-50 text-amber-700 rounded-full text-xs font-medium border border-amber-100">
          <AlertTriangle className="h-3 w-3" />
          Thiếu email
        </span>
      );
    }

    // 5. No AI match
    if (missingMatchScore && !missingCv && chips.length < 2) {
      chips.push(
        <span key="missingMatch" className="inline-flex items-center gap-1 px-2 py-0.5 bg-amber-50 text-amber-700 rounded-full text-xs font-medium border border-amber-100">
          <Star className="h-3 w-3" />
          Chưa AI Match
        </span>
      );
    }

    return chips;
  };

  // Quick actions - always visible on < lg, hover/focus-within on lg
  const renderQuickActions = () => (
    <div className="flex gap-1 pt-2 border-t border-slate-100 opacity-100 lg:opacity-0 lg:group-hover:opacity-100 lg:group-focus-within:opacity-100 transition-opacity duration-150">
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
      {/* Reject button - separate action 'reject' */}
      {!isTerminalStatus && onQuickActions && (
        <button
          type="button"
          className="flex-1 min-w-[32px] min-h-[32px] text-center text-[11px] font-medium py-1.5 rounded-lg text-rose-600 hover:text-rose-700 bg-rose-50 hover:bg-rose-100 transition-colors"
          onClick={(e) => {
            e.stopPropagation();
            onQuickActions?.(card, 'reject');
          }}
          aria-label="Loại ứng viên"
          title="Loại ứng viên"
        >
          <X className="h-4 w-4 mx-auto" />
        </button>
      )}
    </div>
  );

  const baseClass = isOverlay
    ? "w-72 cursor-grabbing rotate-3 shadow-[0_25px_50px_-12px_rgba(0,0,0,0.25)] ring-2 ring-primary bg-surface opacity-95 scale-105 transition-transform z-50"
    : "";

  return (
    <div className={cn(baseClass, "overflow-hidden")}>
      <div className="p-2.5 space-y-2">
        {/* (a) Avatar + tên + email */}
        <div className="flex items-start gap-2 min-w-0">
          <div className="w-7 h-7 rounded-full bg-gradient-to-br from-indigo-500 to-purple-600 text-white text-[11px] font-semibold flex items-center justify-center shrink-0 shadow-sm mt-0.5">
            {initials}
          </div>
          <div className="min-w-0 flex-1">
            <h4 className="font-semibold text-xs sm:text-sm text-foreground line-clamp-2 leading-snug group-hover:text-indigo-600 transition-colors break-words">
              {displayName}
            </h4>
            {displayEmail && (
              <p className="text-[11px] text-slate-400 truncate mt-0.5">
                {displayEmail}
              </p>
            )}
          </div>
        </div>

        {/* Match Score Badge */}
        <div className="flex items-center justify-between gap-1.5 flex-wrap">
          <span className={cn("font-semibold px-2 py-0.5 rounded-full text-[11px] border", getMatchScoreColor(card.matchScore))}>
            {showMatchScore ? (
              <span>Phù hợp: {card.matchScore}%</span>
            ) : (
              <span className="text-muted">Chưa đánh giá</span>
            )}
          </span>
        </div>

        {/* (b) Meta: kinh nghiệm · công ty hiện tại */}
        {(experienceYears || currentCompany) && (
          <div className="flex items-center gap-1.5 text-xs text-muted flex-wrap">
            {experienceYears && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-blue-50 text-blue-700 rounded-full font-medium">
                <Briefcase className="h-3 w-3" />
                {experienceYears} năm
              </span>
            )}
            {currentCompany && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 bg-background/60 text-muted rounded-full truncate max-w-[140px]" title={currentCompany}>
                <MapPin className="h-3 w-3" />
                {currentCompany}
              </span>
            )}
          </div>
        )}

        {/* (c) Priority chips - max 2 */}
        <div className="flex flex-wrap gap-1">
          {buildPriorityChips()}
        </div>

        {/* (d) Skills tối đa 3 tag + "+N" */}
        {skills.length > 0 && (
          <div className="flex flex-wrap gap-1">
            {skills.slice(0, 3).map((skill: string, idx: number) => (
              <span key={idx} className="px-2 py-0.5 bg-surface border border-border text-muted rounded-full text-xs font-medium hover:bg-background/60 transition-colors">
                {skill}
              </span>
            ))}
            {skills.length > 3 && (
              <span className="px-2 py-0.5 bg-surface border border-border text-slate-400 rounded-full text-xs font-medium">
                +{skills.length - 3}
              </span>
            )}
          </div>
        )}

        {/* (e) Quick Actions */}
        {!isOverlay && onQuickActions && renderQuickActions()}
      </div>
    </div>
  );
};

// Drag overlay card component
const DragOverlayCard: React.FC<{ card: BoardCard }> = ({ card }) => (
  <KanbanCardBody card={card} isOverlay={true} />
);

// AlertDialog for reject confirmation
interface RejectConfirmDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onConfirm: () => void;
  candidateName: string;
}

const RejectConfirmDialog: React.FC<RejectConfirmDialogProps> = ({ open, onOpenChange, onConfirm, candidateName }) => (
  <Dialog open={open} onOpenChange={onOpenChange}>
    <DialogContent className="max-w-md">
      <DialogHeader>
        <DialogTitle>Xác nhận loại ứng viên</DialogTitle>
        <DialogDescription>
          Bạn có chắc chắn muốn loại ứng viên <strong>{candidateName}</strong>? Hành động này không thể hoàn tác.
        </DialogDescription>
      </DialogHeader>
      <DialogFooter className="gap-2">
        <Button variant="outline" onClick={() => onOpenChange(false)}>Hủy</Button>
        <Button variant="danger" onClick={() => { onConfirm(); onOpenChange(false); }}>Loại ứng viên</Button>
      </DialogFooter>
    </DialogContent>
  </Dialog>
);

interface KanbanBoardProps {
  boardData: BoardResponse;
  isReadOnly?: boolean;
  onCardClick: (card: BoardCard) => void;
  onQuickViewCv?: (cvId: string, applicationId: string) => void;
  onQuickActions?: (card: BoardCard, action: 'cv' | 'interview' | 'status' | 'reject') => void;
  onRequestSendOffer?: (card: BoardCard) => void;
  selectedJobId?: string;
}

export const KanbanBoard: React.FC<KanbanBoardProps> = ({
  boardData,
  isReadOnly = false,
  onCardClick,
  onQuickViewCv,
  onQuickActions,
  onRequestSendOffer,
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
  const [rejectDialogOpen, setRejectDialogOpen] = useState(false);
  const [cardToReject, setCardToReject] = useState<BoardCard | null>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);

  const handleDragEnd = useKanbanDragDrop({
    jobId: selectedJobId!,
    isReadOnly,
    onRequestSendOffer,
  }).handleDragEnd;

  const debouncedSearchValue = useDebounce(filter.search, 250);

  const sensors = useSensors(
    useSensor(PointerSensor, {
      activationConstraint: { distance: 5 },
    }),
    useSensor(KeyboardSensor)
  );

  const filteredColumns = useMemo(() => {
    return boardData.columns.map((column: BoardColumn) => {
      let filteredItems = column.items.filter((card) => {
        if (filter.minMatchScore !== undefined && card.matchScore !== null && card.matchScore < filter.minMatchScore) {
          return false;
        }
        if (filter.maxMatchScore !== undefined && card.matchScore !== null && card.matchScore > filter.maxMatchScore) {
          return false;
        }
        if (debouncedSearchValue) {
          const searchLower = debouncedSearchValue.toLowerCase();
          const candidateName = card.candidateName ?? "";
          const candidateEmail = card.candidateEmail ?? "";
          if (
            !candidateName.toLowerCase().includes(searchLower) &&
            !candidateEmail.toLowerCase().includes(searchLower)
          ) {
            return false;
          }
        }
        return true;
      });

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

      return { ...column, items: filteredItems };
    });
  }, [boardData.columns, filter, debouncedSearchValue, sortBy, sortOrder]);

  const handleDragStart = useCallback((event: any) => {
    const { active } = event;
    const card = boardData.columns
      .flatMap((c: BoardColumn) => c.items)
      .find((c: BoardCard) => c.applicationId === active.id);
    if (card) setActiveCard(card);
  }, [boardData.columns]);

  const handleDragEndWrapper = useCallback(
    (event: any) => {
      if (isReadOnly) return;
      const { active, over } = event;
      if (!over) { setActiveCard(null); return; }
      const applicationId = active.id as string;
      const sourceStatus = active.data.current?.status as RecruitmentStatus;
      const destinationStatus = over.id as RecruitmentStatus;
      if (sourceStatus !== destinationStatus) {
        const draggedCard = boardData.columns
          .flatMap((c: BoardColumn) => c.items)
          .find((c: BoardCard) => c.applicationId === applicationId);
        handleDragEnd(applicationId, sourceStatus, destinationStatus, draggedCard);
      }
      setActiveCard(null);
    },
    [isReadOnly, handleDragEnd, boardData.columns]
  );

  const handleDragCancel = useCallback(() => setActiveCard(null), []);

  const clearFilters = () => {
    setFilter({ minMatchScore: 0, maxMatchScore: 100, search: "" });
    setSortBy("none");
    setSortOrder("desc");
  };

  const hasActiveFilters = filter.search || (filter.minMatchScore ?? 0) > 0 || (filter.maxMatchScore ?? 100) < 100 || sortBy !== "none";

  // Local keyboard shortcut: "/" to focus search when not in input
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "/" && document.activeElement !== searchInputRef.current) {
        e.preventDefault();
        searchInputRef.current?.focus();
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, []);

  const sortOptions = [
    { value: "none", label: "Mặc định" },
    { value: "matchScore", label: "Độ phù hợp" },
    { value: "appliedAt", label: "Ngày nộp" },
  ] as const;

  // Handle quick actions including reject
  const handleQuickAction = useCallback((card: BoardCard, action: 'cv' | 'interview' | 'status' | 'reject') => {
    if (action === 'reject') {
      setCardToReject(card);
      setRejectDialogOpen(true);
    } else {
      onQuickActions?.(card, action);
    }
  }, [onQuickActions]);

  const handleRejectConfirm = useCallback(() => {
    if (cardToReject) {
      onQuickActions?.(cardToReject, 'reject');
      setCardToReject(null);
    }
  }, [cardToReject, onQuickActions]);

  const matchPresets = [
    { label: "Tất cả", min: 0, max: 100 },
    { label: "≥ 50%", min: 50, max: 100 },
    { label: "≥ 70%", min: 70, max: 100 },
    { label: "≥ 85%", min: 85, max: 100 },
  ] as const;

  const minScore = filter.minMatchScore ?? 0;
  const maxScore = filter.maxMatchScore ?? 100;

  const handleMinScoreInput = (raw: string) => {
    const parsed = raw === "" ? 0 : Number(raw);
    if (Number.isNaN(parsed)) return;
    const clamped = Math.max(0, Math.min(100, Math.round(parsed)));
    setFilter({
      ...filter,
      minMatchScore: clamped,
      maxMatchScore: Math.max(clamped, maxScore),
    });
  };

  const handleMaxScoreInput = (raw: string) => {
    const parsed = raw === "" ? 100 : Number(raw);
    if (Number.isNaN(parsed)) return;
    const clamped = Math.max(0, Math.min(100, Math.round(parsed)));
    setFilter({
      ...filter,
      minMatchScore: Math.min(minScore, clamped),
      maxMatchScore: clamped,
    });
  };

  return (
    <div className="flex flex-col h-full">
      {/* Filter Bar */}
      <div className="mb-3">
        {showFilters && (
          <Card className="mb-2 border-border bg-surface shadow-sm overflow-visible relative z-20">
            <CardContent className="p-3 sm:p-4">
              <div className="flex flex-wrap gap-3 items-center w-full">
                <div className="w-full sm:w-64 lg:w-72 shrink-0">
                  <Input
                    ref={searchInputRef}
                    leftIcon={<Search className="h-4 w-4 text-slate-400" />}
                    placeholder="Tìm tên, email ứng viên (/)"
                    value={filter.search}
                    onChange={(e) => setFilter({ ...filter, search: e.target.value })}
                    className="h-9 border-border bg-surface focus:border-primary focus:ring-primary/20 text-sm"
                  />
                </div>

                <div className="flex flex-wrap items-center gap-2.5 flex-1 min-w-[280px] bg-background/60 border border-border rounded-lg px-3 py-1.5">
                  <div className="flex items-center gap-1.5 whitespace-nowrap shrink-0">
                    <SlidersHorizontal className="h-3.5 w-3.5 text-muted shrink-0" />
                    <span className="text-xs font-semibold text-foreground/90">Độ phù hợp</span>
                  </div>

                  <div className="flex items-center gap-1 shrink-0" role="group" aria-label="Chọn nhanh độ phù hợp">
                    {matchPresets.map((preset) => {
                      const isActivePreset = minScore === preset.min && maxScore === preset.max;
                      return (
                        <button
                          key={preset.label}
                          type="button"
                          onClick={() =>
                            setFilter({ ...filter, minMatchScore: preset.min, maxMatchScore: preset.max })
                          }
                          className={cn(
                            "px-2 py-1 rounded-md text-xs font-medium transition-colors cursor-pointer whitespace-nowrap",
                            isActivePreset
                              ? "bg-primary text-white shadow-xs"
                              : "bg-surface text-muted border border-border hover:border-border hover:bg-slate-100"
                          )}
                        >
                          {preset.label}
                        </button>
                      );
                    })}
                  </div>

                  <div className="w-28 sm:w-36 shrink-0 px-1">
                    <Slider
                      min={0}
                      max={100}
                      step={5}
                      value={[minScore, maxScore]}
                      onValueChange={(values) => {
                        const vals = Array.isArray(values) ? values : [values, 100];
                        setFilter({ ...filter, minMatchScore: vals[0], maxMatchScore: vals[1] });
                      }}
                      className="w-full"
                    />
                  </div>

                  <div className="flex items-center gap-1 text-xs text-muted shrink-0 bg-surface border border-border rounded-md px-2 py-1">
                    <input
                      type="number"
                      min={0}
                      max={100}
                      step={5}
                      aria-label="Độ phù hợp từ (%)"
                      value={minScore}
                      onChange={(e) => handleMinScoreInput(e.target.value)}
                      className="w-9 text-center font-semibold text-primary bg-transparent outline-none [appearance:textfield] [&::-webkit-outer-spin-button]:appearance-none [&::-webkit-inner-spin-button]:appearance-none"
                    />
                    <span className="text-slate-400">–</span>
                    <input
                      type="number"
                      min={0}
                      max={100}
                      step={5}
                      aria-label="Độ phù hợp đến (%)"
                      value={maxScore}
                      onChange={(e) => handleMaxScoreInput(e.target.value)}
                      className="w-9 text-center font-semibold text-primary bg-transparent outline-none [appearance:textfield] [&::-webkit-outer-spin-button]:appearance-none [&::-webkit-inner-spin-button]:appearance-none"
                    />
                    <span className="text-muted font-medium">%</span>
                  </div>
                </div>

                <div className="flex items-center gap-2 shrink-0 ml-auto">
                  <Select
                    value={sortBy}
                    displayValue={sortOptions.find((opt) => opt.value === sortBy)?.label}
                    onValueChange={(value) => setSortBy(value as "matchScore" | "appliedAt" | "none")}
                    className="w-auto"
                  >
                    <SelectTrigger
                      aria-label="Sắp xếp ứng viên"
                      className="h-9 min-w-[140px] sm:min-w-[155px] bg-surface border-border"
                    >
                      <SelectValue placeholder="Sắp xếp..." />
                    </SelectTrigger>
                    <SelectContent className="right-0 left-auto">
                      {sortOptions.map((opt) => (
                        <SelectItem key={opt.value} value={opt.value}>{opt.label}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    onClick={() => setSortOrder(sortOrder === "asc" ? "desc" : "asc")}
                    className="h-9 px-3 shrink-0 bg-surface"
                    title={sortOrder === "asc" ? "Đang xếp tăng dần (nhấn để giảm dần)" : "Đang xếp giảm dần (nhấn để tăng dần)"}
                    aria-label={sortOrder === "asc" ? "Sắp xếp giảm dần" : "Sắp xếp tăng dần"}
                  >
                    {sortOrder === "asc" ? <ChevronUp className="h-4 w-4 text-muted" /> : <ChevronDown className="h-4 w-4 text-muted" />}
                  </Button>

                  {hasActiveFilters && (
                    <Button variant="outline" size="sm" onClick={clearFilters} className="h-9 px-3 bg-surface text-red-700 hover:bg-red-50 border-red-300 shrink-0">
                      <X className="h-3.5 w-3.5 mr-1" />
                      Xóa lọc
                    </Button>
                  )}
                </div>
              </div>
            </CardContent>
          </Card>
        )}

        <Button
          variant="outline"
          size="sm"
          onClick={() => setShowFilters(!showFilters)}
          className={cn("h-9 px-3 shrink-0 bg-surface text-foreground/90 hover:bg-background/60 border-border", hasActiveFilters && "border-orange-300 text-orange-700 bg-orange-50")}
        >
          <Filter className="h-3.5 w-3.5 mr-1.5" />
          {showFilters ? (
            <>
              <ChevronUp className="h-3.5 w-3.5 mr-1" />
              Thu gọn
            </>
          ) : (
            <>
              <ChevronDown className="h-3.5 w-3.5 mr-1" />
              Bộ lọc
              {hasActiveFilters && (
                <span className="relative -top-1 -right-1 ml-1 bg-orange-600 text-white text-[10px] rounded-full w-4 h-4 flex items-center justify-center">
                  {((filter.search ? 1 : 0) + ((filter.minMatchScore ?? 0) > 0 ? 1 : 0) + ((filter.maxMatchScore ?? 100) < 100 ? 1 : 0) + (sortBy !== "none" ? 1 : 0))}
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
        <div className="flex-1">
          {(() => {
            const visibleColumns = boardData.columns.filter(
              (col) => col.status !== "WITHDRAWN" || col.count > 0 || boardData.columns.length === 1
            );
            const gridColsClass =
              visibleColumns.length === 1
                ? "grid-cols-1 max-w-md"
                : visibleColumns.length >= 7
                ? "grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-7"
                : "grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-6";
            return (
              <div
                className={cn("grid gap-2.5 items-stretch min-h-[480px] w-full", gridColsClass)}
                role="region"
                aria-label="Bảng Kanban tuyển dụng"
              >
                {visibleColumns.map((column: BoardColumn) => {
                  const status = column.status as RecruitmentStatus;
                  const filteredColumn = filteredColumns.find((c: BoardColumn) => c.status === status) ?? column;

                  return (
                    <div key={status} className="min-w-0 h-full">
                      <KanbanColumn
                        column={filteredColumn}
                        isReadOnly={isReadOnly}
                        onCardClick={onCardClick}
                        onQuickViewCv={onQuickViewCv}
                        onQuickActions={isReadOnly ? undefined : handleQuickAction}
                        totalCount={boardData.columns.find((c: BoardColumn) => c.status === status)?.count}
                      />
                    </div>
                  );
                })}
              </div>
            );
          })()}
        </div>
      </DndContext>

      {/* Reject Confirm Dialog */}
      <RejectConfirmDialog
        open={rejectDialogOpen}
        onOpenChange={setRejectDialogOpen}
        onConfirm={handleRejectConfirm}
        candidateName={cardToReject?.candidateName ?? ""}
      />
    </div>
  );
};